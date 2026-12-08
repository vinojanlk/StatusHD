package com.techwin.statushd.feature.sequence

/**
 * Media classification owned by the Sequence Deck.
 *
 * Deliberately independent of the Recent Creations enums so the deck never has to
 * hold a [com.techwin.statushd.feature.recent.RecentCreation] (which carries an
 * `outputUri` string).
 */
enum class SequenceMediaType {
    PHOTO,
    VIDEO
}

/** Availability of a single deck entry, reconciled against Recent Creations. */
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
    GUIDED_SHARE
}

/**
 * Deck-owned, URI-free representation of a single sequence entry.
 *
 * Only the stable [creationId] is retained. The output URI is resolved transiently
 * against the latest Recent Creations list immediately before an open/share action,
 * and is never written back into deck state.
 *
 * [ordinal] is the stable, 0-based position assigned when the deck was created. It is
 * preserved across reordering so unavailable entries keep their original ordinal.
 */
data class SequenceDeckItem(
    val creationId: String,
    val mediaType: SequenceMediaType,
    val durationMs: Long?,
    val availability: SequenceAvailability,
    val ordinal: Int
)

data class SequenceDeckState(
    val mode: SequenceDeckMode = SequenceDeckMode.BOARD,
    val items: List<SequenceDeckItem> = emptyList(),
    val photoDurationSeconds: Int = 3,
    val previewIndex: Int = -1,

    // Guided Share state
    val guidedShareIndex: Int = -1,
    val completedIds: Set<String> = emptySet(),
    val skippedIds: Set<String> = emptySet(),
    val unavailableIds: Set<String> = emptySet(),
    val chooserActive: Boolean = false,

    // UI notice shown when Preview/Guided Share cannot start because every item is
    // currently unavailable. Never a mutation input, only presentational state.
    val noAvailableNotice: Boolean = false
) {
    val isAllAuthoritative: Boolean
        get() = items.all {
            it.mediaType == SequenceMediaType.PHOTO || it.durationMs != null
        }

    /**
     * Sum of photo preview durations and known video durations. Saturates at
     * [Long.MAX_VALUE] instead of overflowing.
     */
    val totalDurationMs: Long
        get() {
            var total = 0L
            for (item in items) {
                val add = if (item.mediaType == SequenceMediaType.PHOTO) {
                    photoDurationSeconds * 1000L
                } else {
                    item.durationMs ?: 0L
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
            it.creationId in completedIds ||
                it.creationId in skippedIds ||
                it.creationId in unavailableIds
        }
}
