package com.techwin.statushd.feature.sequence.textcard

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextCardLayoutPolicyTest {

    @Test
    fun calculateSignalLayout_success_returnsBoundsAndSize() {
        val res = TextCardLayoutPolicy.calculateSignalLayout("Hello")
        assertTrue(res is LayoutResult.Success)
        val layout = (res as LayoutResult.Success).layout
        assertEquals(1080, layout.canvasWidth)
        assertEquals(1920, layout.canvasHeight)

        // 6% of 1080 = 64.8 -> 64
        // 6% of 1920 = 115.2 -> 115
        assertEquals(64, layout.safeBounds.left)
        assertEquals(115, layout.safeBounds.top)

        // title must be uppercase
        assertEquals("HELLO", layout.formattedTitle)
    }

    @Test
    fun longTitle_downscales() {
        val res1 = TextCardLayoutPolicy.calculateSignalLayout("A") as LayoutResult.Success
        val longTitle = "A slightly longer title\nthat fits on three lines\nbut requires downscaling"
        val res2 = TextCardLayoutPolicy.calculateSignalLayout(longTitle) as LayoutResult.Success

        assertTrue(res2.layout.titleSizePx < res1.layout.titleSizePx)
        assertTrue(res2.layout.titleSizePx >= 1080 * 0.05f) // minSize
    }

    @Test
    fun unFittable_returnsCannotFit() {
        // Just a ridiculous string that can't fit even at min size
        val res = TextCardLayoutPolicy.calculateSignalLayout("A".repeat(1000))
        assertTrue(res is LayoutResult.CannotFit)
    }
}
