package com.techwin.statushd

object BatchSharePolicy {

    fun extractShareableOutputUris(snapshot: BatchPhotoQueueSnapshot?): List<String> {
        if (snapshot == null) return emptyList()
        return extractShareableOutputUris(snapshot.items)
    }

    fun extractShareableOutputUris(items: List<BatchPhotoItem>): List<String> {
        if (items.isEmpty()) return emptyList()

        val sourceIdentifiers = HashSet<String>(items.size)
        for (item in items) {
            val trimmedSource = item.sourceIdentifier.trim()
            if (trimmedSource.isNotEmpty()) {
                sourceIdentifiers.add(trimmedSource)
            }
        }

        val uniqueOutputs = LinkedHashSet<String>()
        for (item in items) {
            val doneStatus = item.status as? BatchItemStatus.Done ?: continue
            val sanitized = sanitizeOutputUri(
                candidateOutput = doneStatus.outputData.outputIdentifier,
                sourceIdentifiers = sourceIdentifiers
            ) ?: continue
            uniqueOutputs.add(sanitized)
        }
        return uniqueOutputs.toList()
    }

    fun canShareBatch(snapshot: BatchPhotoQueueSnapshot?): Boolean {
        return snapshot?.state == BatchState.Finished &&
            extractShareableOutputUris(snapshot).isNotEmpty()
    }

    internal fun sanitizeOutputUri(
        candidateOutput: String?,
        sourceIdentifiers: Set<String> = emptySet()
    ): String? {
        val trimmed = candidateOutput?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (!trimmed.startsWith("content://", ignoreCase = true)) return null
        if (trimmed in sourceIdentifiers) return null
        return trimmed
    }
}
