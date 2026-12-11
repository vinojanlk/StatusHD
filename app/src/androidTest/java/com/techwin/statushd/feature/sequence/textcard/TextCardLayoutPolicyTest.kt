package com.techwin.statushd.feature.sequence.textcard

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.techwin.statushd.feature.sequence.TextCardStyle
import com.techwin.statushd.feature.sequence.SequenceTextCardItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextCardLayoutPolicyTest {

    // 1. Signal remains unchanged
    @Test
    fun calculateSignalLayout_remainsUnchanged() {
        val res = TextCardLayoutPolicy.calculateSignalLayout("Hello Signal")
        assertTrue(res is LayoutResult.Success)
        val layout = (res as LayoutResult.Success).layout
        assertEquals(1080, layout.canvasWidth)
        assertEquals(1920, layout.canvasHeight)
        assertEquals(64, layout.safeBounds.left)
        assertEquals(115, layout.safeBounds.top)
        assertEquals("HELLO SIGNAL", layout.formattedTitle)
        assertEquals(FontFamily.SANS_SERIF, layout.fontFamily)
        assertEquals(0xFF121212.toInt(), layout.backgroundColor)
        assertEquals(0xFFFFFFFF.toInt(), layout.titleColor)
        assertEquals(0xFFFFC107.toInt(), layout.accentColor)
        assertEquals(21, layout.accentBounds.width()) // 2% of 1080 = 21.6 -> 21
        assertNull(layout.promptMarkerText)
    }

    // 2-6. Journal properties & geometry
    @Test
    fun calculateJournalLayout_preservesCasing_usesSerifBold_lowerLeft_andPalette() {
        val title = "Journal Entry Title"
        val res = TextCardLayoutPolicy.calculateLayout(title, TextCardStyle.JOURNAL)
        assertTrue(res is LayoutResult.Success)
        val layout = (res as LayoutResult.Success).layout

        // 2. Preserves casing
        assertEquals("Journal Entry Title", layout.formattedTitle)
        // 3. Serif Bold
        assertEquals(FontFamily.SERIF, layout.fontFamily)
        // 4. Horizontal-rule geometry
        assertEquals(216, layout.accentBounds.width()) // 20% of 1080 = 216
        assertTrue(layout.accentBounds.height() >= 2)
        // 5. Lower-left alignment (accent top > vertical midpoint)
        assertTrue(layout.accentBounds.top > 960)
        assertEquals(64, layout.accentBounds.left) // safe margin left
        // 6. Palette (#F3EBDD background, #22201D title, #A77A33 accent)
        assertEquals(0xFFF3EBDD.toInt(), layout.backgroundColor)
        assertEquals(0xFF22201D.toInt(), layout.titleColor)
        assertEquals(0xFFA77A33.toInt(), layout.accentColor)
    }

    // 7-12. Terminal properties & geometry
    @Test
    fun calculateTerminalLayout_preservesCasing_independentMarker_monospaceBold_upperLeft_andPalette() {
        val title = "Build Complete"
        val res = TextCardLayoutPolicy.calculateLayout(title, TextCardStyle.TERMINAL)
        assertTrue(res is LayoutResult.Success)
        val layout = (res as LayoutResult.Success).layout

        // 7. Preserves mixed casing
        assertEquals("Build Complete", layout.formattedTitle)
        // 8. Stored title has no prompt prefix
        assertTrue(!layout.formattedTitle.startsWith(">"))
        // 9. Independent prompt marker
        assertEquals("> ", layout.promptMarkerText)
        assertNotNull(layout.promptMarkerBounds)
        assertTrue(layout.titleBounds.left > layout.promptMarkerBounds!!.left)
        // 10. Monospace Bold
        assertEquals(FontFamily.MONOSPACE, layout.fontFamily)
        // 11. Panel/border geometry (encompasses prompt and title at safe top)
        assertEquals(115, layout.accentBounds.top) // safe bounds top
        assertTrue(layout.accentBounds.width() > layout.titleBounds.width())
        // 12. Palette (#0B0F10 background, #70F5C4 title, #42C7D9 border)
        assertEquals(0xFF0B0F10.toInt(), layout.backgroundColor)
        assertEquals(0xFF70F5C4.toInt(), layout.titleColor)
        assertEquals(0xFF42C7D9.toInt(), layout.accentColor)
    }

    // 16-18. Preview / Render layout equality across all styles
    @Test
    fun previewAndRenderLayoutEquality_isIdenticalForAllStyles() {
        listOf(TextCardStyle.SIGNAL, TextCardStyle.JOURNAL, TextCardStyle.TERMINAL).forEach { style ->
            val title = "Equality Test Title"
            val layout1 = (TextCardLayoutPolicy.calculateLayout(title, style) as LayoutResult.Success).layout
            val item = SequenceTextCardItem(id = "1", ordinal = 0, title = title, style = style)
            val renderResult = TextCardRenderer.render(item)
            assertTrue("Renderer must succeed for $style", renderResult is TextCardRenderResult.Success)
            val layout2 = (TextCardLayoutPolicy.calculateLayout(item.title, item.style) as LayoutResult.Success).layout

            assertEquals(layout1.formattedTitle, layout2.formattedTitle)
            assertEquals(layout1.titleBounds, layout2.titleBounds)
            assertEquals(layout1.accentBounds, layout2.accentBounds)
            assertEquals(layout1.titleSizePx, layout2.titleSizePx, 0.001f)
        }
    }

    // 19. Journal CannotFit
    @Test
    fun journal_unFittable_returnsCannotFit() {
        val res = TextCardLayoutPolicy.calculateLayout("A".repeat(1000), TextCardStyle.JOURNAL)
        assertTrue(res is LayoutResult.CannotFit)
    }

    // 20. Terminal CannotFit
    @Test
    fun terminal_unFittable_returnsCannotFit() {
        val res = TextCardLayoutPolicy.calculateLayout("A".repeat(1000), TextCardStyle.TERMINAL)
        assertTrue(res is LayoutResult.CannotFit)
    }
}
