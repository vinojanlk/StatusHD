package com.techwin.statushd.feature.preview

enum class MessageSource {
    WHATSAPP,
    WHATSAPP_BUSINESS
}

data class PrivateMessagePreview(
    val id: String,
    val source: MessageSource,
    val sender: String,
    val conversationTitle: String?,
    val message: String,
    val receivedAtMs: Long
) {
    companion object {
        const val MAX_SENDER_LENGTH = 100
        const val MAX_MESSAGE_LENGTH = 500

        fun sanitizeText(input: String?, maxLength: Int): String {
            if (input.isNullOrBlank()) return ""
            val trimmed = input.trim()
            return if (trimmed.length > maxLength) {
                trimmed.substring(0, maxLength)
            } else {
                trimmed
            }
        }
    }
}

data class ConversationGroup(
    val conversationKey: String,
    val source: MessageSource,
    val sender: String,
    val conversationTitle: String?,
    val latestTimestampMs: Long,
    val messages: List<PrivateMessagePreview>
)
