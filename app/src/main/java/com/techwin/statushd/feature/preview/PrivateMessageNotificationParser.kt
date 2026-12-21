package com.techwin.statushd.feature.preview

import android.app.Notification
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.util.Log

object PrivateMessageNotificationParser {

    const val PACKAGE_WHATSAPP = "com.whatsapp"
    const val PACKAGE_WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    private val SUMMARY_TEXT_REGEX = Regex("""(?i)^\d+\s+(new\s+)?messages?(?:\s+from\s+\d+\s+chats?)?$""")

    fun parse(sbn: StatusBarNotification?): List<PrivateMessagePreview> {
        if (sbn == null) return emptyList()

        val packageName = sbn.packageName ?: return emptyList()
        val source = resolveSource(packageName) ?: return emptyList()

        val notification = sbn.notification ?: return emptyList()
        val extras = notification.extras ?: Bundle()

        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0

        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            ?: if (rawTitle != null && rawTitle.contains(": ")) rawTitle.substringBefore(": ") else null

        val timestamp = if (sbn.postTime > 0L) sbn.postTime else System.currentTimeMillis()

        // Priority 1: MessagingStyle Extra Messages
        val messagingStylePreviews = extractMessagingStylePreviews(
            extras = extras,
            source = source,
            fallbackSender = rawTitle ?: "WhatsApp Contact",
            conversationTitle = conversationTitle,
            baseTimestamp = timestamp,
            packageName = packageName,
            sbnKey = sbn.key ?: "${packageName}_${sbn.id}"
        )
        if (messagingStylePreviews.isNotEmpty()) {
            return messagingStylePreviews
        }

        // Priority 2: Text Lines (e.g. InboxStyle / Multi-line extras)
        val linePreviews = extractTextLinesPreviews(
            extras = extras,
            source = source,
            sender = rawTitle ?: "WhatsApp Contact",
            conversationTitle = conversationTitle,
            timestamp = timestamp,
            packageName = packageName,
            sbnKey = sbn.key ?: "${packageName}_${sbn.id}"
        )
        if (linePreviews.isNotEmpty()) {
            return linePreviews
        }

        // Priority 3 & 4: Big Text / Extra Text
        val rawText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

        val isSummaryText = rawText != null && SUMMARY_TEXT_REGEX.matches(rawText.trim())

        if (isGroupSummary || isSummaryText) {
            // Summary notification without message details -> ignore or let child notifications populate
            return emptyList()
        }

        val sender = PrivateMessagePreview.sanitizeText(
            rawTitle ?: "WhatsApp Contact",
            PrivateMessagePreview.MAX_SENDER_LENGTH
        )
        val message = PrivateMessagePreview.sanitizeText(
            if (rawText.isNullOrBlank()) "Message content unavailable from notification." else rawText,
            PrivateMessagePreview.MAX_MESSAGE_LENGTH
        )

        val key = sbn.key ?: "${packageName}_${sbn.id}"
        val stableId = generateStableId(packageName, key, sender, message, timestamp)

        return listOf(
            PrivateMessagePreview(
                id = stableId,
                source = source,
                sender = sender.ifBlank { "WhatsApp User" },
                conversationTitle = conversationTitle,
                message = message,
                receivedAtMs = timestamp
            )
        )
    }

    fun resolveSource(packageName: String): MessageSource? {
        return when (packageName) {
            PACKAGE_WHATSAPP -> MessageSource.WHATSAPP
            PACKAGE_WHATSAPP_BUSINESS -> MessageSource.WHATSAPP_BUSINESS
            else -> null
        }
    }

    private fun extractMessagingStylePreviews(
        extras: Bundle,
        source: MessageSource,
        fallbackSender: String,
        conversationTitle: String?,
        baseTimestamp: Long,
        packageName: String,
        sbnKey: String
    ): List<PrivateMessagePreview> {
        val result = mutableListOf<PrivateMessagePreview>()
        try {
            val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            if (messages != null && messages.isNotEmpty()) {
                for ((idx, msgObj) in messages.withIndex()) {
                    if (msgObj is Bundle) {
                        val text = msgObj.getCharSequence("text")?.toString()?.trim()
                        val msgSender = msgObj.getCharSequence("sender")?.toString()?.trim()
                            ?: fallbackSender
                        val msgTime = msgObj.getLong("time", baseTimestamp)

                        if (!text.isNullOrBlank() && !SUMMARY_TEXT_REGEX.matches(text)) {
                            val sanitizedSender = PrivateMessagePreview.sanitizeText(
                                msgSender,
                                PrivateMessagePreview.MAX_SENDER_LENGTH
                            )
                            val sanitizedMsg = PrivateMessagePreview.sanitizeText(
                                text,
                                PrivateMessagePreview.MAX_MESSAGE_LENGTH
                            )
                            val id = generateStableId(packageName, sbnKey, sanitizedSender, sanitizedMsg, msgTime + idx)

                            result.add(
                                PrivateMessagePreview(
                                    id = id,
                                    source = source,
                                    sender = sanitizedSender.ifBlank { "WhatsApp User" },
                                    conversationTitle = conversationTitle,
                                    message = sanitizedMsg,
                                    receivedAtMs = if (msgTime > 0L) msgTime else baseTimestamp
                                )
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.d("MsgNotificationParser", "MessagingStyle parsing skipped", e)
        }
        return result
    }

    private fun extractTextLinesPreviews(
        extras: Bundle,
        source: MessageSource,
        sender: String,
        conversationTitle: String?,
        timestamp: Long,
        packageName: String,
        sbnKey: String
    ): List<PrivateMessagePreview> {
        val result = mutableListOf<PrivateMessagePreview>()
        try {
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            if (lines != null && lines.isNotEmpty()) {
                for ((idx, line) in lines.withIndex()) {
                    val lineText = line?.toString()?.trim()
                    if (!lineText.isNullOrBlank() && !SUMMARY_TEXT_REGEX.matches(lineText)) {
                        val sanitizedMsg = PrivateMessagePreview.sanitizeText(
                            lineText,
                            PrivateMessagePreview.MAX_MESSAGE_LENGTH
                        )
                        val id = generateStableId(packageName, sbnKey, sender, sanitizedMsg, timestamp + idx)
                        result.add(
                            PrivateMessagePreview(
                                id = id,
                                source = source,
                                sender = PrivateMessagePreview.sanitizeText(sender, PrivateMessagePreview.MAX_SENDER_LENGTH),
                                conversationTitle = conversationTitle,
                                message = sanitizedMsg,
                                receivedAtMs = timestamp
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.d("MsgNotificationParser", "TextLines parsing skipped", e)
        }
        return result
    }

    private fun generateStableId(
        packageName: String,
        key: String,
        sender: String,
        message: String,
        timestampMs: Long
    ): String {
        val raw = "$packageName|$key|$sender|$message|${timestampMs / 5000L}"
        return raw.hashCode().toString()
    }
}
