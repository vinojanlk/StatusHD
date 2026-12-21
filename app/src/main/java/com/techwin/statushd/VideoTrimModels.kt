package com.techwin.statushd

data class VideoTrimRange(
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long
) {
    val selectedDurationMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)
}

enum class VideoTrimValidation {
    VALID,
    INVALID_DURATION,
    INVALID_START,
    INVALID_END,
    TOO_SHORT
}

data class VideoTrimStudioState(
    val isOpen: Boolean = false,
    val trimRange: VideoTrimRange? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val selectedAudioUri: android.net.Uri? = null,
    val selectedAudioTrackName: String? = null,
    val isOriginalMuted: Boolean = false,
    val volumeBalance: Float = 0.5f,
    val speed: Float = 1.0f,
    val audioDurationMs: Long = 0L,
    val audioStartOffsetMs: Long = 0L,
    val audioTrimStartMs: Long = 0L,
    val audioTrimEndMs: Long? = null,
    val loopAudioToVideo: Boolean = false,
    val audioFadeEnabled: Boolean = false
)
