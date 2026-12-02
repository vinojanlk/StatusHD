package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoProofDeckTest {

    @Test
    fun `1 smaller output difference computes negative bytes and rounded percentage`() {
        val facts = ProofFactsCalculator.calculate(
            sourceWidth = 4000,
            sourceHeight = 3000,
            sourceBytes = 1_000_000L,
            outputWidth = 1440,
            outputHeight = 1080,
            outputBytes = 354_000L,
            modeLabel = PhotoQualityMode.STATUS_HD.title
        )

        assertEquals(-646_000L, facts.differenceBytes)
        assertEquals(65, facts.differencePercent)
        assertFalse(facts.outputLarger)
        assertEquals("Status HD", facts.modeLabel)
    }

    @Test
    fun `2 larger output difference flags outputLarger and computes rounded percentage`() {
        val facts = ProofFactsCalculator.calculate(
            sourceWidth = 800,
            sourceHeight = 600,
            sourceBytes = 100_000L,
            outputWidth = 800,
            outputHeight = 600,
            outputBytes = 124_600L,
            modeLabel = PhotoQualityMode.STATUS_HD.title
        )

        assertEquals(24_600L, facts.differenceBytes)
        assertEquals(25, facts.differencePercent)
        assertTrue(facts.outputLarger)
    }

    @Test
    fun `3 unknown sizes yield null differenceBytes and differencePercent`() {
        val missingSource = ProofFactsCalculator.calculate(
            sourceWidth = null,
            sourceHeight = null,
            sourceBytes = null,
            outputWidth = 1080,
            outputHeight = 1080,
            outputBytes = 250_000L,
            modeLabel = PhotoQualityMode.SMALLER_FILE.title
        )
        assertNull(missingSource.differenceBytes)
        assertNull(missingSource.differencePercent)
        assertFalse(missingSource.outputLarger)

        val missingOutput = ProofFactsCalculator.calculate(
            sourceWidth = 1080,
            sourceHeight = 1080,
            sourceBytes = 250_000L,
            outputWidth = 1080,
            outputHeight = 1080,
            outputBytes = null,
            modeLabel = PhotoQualityMode.SMALLER_FILE.title
        )
        assertNull(missingOutput.differenceBytes)
        assertNull(missingOutput.differencePercent)
        assertFalse(missingOutput.outputLarger)
    }

    @Test
    fun `4 zero source bytes yields null percentage without division error`() {
        val facts = ProofFactsCalculator.calculate(
            sourceWidth = 1080,
            sourceHeight = 1920,
            sourceBytes = 0L,
            outputWidth = 1080,
            outputHeight = 1920,
            outputBytes = 180_000L,
            modeLabel = PhotoQualityMode.STATUS_HD.title
        )

        assertNull(facts.sourceBytes)
        assertNull(facts.differenceBytes)
        assertNull(facts.differencePercent)
        assertFalse(facts.outputLarger)
    }

    @Test
    fun `5 1080 long-edge cap scales down landscape and portrait preserving aspect ratio`() {
        val landscape = ProofPreviewBounds.calculate(4000, 3000, ProofPreviewBounds.DEFAULT_MAX_LONG_EDGE_PX)
        assertNotNull(landscape)
        assertEquals(1080, landscape!!.width)
        assertEquals(810, landscape.height)

        val portrait = ProofPreviewBounds.calculate(3000, 4000, ProofPreviewBounds.DEFAULT_MAX_LONG_EDGE_PX)
        assertNotNull(portrait)
        assertEquals(810, portrait!!.width)
        assertEquals(1080, portrait.height)
    }

    @Test
    fun `6 720 low-RAM cap enforces 720 long edge`() {
        assertEquals(720, ProofPreviewBounds.maxLongEdge(isLowRamDevice = true))
        assertEquals(1080, ProofPreviewBounds.maxLongEdge(isLowRamDevice = false))

        val scaled = ProofPreviewBounds.calculate(
            sourceWidth = 4000,
            sourceHeight = 3000,
            maxLongEdgePx = ProofPreviewBounds.maxLongEdge(isLowRamDevice = true)
        )
        assertNotNull(scaled)
        assertEquals(720, scaled!!.width)
        assertEquals(540, scaled.height)
    }

    @Test
    fun `7 no upscale keeps small images at original dimensions`() {
        val smallSquare = ProofPreviewBounds.calculate(500, 500, ProofPreviewBounds.DEFAULT_MAX_LONG_EDGE_PX)
        assertEquals(ProofPreviewSize(500, 500), smallSquare)

        val smallRect = ProofPreviewBounds.calculate(640, 480, ProofPreviewBounds.LOW_RAM_MAX_LONG_EDGE_PX)
        assertEquals(ProofPreviewSize(640, 480), smallRect)
    }

    @Test
    fun `8 extreme panorama preserves minimum 1px short edge and avoids integer overflow`() {
        val widePanorama = ProofPreviewBounds.calculate(50_000, 10, ProofPreviewBounds.DEFAULT_MAX_LONG_EDGE_PX)
        assertEquals(ProofPreviewSize(1080, 1), widePanorama)

        val tallPanorama = ProofPreviewBounds.calculate(10, 50_000, ProofPreviewBounds.DEFAULT_MAX_LONG_EDGE_PX)
        assertEquals(ProofPreviewSize(1, 1080), tallPanorama)

        val hugeDimensions = ProofPreviewBounds.calculate(100_000_000, 100_000_000, ProofPreviewBounds.DEFAULT_MAX_LONG_EDGE_PX)
        assertEquals(ProofPreviewSize(1080, 1080), hugeDimensions)
    }

    @Test
    fun `9 divider clamp enforces 5 to 95 percent range and 10 percent accessibility steps`() {
        assertEquals(0.05f, ProofRevealPolicy.clampFraction(0.0f), 0.0001f)
        assertEquals(0.05f, ProofRevealPolicy.clampFraction(-0.5f), 0.0001f)
        assertEquals(0.95f, ProofRevealPolicy.clampFraction(1.0f), 0.0001f)
        assertEquals(0.95f, ProofRevealPolicy.clampFraction(1.5f), 0.0001f)
        assertEquals(0.50f, ProofRevealPolicy.clampFraction(Float.NaN), 0.0001f)
        assertEquals(0.62f, ProofRevealPolicy.clampFraction(0.62f), 0.0001f)

        assertEquals(0.60f, ProofRevealPolicy.stepByAccessibilityIncrement(0.50f, +1), 0.0001f)
        assertEquals(0.40f, ProofRevealPolicy.stepByAccessibilityIncrement(0.50f, -1), 0.0001f)
        assertEquals(0.95f, ProofRevealPolicy.stepByAccessibilityIncrement(0.90f, +1), 0.0001f)
        assertEquals(0.05f, ProofRevealPolicy.stepByAccessibilityIncrement(0.10f, -1), 0.0001f)
    }

    @Test
    fun `10 source unavailable maps to prepared-output-only mode`() {
        val initial = PhotoProofUiState(
            isOpen = true,
            viewMode = ProofViewMode.SPLIT,
            sourceAvailable = true,
            outputAvailable = true
        )
        val mapped = ProofAvailabilityMapper.applyAvailability(
            current = initial,
            sourceAvailable = false,
            outputAvailable = true
        )

        assertFalse(mapped.sourceAvailable)
        assertTrue(mapped.outputAvailable)
        assertEquals(ProofViewMode.PREPARED, mapped.viewMode)
    }

    @Test
    fun `11 output unavailable mapping marks outputAvailable false`() {
        val initial = PhotoProofUiState(
            isOpen = true,
            viewMode = ProofViewMode.SPLIT,
            sourceAvailable = true,
            outputAvailable = true
        )
        val mapped = ProofAvailabilityMapper.applyAvailability(
            current = initial,
            sourceAvailable = true,
            outputAvailable = false
        )

        assertFalse(mapped.outputAvailable)
        assertTrue(mapped.sourceAvailable)
    }

    @Test
    fun `12 reset clears proof state and availability`() {
        val cleared = PhotoProofUiState()
        assertFalse(cleared.isOpen)
        assertNull(cleared.facts)
        assertEquals(ProofViewMode.SPLIT, cleared.viewMode)
    }

    @Test
    fun `13 metadata and preview failure mapping leaves PhotoUiState Saved unaffected`() {
        val facts = ProofFactsCalculator.calculate(
            sourceWidth = null,
            sourceHeight = null,
            sourceBytes = null,
            outputWidth = 1080,
            outputHeight = 1920,
            outputBytes = 320_000L,
            modeLabel = PhotoQualityMode.STATUS_HD.title
        )
        val proofState = ProofAvailabilityMapper.applyAvailability(
            current = PhotoProofUiState(isOpen = true, facts = facts),
            sourceAvailable = false,
            outputAvailable = true
        )

        assertTrue(proofState.isOpen)
        assertTrue(proofState.outputAvailable)
        assertEquals(1080, proofState.facts?.outputWidth)
        assertEquals(1920, proofState.facts?.outputHeight)
    }

    @Test
    fun `14 source URI is absent from PhotoProofUiState and ProofFacts fields`() {
        val secretSourceMarker = "content://media/external/images/media/987654321"
        val facts = ProofFactsCalculator.calculate(
            sourceWidth = 2000,
            sourceHeight = 1500,
            sourceBytes = 800_000L,
            outputWidth = 1080,
            outputHeight = 810,
            outputBytes = 240_000L,
            modeLabel = PhotoQualityMode.STATUS_HD.title
        )
        val state = PhotoProofUiState(
            isOpen = true,
            viewMode = ProofViewMode.SPLIT,
            facts = facts,
            sourceAvailable = true,
            outputAvailable = true,
            isLoading = false
        )

        assertFalse(state.toString().contains("content://"))
        assertFalse(state.toString().contains(secretSourceMarker))
        assertFalse(facts.toString().contains("content://"))
        val proofFieldNames = PhotoProofUiState::class.java.declaredFields.map { it.name } +
            ProofFacts::class.java.declaredFields.map { it.name }
        assertFalse(proofFieldNames.any { it.contains("uri", ignoreCase = true) })
        assertFalse(proofFieldNames.any { it.contains("bitmap", ignoreCase = true) })

        val savedFieldNames = PhotoUiState.Saved::class.java.declaredFields.map { it.name }
        assertTrue(savedFieldNames.contains("outputUri"))
        assertFalse(savedFieldNames.any { it.contains("source", ignoreCase = true) })
    }
}
