package com.techwin.statushd.feature.status

import android.content.Context
import android.content.ContextWrapper
import android.provider.DocumentsContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class StatusFolderRepositoryTest {

    private val dummyContext: Context = ContextWrapper(null)
    private val noOpTreeSource = object : StatusTreeSource {
        override fun getRootDisplayName(treeUri: android.net.Uri, rootDocumentId: String): String? = null
        override fun listChildren(treeUri: android.net.Uri, parentDocumentId: String): List<TreeChildEntry> = emptyList()
        override fun readHeader(itemUri: android.net.Uri): Pair<ByteArray, Int>? = null
        override fun extractVideoMetadata(itemUri: android.net.Uri): VideoMetadata? = null
    }

    private fun dir(id: String, name: String) = TreeChildEntry(
        documentId = id,
        displayName = name,
        mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
        size = null,
        lastModified = 0L
    )

    private fun file(
        id: String,
        name: String,
        mime: String,
        size: Long? = 1024L,
        modified: Long = 1000L
    ) = TreeChildEntry(
        documentId = id,
        displayName = name,
        mimeType = mime,
        size = size,
        lastModified = modified
    )

    @Test
    fun directStatusesSelectionEnumeratesMedia() {
        val rootId = "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
        val children = mapOf(
            rootId to listOf(
                file("doc1", "IMG_1.jpg", "image/jpeg", 2048L, 2000L),
                file("doc2", "VID_1.mp4", "video/mp4", 4096L, 3000L),
                file("doc3", ".nomedia", "application/octet-stream", 0L, 1000L)
            )
        )

        val repo = StatusFolderRepository(context = dummyContext, treeSource = noOpTreeSource)
        val items = repo.scanStatusFolder(
            rootDocumentId = rootId,
            rootDisplayName = ".Statuses",
            listChildren = { children[it].orEmpty() },
            readHeader = { null },
            extractVideoMetadata = { if (it == "doc2") VideoMetadata(15_000L, 1080, 1920) else null }
        )

        assertEquals(2, items.size)
        assertEquals("doc2", items[0].documentId)
        assertEquals(StatusMediaType.VIDEO, items[0].mediaType)
        assertEquals(15_000L, items[0].durationMs)
        assertEquals("doc1", items[1].documentId)
        assertEquals(StatusMediaType.PHOTO, items[1].mediaType)
    }

    @Test
    fun androidMediaParentSelectionDiscoversWhatsAppAndBusinessAndSkipsUnrelated() {
        val rootId = "primary:Android/media"
        val waStatuses = "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
        val w4bStatuses = "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
        val queried = mutableListOf<String>()

        val children = mapOf(
            rootId to listOf(
                dir("primary:Android/media/com.whatsapp", "com.whatsapp"),
                dir("primary:Android/media/com.whatsapp.w4b", "com.whatsapp.w4b"),
                dir("primary:Android/media/com.unrelated.app", "com.unrelated.app")
            ),
            "primary:Android/media/com.whatsapp" to listOf(
                dir("primary:Android/media/com.whatsapp/WhatsApp", "WhatsApp")
            ),
            "primary:Android/media/com.whatsapp/WhatsApp" to listOf(
                dir("primary:Android/media/com.whatsapp/WhatsApp/Media", "Media")
            ),
            "primary:Android/media/com.whatsapp/WhatsApp/Media" to listOf(
                dir(waStatuses, ".Statuses")
            ),
            waStatuses to listOf(
                file("wa1", "wa_photo.jpg", "image/jpeg", 1024L, 1000L)
            ),
            "primary:Android/media/com.whatsapp.w4b" to listOf(
                dir("primary:Android/media/com.whatsapp.w4b/WhatsApp Business", "WhatsApp Business")
            ),
            "primary:Android/media/com.whatsapp.w4b/WhatsApp Business" to listOf(
                dir("primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media", "Media")
            ),
            "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media" to listOf(
                dir(w4bStatuses, ".Statuses")
            ),
            w4bStatuses to listOf(
                file("w4b1", "biz_video.mp4", "video/mp4", 2048L, 2000L)
            )
        )

        val repo = StatusFolderRepository(context = dummyContext, treeSource = noOpTreeSource)
        val items = repo.scanStatusFolder(
            rootDocumentId = rootId,
            rootDisplayName = "media",
            listChildren = { parent ->
                queried.add(parent)
                children[parent].orEmpty()
            },
            readHeader = { null },
            extractVideoMetadata = { null }
        )

        assertEquals(2, items.size)
        assertEquals("w4b1", items[0].documentId)
        assertEquals("wa1", items[1].documentId)
        assertFalse(queried.contains("primary:Android/media/com.unrelated.app"))
    }

    @Test
    fun missingOrEmptyDirectoriesReturnEmptySafely() {
        val repo = StatusFolderRepository(context = dummyContext, treeSource = noOpTreeSource)
        val missing = repo.scanStatusFolder(
            rootDocumentId = "primary:Android/media",
            rootDisplayName = "media",
            listChildren = { emptyList() },
            readHeader = { null },
            extractVideoMetadata = { null }
        )
        assertTrue(missing.isEmpty())

        val emptyStatuses = repo.scanStatusFolder(
            rootDocumentId = "primary:.../WhatsApp/Media/.Statuses",
            rootDisplayName = ".Statuses",
            listChildren = { emptyList() },
            readHeader = { null },
            extractVideoMetadata = { null }
        )
        assertTrue(emptyStatuses.isEmpty())
    }

    @Test
    fun nullableSizeGenericMimeAndVideoMetadataFailureAreHandledGracefully() {
        val rootId = "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
        val children = mapOf(
            rootId to listOf(
                file("nullSizeImg", "status1.heic", "application/octet-stream", size = null, modified = 4000L),
                file("genericVid", "status2.mp4", "", size = 5000L, modified = 3000L),
                file("webpImg", "status3.webp", "application/octet-stream", size = 1200L, modified = 2000L),
                file("zeroByte", "empty.jpg", "image/jpeg", size = 0L, modified = 1000L)
            )
        )

        val repo = StatusFolderRepository(context = dummyContext, treeSource = noOpTreeSource)
        val items = repo.scanStatusFolder(
            rootDocumentId = rootId,
            rootDisplayName = ".Statuses",
            listChildren = { children[it].orEmpty() },
            readHeader = { null },
            extractVideoMetadata = { null } // Simulates MediaMetadataRetriever failure
        )

        assertEquals(3, items.size)
        assertEquals("nullSizeImg", items[0].documentId)
        assertEquals("image/heic", items[0].mimeType)
        assertEquals(StatusMediaType.PHOTO, items[0].mediaType)
        assertEquals(0L, items[0].size)

        assertEquals("genericVid", items[1].documentId)
        assertEquals("video/mp4", items[1].mimeType)
        assertEquals(StatusMediaType.VIDEO, items[1].mediaType)
        assertEquals(0L, items[1].durationMs)

        assertEquals("webpImg", items[2].documentId)
        assertEquals("image/webp", items[2].mimeType)
    }

    @Test
    fun heicHeaderIsDetectedAsPhotoNotMp4Video() {
        val heicHeader = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'h'.code.toByte(), 'e'.code.toByte(), 'i'.code.toByte(), 'c'.code.toByte()
        )
        assertTrue(StatusSignatureValidator.isHeic(heicHeader, heicHeader.size))
        assertEquals(StatusMediaType.PHOTO, StatusSignatureValidator.validateStreamHeader(ByteArrayInputStream(heicHeader)))
        assertEquals("image/heic", StatusSignatureValidator.detectMimeType(heicHeader, heicHeader.size))
    }

    @Test
    fun initialStatusFolderUriHintHandlesLowApiLevelsSafely() {
        assertNull(SavedStatusViewModel.buildInitialStatusFolderUri(sdkInt = 25))
    }

    @Test
    fun queryDirectStatusFoldersDistinguishesBlockedFromUnavailable() = kotlinx.coroutines.runBlocking {
        val repo = StatusFolderRepository(context = dummyContext, treeSource = noOpTreeSource)
        val nonExistentDir = java.io.File("/non_existent_folder_xyz_123")
        val result = repo.queryDirectStatusFolders(listOf(nonExistentDir))
        assertEquals(DirectStatusAccessResult.Unavailable, result)
    }
}
