package com.techwin.statushd.feature.preview

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PrivateMessagePreviewStoreTest {

    private val now = System.currentTimeMillis()

    @Before
    fun setUp() {
        PrivateMessagePreviewStore.clearPreviews()
    }

    @Test
    fun addAndRetrieveMessagesInStore(): Unit = runBlocking {
        val msg1 = PrivateMessagePreview(
            id = "msg1",
            source = MessageSource.WHATSAPP,
            sender = "Alice",
            conversationTitle = null,
            message = "Hello from Alice",
            receivedAtMs = now - 10000L
        )
        val msg2 = PrivateMessagePreview(
            id = "msg2",
            source = MessageSource.WHATSAPP_BUSINESS,
            sender = "Store Manager",
            conversationTitle = null,
            message = "Your order is ready",
            receivedAtMs = now - 5000L
        )

        PrivateMessagePreviewStore.addOrUpdatePreview(msg1)
        PrivateMessagePreviewStore.addOrUpdatePreview(msg2)

        val list = PrivateMessagePreviewStore.messages.first()
        assertEquals(2, list.size)
        assertEquals("msg2", list[0].id) // Newest first
    }

    @Test
    fun conversationGroupingGroupsBySenderAndSource(): Unit = runBlocking {
        val msg1 = PrivateMessagePreview(
            id = "msg1",
            source = MessageSource.WHATSAPP,
            sender = "Alice",
            conversationTitle = null,
            message = "First message",
            receivedAtMs = now - 10000L
        )
        val msg2 = PrivateMessagePreview(
            id = "msg2",
            source = MessageSource.WHATSAPP,
            sender = "Alice",
            conversationTitle = null,
            message = "Second message",
            receivedAtMs = now - 5000L
        )

        PrivateMessagePreviewStore.addOrUpdatePreview(msg1)
        PrivateMessagePreviewStore.addOrUpdatePreview(msg2)

        val groups = PrivateMessagePreviewStore.getGroupedConversations()
        assertEquals(1, groups.size)
        assertEquals("Alice", groups[0].sender)
        assertEquals(2, groups[0].messages.size)
        assertEquals("First message", groups[0].messages[0].message) // Chronological inside group
        assertEquals("Second message", groups[0].messages[1].message)
    }

    @Test
    fun clearPreviewsEmptiesStoreAndResetState(): Unit = runBlocking {
        val msg1 = PrivateMessagePreview(
            id = "msg1",
            source = MessageSource.WHATSAPP,
            sender = "Alice",
            conversationTitle = null,
            message = "Test message",
            receivedAtMs = now - 1000L
        )
        PrivateMessagePreviewStore.addOrUpdatePreview(msg1)
        assertEquals(1, PrivateMessagePreviewStore.messages.first().size)

        PrivateMessagePreviewStore.clearPreviews()
        assertTrue(PrivateMessagePreviewStore.messages.first().isEmpty())
    }

    @Test
    fun permissionRevocationClearsAllStoredPreviews(): Unit = runBlocking {
        val msg1 = PrivateMessagePreview(
            id = "msg1",
            source = MessageSource.WHATSAPP,
            sender = "Alice",
            conversationTitle = null,
            message = "Test message",
            receivedAtMs = now - 1000L
        )
        PrivateMessagePreviewStore.addOrUpdatePreview(msg1)

        PrivateMessagePreviewStore.onPermissionRevoked()
        assertTrue(PrivateMessagePreviewStore.messages.first().isEmpty())
    }

    @Test
    fun maxCapacityClampsTo100Messages(): Unit = runBlocking {
        for (i in 1..120) {
            val msg = PrivateMessagePreview(
                id = "id_$i",
                source = MessageSource.WHATSAPP,
                sender = "Sender",
                conversationTitle = null,
                message = "Message $i",
                receivedAtMs = now - (120 - i) * 1000L
            )
            PrivateMessagePreviewStore.addOrUpdatePreview(msg)
        }

        val list = PrivateMessagePreviewStore.messages.first()
        assertEquals(100, list.size)
        assertEquals("id_120", list.first().id)
    }
}
