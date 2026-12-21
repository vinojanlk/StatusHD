package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoProcessorOptionOrderingTest {

    @Test
    fun trimWithExternalAudio_placesOutputT_afterAllInputsAndBeforeSegmentMuxer() {
        val cmd = VideoProcessor.buildCommand(
            inputVideoPath = "/cache/input_video.mp4",
            inputAudioPath = "/cache/input_audio.aac",
            outPattern = "/cache/output_%03d.mp4",
            effectiveDurationMs = 15_000L,
            isPortrait = true,
            modeName = "FULL_HD",
            bitrateKbps = 3600,
            splitTimeSec = 30,
            shouldPreserveOriginal = false,
            isTrimActive = true,
            trimStartMs = 3_000L,
            isOriginalMuted = false,
            volumeBalance = 0.5f,
            audioStartOffsetMs = 5_000L,
            audioTrimStartMs = 2_000L,
            audioTrimEndMs = 8_000L,
            loopAudioToVideo = true,
            audioFadeEnabled = true,
            hasOriginalAudioTrack = true,
            cpuCores = 4
        )

        val ssIdx = cmd.indexOf("-ss")
        val videoInputIdx = cmd.indexOf("/cache/input_video.mp4")
        val audioInputIdx = cmd.indexOf("/cache/input_audio.aac")
        val filterComplexIdx = cmd.indexOf("-filter_complex")
        val tIdx = cmd.indexOf("-t")
        val segmentFmtIdx = cmd.indexOf("-f")
        val segmentTimeIdx = cmd.indexOf("-segment_time")
        val resetTsIdx = cmd.indexOf("-reset_timestamps")
        val outIdx = cmd.indexOf("/cache/output_%03d.mp4")

        // Input-side -ss applies to input 0 (video)
        assertTrue("Expected -ss before video input", ssIdx in 0 until videoInputIdx)
        assertEquals("3.000", cmd[ssIdx + 1])

        // No options should sit between -i input_video and -i input_audio
        assertEquals("-i", cmd[videoInputIdx + 1])
        assertEquals("/cache/input_audio.aac", cmd[videoInputIdx + 2])

        // -t MUST be after ALL -i inputs (so it bounds OUTPUT duration, never input 1!)
        assertTrue("Expected -t after external audio input", tIdx > audioInputIdx)
        assertTrue("Expected -t after -filter_complex", tIdx > filterComplexIdx)
        assertEquals("15.000", cmd[tIdx + 1])

        // Segment muxer options come after -t and before output pattern
        assertTrue(tIdx < segmentFmtIdx)
        assertEquals("segment", cmd[segmentFmtIdx + 1])
        assertTrue(segmentFmtIdx < segmentTimeIdx)
        assertEquals("30", cmd[segmentTimeIdx + 1])
        assertTrue(segmentTimeIdx < resetTsIdx)
        assertEquals("1", cmd[resetTsIdx + 1])
        assertTrue(resetTsIdx < outIdx)

        // No -stream_loop, -to, or -af on command line
        assertFalse(cmd.contains("-stream_loop"))
        assertFalse(cmd.contains("-to"))
        assertFalse(cmd.contains("-af"))

        // Filtergraph resamples external audio to 48000 Hz BEFORE aloop
        val fg = cmd[filterComplexIdx + 1]
        val resampleIdx = fg.indexOf("aresample=48000")
        val aloopIdx = fg.indexOf("aloop=loop=-1:size=")
        assertTrue("Expected aresample=48000 before aloop in $fg", resampleIdx in 0 until aloopIdx)
        assertTrue(fg.contains("atrim=start=2.000:end=8.000"))
        assertTrue(fg.contains("adelay=5000|5000"))
        assertTrue(fg.contains("afade=t=in:st=5.000:d=1.000"))
        assertTrue(fg.contains("afade=t=out:st=14.000:d=1.000"))
        assertTrue(fg.contains("atrim=0:15.000"))
    }

    @Test
    fun trimWithPreserveOriginal_placesOutputT_afterCopyAndBeforeSegment() {
        val cmd = VideoProcessor.buildCommand(
            inputVideoPath = "/cache/input_video.mp4",
            inputAudioPath = null,
            outPattern = "/cache/output_%03d.mp4",
            effectiveDurationMs = 10_000L,
            isPortrait = true,
            modeName = "FULL_HD",
            bitrateKbps = 3600,
            splitTimeSec = 30,
            shouldPreserveOriginal = true,
            isTrimActive = true,
            trimStartMs = 2_000L
        )

        val copyIdx = cmd.indexOf("copy")
        val tIdx = cmd.indexOf("-t")
        val segmentFmtIdx = cmd.indexOf("-f")
        assertTrue(cmd.indexOf("-ss") < cmd.indexOf("/cache/input_video.mp4"))
        assertTrue(copyIdx > 0 && tIdx > copyIdx && tIdx < segmentFmtIdx)
        assertEquals("10.000", cmd[tIdx + 1])
    }

    @Test
    fun noTrimWithExternalAudio_omitsInputSsAndOutputT() {
        val cmd = VideoProcessor.buildCommand(
            inputVideoPath = "/cache/input_video.mp4",
            inputAudioPath = "/cache/input_audio.aac",
            outPattern = "/cache/output_%03d.mp4",
            effectiveDurationMs = 20_000L,
            isPortrait = false,
            modeName = "HD_LONG",
            bitrateKbps = 2000,
            splitTimeSec = 60,
            shouldPreserveOriginal = false,
            isTrimActive = false,
            hasOriginalAudioTrack = true
        )

        assertFalse(cmd.contains("-ss"))
        assertFalse(cmd.contains("-t"))
        assertTrue(cmd.contains("-map"))
        assertTrue(cmd.contains("0:v:0"))
        assertTrue(cmd.contains("[aout]"))
    }
}
