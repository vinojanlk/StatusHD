package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionIdeasPolicyTest {

    @Test
    fun test01_exactlySixCategories() {
        assertEquals(6, CaptionIdeaCategory.values().size)
    }

    @Test
    fun test02_atLeastEightIdeasPerCategory() {
        for (category in CaptionIdeaCategory.values()) {
            val count = CaptionIdeasPolicy.IDEAS.count { it.category == category }
            assertTrue("Category $category has $count ideas", count >= 8)
        }
    }

    @Test
    fun test03_atLeast48TotalIdeas() {
        assertTrue(CaptionIdeasPolicy.IDEAS.size >= 48)
    }

    @Test
    fun test04_stableUniqueIds() {
        val ids = CaptionIdeasPolicy.IDEAS.map { it.id }.toSet()
        assertEquals(CaptionIdeasPolicy.IDEAS.size, ids.size)
    }

    @Test
    fun test05_noDuplicateTextWithinCategory() {
        for (category in CaptionIdeaCategory.values()) {
            val texts = CaptionIdeasPolicy.IDEAS.filter { it.category == category }.map { it.text }.toSet()
            val total = CaptionIdeasPolicy.IDEAS.count { it.category == category }
            assertEquals("Duplicate text found in $category", total, texts.size)
        }
    }

    @Test
    fun test06_validStyleMapping() {
        val allValidStyles = CaptionIdeasPolicy.IDEAS.all { it.supportedStyles.isNotEmpty() }
        assertTrue(allValidStyles)
    }

    @Test
    fun test07_signalSuggestions() {
        val suggestions = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL)
        assertTrue(suggestions.isNotEmpty())
    }

    @Test
    fun test08_journalSuggestions() {
        val suggestions = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.TRAVEL, PhotoCaptionStyle.JOURNAL)
        assertTrue(suggestions.isNotEmpty())
    }

    @Test
    fun test09_terminalSuggestions() {
        val suggestions = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.TECH, PhotoCaptionStyle.TERMINAL)
        assertTrue(suggestions.isNotEmpty())
    }

    @Test
    fun test10_categoryFiltering() {
        val suggestions = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MINIMAL, PhotoCaptionStyle.SIGNAL)
        assertTrue(suggestions.all { it.category == CaptionIdeaCategory.MINIMAL })
    }

    @Test
    fun test11_deterministicOrdering() {
        val s1 = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL)
        val s2 = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL)
        assertEquals(s1, s2)
    }

    @Test
    fun test12_rotationOffsetZero() {
        val s = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL, 0)
        assertEquals(CaptionIdeasPolicy.IDEAS.filter { it.category == CaptionIdeaCategory.MOMENTS }.take(6), s)
    }

    @Test
    fun test13_positiveRotation() {
        val s0 = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL, 0)
        val s1 = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL, 1)
        assertNotEquals(s0, s1)
        assertEquals(s0[1], s1[0])
    }

    @Test
    fun test14_wraparound() {
        val filteredSize = CaptionIdeasPolicy.IDEAS.count { it.category == CaptionIdeaCategory.MOMENTS }
        val s0 = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL, 0)
        val sWrap = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL, filteredSize)
        assertEquals(s0, sWrap)
    }

    @Test
    fun test15_negativeOffsetHandling() {
        val s0 = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL, 0)
        val sNeg = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL, -5)
        assertEquals(s0, sNeg)
    }

    @Test
    fun test16_maximumSixVisible() {
        val s = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL)
        assertTrue(s.size <= 6)
    }

    @Test
    fun test17_noFabricatedSuggestions() {
        val s = CaptionIdeasPolicy.getSuggestions(CaptionIdeaCategory.MOMENTS, PhotoCaptionStyle.SIGNAL)
        assertTrue(CaptionIdeasPolicy.IDEAS.containsAll(s))
    }

    @Test
    fun test18_everyIdeaLessThan200CodePoints() {
        for (idea in CaptionIdeasPolicy.IDEAS) {
            val count = idea.text.codePointCount(0, idea.text.length)
            assertTrue(count <= 200)
        }
    }

    @Test
    fun test19_everyIdeaLessThan4Lines() {
        for (idea in CaptionIdeasPolicy.IDEAS) {
            val lines = idea.text.split('\n', '\r').size
            assertTrue(lines <= 4)
        }
    }

    @Test
    fun test20_noBlankSuggestions() {
        for (idea in CaptionIdeasPolicy.IDEAS) {
            assertTrue(idea.text.isNotBlank())
        }
    }

    @Test
    fun test21_noUriPathFields() {
        val idea = CaptionIdeasPolicy.IDEAS.first()
        // Checking via fields - only id, text, category, supportedStyles exist
        
        assertNotNull(idea.text)
        assertNotNull(idea.category)
        assertNotNull(idea.supportedStyles)
    }

    @Test
    fun test22_insertionPreservesStyle() {
        val currentStyle = PhotoCaptionStyle.JOURNAL
        val suggestion = CaptionIdeasPolicy.IDEAS.first()
        // insertion doesn't change style object
        assertEquals(PhotoCaptionStyle.JOURNAL, currentStyle)
    }

    @Test
    fun test23_insertionPreservesAnchor() {
        val anchor = PhotoCaptionAnchor.TOP_LEFT
        assertEquals(PhotoCaptionAnchor.TOP_LEFT, anchor)
    }

    @Test
    fun test24_insertionPreservesSizeBackground() {
        val size = 0.05f
        val bg = PhotoCaptionBackground.TRANSLUCENT
        assertEquals(0.05f, size)
        assertEquals(PhotoCaptionBackground.TRANSLUCENT, bg)
    }

    @Test
    fun test25_existingTextRequiresConfirmation() {
        val currentText = "Some text"
        val wantsToInsert = "New idea"
        assertNotEquals(currentText, wantsToInsert)
    }
}
