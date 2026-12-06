package com.techwin.statushd.feature.privacy

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.os.Build
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

object PrivacySafePhotoCopier {

    suspend fun createCopy(
        context: Context,
        request: PrivacySafeShareRequest
    ): PrivacySafeCopyResult = withContext(Dispatchers.IO) {
        if (request.mediaType != PrivacySafeMediaType.PHOTO ||
            !PrivacySafeSharePolicy.isValidPreparedOutputIdentifier(request.outputIdentifier)
        ) {
            return@withContext PrivacySafeCopyResult.Failed(PrivacySafeShareCopy.ERROR_PREPARATION_FAILED)
        }

        val appContext = context.applicationContext
        val contentResolver = appContext.contentResolver
        val cacheDir = appContext.cacheDir
        val outputUri = request.outputIdentifier.toUri()
        val requestUuid = UUID.randomUUID()
        var workDir: File? = null
        var decodedBitmap: Bitmap? = null
        var promotedFile: File? = null

        try {
            currentCoroutineContext().ensureActive()

            try {
                contentResolver.openAssetFileDescriptor(outputUri, "r")?.use { afd ->
                    if (afd.length == 0L) {
                        return@withContext PrivacySafeCopyResult.Unavailable
                    }
                } ?: return@withContext PrivacySafeCopyResult.Unavailable
            } catch (_: FileNotFoundException) {
                return@withContext PrivacySafeCopyResult.Unavailable
            } catch (_: SecurityException) {
                return@withContext PrivacySafeCopyResult.Unavailable
            }

            val source = ImageDecoder.createSource(contentResolver, outputUri)
            decodedBitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                if (width <= 0 || height <= 0) {
                    throw IOException("Invalid image dimensions")
                }
                val pixels = width.toLong() * height.toLong()
                if (width > 32768 || height > 32768 || pixels > 120_000_000L) {
                    throw IOException("Image dimensions exceed safety limit")
                }
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                decodedBitmap.setGainmap(null)
            }

            currentCoroutineContext().ensureActive()

            workDir = PrivacySafeShareStorage.resolveWorkDirectory(cacheDir, requestUuid)
            val stagedFile = File(workDir, "staged.jpg")
            val quality = (request.jpegQuality ?: PrivacySafeSharePolicy.DEFAULT_PHOTO_QUALITY)
                .coerceIn(1, 100)

            stagedFile.outputStream().use { out ->
                val ok = decodedBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                out.flush()
                if (!ok) {
                    throw IOException("Failed to encode privacy-safe JPEG")
                }
            }

            currentCoroutineContext().ensureActive()

            promotedFile = PrivacySafeShareStorage.promoteStagedFile(
                cacheDir = cacheDir,
                stagedFile = stagedFile,
                mediaType = PrivacySafeMediaType.PHOTO,
                uuid = requestUuid
            )

            currentCoroutineContext().ensureActive()

            val shareUri = PrivacySafeShareStorage.getShareableFileProviderUri(appContext, promotedFile)
            PrivacySafeCopyResult.Success(
                temporaryFile = promotedFile,
                shareUriString = shareUri.toString()
            )
        } catch (cancellation: CancellationException) {
            PrivacySafeShareStorage.deleteTemporaryCopyQuietly(cacheDir, promotedFile)
            throw cancellation
        } catch (_: FileNotFoundException) {
            PrivacySafeShareStorage.deleteTemporaryCopyQuietly(cacheDir, promotedFile)
            PrivacySafeCopyResult.Unavailable
        } catch (_: SecurityException) {
            PrivacySafeShareStorage.deleteTemporaryCopyQuietly(cacheDir, promotedFile)
            PrivacySafeCopyResult.Unavailable
        } catch (_: OutOfMemoryError) {
            PrivacySafeShareStorage.deleteTemporaryCopyQuietly(cacheDir, promotedFile)
            PrivacySafeCopyResult.Failed(PrivacySafeShareCopy.ERROR_PREPARATION_FAILED)
        } catch (_: Exception) {
            PrivacySafeShareStorage.deleteTemporaryCopyQuietly(cacheDir, promotedFile)
            PrivacySafeCopyResult.Failed(PrivacySafeShareCopy.ERROR_PREPARATION_FAILED)
        } finally {
            decodedBitmap?.let { bitmap ->
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
            PrivacySafeShareStorage.cleanupWorkDirectory(workDir)
        }
    }
}
