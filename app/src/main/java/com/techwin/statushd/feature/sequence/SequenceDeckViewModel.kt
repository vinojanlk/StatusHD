package com.techwin.statushd.feature.sequence

import androidx.lifecycle.ViewModel
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Owns the Sequence Deck state machine.
 *
 * State is intentionally URI-free: only stable creation ids, media type, duration,
 * availability and ordinal are kept. The ViewModel survives configuration changes via
 * the standard ViewModel lifecycle; process death resets the deck (no persistence).
 */
class SequenceDeckViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(SequenceDeckState())
    val uiState: StateFlow<SequenceDeckState> = _uiState.asStateFlow()

    fun initialize(creations: List<RecentCreation>) {
        if (_uiState.value.items.isNotEmpty()) return
        val deduped = creations.distinctBy { it.id }.take(MAX_ITEMS)
        _uiState.update {
            it.copy(
                items = deduped.mapIndexed { index, creation -> creation.toDeckItem(index) },
                noAvailableNotice = false
            )
        }
    }

    fun setPhotoDuration(seconds: Int) {
        _uiState.update { it.copy(photoDurationSeconds = seconds) }
    }

    /**
     * Reconciles availability (and any newly known duration) against the latest
     * Recent Creations list. Items that disappeared from the list become UNAVAILABLE.
     * Order and ordinals are preserved.
     */
    fun reconcileAvailability(latestCreations: List<RecentCreation>) {
        val latest = latestCreations.associateBy { it.id }
        _uiState.update { state ->
            if (state.items.isEmpty()) return@update state
            val reconciled = state.items.map { item ->
                val current = latest[item.creationId]
                val availability = when {
                    current == null -> SequenceAvailability.UNAVAILABLE
                    current.availability == RecentCreationAvailability.AVAILABLE ->
                        SequenceAvailability.AVAILABLE
                    else -> SequenceAvailability.UNAVAILABLE
                }
                item.copy(
                    availability = availability,
                    durationMs = item.durationMs ?: current?.durationMs
                )
            }
            state.copy(items = reconciled)
        }
    }

    // --- Board reordering ---

    fun moveEarlier(id: String) {
        _uiState.update { state ->
            val index = state.items.indexOfFirst { it.creationId == id }
            if (index > 0) {
                val mut = state.items.toMutableList()
                val item = mut.removeAt(index)
                mut.add(index - 1, item)
                state.copy(items = mut)
            } else {
                state
            }
        }
    }

    fun moveLater(id: String) {
        _uiState.update { state ->
            val index = state.items.indexOfFirst { it.creationId == id }
            if (index != -1 && index < state.items.lastIndex) {
                val mut = state.items.toMutableList()
                val item = mut.removeAt(index)
                mut.add(index + 1, item)
                state.copy(items = mut)
            } else {
                state
            }
        }
    }

    fun moveToBeginning(id: String) {
        _uiState.update { state ->
            val index = state.items.indexOfFirst { it.creationId == id }
            if (index > 0) {
                val mut = state.items.toMutableList()
                val item = mut.removeAt(index)
                mut.add(0, item)
                state.copy(items = mut)
            } else {
                state
            }
        }
    }

    fun moveToEnd(id: String) {
        _uiState.update { state ->
            val index = state.items.indexOfFirst { it.creationId == id }
            if (index != -1 && index < state.items.lastIndex) {
                val mut = state.items.toMutableList()
                val item = mut.removeAt(index)
                mut.add(item)
                state.copy(items = mut)
            } else {
                state
            }
        }
    }

    /** Removes an item from the Deck only. Recent Creations history is untouched. */
    fun remove(id: String) {
        _uiState.update { state ->
            val mut = state.items.filterNot { it.creationId == id }
            if (mut.size == state.items.size) state else state.copy(items = mut)
        }
    }

    fun clear() {
        _uiState.value = SequenceDeckState()
    }

    // --- Preview Flow ---

    /**
     * Starts Preview at the first AVAILABLE item. If [fromCreationId] refers to an
     * available item, Preview starts there; otherwise it falls back to the first
     * available item. If no item is available, Preview does not start and a notice is set.
     */
    fun startPreview(fromCreationId: String? = null) {
        _uiState.update { state ->
            if (state.items.isEmpty()) {
                return@update state.copy(noAvailableNotice = true)
            }
            val requested = fromCreationId
                ?.let { id -> state.items.indexOfFirst { it.creationId == id && it.availability == SequenceAvailability.AVAILABLE } }
                ?: -1
            val startIndex = if (requested >= 0) requested else state.firstAvailableIndex
            if (startIndex < 0) {
                state.copy(noAvailableNotice = true)
            } else {
                state.copy(
                    mode = SequenceDeckMode.PREVIEW,
                    previewIndex = startIndex,
                    noAvailableNotice = false
                )
            }
        }
    }

    fun previewNext() {
        _uiState.update { state ->
            if (state.mode != SequenceDeckMode.PREVIEW) return@update state
            val next = nextAvailableIndex(state.items, state.previewIndex)
            if (next == -1) state else state.copy(previewIndex = next)
        }
    }

    fun previewPrevious() {
        _uiState.update { state ->
            if (state.mode != SequenceDeckMode.PREVIEW) return@update state
            val prev = previousAvailableIndex(state.items, state.previewIndex)
            if (prev == -1) state else state.copy(previewIndex = prev)
        }
    }

    fun exitPreview() {
        _uiState.update { state ->
            state.copy(mode = SequenceDeckMode.BOARD, previewIndex = -1, noAvailableNotice = false)
        }
    }

    // --- Guided Share Flow ---

    fun startGuidedShare() {
        _uiState.update { state ->
            if (state.items.isEmpty()) {
                return@update state.copy(noAvailableNotice = true)
            }
            val first = state.firstAvailableIndex
            if (first < 0) {
                return@update state.copy(noAvailableNotice = true)
            }
            // Any item already known to be unavailable is recorded up-front so that the
            // guided run can reach completion without prompting for items never shown.
            val preUnavailable = state.items
                .filter { it.availability == SequenceAvailability.UNAVAILABLE }
                .map { it.creationId }
                .toSet()
            state.copy(
                mode = SequenceDeckMode.GUIDED_SHARE,
                guidedShareIndex = first,
                completedIds = emptySet(),
                skippedIds = emptySet(),
                unavailableIds = preUnavailable,
                chooserActive = false,
                noAvailableNotice = false
            )
        }
    }

    /** Records that the system chooser was launched. Must never mark completion. */
    fun markChooserActive(active: Boolean) {
        _uiState.update { it.copy(chooserActive = active) }
    }

    fun markCurrentCompleteAndContinue() {
        _uiState.update { state ->
            val current = state.items.getOrNull(state.guidedShareIndex) ?: return@update state
            advanceGuidedShare(state.copy(completedIds = state.completedIds + current.creationId))
        }
    }

    /** Stays on the current item; merely clears the chooser-active prompt. */
    fun shareCurrentAgain() {
        _uiState.update { it.copy(chooserActive = false) }
    }

    fun skipCurrentItem() {
        _uiState.update { state ->
            val current = state.items.getOrNull(state.guidedShareIndex) ?: return@update state
            advanceGuidedShare(state.copy(skippedIds = state.skippedIds + current.creationId))
        }
    }

    /** Records the current item as unavailable and advances to the next available item. */
    fun markCurrentUnavailable() {
        _uiState.update { state ->
            val current = state.items.getOrNull(state.guidedShareIndex) ?: return@update state
            advanceGuidedShare(state.copy(unavailableIds = state.unavailableIds + current.creationId))
        }
    }

    fun guidedSharePrevious() {
        _uiState.update { state ->
            if (state.mode != SequenceDeckMode.GUIDED_SHARE) return@update state
            val prev = previousAvailableIndex(state.items, state.guidedShareIndex)
            if (prev == -1) state else state.copy(guidedShareIndex = prev)
        }
    }

    fun exitGuidedShare() {
        _uiState.update { state ->
            state.copy(
                mode = SequenceDeckMode.BOARD,
                guidedShareIndex = -1,
                completedIds = emptySet(),
                skippedIds = emptySet(),
                unavailableIds = emptySet(),
                chooserActive = false,
                noAvailableNotice = false
            )
        }
    }

    fun handleBackPress(): Boolean {
        return when (uiState.value.mode) {
            SequenceDeckMode.PREVIEW -> {
                exitPreview()
                true
            }
            SequenceDeckMode.GUIDED_SHARE -> {
                if (uiState.value.chooserActive) {
                    markChooserActive(false)
                } else {
                    exitGuidedShare()
                }
                true
            }
            else -> false
        }
    }

    private fun advanceGuidedShare(state: SequenceDeckState): SequenceDeckState {
        val next = nextUnmarkedIndex(
            items = state.items,
            from = state.guidedShareIndex,
            completedIds = state.completedIds,
            skippedIds = state.skippedIds,
            unavailableIds = state.unavailableIds
        )
        return state.copy(guidedShareIndex = next, chooserActive = false)
    }

    private fun nextUnmarkedIndex(
        items: List<SequenceDeckItem>,
        from: Int,
        completedIds: Set<String>,
        skippedIds: Set<String>,
        unavailableIds: Set<String>
    ): Int {
        if (items.isEmpty()) return -1
        val start = (from + 1).coerceAtLeast(0)
        for (i in start..items.lastIndex) {
            val id = items[i].creationId
            if (id !in completedIds && id !in skippedIds && id !in unavailableIds) return i
        }
        return -1
    }

    private fun nextAvailableIndex(items: List<SequenceDeckItem>, from: Int): Int {
        if (items.isEmpty()) return -1
        val start = (from + 1).coerceAtLeast(0)
        for (i in start..items.lastIndex) {
            if (items[i].availability == SequenceAvailability.AVAILABLE) return i
        }
        return -1
    }

    private fun previousAvailableIndex(items: List<SequenceDeckItem>, from: Int): Int {
        if (items.isEmpty() || from <= 0) return -1
        val start = (from - 1).coerceAtMost(items.lastIndex)
        for (i in start downTo 0) {
            if (items[i].availability == SequenceAvailability.AVAILABLE) return i
        }
        return -1
    }

    private fun RecentCreation.toDeckItem(index: Int) = SequenceDeckItem(
        creationId = id,
        mediaType = if (mediaType == RecentCreationMediaType.PHOTO) {
            SequenceMediaType.PHOTO
        } else {
            SequenceMediaType.VIDEO
        },
        durationMs = if (mediaType == RecentCreationMediaType.PHOTO) null else durationMs,
        availability = if (availability == RecentCreationAvailability.AVAILABLE) {
            SequenceAvailability.AVAILABLE
        } else {
            SequenceAvailability.UNAVAILABLE
        },
        ordinal = index
    )

    companion object {
        const val MAX_ITEMS = 20
    }
}
