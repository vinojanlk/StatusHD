package com.techwin.statushd.feature.video

enum class VideoPartAvailability {
    AVAILABLE,
    UNAVAILABLE
}

data class VideoPartInput(
    val outputIdentifier: String,
    val durationMs: Long? = null,
    val sizeBytes: Long? = null,
    val isAvailable: Boolean = true
)

data class VideoPartItem(
    val stableId: String,
    val outputIdentifier: String,
    val ordinal: Int,
    val total: Int,
    val durationMs: Long?,
    val sizeBytes: Long?,
    val availability: VideoPartAvailability
)

data class VideoPartSet(
    val parts: List<VideoPartItem>,
    val totalParts: Int,
    val availableParts: Int,
    val unavailableParts: Int,
    val modeLabel: String,
    val totalDurationMs: Long?,
    val totalBytes: Long?
)

data class VideoPartSetUiActionPolicy(
    val showAggregateShare: Boolean,
    val aggregateSharePartCount: Int
)

data class VideoPartRowActionPolicy(
    val showOpen: Boolean,
    val showShare: Boolean,
    val showPrivacySafeShare: Boolean
)
