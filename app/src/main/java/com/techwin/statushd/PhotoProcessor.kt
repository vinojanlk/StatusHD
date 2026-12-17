package com.techwin.statushd

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface PhotoInspectionResult {
    data class Success(
        val uri: Uri,
        val fileName: String,
        val width: Int,
        val height: Int,
        val size: Long
    ) : PhotoInspectionResult

    data class Failure(val failure: PhotoProcessingFailure) : PhotoInspectionResult
}

class PhotoProcessor(private val context: Context) {

    suspend fun inspectSource(uri: Uri): PhotoInspectionResult = withContext(Dispatchers.IO) {
        val contentResolver = context.contentResolver

        val mimeType = contentResolver.getType(uri)
        if (mimeType != null && !mimeType.equals("image/jpeg", ignoreCase = true)) {
            return@withContext PhotoInspectionResult.Failure(PhotoProcessingFailure.UnsupportedFormat)
        }

        var fileName = "photo.jpg"
        var fileSize = 0L
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex != -1) cursor.getString(nameIndex)?.let { fileName = it }
                if (sizeIndex != -1) fileSize = cursor.getLong(sizeIndex)
            }
        }

        if (fileSize > 50L * 1024L * 1024L) {
            return@withContext PhotoInspectionResult.Failure(PhotoProcessingFailure.SourceTooLarge)
        }

        try {
            val source = ImageDecoder.createSource(contentResolver, uri)
            var rawW = 0
            var rawH = 0
            var headerMime: String? = null

            // Bounded metadata probe via ImageDecoder with 1x1 target size to minimize the returned Bitmap allocation.
            // Note: setTargetSize(1, 1) bounds the pixel memory of the returned Bitmap object, but native decoders
            // may still allocate internal scanline buffers during header parsing.
            val dummyBitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                headerMime = info.mimeType
                rawW = info.size.width
                rawH = info.size.height
                decoder.setTargetSize(1, 1)
            }
            dummyBitmap.recycle()

            if (headerMime != null && !headerMime.equals("image/jpeg", ignoreCase = true)) {
                return@withContext PhotoInspectionResult.Failure(PhotoProcessingFailure.UnsupportedFormat)
            }

            if (rawW <= 0 || rawH <= 0) {
                return@withContext PhotoInspectionResult.Failure(PhotoProcessingFailure.SourceUnavailable)
            }

            val sourcePixels = rawW.toLong() * rawH.toLong()
            if (rawW > 32768 || rawH > 32768 || sourcePixels > 120_000_000L) {
                return@withContext PhotoInspectionResult.Failure(PhotoProcessingFailure.SourceTooLarge)
            }

            PhotoInspectionResult.Success(
                uri = uri,
                fileName = fileName,
                width = rawW,
                height = rawH,
                size = fileSize
            )
        } catch (e: OutOfMemoryError) {
            Log.e("PhotoProcessor", "OOM during inspection", e)
            PhotoInspectionResult.Failure(PhotoProcessingFailure.OutOfMemory)
        } catch (e: Exception) {
            Log.e("PhotoProcessor", "Error inspecting source photo", e)
            val failure = if (e is IllegalArgumentException && e.message?.contains("JPEG") == true) {
                PhotoProcessingFailure.UnsupportedFormat
            } else {
                PhotoProcessingFailure.SourceUnavailable
            }
            PhotoInspectionResult.Failure(failure)
        }
    }

    suspend fun preparePhoto(
        sourceUri: Uri,
        mode: PhotoQualityMode,
        destination: PhotoDestination = PhotoDestination.Single,
        cropRect: CropRect? = null,
        onProgress: (Int) -> Unit = {}
    ): PhotoProcessingResult = withContext(Dispatchers.IO) {
        var pendingUri: Uri? = null
        var finalBitmapToEncode: Bitmap? = null
        val contentResolver = context.contentResolver

        try {
            onProgress(10)

            var targetW = 0
            var targetH = 0

            onProgress(40)

            val isCropping = SmartCropGeometry.isEffectiveCrop(cropRect)

            if (isCropping) {
                var encW = 0
                var encH = 0
                var orientation = androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL

                contentResolver.openInputStream(sourceUri)?.use { stream ->
                    val exif = androidx.exifinterface.media.ExifInterface(stream)
                    orientation = exif.getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL)
                }

                contentResolver.openInputStream(sourceUri)?.use { stream ->
                    val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeStream(stream, null, options)
                    encW = options.outWidth
                    encH = options.outHeight
                }

                val swapsDimensions = when (orientation) {
                    androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSPOSE,
                    androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90,
                    androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSVERSE,
                    androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> true
                    else -> false
                }

                val logicalWidth = if (swapsDimensions) encH else encW
                val logicalHeight = if (swapsDimensions) encW else encH

                val logicalPixelCrop = SmartCropGeometry.toPixelCropRect(logicalWidth, logicalHeight, cropRect)
                    ?: PixelCropRect(0, 0, logicalWidth, logicalHeight)

                val targetSize = TargetSizeCalculator.calculate(logicalPixelCrop.width, logicalPixelCrop.height)
                targetW = targetSize.width
                targetH = targetSize.height

                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val policy = SmartCropDecodePolicy.calculate(
                    encodedWidth = encW,
                    encodedHeight = encH,
                    exifOrientation = orientation,
                    logicalCrop = cropRect!!,
                    requestedOutputWidth = targetW,
                    requestedOutputHeight = targetH,
                    memoryClass = am.memoryClass,
                    isLowRamDevice = am.isLowRamDevice
                )

                if (policy.strategy == DecodeStrategy.UNSUPPORTED) {
                    throw IllegalArgumentException(policy.failureReason ?: "This photo is too large to crop safely on this device.")
                }

                var regionDecoded: Bitmap? = null

                if (policy.strategy == DecodeStrategy.REGION_DECODE) {
                    try {
                        contentResolver.openInputStream(sourceUri)?.use { stream ->
                            val regionDecoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                android.graphics.BitmapRegionDecoder.newInstance(stream)
                            } else {
                                @Suppress("DEPRECATION")
                                android.graphics.BitmapRegionDecoder.newInstance(stream, false)
                            }

                            val options = android.graphics.BitmapFactory.Options().apply {
                                inSampleSize = policy.sampleSize
                                inPreferredConfig = Bitmap.Config.ARGB_8888
                            }

                            val androidRect = android.graphics.Rect(
                                policy.encodedCropRect!!.left,
                                policy.encodedCropRect!!.top,
                                policy.encodedCropRect!!.left + policy.encodedCropRect!!.width,
                                policy.encodedCropRect!!.top + policy.encodedCropRect!!.height
                            )
                            regionDecoded = regionDecoder?.decodeRegion(androidRect, options)
                            regionDecoder?.recycle()
                        }
                    } catch (e: Exception) {
                        Log.e("PhotoProcessor", "BitmapRegionDecoder failed", e)
                    }
                }

                if (regionDecoded == null) {
                    val fallbackPolicy = SmartCropDecodePolicy.calculateBoundedFullDecode(
                        encodedWidth = encW,
                        encodedHeight = encH,
                        encodedRect = policy.encodedCropRect ?: PixelCropRect(0, 0, encW, encH),
                        targetWidth = targetW,
                        targetHeight = targetH,
                        memoryClass = am.memoryClass,
                        isLowRamDevice = am.isLowRamDevice
                    )

                    if (fallbackPolicy.strategy == DecodeStrategy.UNSUPPORTED) {
                        throw IllegalArgumentException(fallbackPolicy.failureReason ?: "This photo is too large to crop safely on this device.")
                    }

                    var fullBitmap: Bitmap? = null
                    try {
                        contentResolver.openInputStream(sourceUri)?.use { stream ->
                            val options = android.graphics.BitmapFactory.Options().apply {
                                inSampleSize = fallbackPolicy.sampleSize
                                inPreferredConfig = Bitmap.Config.ARGB_8888
                            }
                            fullBitmap = android.graphics.BitmapFactory.decodeStream(stream, null, options)
                        }

                        if (fullBitmap == null) {
                            throw IOException("Failed to decode image")
                        }

                        val cropRectToUse = fallbackPolicy.encodedCropRect!!
                        val scaledCropRect = android.graphics.Rect(
                            cropRectToUse.left / fallbackPolicy.sampleSize,
                            cropRectToUse.top / fallbackPolicy.sampleSize,
                            (cropRectToUse.left + cropRectToUse.width) / fallbackPolicy.sampleSize,
                            (cropRectToUse.top + cropRectToUse.height) / fallbackPolicy.sampleSize
                        )

                        scaledCropRect.left = scaledCropRect.left.coerceIn(0, fullBitmap!!.width)
                        scaledCropRect.top = scaledCropRect.top.coerceIn(0, fullBitmap!!.height)
                        scaledCropRect.right = scaledCropRect.right.coerceIn(scaledCropRect.left, fullBitmap!!.width)
                        scaledCropRect.bottom = scaledCropRect.bottom.coerceIn(scaledCropRect.top, fullBitmap!!.height)

                        val safeW = scaledCropRect.width().coerceAtLeast(1).coerceAtMost(fullBitmap!!.width - scaledCropRect.left)
                        val safeH = scaledCropRect.height().coerceAtLeast(1).coerceAtMost(fullBitmap!!.height - scaledCropRect.top)

                        regionDecoded = Bitmap.createBitmap(
                            fullBitmap!!,
                            scaledCropRect.left,
                            scaledCropRect.top,
                            safeW,
                            safeH
                        )
                    } finally {
                        if (fullBitmap != null && fullBitmap != regionDecoded && !fullBitmap!!.isRecycled) {
                            fullBitmap!!.recycle()
                        }
                    }
                }

                var orientedRegion: Bitmap? = null
                try {
                    val matrix = android.graphics.Matrix()
                    when (orientation) {
                        androidx.exifinterface.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
                        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                        androidx.exifinterface.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                            matrix.postRotate(180f)
                            matrix.postScale(-1f, 1f)
                        }
                        androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSPOSE -> {
                            matrix.postRotate(90f)
                            matrix.postScale(-1f, 1f)
                        }
                        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                        androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSVERSE -> {
                            matrix.postRotate(-90f)
                            matrix.postScale(-1f, 1f)
                        }
                        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(-90f)
                    }

                    orientedRegion = if (!matrix.isIdentity) {
                        Bitmap.createBitmap(regionDecoded!!, 0, 0, regionDecoded!!.width, regionDecoded!!.height, matrix, true)
                    } else {
                        regionDecoded
                    }
                } finally {
                    if (regionDecoded != null && regionDecoded != orientedRegion && !regionDecoded!!.isRecycled) {
                        regionDecoded!!.recycle()
                    }
                }

                try {
                    val outW = orientedRegion!!.width
                    val outH = orientedRegion!!.height
                    if (targetW < outW || targetH < outH) {
                        finalBitmapToEncode = Bitmap.createScaledBitmap(orientedRegion, targetW, targetH, true)
                    } else {
                        finalBitmapToEncode = orientedRegion
                        targetW = outW
                        targetH = outH
                    }
                } finally {
                    if (orientedRegion != null && orientedRegion != finalBitmapToEncode && !orientedRegion!!.isRecycled) {
                        orientedRegion!!.recycle()
                    }
                }
            } else {
                val source = ImageDecoder.createSource(contentResolver, sourceUri)
                finalBitmapToEncode = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    if (!info.mimeType.equals("image/jpeg", ignoreCase = true)) {
                        throw IllegalArgumentException("This version currently supports JPEG photos only.")
                    }
                    val srcW = info.size.width
                    val srcH = info.size.height

                    val targetSize = TargetSizeCalculator.calculate(srcW, srcH)
                    targetW = targetSize.width
                    targetH = targetSize.height

                    decoder.setTargetSize(targetW, targetH)
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
                    decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                finalBitmapToEncode!!.setGainmap(null)
            }

            onProgress(70)

            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val displayName = if (destination == PhotoDestination.Batch) {
                "StatusHD_Batch_${timeStamp}.jpg"
            } else {
                "StatusHD_${timeStamp}.jpg"
            }

            val contentValues = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, destination.relativePath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }

            pendingUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                ?: return@withContext PhotoProcessingResult.Failure(PhotoProcessingFailure.SaveFailed)

            var savedSize = 0L
            val outputStream = contentResolver.openOutputStream(pendingUri)
                ?: throw IOException("Failed to open MediaStore output stream")

            outputStream.use { stream ->
                val success = finalBitmapToEncode.compress(Bitmap.CompressFormat.JPEG, mode.quality, stream)
                stream.flush()
                if (!success) {
                    throw IOException("Failed to compress bitmap to JPEG format")
                }
            }

            contentResolver.openAssetFileDescriptor(pendingUri, "r")?.use { afd ->
                savedSize = afd.length
            }

            contentValues.clear()
            contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
            val updated = contentResolver.update(pendingUri, contentValues, null, null)

            if (updated != 1) {
                Log.e("PhotoProcessor", "MediaStore publication returned 0 rows updated")
                throw IOException("Failed to publish image in MediaStore (updated=$updated)")
            }

            val resultUri = pendingUri
            pendingUri = null

            PhotoProcessingResult.Success(
                outputUri = resultUri,
                outputWidth = targetW,
                outputHeight = targetH,
                outputSize = savedSize
            )
        } catch (e: CancellationException) {
            pendingUri?.let {
                try { contentResolver.delete(it, null, null) } catch (_: Exception) {}
            }
            throw e
        } catch (e: OutOfMemoryError) {
            Log.e("PhotoProcessor", "OOM in photo processing", e)
            pendingUri?.let {
                try { contentResolver.delete(it, null, null) } catch (_: Exception) {}
            }
            PhotoProcessingResult.Failure(PhotoProcessingFailure.OutOfMemory)
        } catch (e: Exception) {
            Log.e("PhotoProcessor", "Photo processing failed", e)
            pendingUri?.let {
                try { contentResolver.delete(it, null, null) } catch (_: Exception) {}
            }
            val failure = when {
                e is IllegalArgumentException && e.message?.contains("JPEG") == true ->
                    PhotoProcessingFailure.UnsupportedFormat
                e is IllegalArgumentException && (e.message?.contains("limit") == true || e.message?.contains("dimensions") == true) ->
                    PhotoProcessingFailure.SourceTooLarge
                e is java.io.FileNotFoundException ->
                    PhotoProcessingFailure.SourceUnavailable
                e is IOException ->
                    PhotoProcessingFailure.SaveFailed
                else ->
                    PhotoProcessingFailure.ProcessingFailed(e.message)
            }
            PhotoProcessingResult.Failure(failure)
        } finally {
            finalBitmapToEncode?.let {
                if (!it.isRecycled) {
                    it.recycle()
                }
            }
        }
    }
}
