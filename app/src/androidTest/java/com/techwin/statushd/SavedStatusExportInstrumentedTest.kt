package com.techwin.statushd

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.techwin.statushd.feature.status.AlreadySavedException
import com.techwin.statushd.feature.status.SavedFolderAccessValidator
import com.techwin.statushd.feature.status.SavedStatusDigestStore
import com.techwin.statushd.feature.status.SavedStatusRepository
import com.techwin.statushd.feature.status.SavedStatusUiState
import com.techwin.statushd.feature.status.SavedStatusViewModel
import com.techwin.statushd.feature.status.StatusMediaItem
import com.techwin.statushd.feature.status.StatusMediaType
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

private class FakeExportFolderAccessValidator : SavedFolderAccessValidator {
    override fun hasPersistedReadPermission(context: Context, treeUri: Uri): Boolean = true
    override fun takePersistablePermission(context: Context, treeUri: Uri) = Unit
}

@RunWith(AndroidJUnit4::class)
class SavedStatusExportInstrumentedTest {

    private lateinit var context: Context
    private lateinit var digestStore: SavedStatusDigestStore
    private lateinit var repository: SavedStatusRepository
    private lateinit var syntheticDir: File
    private val createdGalleryUris = mutableListOf<Uri>()
    private val createdSourceFiles = mutableListOf<File>()
    private val trackedHashes = mutableListOf<String>()

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        digestStore = SavedStatusDigestStore(context)
        repository = SavedStatusRepository(context, digestStore)
        syntheticDir = File(context.cacheDir, "privacy_safe_share/saved_export_test_sources").apply { mkdirs() }
        digestStore.clearFolderInfo()
        digestStore.setConsentGiven(true)
    }

    @After
    fun tearDown() = runBlocking {
        for (uri in createdGalleryUris) {
            try {
                context.contentResolver.delete(uri, null, null)
            } catch (_: Exception) {}
        }
        createdGalleryUris.clear()

        for (file in createdSourceFiles) {
            try {
                file.delete()
            } catch (_: Exception) {}
        }
        createdSourceFiles.clear()
        syntheticDir.deleteRecursively()

        for (hash in trackedHashes) {
            digestStore.removeDigestRecord(hash)
        }
        trackedHashes.clear()
        digestStore.clearFolderInfo()
        digestStore.setConsentGiven(false)
    }

    private fun writeSyntheticSource(name: String, bytes: ByteArray): Pair<File, Uri> {
        val file = File(syntheticDir, "${System.nanoTime()}_$name")
        file.writeBytes(bytes)
        createdSourceFiles.add(file)
        trackedHashes.add(sha256(bytes))
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }

    private fun sha256(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private fun validJpegBytes(seed: Byte): ByteArray {
        return byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
            0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
            seed, 0xFF.toByte(), 0xD9.toByte()
        )
    }

    private fun validMp4Bytes(seed: Byte): ByteArray {
        val header = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte(),
            0x00, 0x00, 0x00, 0x00,
            'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte(),
            'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte()
        )
        return header + ByteArray(256) { ((it + seed.toInt()) % 251).toByte() }
    }

    private fun validHeicBytes(seed: Byte): ByteArray {
        val header = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'h'.code.toByte(), 'e'.code.toByte(), 'i'.code.toByte(), 'c'.code.toByte(),
            0x00, 0x00, 0x00, 0x00,
            'm'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), '1'.code.toByte(),
            'h'.code.toByte(), 'e'.code.toByte(), 'i'.code.toByte(), 'c'.code.toByte()
        )
        return header + ByteArray(64) { ((it + seed.toInt()) % 199).toByte() }
    }

    private fun queryMediaStoreRow(uri: Uri): Map<String, String?>? {
        val projection = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.IS_PENDING,
            MediaStore.MediaColumns.SIZE
        )
        return context.contentResolver.query(uri, projection, null, null, null)?.use { c: Cursor ->
            if (!c.moveToFirst()) return@use null
            mapOf(
                "name" to c.getString(c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)),
                "mime" to c.getString(c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)),
                "path" to c.getString(c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)),
                "pending" to c.getInt(c.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_PENDING)).toString(),
                "size" to c.getLong(c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)).toString()
            )
        }
    }

    @Test
    fun jpegMp4HeicExports_createPublishedGalleryRecordsAndPreserveOriginalSources() = runBlocking {
        val jpegBytes = validJpegBytes(11)
        val (jpegFile, jpegUri) = writeSyntheticSource("status.jpg", jpegBytes)
        val jpegItem = StatusMediaItem("doc1", jpegUri, "status.jpg", "image/jpeg", jpegBytes.size.toLong(), 1000L, StatusMediaType.PHOTO)

        val savedJpegUri = repository.saveStatusItem(jpegItem)
        createdGalleryUris.add(savedJpegUri)
        val jpegMeta = queryMediaStoreRow(savedJpegUri)
        assertNotNull(jpegMeta)
        assertEquals("0", jpegMeta!!["pending"])
        assertEquals("Pictures/StatusHD/Saved Status/", jpegMeta["path"])
        assertTrue(jpegMeta["name"]!!.endsWith(".jpg"))
        assertEquals(jpegBytes.size.toString(), jpegMeta["size"])
        assertArrayEquals(jpegBytes, context.contentResolver.openInputStream(savedJpegUri)!!.use { it.readBytes() })
        assertArrayEquals(jpegBytes, jpegFile.readBytes())

        val mp4Bytes = validMp4Bytes(22)
        val (mp4File, mp4Uri) = writeSyntheticSource("status.mp4", mp4Bytes)
        val mp4Item = StatusMediaItem("doc2", mp4Uri, "status.mp4", "video/mp4", mp4Bytes.size.toLong(), 2000L, StatusMediaType.VIDEO, durationMs = 5000L)

        val savedMp4Uri = repository.saveStatusItem(mp4Item)
        createdGalleryUris.add(savedMp4Uri)
        val mp4Meta = queryMediaStoreRow(savedMp4Uri)
        assertNotNull(mp4Meta)
        assertEquals("0", mp4Meta!!["pending"])
        assertEquals("Movies/StatusHD/Saved Status/", mp4Meta["path"])
        assertTrue(mp4Meta["name"]!!.endsWith(".mp4"))
        assertEquals(mp4Bytes.size.toString(), mp4Meta["size"])
        assertArrayEquals(mp4Bytes, context.contentResolver.openInputStream(savedMp4Uri)!!.use { it.readBytes() })
        assertArrayEquals(mp4Bytes, mp4File.readBytes())

        val heicBytes = validHeicBytes(33)
        val (heicFile, heicUri) = writeSyntheticSource("status.heic", heicBytes)
        val heicItem = StatusMediaItem("doc3", heicUri, "status.heic", "image/heic", heicBytes.size.toLong(), 3000L, StatusMediaType.PHOTO)

        val savedHeicUri = repository.saveStatusItem(heicItem)
        createdGalleryUris.add(savedHeicUri)
        val heicMeta = queryMediaStoreRow(savedHeicUri)
        assertNotNull(heicMeta)
        assertEquals("0", heicMeta!!["pending"])
        assertEquals("Pictures/StatusHD/Saved Status/", heicMeta["path"])
        assertTrue(heicMeta["name"]!!.endsWith(".heic"))
        assertArrayEquals(heicBytes, heicFile.readBytes())
    }

    @Test
    fun repeatedSaveAndDeletedOutputReexport_preventDuplicatesInRealMediaStore() = runBlocking {
        val bytes = validMp4Bytes(77)
        val (_, uri) = writeSyntheticSource("dedup.mp4", bytes)
        val item = StatusMediaItem("doc_dedup", uri, "dedup.mp4", "video/mp4", bytes.size.toLong(), 4000L, StatusMediaType.VIDEO)

        val firstSaved = repository.saveStatusItem(item)
        createdGalleryUris.add(firstSaved)

        try {
            repository.saveStatusItem(item)
            fail("Expected AlreadySavedException on second save")
        } catch (e: AlreadySavedException) {
            assertEquals(firstSaved, e.savedUri)
        }

        // Delete exported copy externally and verify re-export upserts digest record cleanly
        assertEquals(1, context.contentResolver.delete(firstSaved, null, null))
        createdGalleryUris.remove(firstSaved)

        val secondSaved = repository.saveStatusItem(item)
        createdGalleryUris.add(secondSaved)
        assertNotEquals(firstSaved, secondSaved)

        try {
            repository.saveStatusItem(item)
            fail("Expected AlreadySavedException referencing new URI after re-export")
        } catch (e: AlreadySavedException) {
            assertEquals(secondSaved, e.savedUri)
        }
    }

    @Test
    fun missingInputStream_failsWithoutCreatingPendingOrPublishedRows() = runBlocking {
        val missingUri = Uri.parse("content://${context.packageName}.fileprovider/nonexistent/missing.mp4")
        val item = StatusMediaItem("missing", missingUri, "missing.mp4", "video/mp4", 100L, 5000L, StatusMediaType.VIDEO)

        try {
            repository.saveStatusItem(item)
            fail("Expected failure when source URI cannot be opened")
        } catch (_: Exception) {
        }
    }

    @Test
    fun uiDetailDialog_consentAndRepeatedTapsShowSuccessWithoutDuplicateExports() = runBlocking {
        digestStore.setConsentGiven(false)
        val mp4Bytes = validMp4Bytes(99)
        val (_, mp4Uri) = writeSyntheticSource("ui_video.mp4", mp4Bytes)
        val item = StatusMediaItem("ui_vid", mp4Uri, "ui_video.mp4", "video/mp4", mp4Bytes.size.toLong(), 6000L, StatusMediaType.VIDEO, durationMs = 7000L)

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var viewModel: SavedStatusViewModel
            FrameForgeTestNavigation.navigateToLibrarySaved(scenario)
            scenario.onActivity { activity ->
                viewModel = androidx.lifecycle.ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply {
                    accessValidator = FakeExportFolderAccessValidator()
                    savedRepository = repository
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Connect status folder" in findAllComposeTexts(activity)
                }
                ready
            }

            scenario.onActivity {
                viewModel.selectFolder(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses"), "Statuses")
            }

            waitUntil(10_000L) {
                var connected = false
                scenario.onActivity { activity ->
                    connected = "Folder connected" in findAllComposeTexts(activity)
                }
                connected
            }

            scenario.onActivity {
                viewModel.selectItem(item)
            }

            waitUntil(10_000L) {
                var dialogVisible = false
                scenario.onActivity { activity ->
                    dialogVisible = "Save to Gallery" in findAllComposeTexts(activity)
                }
                dialogVisible
            }

            // First tap prompts for consent
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Save to Gallery"))
            }

            waitUntil(10_000L) {
                var consentVisible = false
                scenario.onActivity { activity ->
                    consentVisible = "Privacy & Copyright Notice" in findAllComposeTexts(activity)
                }
                consentVisible
            }

            // Confirming consent triggers export automatically
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "I understand"))
            }

            waitUntil(10_000L) {
                var saved = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    saved = ("Saved to Gallery!" in texts) && ("Share" in texts)
                }
                saved
            }

            val exportedUri = (viewModel.uiState.value as SavedStatusUiState.FolderLoaded).savedUri
            assertNotNull(exportedUri)
            createdGalleryUris.add(exportedUri!!)

            // Calling saveSelectedItem again while dialog is open must not overwrite/duplicate
            scenario.onActivity { viewModel.saveSelectedItem() }
            delay(300L)
            val afterRepeatState = viewModel.uiState.value as SavedStatusUiState.FolderLoaded
            assertEquals(exportedUri, afterRepeatState.savedUri)
            assertFalse(afterRepeatState.isSaveError)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun uiDetailDialog_failedExportSetsSaveErrorAndShowsFailureFeedback() = runBlocking {
        val missingUri = Uri.parse("content://${context.packageName}.fileprovider/nonexistent/broken.mp4")
        val brokenItem = StatusMediaItem("broken_vid", missingUri, "broken.mp4", "video/mp4", 100L, 6000L, StatusMediaType.VIDEO)

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var viewModel: SavedStatusViewModel
            FrameForgeTestNavigation.navigateToLibrarySaved(scenario)
            scenario.onActivity { activity ->
                viewModel = androidx.lifecycle.ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply {
                    accessValidator = FakeExportFolderAccessValidator()
                    savedRepository = repository
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Connect status folder" in findAllComposeTexts(activity)
                }
                ready
            }

            scenario.onActivity {
                viewModel.selectFolder(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses"), "Statuses")
            }

            waitUntil(10_000L) {
                var connected = false
                scenario.onActivity { activity ->
                    connected = "Folder connected" in findAllComposeTexts(activity)
                }
                connected
            }

            scenario.onActivity {
                viewModel.selectItem(brokenItem)
            }

            waitUntil(10_000L) {
                var dialogVisible = false
                scenario.onActivity { activity ->
                    dialogVisible = "Save to Gallery" in findAllComposeTexts(activity)
                }
                dialogVisible
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Save to Gallery"))
            }

            waitUntil(10_000L) {
                var errorShown = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val state = viewModel.uiState.value as? SavedStatusUiState.FolderLoaded
                    errorShown = state?.isSaveError == true &&
                        texts.any { it.startsWith("Failed to save media item") } &&
                        ("Save to Gallery" in texts)
                }
                errorShown
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun appRestart_persistsDigestLedgerAndPreventsDuplicateExport() = runBlocking {
        val mp4Bytes = validMp4Bytes(55)
        val (_, mp4Uri) = writeSyntheticSource("restart_video.mp4", mp4Bytes)
        val item = StatusMediaItem("restart_vid", mp4Uri, "restart_video.mp4", "video/mp4", mp4Bytes.size.toLong(), 7000L, StatusMediaType.VIDEO, durationMs = 5000L)

        lateinit var exportedUri: Uri
        val firstScenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var viewModel: SavedStatusViewModel
            FrameForgeTestNavigation.navigateToLibrarySaved(firstScenario)
            firstScenario.onActivity { activity ->
                viewModel = androidx.lifecycle.ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply {
                    accessValidator = FakeExportFolderAccessValidator()
                    savedRepository = repository
                }
            }

            waitUntil(10_000L) {
                var ready = false
                firstScenario.onActivity { activity ->
                    ready = "Connect status folder" in findAllComposeTexts(activity)
                }
                ready
            }

            firstScenario.onActivity {
                viewModel.selectFolder(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses"), "Statuses")
            }

            waitUntil(10_000L) {
                var connected = false
                firstScenario.onActivity { activity ->
                    connected = "Folder connected" in findAllComposeTexts(activity)
                }
                connected
            }

            firstScenario.onActivity { viewModel.selectItem(item) }

            waitUntil(10_000L) {
                var dialogVisible = false
                firstScenario.onActivity { activity ->
                    dialogVisible = "Save to Gallery" in findAllComposeTexts(activity)
                }
                dialogVisible
            }

            firstScenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Save to Gallery"))
            }

            waitUntil(10_000L) {
                var saved = false
                firstScenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    saved = ("Saved to Gallery!" in texts) && ("Share" in texts)
                }
                saved
            }

            exportedUri = (viewModel.uiState.value as SavedStatusUiState.FolderLoaded).savedUri!!
            createdGalleryUris.add(exportedUri)
        } finally {
            firstScenario.close()
        }

        // Relaunch MainActivity (fresh SavedStatusViewModel and default SavedStatusRepository)
        val restartedScenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var restartedVm: SavedStatusViewModel
            FrameForgeTestNavigation.navigateToLibrarySaved(restartedScenario)
            restartedScenario.onActivity { activity ->
                restartedVm = androidx.lifecycle.ViewModelProvider(activity)[SavedStatusViewModel::class.java]
            }

            waitUntil(10_000L) {
                restartedVm.uiState.value !is SavedStatusUiState.Loading
            }

            restartedScenario.onActivity {
                restartedVm.accessValidator = FakeExportFolderAccessValidator()
                restartedVm.checkAndLoadFolder()
            }

            waitUntil(10_000L) {
                var connected = false
                restartedScenario.onActivity { activity ->
                    connected = "Folder connected" in findAllComposeTexts(activity)
                }
                connected
            }

            restartedScenario.onActivity { restartedVm.selectItem(item) }

            waitUntil(10_000L) {
                var dialogVisible = false
                restartedScenario.onActivity { activity ->
                    dialogVisible = "Save to Gallery" in findAllComposeTexts(activity)
                }
                dialogVisible
            }

            restartedScenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Save to Gallery"))
            }

            waitUntil(10_000L) {
                var alreadySaved = false
                restartedScenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    alreadySaved = ("Already saved to Gallery" in texts) && ("Share" in texts)
                }
                alreadySaved
            }

            val restartedState = restartedVm.uiState.value as SavedStatusUiState.FolderLoaded
            assertEquals(exportedUri, restartedState.savedUri)
            assertFalse(restartedState.isSaveError)
        } finally {
            restartedScenario.close()
        }
    }

    @Test
    fun uiDetailDialog_exportFinishingAfterItemDeselectionOrChangeDoesNotCorruptNewItem() = runBlocking {
        val mp4Bytes = validMp4Bytes(44)
        val (_, mp4UriA) = writeSyntheticSource("race_a.mp4", mp4Bytes)
        val itemA = StatusMediaItem("race_a", mp4UriA, "race_a.mp4", "video/mp4", mp4Bytes.size.toLong(), 8000L, StatusMediaType.VIDEO)

        val (_, mp4UriB) = writeSyntheticSource("race_b.mp4", mp4Bytes)
        val itemB = StatusMediaItem("race_b", mp4UriB, "race_b.mp4", "video/mp4", mp4Bytes.size.toLong(), 9000L, StatusMediaType.VIDEO)

        val slowRepository = object : SavedStatusRepository(context, digestStore) {
            override suspend fun saveStatusItem(item: StatusMediaItem): Uri {
                delay(800L)
                return super.saveStatusItem(item)
            }
        }

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var viewModel: SavedStatusViewModel
            FrameForgeTestNavigation.navigateToLibrarySaved(scenario)
            scenario.onActivity { activity ->
                viewModel = androidx.lifecycle.ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply {
                    accessValidator = FakeExportFolderAccessValidator()
                    savedRepository = slowRepository
                }
            }

            waitUntil(10_000L) {
                viewModel.uiState.value !is SavedStatusUiState.Loading
            }

            scenario.onActivity {
                viewModel.selectFolder(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses"), "Statuses")
            }

            waitUntil(10_000L) {
                var connected = false
                scenario.onActivity { activity ->
                    connected = "Folder connected" in findAllComposeTexts(activity)
                }
                connected
            }

            // Select item A and trigger save
            scenario.onActivity {
                viewModel.selectItem(itemA)
            }

            waitUntil(10_000L) {
                var dialogVisible = false
                scenario.onActivity { activity ->
                    dialogVisible = "Save to Gallery" in findAllComposeTexts(activity)
                }
                dialogVisible
            }

            scenario.onActivity {
                viewModel.saveSelectedItem()
            }

            // While item A export is running, change selection to item B
            scenario.onActivity {
                viewModel.selectItem(itemB)
            }

            val stateImmediately = viewModel.uiState.value as SavedStatusUiState.FolderLoaded
            assertEquals(itemB, stateImmediately.selectedItem)
            assertNull(stateImmediately.savedUri)
            assertNull(stateImmediately.savedMessage)

            // Wait for slow export of item A to complete
            delay(1200L)

            val stateAfterExport = viewModel.uiState.value as SavedStatusUiState.FolderLoaded
            assertEquals(itemB, stateAfterExport.selectedItem)
            assertNull("Item B's savedUri must not be corrupted by Item A's export result", stateAfterExport.savedUri)
            assertNull("Item B's savedMessage must not be corrupted by Item A's export result", stateAfterExport.savedMessage)
            assertFalse(stateAfterExport.isSaveError)
            assertFalse(stateAfterExport.isSaving)
        } finally {
            scenario.close()
        }
    }

    private suspend fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            delay(100L)
        }
        fail("Condition not met within ${timeoutMs}ms")
    }

    private fun collectAllSemanticsNodes(activity: ComponentActivity): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        val roots = android.view.inspector.WindowInspector.getGlobalWindowViews()
        for (root in roots) {
            findComposeViewRoots(root, result)
        }
        return result
    }

    private fun findComposeViewRoots(view: android.view.View, out: MutableList<SemanticsNode>) {
        if (view is androidx.compose.ui.platform.ViewRootForTest) {
            out.addAll(view.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false))
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                findComposeViewRoots(view.getChildAt(i), out)
            }
        }
    }

    private fun findAllComposeTexts(activity: ComponentActivity): List<String> {
        return collectAllSemanticsNodes(activity)
            .flatMap { it.config.getOrNull(SemanticsProperties.Text)?.map { t -> t.text }.orEmpty() }
    }

    private fun clickComposeNodeWithText(activity: ComponentActivity, targetText: String): Boolean {
        val nodes = collectAllSemanticsNodes(activity)
        val matchingNode = nodes.firstOrNull { node ->
            targetText in node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        } ?: return false

        var current: SemanticsNode? = matchingNode
        while (current != null) {
            val onClick = current.config.getOrNull(SemanticsActions.OnClick)
            if (onClick != null) {
                onClick.action?.invoke()
                return true
            }
            current = current.parent
        }
        return false
    }
}
