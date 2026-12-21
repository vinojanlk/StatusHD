package com.techwin.statushd.feature.preview

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

object PrivateMessagePreviewStore {

    const val MAX_MESSAGES = 100
    const val MAX_RETENTION_MS = 24 * 60 * 60 * 1000L // 24 hours

    private val messagesMap = ConcurrentHashMap<String, PrivateMessagePreview>()
    private val _messages = MutableStateFlow<List<PrivateMessagePreview>>(emptyList())
    val messages: StateFlow<List<PrivateMessagePreview>> = _messages.asStateFlow()

    fun addOrUpdatePreview(preview: PrivateMessagePreview) {
        val now = System.currentTimeMillis()
        messagesMap[preview.id] = preview

        cleanExpiredAndEnforceLimit(now)
        publishList()
    }

    fun clearPreviews() {
        messagesMap.clear()
        _messages.value = emptyList()
    }

    fun onPermissionRevoked() {
        clearPreviews()
    }

    fun getGroupedConversations(
        filterSource: MessageSource? = null
    ): List<ConversationGroup> {
        val currentList = _messages.value.filter { preview ->
            filterSource == null || preview.source == filterSource
        }

        val groupedMap = currentList.groupBy { preview ->
            "${preview.source.name}_${preview.sender}"
        }

        val result = groupedMap.map { (key, list) ->
            val sortedList = list.sortedBy { it.receivedAtMs }
            val latest = sortedList.last()
            ConversationGroup(
                conversationKey = key,
                source = latest.source,
                sender = latest.sender,
                conversationTitle = latest.conversationTitle,
                latestTimestampMs = latest.receivedAtMs,
                messages = sortedList
            )
        }

        return result.sortedByDescending { it.latestTimestampMs }
    }

    private fun cleanExpiredAndEnforceLimit(nowMs: Long) {
        val cutoff = nowMs - MAX_RETENTION_MS
        if (cutoff > 0L) {
            messagesMap.entries.removeIf { (_, msg) ->
                msg.receivedAtMs in 1 until cutoff
            }
        }

        if (messagesMap.size > MAX_MESSAGES) {
            val sorted = messagesMap.values.sortedBy { it.receivedAtMs }
            val itemsToRemove = sorted.take(messagesMap.size - MAX_MESSAGES)
            itemsToRemove.forEach { messagesMap.remove(it.id) }
        }
    }

    private fun publishList() {
        val sortedList = messagesMap.values.sortedByDescending { it.receivedAtMs }
        _messages.value = sortedList
    }
}
