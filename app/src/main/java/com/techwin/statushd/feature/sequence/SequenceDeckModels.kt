package com.techwin.statushd.feature.sequence

enum class SequenceMediaType {
    PHOTO,
    VIDEO
}

enum class SequenceAvailability {
    AVAILABLE,
    UNAVAILABLE
}

enum class PhotoPreviewDuration(val seconds: Int) {
    THREE(3),
    FIVE(5),
    SEVEN(7)
}

enum class SequenceDeckMode {
    BOARD,
    PREVIEW,
    GUIDED_SHARE,
    EDIT_TEXT_CARD
}

sealed interface SequenceDeckItem {
    val id: String
    val ordinal: Int
    val previewDurationMs: Long?
    val availability: SequenceAvailability
}

data class SequenceMediaItem(
    override val id: String,
    override val ordinal: Int,
    val mediaType: SequenceMediaType,
    val durationMs: Long?,
    override val availability: SequenceAvailability
) : SequenceDeckItem {
    override val previewDurationMs: Long? = durationMs
    val creationId: String get() = id
}

enum class TextCardStyle { SIGNAL, JOURNAL, TERMINAL }
enum class TextCardAspectRatio { PORTRAIT }

data class SequenceTextCardItem(
    override val id: String,
    override val ordinal: Int,
    val title: String,
    val style: TextCardStyle = TextCardStyle.SIGNAL,
    val aspectRatio: TextCardAspectRatio = TextCardAspectRatio.PORTRAIT,
    override val previewDurationMs: Long = 5_000L,
    override val availability: SequenceAvailability = SequenceAvailability.AVAILABLE
) : SequenceDeckItem

data class SequenceDeckState(
    val mode: SequenceDeckMode = SequenceDeckMode.BOARD,
    val items: List<SequenceDeckItem> = emptyList(),
    val captions: Map<String, String> = emptyMap(),
    val photoDurationSeconds: Int = 3,
    val previewIndex: Int = -1,

    // Guided Share state
    val guidedShareIndex: Int = -1,
    val completedIds: Set<String> = emptySet(),
    val skippedIds: Set<String> = emptySet(),
    val unavailableIds: Set<String> = emptySet(),
    val chooserActive: Boolean = false,
    val noAvailableNotice: Boolean = false,

    // Text Card editor state
    val editingTextCardId: String? = null
) {
    val isAllAuthoritative: Boolean
        get() = items.all {
            (it is SequenceMediaItem && (it.mediaType == SequenceMediaType.PHOTO || it.durationMs != null)) ||
            it is SequenceTextCardItem
        }

    val totalDurationMs: Long
        get() {
            var total = 0L
            for (item in items) {
                val add = when (item) {
                    is SequenceMediaItem -> {
                        if (item.mediaType == SequenceMediaType.PHOTO) {
                            photoDurationSeconds * 1000L
                        } else {
                            item.durationMs ?: 0L
                        }
                    }
                    is SequenceTextCardItem -> item.previewDurationMs
                }
                total = if (add > Long.MAX_VALUE - total) Long.MAX_VALUE else total + add
            }
            return total
        }

    val firstAvailableIndex: Int
        get() = items.indexOfFirst { it.availability == SequenceAvailability.AVAILABLE }

    val currentPreviewItem: SequenceDeckItem?
        get() = items.getOrNull(previewIndex)

    val currentGuidedShareItem: SequenceDeckItem?
        get() = items.getOrNull(guidedShareIndex)

    val isGuidedShareComplete: Boolean
        get() = mode == SequenceDeckMode.GUIDED_SHARE && items.isNotEmpty() && items.all {
            it.id in completedIds ||
                it.id in skippedIds ||
                it.id in unavailableIds
        }

    val textCardCount: Int
        get() = items.count { it is SequenceTextCardItem }
}
