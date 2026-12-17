package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartCropExportPolicyTest {

    @Test
    fun isEffectiveCrop_returnsFalseForNullOrOriginalOrFullFrame() {
        assertFalse(SmartCropGeometry.isEffectiveCrop(null))
        assertFalse(SmartCropGeometry.isEffectiveCrop(CropRect(0.0, 0.0, 1.0, 1.0)))

        // Effective crops
        assertTrue(SmartCropGeometry.isEffectiveCrop(CropRect(0.1, 0.1, 0.9, 0.9)))
    }

    @Test
    fun toPixelCropRect_clampsToBoundsAndReturnsNullForInvalid() {
        assertNull(SmartCropGeometry.toPixelCropRect(100, 100, null))
        assertNull(SmartCropGeometry.toPixelCropRect(100, 100, CropRect(0.0, 0.0, 1.0, 1.0)))
        assertNull(SmartCropGeometry.toPixelCropRect(-100, 100, CropRect(0.1, 0.1, 0.9, 0.9)))
        assertNull(SmartCropGeometry.toPixelCropRect(100, 100, CropRect(0.5, 0.5, 0.5, 0.5))) // zero width

        val valid = SmartCropGeometry.toPixelCropRect(1000, 1000, CropRect(0.1, 0.2, 0.9, 0.8))
        assertNotNull(valid)
        assertEquals(100, valid!!.left)
        assertEquals(200, valid.top)
        assertEquals(800, valid.width) // 0.9 - 0.1 = 0.8 -> 800
        assertEquals(600, valid.height) // 0.8 - 0.2 = 0.6 -> 600
    }

    @Test
    fun toPixelCropRect_clampsOutliers() {
        val clamped = SmartCropGeometry.toPixelCropRect(1000, 1000, CropRect(-0.5, -0.5, 1.5, 1.5))
        assertNull(clamped) // Because it becomes 0,0,1,1 which is not effective
    }

    @Test
    fun modeImpactPreviewPolicy_usesCropDimensionsWhenProvided() {
        val cropRect = CropRect(0.25, 0.25, 0.75, 0.75) // 500x500 out of 1000x1000
        val preview = ModeImpactPreviewPolicy.calculate(1000, 1000, cropRect)

        assertEquals(1000, preview.sourceWidth) // original size kept in preview stats

        val option = preview.options.first { it.mode == PhotoQualityMode.STATUS_HD }
        assertEquals(500, option.outputWidth) // never upscales 500x500 to 1080x1920
        assertEquals(500, option.outputHeight)
        assertTrue(option.changesDimensions) // because crop is applied
    }

    @Test
    fun modeImpactPreviewPolicy_neverUpscalesSmallImage() {
        val preview = ModeImpactPreviewPolicy.calculate(500, 500, null)
        val option = preview.options.first { it.mode == PhotoQualityMode.STATUS_HD }
        assertEquals(500, option.outputWidth)
        assertEquals(500, option.outputHeight)
        assertFalse(option.changesDimensions) // No upscale, no crop
    }

    @Test
    fun proofFacts_setsIsCroppedWhenAspectRatiosMismatch() {
        // Source 1000x2000 (1:2), Output 1000x1000 (1:1) => diff is 0.5, > 0.02
        val facts = ProofFactsCalculator.calculate(1000, 2000, 100L, 1000, 1000, 80L, "Mode")
        assertTrue(facts.isCropped)

        // Output 500x1000 (1:2) => same aspect ratio, not cropped
        val facts2 = ProofFactsCalculator.calculate(1000, 2000, 100L, 500, 1000, 80L, "Mode")
        assertFalse(facts2.isCropped)
    }
}
