package com.techwin.statushd.feature.recent

object RecentSelectionPolicy {
    fun toggleSelection(
        selectedIds: Set<String>,
        itemId: String
    ): Set<String> {
        return if (selectedIds.contains(itemId)) {
            selectedIds - itemId
        } else {
            selectedIds + itemId
        }
    }

    fun selectAllAvailable(
        visibleItems: List<RecentCreation>
    ): Set<String> {
        return visibleItems
            .filter { isShareableCandidate(it) }
            .map { it.id }
            .toSet()
    }

    fun resolveShareableItems(
        visibleItems: List<RecentCreation>,
        selectedIds: Set<String>
    ): List<RecentCreation> {
        if (selectedIds.isEmpty()) return emptyList()
        return visibleItems
            .filter { item ->
                selectedIds.contains(item.id) && isShareableCandidate(item)
            }
            .distinctBy { it.outputUri }
    }

    private fun isShareableCandidate(item: RecentCreation): Boolean {
        if (item.id.isBlank()) return false
        if (item.availability != RecentCreationAvailability.AVAILABLE) return false
        val trimmedUri = item.outputUri.trim()
        return trimmedUri.startsWith("content://", ignoreCase = true) &&
            trimmedUri.length > "content://".length
    }
}
