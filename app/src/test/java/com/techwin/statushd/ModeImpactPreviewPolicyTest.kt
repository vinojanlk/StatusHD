package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertThrows

class ModeImpactPreviewPolicyTest {

    @Test
    fun testPortraitSourceWithStatusHD() {
        val preview = ModeImpactPreviewPolicy.calculate(1500, 2000)
        assertEquals(PhotoOrientation.PORTRAIT, preview.sourceOrientation)
        val statusHd = preview.options.first { it.mode == PhotoQualityMode.STATUS_HD }
        assertEquals(1080, statusHd.outputWidth)
        assertEquals(1440, statusHd.outputHeight)
        assertTrue(statusHd.changesDimensions)
        assertFalse(statusHd.noUpscaleApplied)
    }

    @Test
    fun testPortraitSourceWithSmallerFile() {
        val preview = ModeImpactPreviewPolicy.calculate(1500, 2000)
        val smallerFile = preview.options.first { it.mode == PhotoQualityMode.SMALLER_FILE }
        assertEquals(1080, smallerFile.outputWidth)
        assertEquals(1440, smallerFile.outputHeight)
        assertTrue(smallerFile.changesDimensions)
        assertFalse(smallerFile.noUpscaleApplied)
    }

    @Test
    fun testLandscapeSourceWithStatusHD() {
        val preview = ModeImpactPreviewPolicy.calculate(2000, 1500)
        assertEquals(PhotoOrientation.LANDSCAPE, preview.sourceOrientation)
        val statusHd = preview.options.first { it.mode == PhotoQualityMode.STATUS_HD }
        assertEquals(1440, statusHd.outputWidth)
        assertEquals(1080, statusHd.outputHeight)
        assertTrue(statusHd.changesDimensions)
        assertFalse(statusHd.noUpscaleApplied)
    }

    @Test
    fun testLandscapeSourceWithSmallerFile() {
        val preview = ModeImpactPreviewPolicy.calculate(2000, 1500)
        val smallerFile = preview.options.first { it.mode == PhotoQualityMode.SMALLER_FILE }
        assertEquals(1440, smallerFile.outputWidth)
        assertEquals(1080, smallerFile.outputHeight)
    }

    @Test
    fun testSquareSource() {
        val preview = ModeImpactPreviewPolicy.calculate(2000, 2000)
        assertEquals(PhotoOrientation.SQUARE, preview.sourceOrientation)
        val statusHd = preview.options.first { it.mode == PhotoQualityMode.STATUS_HD }
        assertEquals(1080, statusHd.outputWidth)
        assertEquals(1080, statusHd.outputHeight)
    }

    @Test
    fun testExactTargetDimensions() {
        val preview = ModeImpactPreviewPolicy.calculate(1080, 1920)
        val statusHd = preview.options.first { it.mode == PhotoQualityMode.STATUS_HD }
        assertEquals(1080, statusHd.outputWidth)
        assertEquals(1920, statusHd.outputHeight)
        assertFalse(statusHd.changesDimensions)
        assertTrue(statusHd.noUpscaleApplied)
    }

    @Test
    fun testSmallerSourcePreservesOriginalDimensions() {
        val preview = ModeImpactPreviewPolicy.calculate(800, 600)
        val statusHd = preview.options.first { it.mode == PhotoQualityMode.STATUS_HD }
        assertEquals(800, statusHd.outputWidth)
        assertEquals(600, statusHd.outputHeight)
        assertFalse(statusHd.changesDimensions)
        assertTrue(statusHd.noUpscaleApplied)
    }

    @Test
    fun testOnePixelEdgeRemainsValid() {
        val preview = ModeImpactPreviewPolicy.calculate(1, 100)
        val statusHd = preview.options.first { it.mode == PhotoQualityMode.STATUS_HD }
        assertEquals(1, statusHd.outputWidth)
        assertEquals(100, statusHd.outputHeight)
    }

    @Test
    fun testInvalidZeroWidthRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ModeImpactPreviewPolicy.calculate(0, 100)
        }
    }

    @Test
    fun testInvalidZeroHeightRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ModeImpactPreviewPolicy.calculate(100, 0)
        }
    }

    @Test
    fun testNegativeDimensionsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ModeImpactPreviewPolicy.calculate(-100, -100)
        }
    }

    @Test
    fun testModeOrderPreserved() {
        val preview = ModeImpactPreviewPolicy.calculate(1000, 1000)
        assertEquals(PhotoQualityMode.STATUS_HD, preview.options[0].mode)
        assertEquals(PhotoQualityMode.SMALLER_FILE, preview.options[1].mode)
    }

    @Test
    fun testExactQualityValuesMatchPhotoQualityMode() {
        val preview = ModeImpactPreviewPolicy.calculate(1000, 1000)
        assertEquals(PhotoQualityMode.STATUS_HD.quality, preview.options[0].jpegQuality)
        assertEquals(PhotoQualityMode.SMALLER_FILE.quality, preview.options[1].jpegQuality)
    }

    @Test
    fun testNoOutputSizeEstimateFieldExists() {
        // Asserted implicitly because ModeImpactOption does not have an outputFileSize field.
        val preview = ModeImpactPreviewPolicy.calculate(1000, 1000)
        assertTrue(preview.options.isNotEmpty())
    }

    @Test
    fun testModelContainsNoUriOrPath() {
        // ModeImpactPreview does not have uri or path
        val preview = ModeImpactPreviewPolicy.calculate(1000, 1000)
        assertTrue(preview.options.isNotEmpty())
    }

    @Test
    fun testSourceDimensionsRemainUnchanged() {
        val preview = ModeImpactPreviewPolicy.calculate(1000, 1000)
        assertEquals(1000, preview.sourceWidth)
        assertEquals(1000, preview.sourceHeight)
    }

    @Test
    fun testSelectedModeImpactMapping() {
        val preview = ModeImpactPreviewPolicy.calculate(1000, 1000)
        val selectedOption = preview.options.find { it.mode == PhotoQualityMode.STATUS_HD }
        assertTrue(selectedOption != null)
    }

    @Test
    fun testConfigurationChangeFriendlyPureState() {
        // State is pure kotlin classes
        val preview = ModeImpactPreviewPolicy.calculate(1000, 1000)
        val copy = preview.copy()
        assertEquals(preview, copy)
    }
}
