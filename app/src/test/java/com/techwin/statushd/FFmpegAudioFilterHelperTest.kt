package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FFmpegAudioFilterHelperTest {

    @Test
    fun testGainCalculation() {
        val (o1, m1) = FFmpegAudioFilterHelper.calculateGains(0.5f, isOriginalMuted = false)
        assertEquals(1.0f, o1, 0.001f)
        assertEquals(1.0f, m1, 0.001f)

        val (o2, m2) = FFmpegAudioFilterHelper.calculateGains(0.0f, isOriginalMuted = false)
        assertEquals(1.0f, o2, 0.001f)
        assertEquals(0.0f, m2, 0.001f)

        val (o3, m3) = FFmpegAudioFilterHelper.calculateGains(1.0f, isOriginalMuted = false)
        assertEquals(0.0f, o3, 0.001f)
        assertEquals(1.0f, m3, 0.001f)

        val (o4, m4) = FFmpegAudioFilterHelper.calculateGains(0.2f, isOriginalMuted = true)
        assertEquals(0.0f, o4, 0.001f)
        assertEquals(0.4f, m4, 0.001f)
    }

    @Test
    fun testATempoFilterChaining() {
        assertEquals("", FFmpegAudioFilterHelper.buildATempoFilter(1.0f))
        assertEquals("atempo=1.500", FFmpegAudioFilterHelper.buildATempoFilter(1.5f))
        assertEquals("atempo=2.0,atempo=1.500", FFmpegAudioFilterHelper.buildATempoFilter(3.0f))
        assertEquals("atempo=0.5,atempo=0.800", FFmpegAudioFilterHelper.buildATempoFilter(0.4f))
    }

    @Test
    fun testLoopSampleSize() {
        val samples = FFmpegAudioFilterHelper.calculateLoopSampleSize(
            audioTrimStartMs = 0L,
            audioTrimEndMs = 10000L,
            outputDurationMs = 30000L,
            sampleRate = 48000
        )
        assertEquals(480000L, samples)
    }

    @Test
    fun testNoAudioSourcesReturnsNull() {
        val params = AudioFilterParams(
            selectedAudioPath = null,
            isOriginalMuted = true,
            hasOriginalAudioTrack = true,
            outputDurationMs = 10000L
        )
        assertNull(FFmpegAudioFilterHelper.buildFilterGraph(params))
    }

    @Test
    fun testOriginalAudioOnly() {
        val params = AudioFilterParams(
            selectedAudioPath = null,
            isOriginalMuted = false,
            volumeBalance = 0.5f,
            speed = 1.0f,
            outputDurationMs = 10000L,
            hasOriginalAudioTrack = true
        )
        val filterGraph = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(filterGraph)
        assertTrue(filterGraph!!.contains("[0:a]atrim=0:10.000,asetpts=PTS-STARTPTS[aorig]"))
        assertTrue(filterGraph.contains("[aorig]anull[aout]"))
    }

    @Test
    fun testExternalAudioOnly() {
        val params = AudioFilterParams(
            selectedAudioPath = "/path/to/music.mp3",
            isOriginalMuted = true,
            volumeBalance = 0.5f,
            outputDurationMs = 15000L,
            hasOriginalAudioTrack = true
        )
        val filterGraph = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(filterGraph)
        assertTrue(filterGraph!!.contains("[1:a]"))
        assertTrue(filterGraph.contains("atrim=0:15.000"))
        assertTrue(filterGraph.contains("[aext]anull[aout]"))
    }

    @Test
    fun testBothSourcesMixedWithTrimOffsetLoopFade() {
        val params = AudioFilterParams(
            selectedAudioPath = "/path/to/music.mp3",
            isOriginalMuted = false,
            volumeBalance = 0.5f,
            speed = 1.0f,
            audioStartOffsetMs = 2000L,
            audioTrimStartMs = 5000L,
            audioTrimEndMs = 20000L,
            loopAudioToVideo = true,
            audioFadeEnabled = true,
            outputDurationMs = 15000L,
            hasOriginalAudioTrack = true
        )
        val filterGraph = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(filterGraph)

        assertTrue(filterGraph!!.contains("atrim=start=5.000:end=20.000"))
        assertTrue(filterGraph.contains("aloop=loop=-1:size=720000"))
        assertTrue(filterGraph.contains("adelay=2000|2000"))
        assertTrue(filterGraph.contains("afade=t=in:st=2.000:d=1.000"))
        assertTrue(filterGraph.contains("afade=t=out:st=14.000:d=1.000"))
        assertTrue(filterGraph.contains("[aorig][aext]amix=inputs=2:duration=first:dropout_transition=2:normalize=0[aout]"))
    }

    @Test
    fun testSilentVideoWithExternalAudio() {
        val params = AudioFilterParams(
            selectedAudioPath = "/path/to/music.mp3",
            isOriginalMuted = false,
            hasOriginalAudioTrack = false,
            outputDurationMs = 12000L
        )
        val filterGraph = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(filterGraph)

        assertTrue(!filterGraph!!.contains("[0:a]"))
        assertTrue(filterGraph.contains("[1:a]"))
        assertTrue(filterGraph.contains("[aext]anull[aout]"))
    }

    @Test
    fun testFadeWith5SecondOffset() {
        val params = AudioFilterParams(
            selectedAudioPath = "/path/to/music.mp3",
            isOriginalMuted = true,
            audioStartOffsetMs = 5000L,
            audioFadeEnabled = true,
            outputDurationMs = 20000L
        )
        val filterGraph = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(filterGraph)

        assertTrue(filterGraph!!.contains("adelay=5000|5000"))
        assertTrue(filterGraph.contains("afade=t=in:st=5.000:d=1.000"))
        assertTrue(filterGraph.contains("afade=t=out:st=19.000:d=1.000"))
    }
}
