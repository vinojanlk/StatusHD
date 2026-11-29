package com.techwin.statushd.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelLaundryPolicyTest {

    @Test
    fun progressBelowZero_clampsToZero() {
        val state = PixelLaundryPolicy.calculateSceneState(progressPercent = -25)

        assertEquals(0, state.clampedProgressPercent)
        assertEquals(0f, state.progressFraction, 0.0001f)
        assertEquals(0f, state.progressSweepDegrees, 0.0001f)
    }

    @Test
    fun progressAboveHundred_clampsToHundred() {
        val state = PixelLaundryPolicy.calculateSceneState(progressPercent = 142)

        assertEquals(100, state.clampedProgressPercent)
        assertEquals(1f, state.progressFraction, 0.0001f)
        assertEquals(360f, state.progressSweepDegrees, 0.0001f)
    }

    @Test
    fun zeroPercentScene_hasSourceCardOutsideAndApproaching() {
        val state = PixelLaundryPolicy.calculateSceneState(progressPercent = 0)

        assertEquals(PixelLaundryPhase.APPROACHING, state.phase)
        assertTrue(state.sourceCardOutsideMachine)
        assertFalse(state.sourceCardInsideDrum)
        assertEquals(1f, state.sourceCardAlpha, 0.0001f)
        assertTrue(state.sourceCardTiltDegrees < 0f)
        assertTrue(state.trailingSockAlpha > 0f)
        assertFalse(state.outputCardsVisible)
        assertEquals(0f, state.sparkleScale, 0.0001f)
    }

    @Test
    fun twentyPercentScene_transitionsSourceCardIntoDrum() {
        val state = PixelLaundryPolicy.calculateSceneState(progressPercent = 20)

        assertEquals(PixelLaundryPhase.TUMBLING, state.phase)
        assertFalse(state.sourceCardOutsideMachine)
        assertTrue(state.sourceCardInsideDrum)
        assertEquals(0f, state.sourceCardTiltDegrees, 0.0001f)
        assertEquals(1f, state.indicatorWakeFraction, 0.0001f)
        assertEquals(72f, state.progressSweepDegrees, 0.001f)
    }

    @Test
    fun fiftyPercentScene_showsActiveDrumComposition() {
        val state = PixelLaundryPolicy.calculateSceneState(progressPercent = 50)

        assertEquals(PixelLaundryPhase.TUMBLING, state.phase)
        assertEquals(1f, state.tumbleIntensity, 0.0001f)
        assertEquals(1f, state.scanIntensity, 0.0001f)
        assertEquals(0f, state.sourceCardAlpha, 0.0001f)
        assertFalse(state.outputCardsVisible)
        assertEquals(0f, state.slotOpenFraction, 0.0001f)
        assertEquals(180f, state.progressSweepDegrees, 0.001f)
    }

    @Test
    fun eightyPercentScene_startsOutputCardMotion() {
        val state = PixelLaundryPolicy.calculateSceneState(progressPercent = 80, expectedPartCount = 3)

        assertEquals(PixelLaundryPhase.EXITING, state.phase)
        assertTrue(state.slotOpenFraction > 0.5f)
        assertTrue(state.outputCardsVisible)
        assertEquals(3, state.outputCardCount)
        assertTrue(state.outputCardsProgress > 0f && state.outputCardsProgress < 1f)
        assertTrue(state.outputCardTiltDegrees > 0f)
        assertFalse(state.outputCardsSettled)
        assertTrue(state.tumbleIntensity < 1f)
    }

    @Test
    fun hundredPercentScene_settlesOutputCardsAndCompletesRing() {
        val state = PixelLaundryPolicy.calculateSceneState(progressPercent = 100, expectedPartCount = 5)

        assertEquals(PixelLaundryPhase.SETTLED, state.phase)
        assertEquals(360f, state.progressSweepDegrees, 0.0001f)
        assertTrue(state.outputCardsVisible)
        assertEquals(3, state.outputCardCount)
        assertTrue(state.outputCardsSettled)
        assertEquals(1f, state.outputCardsProgress, 0.0001f)
        assertEquals(0f, state.outputCardTiltDegrees, 0.0001f)
        assertEquals(0f, state.tumbleIntensity, 0.0001f)
        assertEquals(0f, state.scanIntensity, 0.0001f)
        assertEquals(0f, state.machineBounceOffsetRatio, 0.0001f)
        assertEquals(1f, state.sparkleScale, 0.0001f)
    }

    @Test
    fun progressRingSweep_equalsRealProgressAcrossRange() {
        for (pct in listOf(0, 1, 15, 20, 34, 50, 75, 80, 95, 99, 100)) {
            val state = PixelLaundryPolicy.calculateSceneState(progressPercent = pct)
            assertEquals(pct * 3.6f, state.progressSweepDegrees, 0.001f)
        }
    }

    @Test
    fun unchangedProgress_producesIdenticalSceneStateWithoutAdvancing() {
        val firstSample = PixelLaundryPolicy.calculateSceneState(progressPercent = 34, expectedPartCount = 2)
        val secondSample = PixelLaundryPolicy.calculateSceneState(progressPercent = 34, expectedPartCount = 2)

        assertEquals(firstSample, secondSample)
        assertEquals(PixelLaundryPhase.TUMBLING, firstSample.phase)
        assertFalse(firstSample.outputCardsVisible)
    }

    @Test
    fun expectedPartCount_capsDecorativeCardsAtThree() {
        assertEquals(1, PixelLaundryPolicy.normalizeOutputCardCount(1))
        assertEquals(2, PixelLaundryPolicy.normalizeOutputCardCount(2))
        assertEquals(3, PixelLaundryPolicy.normalizeOutputCardCount(3))
        assertEquals(3, PixelLaundryPolicy.normalizeOutputCardCount(9))
        assertEquals(1, PixelLaundryPolicy.normalizeOutputCardCount(0))
        assertEquals(1, PixelLaundryPolicy.normalizeOutputCardCount(-1))
    }
}
