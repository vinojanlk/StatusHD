package com.techwin.statushd.feature.recent

object RecentCreationsPolicy {
    const val MAX_ENTRIES = 75

    fun isValid(creation: RecentCreation): Boolean {
        if (creation.outputUri.isBlank()) return false
        if (creation.id.isBlank()) return false
        return true
    }

    fun addEntries(
        currentList: List<RecentCreation>,
        newEntries: List<RecentCreation>
    ): List<RecentCreation> {
        val validNew = newEntries.filter { isValid(it) }
        if (validNew.isEmpty()) return currentList

        val map = LinkedHashMap<String, RecentCreation>()
        for (item in currentList) {
            map[item.outputUri] = item
        }
        for (item in validNew) {
            map[item.outputUri] = item
        }

        return map.values
            .sortedWith(
                compareByDescending<RecentCreation> { it.createdAtEpochMs }
                    .thenBy { it.videoPartIndex ?: 0 }
                    .thenByDescending { it.id }
            )
            .take(MAX_ENTRIES)
    }

    fun removeEntry(currentList: List<RecentCreation>, id: String): List<RecentCreation> {
        return currentList.filterNot { it.id == id }
    }

    enum class Filter {
        ALL,
        PHOTOS,
        VIDEOS
    }

    fun filterEntries(list: List<RecentCreation>, filter: Filter): List<RecentCreation> {
        return when (filter) {
            Filter.ALL -> list
            Filter.PHOTOS -> list.filter { it.mediaType == RecentCreationMediaType.PHOTO }
            Filter.VIDEOS -> list.filter { it.mediaType == RecentCreationMediaType.VIDEO }
        }
    }
}
