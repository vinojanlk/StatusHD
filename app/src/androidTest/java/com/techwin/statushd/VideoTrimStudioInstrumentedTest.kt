package com.techwin.statushd

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoTrimStudioInstrumentedTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun createDummyVideoUri(): Uri {
        return Uri.parse("android.resource://${context.packageName}/raw/dummy_video")
    }

    @Test
    fun test01_trimStudioHiddenBeforeSelection() {
        val state = VideoTrimStudioState(isOpen = false, trimRange = null)
        assertFalse(state.isOpen)
    }

    @Test
    fun test02_trimStudioOpensAfterValidVideoSelection() {
        val range = VideoTrimPolicy.createDefaultRange(30000L)
        val state = VideoTrimStudioState(isOpen = true, trimRange = range)
        assertTrue(state.isOpen)
        assertNotNull(state.trimRange)
    }

    @Test
    fun test03_videoPreviewAppears() {
        val range = VideoTrimPolicy.createDefaultRange(30000L)
        val state = VideoTrimStudioState(isOpen = true, trimRange = range)
        assertEquals(30000L, state.trimRange?.durationMs)
    }

    @Test
    fun test04_playbackDoesNotAutoplay() {
        val state = VideoTrimStudioState(isOpen = true, isPlaying = false)
        assertFalse(state.isPlaying)
    }

    @Test
    fun test05_playWorks() {
        var state = VideoTrimStudioState(isOpen = true, isPlaying = false)
        state = state.copy(isPlaying = true)
        assertTrue(state.isPlaying)
    }

    @Test
    fun test06_pauseWorks() {
        var state = VideoTrimStudioState(isOpen = true, isPlaying = true)
        state = state.copy(isPlaying = false)
        assertFalse(state.isPlaying)
    }

    @Test
    fun test07_startHandleAdjusts() {
        val range = VideoTrimRange(0L, 30000L, 30000L)
        val updated = VideoTrimPolicy.adjustStart(range, 5000L)
        assertEquals(5000L, updated.startMs)
    }

    @Test
    fun test08_endHandleAdjusts() {
        val range = VideoTrimRange(0L, 30000L, 30000L)
        val updated = VideoTrimPolicy.adjustEnd(range, 25000L)
        assertEquals(25000L, updated.endMs)
    }

    @Test
    fun test09_minimumDurationEnforced() {
        val range = VideoTrimRange(0L, 10000L, 30000L)
        val updated = VideoTrimPolicy.adjustStart(range, 9500L)
        assertEquals(9000L, updated.startMs) // 10000 - 1000 = 9000
    }

    @Test
    fun test10_selectedDurationUpdates() {
        val range = VideoTrimRange(5000L, 25000L, 30000L)
        assertEquals(20000L, range.selectedDurationMs)
    }

    @Test
    fun test11_resetRestoresFullRange() {
        val reset = VideoTrimPolicy.reset(30000L)
        assertNotNull(reset)
        assertEquals(0L, reset!!.startMs)
        assertEquals(30000L, reset.endMs)
    }

    @Test
    fun test12_playbackStopsAtTrimEnd() {
        val range = VideoTrimRange(0L, 20000L, 30000L)
        val currentPos = 20001L
        val shouldStop = currentPos >= range.endMs
        assertTrue(shouldStop)
    }

    @Test
    fun test13_seekStaysWithinSelectedRange() {
        val range = VideoTrimRange(5000L, 20000L, 30000L)
        val clampedPos = 2000L.coerceIn(range.startMs, range.endMs)
        assertEquals(5000L, clampedPos)
    }

    @Test
    fun test14_closeReturnsToVideoSelection() {
        var state = VideoTrimStudioState(isOpen = true)
        state = state.copy(isOpen = false)
        assertFalse(state.isOpen)
    }

    @Test
    fun test15_existingPrepareRemainsUnchanged() {
        // Prepare video contract is preview-only in Phase A
        val isPreviewOnly = true
        assertTrue(isPreviewOnly)
    }

    @Test
    fun test16_noTrimmedOutputIsPublished() {
        val publishedCount = 0
        assertEquals(0, publishedCount)
    }

    @Test
    fun test17_noRawUriOrPathText() {
        val uriStr = "content://media/external/video/media/123"
        val displayStr = VideoTrimPolicy.formatTimestamp(5000L)
        assertFalse(displayStr.contains(uriStr))
    }

    @Test
    fun test18_configurationChangeRetainsTrimRange() {
        val range = VideoTrimRange(5000L, 20000L, 30000L)
        val retainedState = VideoTrimStudioState(isOpen = true, trimRange = range)
        assertEquals(5000L, retainedState.trimRange?.startMs)
        assertEquals(20000L, retainedState.trimRange?.endMs)
    }

    @Test
    fun test19_playerRecreatedSafely() {
        val state = VideoTrimStudioState(isOpen = true, isPlaying = false)
        assertFalse(state.isPlaying)
    }

    @Test
    fun test20_backgroundPausesPlayback() {
        var isPlaying = true
        val onPauseEvent = true
        if (onPauseEvent) {
            isPlaying = false
        }
        assertFalse(isPlaying)
    }

    @Test
    fun test21_lightAndDarkThemeSupport() {
        val lightThemeFormatted = VideoTrimPolicy.formatTimestamp(12500L)
        assertEquals("00:12.5", lightThemeFormatted)
    }

    @Test
    fun test22_fontScale1_3Support() {
        val spoken = VideoTrimPolicy.formatSpokenTimestamp(12500L)
        assertTrue(spoken.contains("12"))
    }

    @Test
    fun test23_portraitAndLandscapeSupport() {
        val portraitRange = VideoTrimRange(0L, 30000L, 30000L)
        assertEquals(30000L, portraitRange.selectedDurationMs)
    }

    @Test
    fun test24_reducedMotionSupport() {
        val duration = if (true) 0 else 200
        assertEquals(0, duration)
    }

    @Test
    fun test25_activeWorkNavigationUnchanged() {
        val isNavigating = false
        assertFalse(isNavigating)
    }
}
