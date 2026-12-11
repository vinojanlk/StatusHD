package com.techwin.statushd.feature.sequence

import androidx.lifecycle.ViewModel
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.sequence.textcard.TextCardPolicy
import com.techwin.statushd.feature.sequence.textcard.TextCardValidationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

class SequenceDeckViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(SequenceDeckState())
    val uiState: StateFlow<SequenceDeckState> = _uiState.asStateFlow()

    fun initialize(creations: List<RecentCreation>) {
        if (_uiState.value.items.isNotEmpty()) return
        val deduped = creations.distinctBy { it.id }.take(MAX_ITEMS)
        _uiState.update {
            it.copy(
                items = deduped.mapIndexed { index, creation -> creation.toMediaItem(index) }.recalculateOrdinals(),
                noAvailableNotice = false
            )
        }
    }

    fun setPhotoDuration(seconds: Int) {
        _uiState.update { it.copy(photoDurationSeconds = seconds) }
    }

    fun reconcileAvailability(latestCreations: List<RecentCreation>) {
        val latest = latestCreations.associateBy { it.id }
        _uiState.update { state ->
            if (state.items.isEmpty()) return@update state
            val reconciled = state.items.map { item ->
                if (item is SequenceMediaItem) {
                    val current = latest[item.id]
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
                } else {
                    item
                }
            }
            state.copy(items = reconciled)
        }
    }

    fun moveEarlier(id: String) {
        _uiState.update { state ->
            val index = state.items.indexOfFirst { it.id == id }
            if (index > 0) {
                val mut = state.items.toMutableList()
                val item = mut.removeAt(index)
                mut.add(index - 1, item)
                state.copy(items = mut.recalculateOrdinals())
            } else {
                state
            }
        }
    }

    fun moveLater(id: String) {
        _uiState.update { state ->
            val index = state.items.indexOfFirst { it.id == id }
            if (index != -1 && index < state.items.lastIndex) {
                val mut = state.items.toMutableList()
                val item = mut.removeAt(index)
                mut.add(index + 1, item)
                state.copy(items = mut.recalculateOrdinals())
            } else {
                state
            }
        }
    }

    fun moveToBeginning(id: String) {
        _uiState.update { state ->
            val index = state.items.indexOfFirst { it.id == id }
            if (index > 0) {
                val mut = state.items.toMutableList()
                val item = mut.removeAt(index)
                mut.add(0, item)
                state.copy(items = mut.recalculateOrdinals())
            } else {
                state
            }
        }
    }

    fun moveToEnd(id: String) {
        _uiState.update { state ->
            val index = state.items.indexOfFirst { it.id == id }
            if (index != -1 && index < state.items.lastIndex) {
                val mut = state.items.toMutableList()
                val item = mut.removeAt(index)
                mut.add(item)
                state.copy(items = mut.recalculateOrdinals())
            } else {
                state
            }
        }
    }

    fun remove(id: String) {
        _uiState.update { state ->
            val mut = state.items.filterNot { it.id == id }
            if (mut.size == state.items.size) state else state.copy(items = mut.recalculateOrdinals())
        }
    }

    fun clear() {
        _uiState.value = SequenceDeckState()
    }

    fun startPreview(fromId: String? = null) {
        _uiState.update { state ->
            if (state.items.isEmpty()) {
                return@update state.copy(noAvailableNotice = true)
            }
            val requested = fromId
                ?.let { id -> state.items.indexOfFirst { it.id == id && it.availability == SequenceAvailability.AVAILABLE } }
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

    fun startGuidedShare() {
        _uiState.update { state ->
            if (state.items.isEmpty()) {
                return@update state.copy(noAvailableNotice = true)
            }
            val first = state.firstAvailableIndex
            if (first < 0) {
                return@update state.copy(noAvailableNotice = true)
            }
            val preUnavailable = state.items
                .filter { it.availability == SequenceAvailability.UNAVAILABLE }
                .map { it.id }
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

    fun markChooserActive(active: Boolean) {
        _uiState.update { it.copy(chooserActive = active) }
    }

    fun markCurrentCompleteAndContinue() {
        _uiState.update { state ->
            val current = state.items.getOrNull(state.guidedShareIndex) ?: return@update state
            advanceGuidedShare(state.copy(completedIds = state.completedIds + current.id))
        }
    }

    fun shareCurrentAgain() {
        _uiState.update { it.copy(chooserActive = false) }
    }

    fun skipCurrentItem() {
        _uiState.update { state ->
            val current = state.items.getOrNull(state.guidedShareIndex) ?: return@update state
            advanceGuidedShare(state.copy(skippedIds = state.skippedIds + current.id))
        }
    }

    fun markCurrentUnavailable() {
        _uiState.update { state ->
            val current = state.items.getOrNull(state.guidedShareIndex) ?: return@update state
            advanceGuidedShare(state.copy(unavailableIds = state.unavailableIds + current.id))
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

    // --- Text Card Logic ---

    fun startEditTextCard(id: String?) {
        _uiState.update { state ->
            state.copy(
                mode = SequenceDeckMode.EDIT_TEXT_CARD,
                editingTextCardId = id
            )
        }
    }

    fun saveTextCard(id: String?, title: String, style: TextCardStyle): Boolean {
        val result = TextCardPolicy.validateTitle(title)
        if (result !is TextCardValidationResult.Valid) return false

        val current = _uiState.value
        if (id == null) {
            if (current.items.size >= MAX_ITEMS) return false
            if (current.textCardCount >= TextCardPolicy.MAX_DECK_TEXT_CARDS) return false
        }

        val newTitle = result.normalizedTitle
        var saved = false
        _uiState.update { state ->
            if (id == null) {
                if (state.items.size >= MAX_ITEMS) return@update state
                if (state.textCardCount >= TextCardPolicy.MAX_DECK_TEXT_CARDS) return@update state

                saved = true
                val newItem = SequenceTextCardItem(
                    id = UUID.randomUUID().toString(),
                    ordinal = 0,
                    title = newTitle,
                    style = style
                )
                val mut = state.items.toMutableList()
                mut.add(newItem)
                state.copy(
                    items = mut.recalculateOrdinals(),
                    mode = SequenceDeckMode.BOARD,
                    editingTextCardId = null
                )
            } else {
                saved = true
                val mut = state.items.toMutableList()
                val idx = mut.indexOfFirst { it.id == id }
                if (idx != -1) {
                    val existing = mut[idx] as SequenceTextCardItem
                    mut[idx] = existing.copy(title = newTitle, style = style)
                }
                state.copy(
                    items = mut.recalculateOrdinals(),
                    mode = SequenceDeckMode.BOARD,
                    editingTextCardId = null
                )
            }
        }
        return saved
    }

    fun exitEditTextCard() {
        _uiState.update { state ->
            state.copy(
                mode = SequenceDeckMode.BOARD,
                editingTextCardId = null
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
            SequenceDeckMode.EDIT_TEXT_CARD -> {
                exitEditTextCard()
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
            val id = items[i].id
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

    private fun RecentCreation.toMediaItem(index: Int) = SequenceMediaItem(
        id = id,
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

private fun List<SequenceDeckItem>.recalculateOrdinals(): List<SequenceDeckItem> {
    return this.mapIndexed { index, item ->
        when (item) {
            is SequenceMediaItem -> item.copy(ordinal = index)
            is SequenceTextCardItem -> item.copy(ordinal = index)
        }
    }
}
