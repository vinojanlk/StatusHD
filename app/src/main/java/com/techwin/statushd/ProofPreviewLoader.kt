package com.techwin.statushd

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import com.techwin.statushd.feature.recent.RecentCreationsMetadataReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

sealed interface ProofPreviewResult {
    data class Success(
        val bitmap: Bitmap,
        val width: Int,
        val height: Int
    ) : ProofPreviewResult

    object Unavailable : ProofPreviewResult
    object DecodeFailed : ProofPreviewResult
}

data class ProofPairPreviewResult(
    val source: ProofPreviewResult,
    val output: ProofPreviewResult
)

data class ImageProofMetadata(
    val available: Boolean,
    val width: Int?,
    val height: Int?,
    val sizeBytes: Long?
)

interface ProofGateway {
    fun recommendedMaxLongEdge(): Int
    suspend fun inspectAvailabilityAndMetadata(
        uri: Uri?,
        knownWidth: Int? = null,
        knownHeight: Int? = null,
        knownSize: Long? = null
    ): ImageProofMetadata

    suspend fun loadPreview(uri: Uri?, maxLongEdgePx: Int): ProofPreviewResult
}

class ProofPreviewLoader(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val appContext: Context = context.applicationContext

    fun recommendedMaxLongEdge(): Int {
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = activityManager?.isLowRamDevice == true
        return ProofPreviewBounds.maxLongEdge(isLowRam)
    }

    suspend fun isReadable(uri: Uri): Boolean = withContext(ioDispatcher) {
        try {
            appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length != 0L
            } ?: false
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }
    }

    suspend fun load(
        uri: Uri,
        maxLongEdgePx: Int = recommendedMaxLongEdge()
    ): ProofPreviewResult = withContext(ioDispatcher) {
        val deviceCap = recommendedMaxLongEdge()
        val cappedLongEdge = maxLongEdgePx.coerceIn(
            ProofPreviewBounds.MIN_DIMENSION_PX,
            deviceCap
        )

        val readable = try {
            appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: FileNotFoundException) {
            return@withContext ProofPreviewResult.Unavailable
        } catch (_: SecurityException) {
            return@withContext ProofPreviewResult.Unavailable
        } catch (_: IllegalArgumentException) {
            return@withContext ProofPreviewResult.Unavailable
        } catch (_: Exception) {
            false
        }

        if (!readable) {
            return@withContext ProofPreviewResult.Unavailable
        }

        when (val firstAttempt = decodeBoundedOnce(uri, cappedLongEdge)) {
            is DecodeAttempt.Success -> ProofPreviewResult.Success(
                bitmap = firstAttempt.bitmap,
                width = firstAttempt.width,
                height = firstAttempt.height
            )
            is DecodeAttempt.Unavailable -> ProofPreviewResult.Unavailable
            is DecodeAttempt.DecodeFailed -> ProofPreviewResult.DecodeFailed
            is DecodeAttempt.OutOfMemory -> {
                val halfLongEdge = (cappedLongEdge / 2).coerceAtLeast(ProofPreviewBounds.MIN_DIMENSION_PX)
                if (halfLongEdge >= cappedLongEdge) {
                    return@withContext ProofPreviewResult.DecodeFailed
                }
                when (val retryAttempt = decodeBoundedOnce(uri, halfLongEdge)) {
                    is DecodeAttempt.Success -> ProofPreviewResult.Success(
                        bitmap = retryAttempt.bitmap,
                        width = retryAttempt.width,
                        height = retryAttempt.height
                    )
                    is DecodeAttempt.Unavailable -> ProofPreviewResult.Unavailable
                    is DecodeAttempt.DecodeFailed, is DecodeAttempt.OutOfMemory -> ProofPreviewResult.DecodeFailed
                }
            }
        }
    }

    private sealed interface DecodeAttempt {
        data class Success(val bitmap: Bitmap, val width: Int, val height: Int) : DecodeAttempt
        object Unavailable : DecodeAttempt
        object DecodeFailed : DecodeAttempt
        object OutOfMemory : DecodeAttempt
    }

    private fun decodeBoundedOnce(uri: Uri, maxLongEdgePx: Int): DecodeAttempt {
        var decoded: Bitmap? = null
        return try {
            val source = ImageDecoder.createSource(appContext.contentResolver, uri)
            var targetWidth = 0
            var targetHeight = 0

            decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val rawWidth = info.size.width
                val rawHeight = info.size.height
                val bounded = ProofPreviewBounds.calculate(
                    sourceWidth = rawWidth,
                    sourceHeight = rawHeight,
                    maxLongEdgePx = maxLongEdgePx
                ) ?: throw IllegalStateException("Invalid image dimensions")
                targetWidth = bounded.width
                targetHeight = bounded.height
                decoder.setTargetSize(targetWidth, targetHeight)
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }

            if (targetWidth <= 0 || targetHeight <= 0) {
                decoded.recycle()
                decoded = null
                DecodeAttempt.DecodeFailed
            } else {
                DecodeAttempt.Success(
                    bitmap = decoded,
                    width = decoded.width,
                    height = decoded.height
                )
            }
        } catch (cancellation: CancellationException) {
            decoded?.let { if (!it.isRecycled) it.recycle() }
            decoded = null
            throw cancellation
        } catch (_: OutOfMemoryError) {
            decoded?.let { if (!it.isRecycled) it.recycle() }
            decoded = null
            DecodeAttempt.OutOfMemory
        } catch (_: FileNotFoundException) {
            decoded?.let { if (!it.isRecycled) it.recycle() }
            decoded = null
            DecodeAttempt.Unavailable
        } catch (_: SecurityException) {
            decoded?.let { if (!it.isRecycled) it.recycle() }
            decoded = null
            DecodeAttempt.Unavailable
        } catch (_: Exception) {
            decoded?.let { if (!it.isRecycled) it.recycle() }
            decoded = null
            DecodeAttempt.DecodeFailed
        }
    }
}

class DefaultProofGateway(
    context: Context,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ProofGateway {
    private val appContext: Context = context.applicationContext
    private val loader = ProofPreviewLoader(appContext, ioDispatcher)

    override fun recommendedMaxLongEdge(): Int = loader.recommendedMaxLongEdge()

    override suspend fun inspectAvailabilityAndMetadata(
        uri: Uri?,
        knownWidth: Int?,
        knownHeight: Int?,
        knownSize: Long?
    ): ImageProofMetadata {
        if (uri == null) {
            return ImageProofMetadata(
                available = false,
                width = knownWidth?.takeIf { it > 0 },
                height = knownHeight?.takeIf { it > 0 },
                sizeBytes = knownSize?.takeIf { it > 0L }
            )
        }
        val readable = loader.isReadable(uri)
        if (!readable) {
            return ImageProofMetadata(
                available = false,
                width = knownWidth?.takeIf { it > 0 },
                height = knownHeight?.takeIf { it > 0 },
                sizeBytes = knownSize?.takeIf { it > 0L }
            )
        }
        val metadata = try {
            RecentCreationsMetadataReader.readPhotoMetadata(
                context = appContext,
                uri = uri,
                knownWidth = knownWidth,
                knownHeight = knownHeight,
                knownSize = knownSize
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
        return ImageProofMetadata(
            available = true,
            width = metadata?.width ?: knownWidth?.takeIf { it > 0 },
            height = metadata?.height ?: knownHeight?.takeIf { it > 0 },
            sizeBytes = metadata?.sizeBytes ?: knownSize?.takeIf { it > 0L }
        )
    }

    override suspend fun loadPreview(uri: Uri?, maxLongEdgePx: Int): ProofPreviewResult {
        if (uri == null) return ProofPreviewResult.Unavailable
        return loader.load(uri, maxLongEdgePx)
    }
}
