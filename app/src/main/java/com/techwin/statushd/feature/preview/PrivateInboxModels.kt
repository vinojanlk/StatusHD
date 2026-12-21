package com.techwin.statushd.feature.preview

enum class PrivateInboxSort {
    NEWEST_FIRST,
    OLDEST_FIRST,
    MOST_MESSAGES,
    NAME_ASCENDING
}

enum class PrivateInboxTimeFilter {
    ALL_AVAILABLE,
    TODAY,
    LAST_24_HOURS
}

data class PrivateInboxConversation(
    val id: String,
    val source: MessageSource,
    val title: String,
    val latestPreview: String,
    val latestTimestampMs: Long,
    val messageCount: Int,
    val messages: List<PrivateMessagePreview>
)
