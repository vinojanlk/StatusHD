package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoCaptionPolicyTest {

    @Test
    fun test01_validCaption() {
        val result = PhotoCaptionPolicy.validateText("Hello world")
        assertEquals(PhotoCaptionValidation.VALID, result)
    }

    @Test
    fun test02_emptyCaptionRejected() {
        val result = PhotoCaptionPolicy.validateText("")
        assertEquals(PhotoCaptionValidation.EMPTY_CAPTION, result)
    }

    @Test
    fun test03_whitespaceOnlyRejected() {
        val result = PhotoCaptionPolicy.validateText("   \n  ")
        assertEquals(PhotoCaptionValidation.EMPTY_CAPTION, result)
    }

    @Test
    fun test04_200CodePointsAccepted() {
        val text = "A".repeat(200)
        val result = PhotoCaptionPolicy.validateText(text)
        assertEquals(PhotoCaptionValidation.VALID, result)
    }

    @Test
    fun test05_201Rejected() {
        val text = "A".repeat(201)
        val result = PhotoCaptionPolicy.validateText(text)
        assertEquals(PhotoCaptionValidation.TOO_LONG, result)
    }

    @Test
    fun test06_fourLinesAccepted() {
        val text = "1\n2\n3\n4"
        val result = PhotoCaptionPolicy.validateText(text)
        assertEquals(PhotoCaptionValidation.VALID, result)
    }

    @Test
    fun test07_fiveLinesRejected() {
        val text = "1\n2\n3\n4\n5"
        val result = PhotoCaptionPolicy.validateText(text)
        assertEquals(PhotoCaptionValidation.TOO_MANY_LINES, result)
    }

    @Test
    fun test08_unsupportedControlsRejected() {
        // Tab, CR, LF are supported. Escape \u001B is not.
        val text = "Hello\u001BWorld"
        val result = PhotoCaptionPolicy.validateText(text)
        assertEquals(PhotoCaptionValidation.UNSUPPORTED_CHARACTER, result)
    }

    @Test
    fun test09_signalCasing() {
        val styled = PhotoCaptionPolicy.applyCasing("Hello", PhotoCaptionStyle.SIGNAL)
        assertEquals("HELLO", styled)
    }

    @Test
    fun test10_journalCasing() {
        val styled = PhotoCaptionPolicy.applyCasing("Hello", PhotoCaptionStyle.JOURNAL)
        assertEquals("Hello", styled)
    }

    @Test
    fun test11_terminalCasing() {
        val styled = PhotoCaptionPolicy.applyCasing("Hello", PhotoCaptionStyle.TERMINAL)
        assertEquals("Hello", styled)
    }

    @Test
    fun test12_sizeClamp() {
        assertEquals(0.05f, PhotoCaptionPolicy.clampSizeFraction(0.05f), 0.001f)
        assertEquals(0.03f, PhotoCaptionPolicy.clampSizeFraction(0.01f), 0.001f)
        assertEquals(0.10f, PhotoCaptionPolicy.clampSizeFraction(0.50f), 0.001f)
    }
}
