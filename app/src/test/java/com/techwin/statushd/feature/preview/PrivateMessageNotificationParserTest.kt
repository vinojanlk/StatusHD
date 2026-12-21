package com.techwin.statushd.feature.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateMessageNotificationParserTest {

    @Test
    fun packageFilteringAcceptsOnlyWhatsAppAndBusiness() {
        assertEquals(MessageSource.WHATSAPP, PrivateMessageNotificationParser.resolveSource("com.whatsapp"))
        assertEquals(MessageSource.WHATSAPP_BUSINESS, PrivateMessageNotificationParser.resolveSource("com.whatsapp.w4b"))
        assertNull(PrivateMessageNotificationParser.resolveSource("com.other.messaging"))
        assertNull(PrivateMessageNotificationParser.resolveSource("com.facebook.katana"))
        assertNull(PrivateMessageNotificationParser.resolveSource("com.banking.app"))
    }

    @Test
    fun textSanitizationClampsLengthAndTrims() {
        val longText = "A".repeat(600)
        val sanitizedMsg = PrivateMessagePreview.sanitizeText(longText, PrivateMessagePreview.MAX_MESSAGE_LENGTH)
        assertEquals(500, sanitizedMsg.length)

        val spacedText = "   Hello from WhatsApp   "
        val sanitizedSender = PrivateMessagePreview.sanitizeText(spacedText, PrivateMessagePreview.MAX_SENDER_LENGTH)
        assertEquals("Hello from WhatsApp", sanitizedSender)

        assertEquals("", PrivateMessagePreview.sanitizeText(null, 100))
        assertEquals("", PrivateMessagePreview.sanitizeText("   ", 100))
    }

    @Test
    fun parseReturnsEmptyListForNullNotification() {
        val result = PrivateMessageNotificationParser.parse(null)
        assertTrue(result.isEmpty())
    }

    @Test
    fun groupSummaryRegexMatchesGenericSummaryStrings() {
        val regex = Regex("""(?i)^\d+\s+(new\s+)?messages?(?:\s+from\s+\d+\s+chats?)?$""")
        assertTrue(regex.matches("2 new messages from 2 chats"))
        assertTrue(regex.matches("5 new messages"))
        assertTrue(regex.matches("1 message from 1 chat"))
    }
}
