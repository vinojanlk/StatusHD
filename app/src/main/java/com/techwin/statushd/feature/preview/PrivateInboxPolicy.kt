package com.techwin.statushd.feature.preview

import java.text.Collator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

object PrivateInboxPolicy {

    fun processInbox(
        rawMessages: List<PrivateMessagePreview>,
        timeFilter: PrivateInboxTimeFilter = PrivateInboxTimeFilter.ALL_AVAILABLE,
        sourceFilter: MessageSourceFilter = MessageSourceFilter.ALL,
        searchQuery: String = "",
        sortOrder: PrivateInboxSort = PrivateInboxSort.NEWEST_FIRST,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<PrivateInboxConversation> {
        // 1. Time Filter
        val timeFiltered = filterByTime(rawMessages, timeFilter, nowMs, zoneId)

        // 2. Source Filter
        val sourceFiltered = filterBySource(timeFiltered, sourceFilter)

        // 3. Conversation Grouping
        val conversations = groupIntoConversations(sourceFiltered)

        // 4. Search Filter
        val searchFiltered = filterBySearch(conversations, searchQuery)

        // 5. Sorting
        return sortConversations(searchFiltered, sortOrder)
    }

    fun filterByTime(
        messages: List<PrivateMessagePreview>,
        timeFilter: PrivateInboxTimeFilter,
        nowMs: Long,
        zoneId: ZoneId
    ): List<PrivateMessagePreview> {
        return when (timeFilter) {
            PrivateInboxTimeFilter.ALL_AVAILABLE -> messages
            PrivateInboxTimeFilter.TODAY -> {
                val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone(zoneId))
                cal.timeInMillis = nowMs
                cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
                cal.set(java.util.Calendar.MINUTE, 0)
                cal.set(java.util.Calendar.SECOND, 0)
                cal.set(java.util.Calendar.MILLISECOND, 0)
                val todayStartMs = cal.timeInMillis
                messages.filter { it.receivedAtMs >= todayStartMs }
            }
            PrivateInboxTimeFilter.LAST_24_HOURS -> {
                val cutoff = nowMs - (24 * 60 * 60 * 1000L)
                messages.filter { it.receivedAtMs >= cutoff }
            }
        }
    }

    fun filterBySource(
        messages: List<PrivateMessagePreview>,
        sourceFilter: MessageSourceFilter
    ): List<PrivateMessagePreview> {
        return when (sourceFilter) {
            MessageSourceFilter.ALL -> messages
            MessageSourceFilter.WHATSAPP -> messages.filter { it.source == MessageSource.WHATSAPP }
            MessageSourceFilter.WHATSAPP_BUSINESS -> messages.filter { it.source == MessageSource.WHATSAPP_BUSINESS }
        }
    }

    fun groupIntoConversations(
        messages: List<PrivateMessagePreview>
    ): List<PrivateInboxConversation> {
        if (messages.isEmpty()) return emptyList()

        val grouped = messages.groupBy { preview ->
            val titleKey = (preview.conversationTitle ?: preview.sender).trim()
            "${preview.source.name}_$titleKey"
        }

        return grouped.map { (key, msgList) ->
            val sortedMsgs = msgList.sortedBy { it.receivedAtMs }
            val latest = sortedMsgs.last()
            val displayTitle = (latest.conversationTitle ?: latest.sender).ifBlank { "WhatsApp User" }

            PrivateInboxConversation(
                id = key,
                source = latest.source,
                title = displayTitle,
                latestPreview = latest.message,
                latestTimestampMs = latest.receivedAtMs,
                messageCount = sortedMsgs.size,
                messages = sortedMsgs
            )
        }
    }

    fun filterBySearch(
        conversations: List<PrivateInboxConversation>,
        query: String
    ): List<PrivateInboxConversation> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return conversations

        return conversations.filter { conv ->
            conv.title.contains(trimmed, ignoreCase = true) ||
                conv.messages.any { msg ->
                    msg.sender.contains(trimmed, ignoreCase = true) ||
                        msg.message.contains(trimmed, ignoreCase = true)
                }
        }
    }

    fun sortConversations(
        conversations: List<PrivateInboxConversation>,
        sortOrder: PrivateInboxSort
    ): List<PrivateInboxConversation> {
        if (conversations.size <= 1) return conversations

        val collator = Collator.getInstance(Locale.getDefault())

        return when (sortOrder) {
            PrivateInboxSort.NEWEST_FIRST -> conversations.sortedWith(
                compareByDescending<PrivateInboxConversation> { it.latestTimestampMs }
                    .thenBy { it.title }
            )
            PrivateInboxSort.OLDEST_FIRST -> conversations.sortedWith(
                compareBy<PrivateInboxConversation> { it.latestTimestampMs }
                    .thenBy { it.title }
            )
            PrivateInboxSort.MOST_MESSAGES -> conversations.sortedWith(
                compareByDescending<PrivateInboxConversation> { it.messageCount }
                    .thenByDescending { it.latestTimestampMs }
            )
            PrivateInboxSort.NAME_ASCENDING -> conversations.sortedWith { c1, c2 ->
                val nameComp = collator.compare(c1.title, c2.title)
                if (nameComp != 0) nameComp else c2.latestTimestampMs.compareTo(c1.latestTimestampMs)
            }
        }
    }
}
