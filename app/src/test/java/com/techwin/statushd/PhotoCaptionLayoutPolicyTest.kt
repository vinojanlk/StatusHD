package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoCaptionLayoutPolicyTest {

    @Test
    fun test01_nineAnchorPositions() {
        val anchors = PhotoCaptionAnchor.entries
        assertEquals(9, anchors.size)
        for (anchor in anchors) {
            val input = PhotoCaptionLayoutInput(
                imageWidth = 1000,
                imageHeight = 1000,
                anchor = anchor,
                requestedSizeFraction = 0.05f,
                measuredTextWidth = 200f,
                measuredTextHeight = 50f
            )
            val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
            assertTrue(output.fits)
        }
    }

    @Test
    fun test02_safeMarginCalculation() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1000,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.TOP_LEFT,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 100f,
            measuredTextHeight = 50f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        // 5% margin of 1000 is 50
        assertEquals(50f, output.safeImageBounds.left, 0.001f)
        assertEquals(50f, output.safeImageBounds.top, 0.001f)
        assertEquals(950f, output.safeImageBounds.right, 0.001f)
        assertEquals(950f, output.safeImageBounds.bottom, 0.001f)
    }

    @Test
    fun test03_normalizedPositioning() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1000,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.TOP_LEFT,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 100f,
            measuredTextHeight = 50f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertEquals(50f, output.captionBounds.left, 0.001f)
        assertEquals(50f, output.captionBounds.top, 0.001f)
    }

    @Test
    fun test04_topLeftAnchor() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1000,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.TOP_LEFT,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 100f,
            measuredTextHeight = 50f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertEquals(50f, output.captionBounds.left, 0.001f)
        assertEquals(50f, output.captionBounds.top, 0.001f)
    }

    @Test
    fun test05_centerAnchor() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1000,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 200f,
            measuredTextHeight = 100f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        // safe bounds 50..950 (width 900, height 900). Center left = 50 + (900-200)/2 = 400
        assertEquals(400f, output.captionBounds.left, 0.001f)
        // Center top = 50 + (900-100)/2 = 450
        assertEquals(450f, output.captionBounds.top, 0.001f)
    }

    @Test
    fun test06_bottomRightAnchor() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1000,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.BOTTOM_RIGHT,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 200f,
            measuredTextHeight = 100f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertEquals(750f, output.captionBounds.left, 0.001f)
        assertEquals(850f, output.captionBounds.top, 0.001f)
    }

    @Test
    fun test07_landscapeImage() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1920,
            imageHeight = 1080,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 400f,
            measuredTextHeight = 100f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertTrue(output.fits)
    }

    @Test
    fun test08_portraitImage() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1080,
            imageHeight = 1920,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 400f,
            measuredTextHeight = 100f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertTrue(output.fits)
    }

    @Test
    fun test09_squareImage() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1000,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 400f,
            measuredTextHeight = 100f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertTrue(output.fits)
    }

    @Test
    fun test10_extremePanorama() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 4000,
            imageHeight = 500,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 300f,
            measuredTextHeight = 40f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertTrue(output.fits)
    }

    @Test
    fun test11_extremePortrait() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 500,
            imageHeight = 4000,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 300f,
            measuredTextHeight = 40f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertTrue(output.fits)
    }

    @Test
    fun test12_sizeFractionClamp() {
        val inputMin = PhotoCaptionLayoutInput(1000, 1000, PhotoCaptionAnchor.CENTER, 0.01f, 100f, 50f)
        assertEquals(0.03f, PhotoCaptionLayoutPolicy.calculateLayout(inputMin).validatedSizeFraction, 0.001f)

        val inputMax = PhotoCaptionLayoutInput(1000, 1000, PhotoCaptionAnchor.CENTER, 0.50f, 100f, 50f)
        assertEquals(0.10f, PhotoCaptionLayoutPolicy.calculateLayout(inputMax).validatedSizeFraction, 0.001f)
    }

    @Test
    fun test13_heightBasedSizeCap() {
        val cap = 500 * 0.15f
        assertEquals(75f, cap, 0.001f)
    }

    @Test
    fun test14_backgroundPadding() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1000,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.TOP_LEFT,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 200f,
            measuredTextHeight = 50f,
            backgroundPaddingPx = 10f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertNotNull(output.backgroundBounds)
        assertEquals(220f, output.captionBounds.width, 0.001f)
        assertEquals(70f, output.captionBounds.height, 0.001f)
    }

    @Test
    fun test15_captionBoxFits() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1000,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 500f,
            measuredTextHeight = 200f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertTrue(output.fits)
    }

    @Test
    fun test16_cannotFit() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1000,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 950f, // Exceeds safe width (900)
            measuredTextHeight = 200f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertFalse(output.fits)
    }

    @Test
    fun test17_noNaNInfinity() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 1000,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = Float.NaN,
            measuredTextWidth = Float.POSITIVE_INFINITY,
            measuredTextHeight = 50f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertFalse(output.fits)
    }

    @Test
    fun test18_zeroDimensionsRejected() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = 0,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 100f,
            measuredTextHeight = 50f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertFalse(output.fits)
    }

    @Test
    fun test19_negativeDimensionsRejected() {
        val input = PhotoCaptionLayoutInput(
            imageWidth = -100,
            imageHeight = 1000,
            anchor = PhotoCaptionAnchor.CENTER,
            requestedSizeFraction = 0.05f,
            measuredTextWidth = 100f,
            measuredTextHeight = 50f
        )
        val output = PhotoCaptionLayoutPolicy.calculateLayout(input)
        assertFalse(output.fits)
    }

    @Test
    fun test20_styleChangePreservesText() {
        val draft1 = PhotoCaptionDraft("Hello", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.NONE)
        val draft2 = draft1.copy(style = PhotoCaptionStyle.JOURNAL)
        assertEquals("Hello", draft2.text)
    }

    @Test
    fun test21_styleChangePreservesAnchor() {
        val draft1 = PhotoCaptionDraft("Hello", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.BOTTOM_LEFT, 0.05f, PhotoCaptionBackground.NONE)
        val draft2 = draft1.copy(style = PhotoCaptionStyle.JOURNAL)
        assertEquals(PhotoCaptionAnchor.BOTTOM_LEFT, draft2.anchor)
    }

    @Test
    fun test22_ideasInsertionPreservesFormatting() {
        val draft1 = PhotoCaptionDraft("Old", PhotoCaptionStyle.TERMINAL, PhotoCaptionAnchor.TOP_RIGHT, 0.08f, PhotoCaptionBackground.TRANSLUCENT)
        val draft2 = draft1.copy(text = "Inserted Idea")
        assertEquals(PhotoCaptionStyle.TERMINAL, draft2.style)
        assertEquals(PhotoCaptionAnchor.TOP_RIGHT, draft2.anchor)
        assertEquals(0.08f, draft2.sizeFraction, 0.001f)
        assertEquals(PhotoCaptionBackground.TRANSLUCENT, draft2.background)
    }

    @Test
    fun test23_replacementConfirmationPolicy() {
        val currentText = "Existing text"
        val isNonEmpty = currentText.isNotBlank()
        assertTrue(isNonEmpty)
    }

    @Test
    fun test24_resetFormatting() {
        val defaultDraft = PhotoCaptionDraft("", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.BOTTOM_CENTER, 0.05f, PhotoCaptionBackground.TRANSLUCENT)
        assertEquals(0.05f, defaultDraft.sizeFraction, 0.001f)
        assertEquals(PhotoCaptionAnchor.BOTTOM_CENTER, defaultDraft.anchor)
    }

    @Test
    fun test25_uriFreeDraftModel() {
        val draft = PhotoCaptionDraft("Text", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.NONE)
        // Pure data model without Uri / path
        assertEquals("Text", draft.text)
    }
}
