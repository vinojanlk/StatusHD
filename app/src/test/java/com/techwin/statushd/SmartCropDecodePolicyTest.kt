package com.techwin.statushd

import android.graphics.Rect
import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SmartCropDecodePolicyTest {

    @Test
    fun testInvalidDimensions_unsupported() {
        val result = SmartCropDecodePolicy.calculate(
            0, 100, ExifInterface.ORIENTATION_NORMAL, CropRect(0.1, 0.1, 0.9, 0.9), 500, 500, 256, false
        )
        assertEquals(DecodeStrategy.UNSUPPORTED, result.strategy)
    }

    @Test
    fun testInvalidCropBounds_unsupported() {
        val result = SmartCropDecodePolicy.calculate(
            1000, 1000, ExifInterface.ORIENTATION_NORMAL, CropRect(1.5, 0.1, 0.9, 0.9), 500, 500, 256, false
        )
        assertEquals(DecodeStrategy.UNSUPPORTED, result.strategy)
    }

    @Test
    fun testZeroAreaCrop_unsupported() {
        val result = SmartCropDecodePolicy.calculate(
            1000, 1000, ExifInterface.ORIENTATION_NORMAL, CropRect(0.5, 0.5, 0.5, 0.5), 500, 500, 256, false
        )
        assertEquals(DecodeStrategy.UNSUPPORTED, result.strategy)
    }

    @Test
    fun testSmallJpeg_usesRegionDecodeWithSampleSize1() {
        val crop = CropRect(0.25, 0.25, 0.75, 0.75) // 500x500
        val result = SmartCropDecodePolicy.calculate(
            1000, 1000, ExifInterface.ORIENTATION_NORMAL, crop, 500, 500, 256, false
        )

        assertEquals(DecodeStrategy.REGION_DECODE, result.strategy)
        assertEquals(1, result.sampleSize)
        assertEquals(500, result.targetWidth)
        assertEquals(500, result.targetHeight)
        assertNotNull(result.encodedCropRect)
        assertEquals(250, result.encodedCropRect!!.left)
        assertEquals(250, result.encodedCropRect.top)
        assertEquals(750, result.encodedCropRect.left + result.encodedCropRect.width)
        assertEquals(750, result.encodedCropRect.top + result.encodedCropRect.height)
    }

    @Test
    fun test4000x3000Jpeg_calculatesAppropriateSampleSize() {
        val crop = CropRect(0.1, 0.1, 0.9, 0.9) // 3200x2400
        val result = SmartCropDecodePolicy.calculate(
            4000, 3000, ExifInterface.ORIENTATION_NORMAL, crop, 800, 600, 256, false
        )

        assertEquals(DecodeStrategy.REGION_DECODE, result.strategy)
        assertEquals(4, result.sampleSize)
    }

    @Test
    fun test6000x4000Jpeg_calculatesAppropriateSampleSize() {
        val crop = CropRect(0.25, 0.25, 0.75, 0.75) // 3000 x 2000
        val result = SmartCropDecodePolicy.calculate(
            6000, 4000, ExifInterface.ORIENTATION_NORMAL, crop, 1080, 1920, 256, false
        )

        assertEquals(DecodeStrategy.REGION_DECODE, result.strategy)
        // Crop is 3000 x 2000. We want 1080x1920.
        // 3000/2 = 1500 >= 1080, 2000/2 = 1000 (wait, targetH is 1920. 2000/2 = 1000 < 1920).
        // Wait! minOf(3000, 1080) = 1080. minOf(2000, 1920) = 1920. Target is 1080x1920.
        // Region is 3000x2000.
        // Sample size loop: while (3000 / (ss*2) >= 1080 && 2000 / (ss*2) >= 1920)
        // ss*2 = 2 -> 2000 / 2 = 1000 < 1920. Loop terminates at ss=1!
        assertEquals(1, result.sampleSize)
    }

    @Test
    fun test8000x6000Jpeg_memoryBudgetFallback() {
        val crop = CropRect(0.0, 0.0, 1.0, 1.0)
        // Bounded full decode fallback explicitly
        val fallback = SmartCropDecodePolicy.calculateBoundedFullDecode(
            8000, 6000, PixelCropRect(0,0, 8000,6000), 1080, 1920, 256, false
        )
        assertEquals(DecodeStrategy.UNSUPPORTED, fallback.strategy)
    }

    @Test
    fun testNarrowCrop() {
        val crop = CropRect(0.4, 0.0, 0.6, 1.0) // 20% width, 100% height
        val result = SmartCropDecodePolicy.calculate(
            2000, 2000, ExifInterface.ORIENTATION_NORMAL, crop, 1080, 1920, 256, false
        )
        assertEquals(DecodeStrategy.REGION_DECODE, result.strategy)
        // 400x2000
        val targetW = minOf(400, 1080) // 400
        val targetH = minOf(2000, 1920) // 1920
        assertEquals(400, result.targetWidth)
        assertEquals(1920, result.targetHeight)
    }

    @Test
    fun testOrientation90_correctlyMapsCrop() {
        // Image encoded as 4000(W) x 2000(H)
        // Orientation 90 => displayed as 2000(W) x 4000(H)
        // Crop top half logically (0.0, 0.0, 1.0, 0.5) => 2000x2000 at top
        val logicalCrop = CropRect(0.0, 0.0, 1.0, 0.5)

        val result = SmartCropDecodePolicy.calculate(
            4000, 2000, ExifInterface.ORIENTATION_ROTATE_90, logicalCrop, 1000, 1000, 256, false
        )

        val rect = result.encodedCropRect!!
        // Logic check: (x,y) in encoded mapped from logical
        // log_w = 2000, log_h = 4000.
        // Crop is [0, 0, 2000, 2000] in logical.
        // Rect(t, encH - r, b, encH - l)
        // t=0, b=2000, l=0, r=2000
        // Rect(0, 2000 - 2000, 2000, 2000 - 0)
        // = Rect(0, 0, 2000, 2000)
        assertEquals(0, rect.left)
        assertEquals(0, rect.top)
        assertEquals(2000, rect.left + rect.width)
        assertEquals(2000, rect.top + rect.height)
    }

    @Test
    fun testOrientation180_correctlyMapsCrop() {
        val logicalCrop = CropRect(0.0, 0.0, 0.5, 0.5) // Top-Left 50%
        val result = SmartCropDecodePolicy.calculate(
            1000, 1000, ExifInterface.ORIENTATION_ROTATE_180, logicalCrop, 500, 500, 256, false
        )
        // Top-Left in 180 rotated is Bottom-Right in encoded
        val rect = result.encodedCropRect!!
        assertEquals(500, rect.left)
        assertEquals(500, rect.top)
        assertEquals(1000, rect.left + rect.width)
        assertEquals(1000, rect.top + rect.height)
    }

    @Test
    fun testOrientation270_correctlyMapsCrop() {
        val logicalCrop = CropRect(0.5, 0.0, 1.0, 0.5) // Top-Right 50%
        val result = SmartCropDecodePolicy.calculate(
            2000, 1000, ExifInterface.ORIENTATION_ROTATE_270, logicalCrop, 500, 500, 256, false
        )
        val rect = result.encodedCropRect!!
        // encW=2000, encH=1000. logW=1000, logH=2000.
        // TR is x:[500, 1000], y:[0, 1000]
        // 270 rotate map: x_enc = encW - b, y_enc = l -> x:[2000-1000, 2000-0] = [1000, 2000], y:[500, 1000]
        assertEquals(1000, rect.left)
        assertEquals(500, rect.top)
        assertEquals(2000, rect.left + rect.width)
        assertEquals(1000, rect.top + rect.height)
    }

    @Test
    fun testInvalidOrientation_returnsNullRect() {
        val logicalCrop = CropRect(0.1, 0.1, 0.9, 0.9)
        val result = SmartCropDecodePolicy.calculate(
            1000, 1000, 9999, logicalCrop, 500, 500, 256, false
        )
        assertEquals(DecodeStrategy.UNSUPPORTED, result.strategy)
    }

    @Test
    fun testZeroAndNegativeDimensions() {
        val crop = CropRect(0.1, 0.1, 0.9, 0.9)
        assertEquals(DecodeStrategy.UNSUPPORTED, SmartCropDecodePolicy.calculate(0, 1000, 1, crop, 500, 500, 256, false).strategy)
        assertEquals(DecodeStrategy.UNSUPPORTED, SmartCropDecodePolicy.calculate(1000, -5, 1, crop, 500, 500, 256, false).strategy)
    }

    @Test
    fun testNearlyFullFrameCrop() {
        val crop = CropRect(0.01, 0.01, 0.99, 0.99)
        val result = SmartCropDecodePolicy.calculate(
            1000, 1000, ExifInterface.ORIENTATION_NORMAL, crop, 500, 500, 256, false
        )
        assertEquals(DecodeStrategy.REGION_DECODE, result.strategy)
        assertNotNull(result.encodedCropRect)
    }

    @Test
    fun testOverflowSafeByteCalculation() {
        // High dimensions that might overflow 32-bit int if not cast to Long
        val fallback = SmartCropDecodePolicy.calculateBoundedFullDecode(
            30000, 30000, PixelCropRect(0, 0, 30000, 30000), 1080, 1920, 256, false
        )
        assertTrue(fallback.expectedWorkingBytes > 0L)
        assertEquals(DecodeStrategy.UNSUPPORTED, fallback.strategy)
    }

    @Test
    fun testLowRamDevicePolicy() {
        val fallbackLowRam = SmartCropDecodePolicy.calculateBoundedFullDecode(
            4000, 4000, PixelCropRect(0, 0, 4000, 4000), 2000, 2000, 256, true
        )
        // Budget is halved on low RAM, so 4000x4000 full decode might exceed the low RAM budget
        // 4000x4000x4 = 64MB > 24MB budget
        assertEquals(DecodeStrategy.UNSUPPORTED, fallbackLowRam.strategy)
    }
}
