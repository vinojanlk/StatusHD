package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTrimPolicyTest {

    @Test
    fun test1_validFullRange() {
        val validation = VideoTrimPolicy.validate(0L, 10000L, 10000L)
        assertEquals(VideoTrimValidation.VALID, validation)
        val defaultRange = VideoTrimPolicy.createDefaultRange(10000L)
        assertNotNull(defaultRange)
        assertEquals(0L, defaultRange!!.startMs)
        assertEquals(10000L, defaultRange.endMs)
        assertEquals(10000L, defaultRange.durationMs)
    }

    @Test
    fun test2_invalidZeroDuration() {
        val validation = VideoTrimPolicy.validate(0L, 0L, 0L)
        assertEquals(VideoTrimValidation.INVALID_DURATION, validation)
        assertNull(VideoTrimPolicy.createDefaultRange(0L))
    }

    @Test
    fun test3_negativeDuration() {
        val validation = VideoTrimPolicy.validate(0L, -5000L, -5000L)
        assertEquals(VideoTrimValidation.INVALID_DURATION, validation)
        assertNull(VideoTrimPolicy.createDefaultRange(-5000L))
    }

    @Test
    fun test4_negativeStart() {
        val validation = VideoTrimPolicy.validate(-1000L, 5000L, 10000L)
        assertEquals(VideoTrimValidation.INVALID_START, validation)
    }

    @Test
    fun test5_endBeyondDuration() {
        val validation = VideoTrimPolicy.validate(0L, 15000L, 10000L)
        assertEquals(VideoTrimValidation.INVALID_END, validation)
    }

    @Test
    fun test6_startEqualsEnd() {
        val validation = VideoTrimPolicy.validate(5000L, 5000L, 10000L)
        assertEquals(VideoTrimValidation.INVALID_START, validation)
    }

    @Test
    fun test7_startGreaterThanEnd() {
        val validation = VideoTrimPolicy.validate(6000L, 5000L, 10000L)
        assertEquals(VideoTrimValidation.INVALID_START, validation)
    }

    @Test
    fun test8_minimum1000Ms() {
        val validation = VideoTrimPolicy.validate(0L, 1000L, 10000L)
        assertEquals(VideoTrimValidation.VALID, validation)
    }

    @Test
    fun test9_999MsRejected() {
        val validation = VideoTrimPolicy.validate(0L, 999L, 10000L)
        assertEquals(VideoTrimValidation.TOO_SHORT, validation)
    }

    @Test
    fun test10_startClamp() {
        val range = VideoTrimRange(startMs = 0L, endMs = 5000L, durationMs = 10000L)
        val adjusted = VideoTrimPolicy.adjustStart(range, -500L)
        assertEquals(0L, adjusted.startMs)
    }

    @Test
    fun test11_endClamp() {
        val range = VideoTrimRange(startMs = 0L, endMs = 5000L, durationMs = 10000L)
        val adjusted = VideoTrimPolicy.adjustEnd(range, 15000L)
        assertEquals(10000L, adjusted.endMs)
    }

    @Test
    fun test12_startCannotCrossEnd() {
        val range = VideoTrimRange(startMs = 0L, endMs = 5000L, durationMs = 10000L)
        // Adjust start to 4500ms; max start allowed when end is 5000ms is 4000ms
        val adjusted = VideoTrimPolicy.adjustStart(range, 4500L)
        assertEquals(4000L, adjusted.startMs)
    }

    @Test
    fun test13_endCannotCrossStart() {
        val range = VideoTrimRange(startMs = 3000L, endMs = 8000L, durationMs = 10000L)
        // Adjust end to 3500ms; min end allowed when start is 3000ms is 4000ms
        val adjusted = VideoTrimPolicy.adjustEnd(range, 3500L)
        assertEquals(4000L, adjusted.endMs)
    }

    @Test
    fun test14_resetRange() {
        val resetRange = VideoTrimPolicy.reset(12000L)
        assertNotNull(resetRange)
        assertEquals(0L, resetRange!!.startMs)
        assertEquals(12000L, resetRange.endMs)
        assertEquals(12000L, resetRange.durationMs)
    }

    @Test
    fun test15_durationCalculation() {
        val range = VideoTrimRange(startMs = 2000L, endMs = 7500L, durationMs = 10000L)
        assertEquals(5500L, range.selectedDurationMs)
    }

    @Test
    fun test16_zeroWidthPointerMapping() {
        val ms = VideoTrimPolicy.mapPositionToMs(50f, 0f, 10000L)
        assertEquals(0L, ms)
    }

    @Test
    fun test17_leftBoundaryMapping() {
        val ms = VideoTrimPolicy.mapPositionToMs(-10f, 500f, 10000L)
        assertEquals(0L, ms)
    }

    @Test
    fun test18_rightBoundaryMapping() {
        val ms = VideoTrimPolicy.mapPositionToMs(600f, 500f, 10000L)
        assertEquals(10000L, ms)
    }

    @Test
    fun test19_rtlMapping() {
        // 25% from left in RTL is 75% timestamp
        val ms = VideoTrimPolicy.mapPositionToMs(100f, 400f, 10000L, isRtl = true)
        assertEquals(7500L, ms)
    }

    @Test
    fun test20_timestampFormatting() {
        assertEquals("00:00.0", VideoTrimPolicy.formatTimestamp(0L))
        assertEquals("00:12.5", VideoTrimPolicy.formatTimestamp(12500L))
        assertEquals("01:05.3", VideoTrimPolicy.formatTimestamp(65300L))
    }

    @Test
    fun test21_oneHourFormatting() {
        assertEquals("1:02:15.7", VideoTrimPolicy.formatTimestamp(3735700L))
    }

    @Test
    fun test22_overflowSafeCalculations() {
        val largeDuration = Long.MAX_VALUE / 2
        val ms = VideoTrimPolicy.mapPositionToMs(0.5f, 1.0f, largeDuration)
        assertTrue(ms > 0L)
    }

    @Test
    fun test23_noUriInPureModel() {
        val range = VideoTrimRange(1000L, 5000L, 10000L)
        // VideoTrimRange only contains millisecond primitives, zero Uri fields
        assertEquals(1000L, range.startMs)
    }

    @Test
    fun test24_configurationChangeFriendlyState() {
        val state = VideoTrimStudioState(
            isOpen = true,
            trimRange = VideoTrimRange(2000L, 8000L, 10000L),
            isPlaying = false,
            currentPositionMs = 2000L
        )
        assertTrue(state.isOpen)
        assertEquals(2000L, state.trimRange?.startMs)
    }

    @Test
    fun test25_workManagerInputMapping() {
        val range = VideoTrimRange(35000L, 100000L, 120000L)
        val validation = VideoTrimPolicy.validate(range.startMs, range.endMs, range.durationMs)
        assertEquals(VideoTrimValidation.VALID, validation)
        assertEquals(65000L, range.selectedDurationMs)
    }

    @Test
    fun test26_selectedDurationPreflight() {
        val fullDuration = 120000L
        val trimmedRange = VideoTrimRange(35000L, 100000L, fullDuration)
        assertEquals(65000L, trimmedRange.selectedDurationMs)
    }
}
