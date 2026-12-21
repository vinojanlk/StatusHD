package com.techwin.statushd.feature.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class PrivateInboxPolicyTest {

    private val now = System.currentTimeMillis()
    private val zoneId = ZoneId.systemDefault()

    @Test
    fun groupingSeparatesWhatsAppAndBusinessEvenWithIdenticalNames() {
        val msgWa = PrivateMessagePreview("1", MessageSource.WHATSAPP, "Alice", null, "WA Msg", now)
        val msgWb = PrivateMessagePreview("2", MessageSource.WHATSAPP_BUSINESS, "Alice", null, "WB Msg", now)

        val conversations = PrivateInboxPolicy.groupIntoConversations(listOf(msgWa, msgWb))
        assertEquals(2, conversations.size)
        assertTrue(conversations.any { it.source == MessageSource.WHATSAPP && it.title == "Alice" })
        assertTrue(conversations.any { it.source == MessageSource.WHATSAPP_BUSINESS && it.title == "Alice" })
    }

    @Test
    fun newestFirstSortingOrdersByLatestTimestampDescending() {
        val c1 = PrivateInboxConversation("c1", MessageSource.WHATSAPP, "Alice", "Preview 1", now - 10000L, 1, emptyList())
        val c2 = PrivateInboxConversation("c2", MessageSource.WHATSAPP, "Bob", "Preview 2", now - 2000L, 1, emptyList())

        val sorted = PrivateInboxPolicy.sortConversations(listOf(c1, c2), PrivateInboxSort.NEWEST_FIRST)
        assertEquals("c2", sorted[0].id)
        assertEquals("c1", sorted[1].id)
    }

    @Test
    fun oldestFirstSortingOrdersByLatestTimestampAscending() {
        val c1 = PrivateInboxConversation("c1", MessageSource.WHATSAPP, "Alice", "Preview 1", now - 10000L, 1, emptyList())
        val c2 = PrivateInboxConversation("c2", MessageSource.WHATSAPP, "Bob", "Preview 2", now - 2000L, 1, emptyList())

        val sorted = PrivateInboxPolicy.sortConversations(listOf(c1, c2), PrivateInboxSort.OLDEST_FIRST)
        assertEquals("c1", sorted[0].id)
        assertEquals("c2", sorted[1].id)
    }

    @Test
    fun mostMessagesSortingOrdersByMessageCountDescending() {
        val c1 = PrivateInboxConversation("c1", MessageSource.WHATSAPP, "Alice", "Preview 1", now, 2, emptyList())
        val c2 = PrivateInboxConversation("c2", MessageSource.WHATSAPP, "Bob", "Preview 2", now, 5, emptyList())

        val sorted = PrivateInboxPolicy.sortConversations(listOf(c1, c2), PrivateInboxSort.MOST_MESSAGES)
        assertEquals("c2", sorted[0].id)
        assertEquals("c1", sorted[1].id)
    }

    @Test
    fun nameAscendingSortingOrdersAlphabetically() {
        val c1 = PrivateInboxConversation("c1", MessageSource.WHATSAPP, "Charlie", "Preview 1", now, 1, emptyList())
        val c2 = PrivateInboxConversation("c2", MessageSource.WHATSAPP, "Alice", "Preview 2", now, 1, emptyList())

        val sorted = PrivateInboxPolicy.sortConversations(listOf(c1, c2), PrivateInboxSort.NAME_ASCENDING)
        assertEquals("Alice", sorted[0].title)
        assertEquals("Charlie", sorted[1].title)
    }

    @Test
    fun searchFiltersByTitleSenderOrMessageText() {
        val msg1 = PrivateMessagePreview("m1", MessageSource.WHATSAPP, "Alice", null, "Secret code 123", now)
        val conv1 = PrivateInboxConversation("c1", MessageSource.WHATSAPP, "Alice", "Secret code 123", now, 1, listOf(msg1))

        val msg2 = PrivateMessagePreview("m2", MessageSource.WHATSAPP, "Bob", null, "Hello world", now)
        val conv2 = PrivateInboxConversation("c2", MessageSource.WHATSAPP, "Bob", "Hello world", now, 1, listOf(msg2))

        val results = PrivateInboxPolicy.filterBySearch(listOf(conv1, conv2), "code")
        assertEquals(1, results.size)
        assertEquals("c1", results[0].id)
    }

    @Test
    fun sourceFilteringSplitsWhatsAppVsBusiness() {
        val msgWa = PrivateMessagePreview("1", MessageSource.WHATSAPP, "Alice", null, "WA Msg", now)
        val msgWb = PrivateMessagePreview("2", MessageSource.WHATSAPP_BUSINESS, "Store", null, "WB Msg", now)

        val waOnly = PrivateInboxPolicy.filterBySource(listOf(msgWa, msgWb), MessageSourceFilter.WHATSAPP)
        assertEquals(1, waOnly.size)
        assertEquals(MessageSource.WHATSAPP, waOnly[0].source)

        val wbOnly = PrivateInboxPolicy.filterBySource(listOf(msgWa, msgWb), MessageSourceFilter.WHATSAPP_BUSINESS)
        assertEquals(1, wbOnly.size)
        assertEquals(MessageSource.WHATSAPP_BUSINESS, wbOnly[0].source)
    }

    @Test
    fun todayTimeFilterKeepsOnlyMessagesFromToday() {
        val msgToday = PrivateMessagePreview("1", MessageSource.WHATSAPP, "Alice", null, "Today Msg", now - 1000L)
        val msgYesterday = PrivateMessagePreview("2", MessageSource.WHATSAPP, "Bob", null, "Old Msg", now - (48 * 60 * 60 * 1000L))

        val result = PrivateInboxPolicy.filterByTime(listOf(msgToday, msgYesterday), PrivateInboxTimeFilter.TODAY, now, zoneId)
        assertEquals(1, result.size)
        assertEquals("1", result[0].id)
    }

    @Test
    fun last24HoursFilterKeepsOnlyRecent24h() {
        val msgRecent = PrivateMessagePreview("1", MessageSource.WHATSAPP, "Alice", null, "Recent", now - (2 * 60 * 60 * 1000L))
        val msgOld = PrivateMessagePreview("2", MessageSource.WHATSAPP, "Bob", null, "Old", now - (26 * 60 * 60 * 1000L))

        val result = PrivateInboxPolicy.filterByTime(listOf(msgRecent, msgOld), PrivateInboxTimeFilter.LAST_24_HOURS, now, zoneId)
        assertEquals(1, result.size)
        assertEquals("1", result[0].id)
    }

    @Test
    fun emptyInputReturnsEmptyOutput() {
        val conversations = PrivateInboxPolicy.processInbox(emptyList())
        assertTrue(conversations.isEmpty())
    }
}
