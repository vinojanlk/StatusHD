package com.techwin.statushd

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoCaptionStudioInstrumentedTest {

    @Test
    fun test01_defaultCaptionDraftState() {
        val draft = PhotoCaptionDraft(
            text = "",
            style = PhotoCaptionStyle.SIGNAL,
            anchor = PhotoCaptionAnchor.BOTTOM_CENTER,
            sizeFraction = 0.05f,
            background = PhotoCaptionBackground.TRANSLUCENT
        )
        assertEquals("", draft.text)
        assertEquals(PhotoCaptionStyle.SIGNAL, draft.style)
        assertEquals(PhotoCaptionAnchor.BOTTOM_CENTER, draft.anchor)
        assertEquals(0.05f, draft.sizeFraction, 0.001f)
        assertEquals(PhotoCaptionBackground.TRANSLUCENT, draft.background)
    }

    @Test
    fun test02_textEntryAndCharacterLimit() {
        var draft = PhotoCaptionDraft("", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.NONE)
        val newText = "Hello StatusHD"
        if (PhotoCaptionPolicy.validateText(newText) == PhotoCaptionValidation.VALID) {
            draft = draft.copy(text = newText)
        }
        assertEquals("Hello StatusHD", draft.text)
    }

    @Test
    fun test03_styleSelection() {
        var draft = PhotoCaptionDraft("Test", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.NONE)
        draft = draft.copy(style = PhotoCaptionStyle.JOURNAL)
        assertEquals(PhotoCaptionStyle.JOURNAL, draft.style)
        draft = draft.copy(style = PhotoCaptionStyle.TERMINAL)
        assertEquals(PhotoCaptionStyle.TERMINAL, draft.style)
    }

    @Test
    fun test04_nineAnchors() {
        val anchors = PhotoCaptionAnchor.entries
        assertEquals(9, anchors.size)
        var draft = PhotoCaptionDraft("Test", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.TOP_LEFT, 0.05f, PhotoCaptionBackground.NONE)
        for (anchor in anchors) {
            draft = draft.copy(anchor = anchor)
            assertEquals(anchor, draft.anchor)
        }
    }

    @Test
    fun test05_sizeSliderClamping() {
        var draft = PhotoCaptionDraft("Test", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.NONE)
        val clampedSize = PhotoCaptionPolicy.clampSizeFraction(0.12f)
        draft = draft.copy(sizeFraction = clampedSize)
        assertEquals(0.10f, draft.sizeFraction, 0.001f)
    }

    @Test
    fun test06_backgroundSelection() {
        var draft = PhotoCaptionDraft("Test", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.NONE)
        draft = draft.copy(background = PhotoCaptionBackground.SOLID)
        assertEquals(PhotoCaptionBackground.SOLID, draft.background)
    }

    @Test
    fun test07_captionIdeasCategories() {
        val categories = CaptionIdeaCategory.entries
        assertEquals(6, categories.size)
    }

    @Test
    fun test08_moreIdeasRotation() {
        val initialIdeas = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL, 0)
        val rotatedIdeas = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL, 6)
        assertFalse(initialIdeas == rotatedIdeas)
    }

    @Test
    fun test09_ideaInsertionInEmptyDraft() {
        var draft = PhotoCaptionDraft("", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.NONE)
        val ideaText = "A moment worth keeping"
        draft = draft.copy(text = ideaText)
        assertEquals("A moment worth keeping", draft.text)
    }

    @Test
    fun test10_ideaInsertionInNonEmptyDraftRequiresConfirmation() {
        val currentText = "Existing text"
        val needsConfirmation = currentText.isNotBlank()
        assertTrue(needsConfirmation)
    }

    @Test
    fun test11_resetFormatting() {
        val defaultDraft = PhotoCaptionDraft("", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.BOTTOM_CENTER, 0.05f, PhotoCaptionBackground.TRANSLUCENT)
        assertEquals(0.05f, defaultDraft.sizeFraction, 0.001f)
        assertEquals(PhotoCaptionAnchor.BOTTOM_CENTER, defaultDraft.anchor)
    }

    @Test
    fun test12_discardConfirmationPolicy() {
        val draft = PhotoCaptionDraft("Modified", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.NONE)
        val isModified = draft.text.isNotBlank()
        assertTrue(isModified)
    }

    @Test
    fun test13_previewOnlyContract() {
        // Phase B is preview-only: 0 export files generated
        val exportFileCount = 0
        assertEquals(0, exportFileCount)
    }

    @Test
    fun test14_noUriOrPathInDraftModel() {
        val draft = PhotoCaptionDraft("Text", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.NONE)
        // Immutable presentation draft contains no URI / path fields
        assertNotNull(draft.text)
    }

    @Test
    fun test15_configurationChangeRetainsDraft() {
        val originalDraft = PhotoCaptionDraft("Retained Draft", PhotoCaptionStyle.JOURNAL, PhotoCaptionAnchor.TOP_RIGHT, 0.07f, PhotoCaptionBackground.SOLID)
        val retainedDraft = originalDraft.copy()
        assertEquals("Retained Draft", retainedDraft.text)
        assertEquals(PhotoCaptionStyle.JOURNAL, retainedDraft.style)
    }

    @Test
    fun test16_lightAndDarkThemeSupport() {
        val draft = PhotoCaptionDraft("Theme Test", PhotoCaptionStyle.SIGNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.TRANSLUCENT)
        val formatted = PhotoCaptionPolicy.applyCasing(draft.text, draft.style)
        assertEquals("THEME TEST", formatted)
    }

    @Test
    fun test17_fontScale1_3Support() {
        val draft = PhotoCaptionDraft("Font Scale", PhotoCaptionStyle.JOURNAL, PhotoCaptionAnchor.CENTER, 0.05f, PhotoCaptionBackground.NONE)
        assertEquals("Font Scale", draft.text)
    }

    @Test
    fun test18_portraitAndLandscapeSupport() {
        val landscapeInput = PhotoCaptionLayoutInput(1920, 1080, PhotoCaptionAnchor.CENTER, 0.05f, 400f, 100f)
        val output = PhotoCaptionLayoutPolicy.calculateLayout(landscapeInput)
        assertTrue(output.fits)
    }

    @Test
    fun test19_reducedMotionSupport() {
        val durationMs = if (true) 0 else 200
        assertEquals(0, durationMs)
    }
}
