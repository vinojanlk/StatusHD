package com.techwin.statushd

import android.graphics.Rect
import androidx.exifinterface.media.ExifInterface

enum class DecodeStrategy {
    REGION_DECODE,
    BOUNDED_FULL_DECODE,
    UNSUPPORTED
}

data class DecodePolicyResult(
    val strategy: DecodeStrategy,
    val encodedCropRect: PixelCropRect?,
    val sampleSize: Int,
    val targetWidth: Int,
    val targetHeight: Int,
    val expectedWorkingBytes: Long,
    val failureReason: String? = null
)

object SmartCropDecodePolicy {
    // Treat 48 MiB as our working bitmap target
    const val WORKING_BITMAP_BUDGET_BYTES = 48L * 1024L * 1024L

    fun calculate(
        encodedWidth: Int,
        encodedHeight: Int,
        exifOrientation: Int,
        logicalCrop: CropRect,
        requestedOutputWidth: Int,
        requestedOutputHeight: Int,
        memoryClass: Int,
        isLowRamDevice: Boolean
    ): DecodePolicyResult {
        if (encodedWidth <= 0 || encodedHeight <= 0) {
            return DecodePolicyResult(DecodeStrategy.UNSUPPORTED, null, 1, 0, 0, 0, "Invalid encoded dimensions")
        }
        if (!SmartCropGeometry.isWithinValidBounds(logicalCrop)) {
            return DecodePolicyResult(DecodeStrategy.UNSUPPORTED, null, 1, 0, 0, 0, "Invalid crop bounds")
        }

        val swapsDimensions = when (exifOrientation) {
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_TRANSVERSE,
            ExifInterface.ORIENTATION_ROTATE_270 -> true
            else -> false
        }

        val logicalWidth = if (swapsDimensions) encodedHeight else encodedWidth
        val logicalHeight = if (swapsDimensions) encodedWidth else encodedHeight

        val logicalPixelCrop = SmartCropGeometry.toPixelCropRect(logicalWidth, logicalHeight, logicalCrop)
            ?: return DecodePolicyResult(DecodeStrategy.UNSUPPORTED, null, 1, 0, 0, 0, "Zero area crop")

        val encodedRect = mapLogicalToEncoded(
            logicalPixelCrop = logicalPixelCrop,
            logicalWidth = logicalWidth,
            logicalHeight = logicalHeight,
            encodedWidth = encodedWidth,
            encodedHeight = encodedHeight,
            exifOrientation = exifOrientation
        ) ?: return DecodePolicyResult(DecodeStrategy.UNSUPPORTED, null, 1, 0, 0, 0, "Unsupported orientation mapping")

        // Never upscale
        val targetW = minOf(logicalPixelCrop.width, requestedOutputWidth)
        val targetH = minOf(logicalPixelCrop.height, requestedOutputHeight)

        // Find sample size for region decode
        var regionSampleSize = 1
        while (encodedRect.width / (regionSampleSize * 2) >= targetW &&
               encodedRect.height / (regionSampleSize * 2) >= targetH) {
            regionSampleSize *= 2
        }

        val decodedRegionW = encodedRect.width / regionSampleSize
        val decodedRegionH = encodedRect.height / regionSampleSize
        val regionLiveBytes = (decodedRegionW.toLong() * decodedRegionH.toLong() * 4L) +
                              (targetW.toLong() * targetH.toLong() * 4L)

        return DecodePolicyResult(
            strategy = DecodeStrategy.REGION_DECODE,
            encodedCropRect = encodedRect,
            sampleSize = regionSampleSize,
            targetWidth = targetW,
            targetHeight = targetH,
            expectedWorkingBytes = regionLiveBytes
        )
    }

    fun mapLogicalToEncoded(
        logicalPixelCrop: PixelCropRect,
        logicalWidth: Int,
        logicalHeight: Int,
        encodedWidth: Int,
        encodedHeight: Int,
        exifOrientation: Int
    ): PixelCropRect? {
        val l = logicalPixelCrop.left
        val t = logicalPixelCrop.top
        val r = logicalPixelCrop.left + logicalPixelCrop.width
        val b = logicalPixelCrop.top + logicalPixelCrop.height

        val rect = when (exifOrientation) {
            ExifInterface.ORIENTATION_NORMAL, ExifInterface.ORIENTATION_UNDEFINED -> {
                PixelCropRect(l, t, r - l, b - t)
            }
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
                PixelCropRect(encodedWidth - r, t, r - l, b - t)
            }
            ExifInterface.ORIENTATION_ROTATE_180 -> {
                PixelCropRect(encodedWidth - r, encodedHeight - b, r - l, b - t)
            }
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                PixelCropRect(l, encodedHeight - b, r - l, b - t)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                PixelCropRect(t, l, b - t, r - l)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> {
                PixelCropRect(t, encodedHeight - r, b - t, r - l)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                PixelCropRect(encodedWidth - b, encodedHeight - r, b - t, r - l)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> {
                PixelCropRect(encodedWidth - b, l, b - t, r - l)
            }
            else -> null
        }

        if (rect != null) {
            // Validate bounds
            val right = rect.left + rect.width
            val bottom = rect.top + rect.height
            if (rect.left < 0 || rect.top < 0 || right > encodedWidth || bottom > encodedHeight || rect.width <= 0 || rect.height <= 0) {
                return null
            }
        }
        return rect
    }

    fun calculateBoundedFullDecode(
        encodedWidth: Int,
        encodedHeight: Int,
        encodedRect: PixelCropRect,
        targetWidth: Int,
        targetHeight: Int,
        memoryClass: Int,
        isLowRamDevice: Boolean
    ): DecodePolicyResult {
        var fullSampleSize = 1
        while (encodedWidth / (fullSampleSize * 2) >= targetWidth &&
               encodedHeight / (fullSampleSize * 2) >= targetHeight &&
               (encodedRect.width / (fullSampleSize * 2)) >= targetWidth &&
               (encodedRect.height / (fullSampleSize * 2)) >= targetHeight) {
            fullSampleSize *= 2
        }

        val decodedFullW = encodedWidth / fullSampleSize
        val decodedFullH = encodedHeight / fullSampleSize
        val croppedFullW = encodedRect.width / fullSampleSize
        val croppedFullH = encodedRect.height / fullSampleSize
        val fullLiveBytes = (decodedFullW.toLong() * decodedFullH.toLong() * 4L) +
                            (croppedFullW.toLong() * croppedFullH.toLong() * 4L) +
                            (targetWidth.toLong() * targetHeight.toLong() * 4L)

        val budget = if (isLowRamDevice) WORKING_BITMAP_BUDGET_BYTES / 2 else WORKING_BITMAP_BUDGET_BYTES

        if (fullLiveBytes > budget) {
            return DecodePolicyResult(
                strategy = DecodeStrategy.UNSUPPORTED,
                encodedCropRect = null,
                sampleSize = 1,
                targetWidth = 0,
                targetHeight = 0,
                expectedWorkingBytes = fullLiveBytes,
                failureReason = "This photo is too large to crop safely on this device."
            )
        }

        return DecodePolicyResult(
            strategy = DecodeStrategy.BOUNDED_FULL_DECODE,
            encodedCropRect = encodedRect,
            sampleSize = fullSampleSize,
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            expectedWorkingBytes = fullLiveBytes
        )
    }
}
