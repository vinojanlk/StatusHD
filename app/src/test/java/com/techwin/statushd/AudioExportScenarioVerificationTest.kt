package com.techwin.statushd

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioExportScenarioVerificationTest {

    @Test
    fun testScenarioA_OriginalAudioOnly() {
        val params = AudioFilterParams(
            selectedAudioPath = null,
            isOriginalMuted = false,
            volumeBalance = 0.5f,
            speed = 1.0f,
            outputDurationMs = 30000L,
            hasOriginalAudioTrack = true
        )
        val fg = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(fg)
        assertTrue(fg!!.contains("[0:a]atrim=0:30.000,asetpts=PTS-STARTPTS[aorig]"))
        assertTrue(fg.contains("[aorig]anull[aout]"))
        assertFalse(fg.contains("[1:a]"))
    }

    @Test
    fun testScenarioB_ExternalAudioOnly() {
        val params = AudioFilterParams(
            selectedAudioPath = "/ext/audio.aac",
            isOriginalMuted = true,
            volumeBalance = 0.5f,
            speed = 1.0f,
            outputDurationMs = 30000L,
            hasOriginalAudioTrack = true
        )
        val fg = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(fg)
        assertFalse(fg!!.contains("[0:a]"))
        assertTrue(fg.contains("[1:a]"))
        assertTrue(fg.contains("[aext]anull[aout]"))
    }

    @Test
    fun testScenarioC_BothTracksMixed() {
        val params = AudioFilterParams(
            selectedAudioPath = "/ext/audio.aac",
            isOriginalMuted = false,
            volumeBalance = 0.5f,
            speed = 1.0f,
            outputDurationMs = 30000L,
            hasOriginalAudioTrack = true
        )
        val fg = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(fg)
        assertTrue(fg!!.contains("[0:a]"))
        assertTrue(fg.contains("[1:a]"))
        assertTrue(fg.contains("[aorig][aext]amix=inputs=2:duration=first:dropout_transition=2:normalize=0[aout]"))
    }

    @Test
    fun testScenarioD_ExternalAudioOffset() {
        val params = AudioFilterParams(
            selectedAudioPath = "/ext/audio.aac",
            isOriginalMuted = true,
            audioStartOffsetMs = 5000L,
            outputDurationMs = 30000L,
            hasOriginalAudioTrack = true
        )
        val fg = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(fg)
        assertTrue(fg!!.contains("adelay=5000|5000"))
    }

    @Test
    fun testScenarioE_ExternalAudioTrim() {
        val params = AudioFilterParams(
            selectedAudioPath = "/ext/audio.aac",
            isOriginalMuted = true,
            audioTrimStartMs = 10000L,
            audioTrimEndMs = 25000L,
            outputDurationMs = 30000L,
            hasOriginalAudioTrack = true
        )
        val fg = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(fg)
        assertTrue(fg!!.contains("atrim=start=10.000:end=25.000"))
    }

    @Test
    fun testScenarioF_LoopEnabled() {
        val params = AudioFilterParams(
            selectedAudioPath = "/ext/audio.aac",
            isOriginalMuted = true,
            audioTrimStartMs = 0L,
            audioTrimEndMs = 10000L,
            loopAudioToVideo = true,
            outputDurationMs = 30000L,
            hasOriginalAudioTrack = true
        )
        val fg = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(fg)
        val expectedSamples = (10000L * 48000) / 1000L // 480000
        assertTrue(fg!!.contains("aloop=loop=-1:size=$expectedSamples"))
        assertTrue(fg.contains("atrim=0:30.000"))
    }

    @Test
    fun testScenarioG_FadeEnabled() {
        val params = AudioFilterParams(
            selectedAudioPath = "/ext/audio.aac",
            isOriginalMuted = true,
            audioStartOffsetMs = 5000L,
            audioFadeEnabled = true,
            outputDurationMs = 30000L,
            hasOriginalAudioTrack = true
        )
        val fg = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(fg)
        assertTrue(fg!!.contains("afade=t=in:st=5.000:d=1.000"))
        assertTrue(fg.contains("afade=t=out:st=29.000:d=1.000"))
    }

    @Test
    fun testScenarioH_SilentVideoWithExternalAudio() {
        val params = AudioFilterParams(
            selectedAudioPath = "/ext/audio.aac",
            isOriginalMuted = false,
            hasOriginalAudioTrack = false, // Video has no audio track
            outputDurationMs = 30000L
        )
        val fg = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(fg)
        assertFalse(fg!!.contains("[0:a]"))
        assertTrue(fg.contains("[1:a]"))
        assertTrue(fg.contains("[aext]anull[aout]"))
    }

    @Test
    fun testScenarioI_SilentVideoWithoutExternalAudio() {
        val params = AudioFilterParams(
            selectedAudioPath = null,
            isOriginalMuted = false,
            hasOriginalAudioTrack = false, // Video has no audio track
            outputDurationMs = 30000L
        )
        val fg = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNull(fg) // Should result in -an (no audio)
    }

    @Test
    fun testScenarioJ_VideoTrimWithExternalAudio() {
        val params = AudioFilterParams(
            selectedAudioPath = "/ext/audio.aac",
            isOriginalMuted = false,
            audioStartOffsetMs = 0L,
            outputDurationMs = 15000L, // 15s trimmed video output
            hasOriginalAudioTrack = true
        )
        val fg = FFmpegAudioFilterHelper.buildFilterGraph(params)
        assertNotNull(fg)
        assertTrue(fg!!.contains("atrim=0:15.000"))
    }
}
