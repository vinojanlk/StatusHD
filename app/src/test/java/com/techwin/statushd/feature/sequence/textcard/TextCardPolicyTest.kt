package com.techwin.statushd.feature.sequence.textcard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextCardPolicyTest {

    @Test
    fun validTitle_isAccepted() {
        val res = TextCardPolicy.validateTitle("Hello World")
        assertTrue(res is TextCardValidationResult.Valid)
        assertEquals("Hello World", (res as TextCardValidationResult.Valid).normalizedTitle)
    }

    @Test
    fun emptyTitle_isRejected() {
        assertEquals(TextCardValidationResult.EmptyTitle, TextCardPolicy.validateTitle(""))
        assertEquals(TextCardValidationResult.EmptyTitle, TextCardPolicy.validateTitle("   "))
    }

    @Test
    fun title80Chars_isAccepted() {
        val title = "A".repeat(80)
        assertTrue(TextCardPolicy.validateTitle(title) is TextCardValidationResult.Valid)
    }

    @Test
    fun title81Chars_isRejected() {
        val title = "A".repeat(81)
        assertEquals(TextCardValidationResult.TooLong, TextCardPolicy.validateTitle(title))
    }

    @Test
    fun threeLines_isAccepted() {
        val title = "Line 1\nLine 2\nLine 3"
        assertTrue(TextCardPolicy.validateTitle(title) is TextCardValidationResult.Valid)
    }

    @Test
    fun fourLines_isRejected() {
        val title = "Line 1\nLine 2\nLine 3\nLine 4"
        assertEquals(TextCardValidationResult.TooManyLines, TextCardPolicy.validateTitle(title))
    }

    @Test
    fun permittedNewline_isAccepted() {
        val res = TextCardPolicy.validateTitle("A\nB")
        assertTrue(res is TextCardValidationResult.Valid)
    }

    @Test
    fun rejectedControlCharacter() {
        val res = TextCardPolicy.validateTitle("Hello\u0000World")
        assertEquals(TextCardValidationResult.UnsupportedControlCharacter, res)
    }

    @Test
    fun blankLineCollapse_preservesValidLines() {
        val title = "Line 1\n\n\n\nLine 2"
        val res = TextCardPolicy.validateTitle(title)
        assertTrue(res is TextCardValidationResult.Valid)
        assertEquals("Line 1\n\nLine 2", (res as TextCardValidationResult.Valid).normalizedTitle)
    }
}
