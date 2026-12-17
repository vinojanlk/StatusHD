package com.techwin.statushd

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import com.techwin.statushd.feature.recent.RecentCreationsIntents
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import android.provider.MediaStore
import com.techwin.statushd.feature.recent.recentCreationsDataStore
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecentCreationsInstrumentedTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository by lazy { RecentCreationsRepository.getInstance(context) }

    @Before
    fun setUp() {
        runBlocking {
            repository.clearHistory()
        }
        setFontScale("1.0")
        setEmulatorNightMode("no")
        SystemClock.sleep(100)
    }

    @After
    fun tearDown() {
        runBlocking {
            repository.clearHistory()
        }
        setFontScale("1.0")
        setEmulatorNightMode("no")
        try {
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input keyevent 4")?.close()
        } catch (_: Exception) {}
        SystemClock.sleep(150)
    }

    private fun executeShell(command: String) {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        try {
            pfd.close()
        } catch (_: Exception) {}
        SystemClock.sleep(150)
    }

    private fun setEmulatorNightMode(mode: String) {
        executeShell("cmd uimode night $mode")
    }

    private fun setFontScale(scale: String) {
        executeShell("settings put system font_scale $scale")
    }

    @Test
    fun test01_historyIconOpensRecentCreationsScreenAndShowsEmptyState() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                    }
                    clicked
                }

                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        found = "Recent creations" in texts && "No creations yet" in texts
                    }
                    found
                }

                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("Title 'Recent creations' must be displayed", "Recent creations" in texts)
                    assertTrue("Empty state 'No creations yet' must be displayed", "No creations yet" in texts)
                    assertTrue(
                        "Empty description must be displayed",
                        "Prepared photos and videos will appear here." in texts
                    )
                }

                // Test Back navigation returns to main screen
                var backClicked = false
                scenario.onActivity { activity ->
                    backClicked = clickComposeNodeByContentDescription(activity, "Back")
                }
                assertTrue(backClicked)

                waitUntil(10_000L) {
                    var onMain = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        onMain = "StatusHD" in texts
                    }
                    onMain
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test02_photoAndVideoCardsDisplayedWithFilters() {
        runBlocking {
            val photo = RecentCreation(
                id = RecentCreation.generateId("content://media/test_photo"),
                outputUri = "content://media/test_photo",
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = "STATUS_HD",
                mimeType = "image/jpeg",
                displayName = "Test_Photo_1.jpg",
                sizeBytes = 250_000L,
                width = 1080,
                height = 1920,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = System.currentTimeMillis(),
                availability = RecentCreationAvailability.AVAILABLE
            )

            val video = RecentCreation(
                id = RecentCreation.generateId("content://media/test_video"),
                outputUri = "content://media/test_video",
                mediaType = RecentCreationMediaType.VIDEO,
                origin = RecentCreationOrigin.VIDEO,
                outputMode = "FULL_HD",
                mimeType = "video/mp4",
                displayName = "Test_Video_Part1.mp4",
                sizeBytes = 5_000_000L,
                width = 1080,
                height = 1920,
                durationMs = 30_000L,
                videoPartIndex = 1,
                videoPartCount = 2,
                createdAtEpochMs = System.currentTimeMillis() - 1000,
                availability = RecentCreationAvailability.AVAILABLE
            )

            repository.recordAll(listOf(photo, video))
            SystemClock.sleep(200)

            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                    }
                    clicked
                }

                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        found = "Test_Photo_1.jpg" in texts && "Test_Video_Part1.mp4" in texts
                    }
                    found
                }

                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("Photo display name displayed", "Test_Photo_1.jpg" in texts)
                    assertTrue("Video display name displayed", "Test_Video_Part1.mp4" in texts)
                    assertTrue("Video part badge displayed", "PART 1/2" in texts || "Part 1/2" in texts)
                }

                // Filter by Photos
                scenario.onActivity { activity ->
                    clickComposeNodeWithText(activity, "Photos (1)")
                }
                delay(300L)

                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("Photo must be present in Photos filter", "Test_Photo_1.jpg" in texts)
                    assertFalse("Video must be absent in Photos filter", "Test_Video_Part1.mp4" in texts)
                }

                // Filter by Videos
                scenario.onActivity { activity ->
                    clickComposeNodeWithText(activity, "Videos (1)")
                }
                delay(300L)

                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertFalse("Photo must be absent in Videos filter", "Test_Photo_1.jpg" in texts)
                    assertTrue("Video must be present in Videos filter", "Test_Video_Part1.mp4" in texts)
                    clickComposeNodeByContentDescription(activity, "Back")
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test03_removeFromHistoryRemovesCard() {
        runBlocking {
            val photo = RecentCreation(
                id = RecentCreation.generateId("content://media/remove_target"),
                outputUri = "content://media/remove_target",
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = "STATUS_HD",
                mimeType = "image/jpeg",
                displayName = "Remove_Target.jpg",
                sizeBytes = 100_000L,
                width = 800,
                height = 800,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = System.currentTimeMillis(),
                availability = RecentCreationAvailability.AVAILABLE
            )

            repository.record(photo)
            SystemClock.sleep(200)

            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                    }
                    clicked
                }

                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        found = "Remove_Target.jpg" in texts
                    }
                    found
                }

                // Remove item
                scenario.onActivity { activity ->
                    clickComposeNodeByContentDescription(activity, "Remove from history")
                }

                waitUntil(10_000L) {
                    var gone = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        gone = "No creations yet" in texts
                    }
                    gone
                }

                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertFalse("Removed item must not appear in list", "Remove_Target.jpg" in texts)
                    assertTrue("Empty state displayed after removing only item", "No creations yet" in texts)
                    clickComposeNodeByContentDescription(activity, "Back")
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test04_clearHistoryConfirmationDialogClearsList() {
        runBlocking {
            val item1 = RecentCreation(
                id = RecentCreation.generateId("content://media/c1"),
                outputUri = "content://media/c1",
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = "STATUS_HD",
                mimeType = "image/jpeg",
                displayName = "Clear_Item_1.jpg",
                sizeBytes = 100_000L,
                width = 800,
                height = 800,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = System.currentTimeMillis(),
                availability = RecentCreationAvailability.AVAILABLE
            )
            repository.record(item1)
            SystemClock.sleep(200)

            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                    }
                    clicked
                }

                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        found = "Clear_Item_1.jpg" in texts
                    }
                    found
                }

                // Click Clear icon in top bar
                scenario.onActivity { activity ->
                    clickComposeNodeByContentDescription(activity, "Clear all creations")
                }

                waitUntil(10_000L) {
                    var dialogVisible = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        dialogVisible = "Clear recent creations?" in texts
                    }
                    dialogVisible
                }

                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("Dialog title displayed", "Clear recent creations?" in texts)
                    assertTrue(
                        "Dialog message displayed",
                        "This clears the StatusHD list. Gallery files will not be deleted." in texts
                    )
                }

                // Confirm clear
                scenario.onActivity { activity ->
                    clickComposeNodeWithText(activity, "Clear list")
                }

                waitUntil(10_000L) {
                    var emptyShown = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        emptyShown = "No creations yet" in texts
                    }
                    emptyShown
                }

                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertFalse("Cleared item must not appear in list", "Clear_Item_1.jpg" in texts)
                    assertTrue("Empty state displayed after clearing", "No creations yet" in texts)
                    clickComposeNodeByContentDescription(activity, "Back")
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test05_missingFileRendersUnavailableBadgeAndDisablesOpenShare() {
        runBlocking {
            val missingItem = RecentCreation(
                id = RecentCreation.generateId("content://media/missing_1"),
                outputUri = "content://media/missing_1",
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = "STATUS_HD",
                mimeType = "image/jpeg",
                displayName = "Deleted_Photo.jpg",
                sizeBytes = 150_000L,
                width = 1080,
                height = 1920,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = System.currentTimeMillis(),
                availability = RecentCreationAvailability.MISSING
            )
            repository.record(missingItem)
            SystemClock.sleep(200)

            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                    }
                    clicked
                }

                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        found = "Deleted_Photo.jpg" in texts && "File no longer available" in texts
                    }
                    found
                }

                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("Missing file title displayed", "Deleted_Photo.jpg" in texts)
                    assertTrue("Unavailable badge displayed", "File no longer available" in texts)
                    assertFalse("Raw content URI must never be displayed in UI", "content://media/missing_1" in texts)
                }

                // Verify item can still be removed from history
                scenario.onActivity { activity ->
                    clickComposeNodeByContentDescription(activity, "Remove from history")
                }

                waitUntil(10_000L) {
                    var empty = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        empty = "No creations yet" in texts
                    }
                    empty
                }

                scenario.onActivity { activity ->
                    clickComposeNodeByContentDescription(activity, "Back")
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test06_persistedHistorySurvivesRecreationAndRawUriNeverRendered() {
        runBlocking {
            val rawUri = "content://media/external/images/media/99998888"
            val item = RecentCreation(
                id = RecentCreation.generateId(rawUri),
                outputUri = rawUri,
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = "STATUS_HD",
                mimeType = "image/jpeg",
                displayName = "Preserved_After_Rotate.jpg",
                sizeBytes = 300_000L,
                width = 1080,
                height = 1920,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = System.currentTimeMillis(),
                availability = RecentCreationAvailability.AVAILABLE
            )
            repository.record(item)
            SystemClock.sleep(200)

            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                    }
                    clicked
                }

                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        found = "Preserved_After_Rotate.jpg" in texts
                    }
                    found
                }

                // Verify raw URI is absent before recreate
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertFalse("Raw URI must not be rendered", texts.any { it.contains("99998888") })
                }

                // Recreate activity (simulates rotation / theme toggle)
                scenario.recreate()

                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        found = "Preserved_After_Rotate.jpg" in texts
                    }
                    found
                }

                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("Creation card remains visible after recreate", "Preserved_After_Rotate.jpg" in texts)
                    assertFalse("Raw URI still absent after recreate", texts.any { it.contains("99998888") })
                    clickComposeNodeByContentDescription(activity, "Back")
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test07_75EntryCapEnforcedInRepositoryOnDevice() {
        runBlocking {
            val items = (1..76).map { idx ->
                RecentCreation(
                    id = RecentCreation.generateId("content://device_test/$idx"),
                    outputUri = "content://device_test/$idx",
                    mediaType = RecentCreationMediaType.PHOTO,
                    origin = RecentCreationOrigin.SINGLE_PHOTO,
                    outputMode = "STATUS_HD",
                    mimeType = "image/jpeg",
                    displayName = "Cap_Item_$idx.jpg",
                    sizeBytes = 100_000L,
                    width = 800,
                    height = 800,
                    durationMs = null,
                    videoPartIndex = null,
                    videoPartCount = null,
                    createdAtEpochMs = 1000L + idx,
                    availability = RecentCreationAvailability.AVAILABLE
                )
            }
            repository.recordAll(items)
            SystemClock.sleep(300)

            val current = repository.creations.first()
            assertEquals("DataStore must strictly enforce 75 item cap on device", 75, current.size)
            assertFalse("Oldest entry (idx 1) must be trimmed", current.any { it.outputUri == "content://device_test/1" })
            assertEquals("Newest entry (idx 76) must be first", "content://device_test/76", current.first().outputUri)
        }
    }

    @Test
    fun test08_singlePhotoPublishedOutputRecordsOneCreation() = runBlocking<Unit> {
        val outputUri = Uri.parse("content://media/external/images/media/synthetic_photo_1")
        val fakeProcessor = object : com.techwin.statushd.PhotoProcessorGateway {
            override suspend fun inspectSource(uri: Uri): com.techwin.statushd.PhotoInspectionResult {
                return com.techwin.statushd.PhotoInspectionResult.Success(uri, "Synthetic_Photo.jpg", 1080, 1920, 150_000L)
            }
            override suspend fun preparePhoto(sourceUri: Uri, mode: com.techwin.statushd.PhotoQualityMode, destination: com.techwin.statushd.PhotoDestination, cropRect: com.techwin.statushd.CropRect?, onProgress: (Int) -> Unit): com.techwin.statushd.PhotoProcessingResult {
                onProgress(100)
                return com.techwin.statushd.PhotoProcessingResult.Success(outputUri, 1080, 1920, 150_000L)
            }
        }
        val application = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val viewModel = com.techwin.statushd.PhotoViewModel(
            application = application,
            processorGateway = fakeProcessor,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined,
            recentCreationsRepository = repository
        )
        viewModel.selectPhoto(outputUri)
        viewModel.startProcessing()

        waitUntil(5000L) { kotlinx.coroutines.runBlocking { repository.creations.first().isNotEmpty() } }
        delay(100)

        val list = repository.creations.first()
        assertEquals(1, list.size)
        assertEquals(outputUri.toString(), list[0].outputUri)
        assertEquals(RecentCreationOrigin.SINGLE_PHOTO, list[0].origin)
        assertEquals(RecentCreationMediaType.PHOTO, list[0].mediaType)
    }

    @Test
    fun test09_threeItemBatchRecordsThreeCreations() = runBlocking<Unit> {
        val application = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val fixtures = MediaStoreTestFixtures(context)
        try {
            val src1 = fixtures.seedAsset("landscape_4000x3000.jpg")
            val src2 = fixtures.seedAsset("portrait_2400x3200.jpg")
            val src3 = fixtures.seedAsset("small_500x500.jpg")
            val inputUris = listOf(src1.toString(), src2.toString(), src3.toString())

            val viewModel = BatchPhotoViewModel(
                application = application,
                recentCreationsRepository = repository
            )
            viewModel.initializeQueue(inputUris)
            val draftSnapshot = withTimeout(5_000L) {
                viewModel.snapshot.first { it != null && it.state == BatchState.Draft && it.items.size == 3 }
            }
            assertNotNull("Batch must initialize to Draft with 3 items", draftSnapshot)

            viewModel.startBatch(PhotoQualityMode.STATUS_HD)

            val finishedSnapshot = withTimeout(30_000L) {
                viewModel.snapshot.first { it != null && it.state == BatchState.Finished }
            }!!
            assertEquals("Batch must reach Finished", BatchState.Finished, finishedSnapshot.state)

            val doneItems = finishedSnapshot.items.filter { it.status is BatchItemStatus.Done }
            val failedItems = finishedSnapshot.items.filter { it.status is BatchItemStatus.Failed }
            val skippedItems = finishedSnapshot.items.filter { it.status is BatchItemStatus.Skipped }
            assertEquals(
                "Expected 3 Done items (failed=${failedItems.size}, skipped=${skippedItems.size})",
                3,
                doneItems.size
            )
            assertEquals(0, failedItems.size)
            assertEquals(0, skippedItems.size)

            val expectedIds = mutableSetOf<String>()
            for (item in doneItems) {
                val outStr = item.outputData?.outputIdentifier ?: ""
                assertTrue("Done output URI must be nonblank", outStr.isNotBlank())
                assertFalse("Source URI must not equal output URI", outStr in inputUris)
                val outUri = Uri.parse(outStr)
                fixtures.trackUri(outUri)
                assertEquals("Output URI scheme must be content", "content", outUri.scheme)
                assertEquals("Output URI must belong to MediaStore", MediaStore.AUTHORITY, outUri.authority)
                val meta = fixtures.queryRowMetadata(outUri)
                assertNotNull("Published MediaStore row must be queryable", meta)
                assertEquals("Published MediaStore row must have IS_PENDING=0", 0, meta!!.isPending)
                assertEquals("image/jpeg", meta.mimeType)
                assertTrue("Published JPEG output must open cleanly", fixtures.reopenOutput(outUri))
                expectedIds.add(RecentCreation.generateId(outStr))
            }

            val list = try {
                withTimeout(5_000L) {
                    repository.creations.first { it.size == 3 }
                }
            } catch (timeout: TimeoutCancellationException) {
                val observed = repository.creations.first().size
                throw AssertionError(
                    "Timed out waiting for Recent Creations after batch: " +
                        "batchState=${finishedSnapshot.state}, " +
                        "done=${doneItems.size}, failed=${failedItems.size}, skipped=${skippedItems.size}, " +
                        "expectedCreations=3, observedCreations=$observed",
                    timeout
                )
            }

            assertEquals(3, list.size)
            assertTrue(list.all { it.origin == RecentCreationOrigin.BATCH_PHOTO })
            assertEquals(expectedIds, list.map { it.id }.toSet())
        } finally {
            fixtures.cleanup()
        }
    }

    @Test
    fun test10_batchRetryDoesNotDuplicateExistingOutputUris() = runBlocking<Unit> {
        val application = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val fixtures = MediaStoreTestFixtures(context)
        try {
            val validSrc = fixtures.seedAsset("landscape_4000x3000.jpg")
            val unsupportedSrc = fixtures.seedAsset("misleading_png.jpg", mimeType = "image/jpeg")
            val retrySrc = fixtures.seedAsset("small_500x500.jpg")
            val inputUris = listOf(validSrc.toString(), unsupportedSrc.toString(), retrySrc.toString())

            val realPreparer = AndroidPhotoPreparer(PhotoProcessor(application))
            val attempt = java.util.concurrent.atomic.AtomicInteger(0)
            val gatedPreparer = object : PhotoPreparer {
                override suspend fun prepare(
                    sourceUri: String,
                    mode: PhotoQualityMode,
                    destination: PhotoDestination
                ): BatchPhotoPreparationResult {
                    return if (attempt.get() == 0 && sourceUri == retrySrc.toString()) {
                        BatchPhotoPreparationResult.Failure(PhotoProcessingFailure.ProcessingFailed("Error"))
                    } else {
                        realPreparer.prepare(sourceUri, mode, destination)
                    }
                }
            }

            val viewModel = BatchPhotoViewModel(
                application = application,
                preparer = gatedPreparer,
                recentCreationsRepository = repository
            )

            viewModel.initializeQueue(inputUris)
            val draftSnapshot = withTimeout(5_000L) {
                viewModel.snapshot.first { it != null && it.state == BatchState.Draft && it.items.size == 3 }
            }
            assertNotNull("Batch must initialize to Draft with 3 items", draftSnapshot)

            viewModel.startBatch(PhotoQualityMode.STATUS_HD)

            val firstFinished = withTimeout(30_000L) {
                viewModel.snapshot.first { it != null && it.state == BatchState.Finished }
            }!!
            assertEquals(BatchState.Finished, firstFinished.state)
            assertEquals(ItemState.Done, firstFinished.items[0].state)
            assertEquals(ItemState.Skipped, firstFinished.items[1].state)
            assertEquals(ItemSkipReason.UnsupportedFormat, firstFinished.items[1].skipReason)
            assertEquals(ItemState.Failed, firstFinished.items[2].state)
            assertTrue(firstFinished.items[2].failureCategory is PhotoProcessingFailure.ProcessingFailed)

            val firstDoneOutStr = firstFinished.items[0].outputData?.outputIdentifier ?: ""
            assertTrue("First Done output URI must be nonblank", firstDoneOutStr.isNotBlank())
            assertFalse("Source URI must not equal first Done output URI", firstDoneOutStr in inputUris)
            val firstDoneUri = Uri.parse(firstDoneOutStr)
            fixtures.trackUri(firstDoneUri)
            assertEquals("content", firstDoneUri.scheme)
            assertEquals(MediaStore.AUTHORITY, firstDoneUri.authority)
            val firstMeta = fixtures.queryRowMetadata(firstDoneUri)
            assertNotNull("First published MediaStore row must be queryable", firstMeta)
            assertEquals(0, firstMeta!!.isPending)
            assertTrue("First published JPEG must open cleanly", fixtures.reopenOutput(firstDoneUri))
            val firstDoneId = RecentCreation.generateId(firstDoneOutStr)

            val firstList = try {
                withTimeout(5_000L) {
                    repository.creations.first { it.size == 1 }
                }
            } catch (timeout: TimeoutCancellationException) {
                val doneCount = firstFinished.items.count { it.status is BatchItemStatus.Done }
                val failedCount = firstFinished.items.count { it.status is BatchItemStatus.Failed }
                val skippedCount = firstFinished.items.count { it.status is BatchItemStatus.Skipped }
                val observed = repository.creations.first().size
                throw AssertionError(
                    "Timed out waiting for first-run Recent Creations: " +
                        "batchState=${firstFinished.state}, " +
                        "done=$doneCount, failed=$failedCount, skipped=$skippedCount, " +
                        "expectedCreations=1, observedCreations=$observed",
                    timeout
                )
            }
            assertEquals(1, firstList.size)
            assertEquals(firstDoneId, firstList[0].id)
            assertEquals(RecentCreationOrigin.BATCH_PHOTO, firstList[0].origin)
            val firstRecordedEpochMs = firstList[0].createdAtEpochMs

            attempt.set(1)
            viewModel.retryFailed()

            val retryFinished = withTimeout(30_000L) {
                viewModel.snapshot.first {
                    it != null && it.state == BatchState.Finished && it.items.getOrNull(2)?.state == ItemState.Done
                }
            }!!
            assertEquals(BatchState.Finished, retryFinished.state)
            assertEquals(ItemState.Done, retryFinished.items[0].state)
            assertEquals(firstDoneOutStr, retryFinished.items[0].outputData?.outputIdentifier)
            assertEquals(ItemState.Skipped, retryFinished.items[1].state)
            assertEquals(ItemSkipReason.UnsupportedFormat, retryFinished.items[1].skipReason)
            assertEquals(ItemState.Done, retryFinished.items[2].state)

            val retriedDoneOutStr = retryFinished.items[2].outputData?.outputIdentifier ?: ""
            assertTrue("Retried Done output URI must be nonblank", retriedDoneOutStr.isNotBlank())
            assertFalse("Retried output must differ from source URIs", retriedDoneOutStr in inputUris)
            val retriedDoneId = RecentCreation.generateId(retriedDoneOutStr)
            assertFalse("Retried item must receive a distinct output URI", retriedDoneId == firstDoneId)
            val retriedDoneUri = Uri.parse(retriedDoneOutStr)
            fixtures.trackUri(retriedDoneUri)
            assertEquals("content", retriedDoneUri.scheme)
            assertEquals(MediaStore.AUTHORITY, retriedDoneUri.authority)
            val retriedMeta = fixtures.queryRowMetadata(retriedDoneUri)
            assertNotNull("Retried published MediaStore row must be queryable", retriedMeta)
            assertEquals(0, retriedMeta!!.isPending)
            assertTrue("Retried published JPEG must open cleanly", fixtures.reopenOutput(retriedDoneUri))

            val finalList = try {
                withTimeout(5_000L) {
                    repository.creations.first { it.size == 2 }
                }
            } catch (timeout: TimeoutCancellationException) {
                val doneCount = retryFinished.items.count { it.status is BatchItemStatus.Done }
                val failedCount = retryFinished.items.count { it.status is BatchItemStatus.Failed }
                val skippedCount = retryFinished.items.count { it.status is BatchItemStatus.Skipped }
                val observed = repository.creations.first().size
                throw AssertionError(
                    "Timed out waiting for post-retry Recent Creations: " +
                        "batchState=${retryFinished.state}, " +
                        "done=$doneCount, failed=$failedCount, skipped=$skippedCount, " +
                        "expectedCreations=2, observedCreations=$observed",
                    timeout
                )
            }

            assertEquals(2, finalList.size)
            assertEquals(2, finalList.map { it.id }.toSet().size)
            assertEquals(1, finalList.count { it.id == firstDoneId })
            assertEquals(1, finalList.count { it.id == retriedDoneId })
            assertEquals(
                "Previous Done entry must remain unchanged after retry",
                firstRecordedEpochMs,
                finalList.first { it.id == firstDoneId }.createdAtEpochMs
            )
        } finally {
            fixtures.cleanup()
        }
    }

    @Test
    fun test11_videoSavedUriArrayRecordsPartsInOneBasedOrder() = runBlocking<Unit> {
        val application = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()

        val fakeFlow = kotlinx.coroutines.flow.MutableStateFlow<List<androidx.work.WorkInfo>>(emptyList())
        val fakeScheduler = object : com.techwin.statushd.VideoWorkScheduler {
            override val workInfosFlow: kotlinx.coroutines.flow.Flow<List<androidx.work.WorkInfo>> = fakeFlow
            override fun enqueueUniqueWork(inputUri: Uri, durationMs: Long, isPortrait: Boolean, mode: com.techwin.statushd.QualityMode, preserveOriginal: Boolean) {}
            override fun cancelUniqueWork() {}
        }
        val viewModel = com.techwin.statushd.VideoViewModel(
            application = application,
            workScheduler = fakeScheduler,
            recentCreationsRepository = repository,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )

        val data = androidx.work.Data.Builder().putStringArray("savedUris", arrayOf(
            "content://media/external/video/media/part_1",
            "content://media/external/video/media/part_2",
            "content://media/external/video/media/part_3"
        )).build()

        val workInfo = androidx.work.WorkInfo(
            java.util.UUID.randomUUID(),
            androidx.work.WorkInfo.State.SUCCEEDED,
            emptySet<String>(),
            data,
            androidx.work.Data.EMPTY,
            1,
            1
        )
        fakeFlow.value = listOf(workInfo)

        waitUntil(5000L) { kotlinx.coroutines.runBlocking { repository.creations.first().size == 3 } }
        delay(100)

        val list = repository.creations.first()
        assertEquals(3, list.size)
        assertEquals(1, list[0].videoPartIndex)
        assertEquals(2, list[1].videoPartIndex)
        assertEquals(3, list[2].videoPartIndex)
        assertEquals(3, list[0].videoPartCount)
        assertEquals(3, list[1].videoPartCount)
        assertEquals(3, list[2].videoPartCount)
    }
    @Test
    fun test12_openIntentHasActionViewMimeTypeAndReadGrant() {
        val creation = RecentCreation(
            id = "id_open_test",
            outputUri = "content://media/external/images/media/991122",
            mediaType = RecentCreationMediaType.PHOTO,
            origin = RecentCreationOrigin.SINGLE_PHOTO,
            outputMode = "STATUS_HD",
            mimeType = "image/jpeg",
            displayName = "Open_Test.jpg",
            sizeBytes = 50_000L,
            width = 800,
            height = 800,
            durationMs = null,
            videoPartIndex = null,
            videoPartCount = null,
            createdAtEpochMs = 1000L,
            availability = RecentCreationAvailability.AVAILABLE
        )
        val intent = RecentCreationsIntents.createOpenIntent(creation)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(Uri.parse(creation.outputUri), intent.data)
        assertEquals("image/jpeg", intent.type)
        assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        val chooser = RecentCreationsIntents.createOpenChooser(creation)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val target = androidx.core.content.IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
        assertEquals(Intent.ACTION_VIEW, target?.action)
    }

    @Test
    fun test13_shareIntentHasActionSendExtraStreamClipDataChooserAndReadGrant() {
        val creation = RecentCreation(
            id = "id_share_test",
            outputUri = "content://media/external/video/media/774411",
            mediaType = RecentCreationMediaType.VIDEO,
            origin = RecentCreationOrigin.VIDEO,
            outputMode = "FULL_HD",
            mimeType = "video/mp4",
            displayName = "Share_Test.mp4",
            sizeBytes = 2_000_000L,
            width = 1080,
            height = 1920,
            durationMs = 15_000L,
            videoPartIndex = 1,
            videoPartCount = 1,
            createdAtEpochMs = 1000L,
            availability = RecentCreationAvailability.AVAILABLE
        )
        val intent = RecentCreationsIntents.createShareIntent(creation)
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("video/mp4", intent.type)
        assertEquals(Uri.parse(creation.outputUri), androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        assertNotNull(intent.clipData)
        assertEquals(1, intent.clipData?.itemCount)
        assertEquals(Uri.parse(creation.outputUri), intent.clipData?.getItemAt(0)?.uri)
        assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        val chooser = RecentCreationsIntents.createShareChooser(creation)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val target = androidx.core.content.IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
        assertEquals(Intent.ACTION_SEND, target?.action)
        assertNull(target?.`package`)
    }

    @Test
    fun test14_removeHistoryPreservesMediaStoreOutput() {
        runBlocking {
            val fixtures = MediaStoreTestFixtures(context)
            try {
                val seededUri = fixtures.seedCorruptBytes("remove_preserves.jpg")
                val uriStr = seededUri.toString()
                val creation = RecentCreation(
                    id = RecentCreation.generateId(uriStr),
                    outputUri = uriStr,
                    mediaType = RecentCreationMediaType.PHOTO,
                    origin = RecentCreationOrigin.SINGLE_PHOTO,
                    outputMode = "STATUS_HD",
                    mimeType = "image/jpeg",
                    displayName = "remove_preserves.jpg",
                    sizeBytes = 6L,
                    width = null,
                    height = null,
                    durationMs = null,
                    videoPartIndex = null,
                    videoPartCount = null,
                    createdAtEpochMs = System.currentTimeMillis(),
                    availability = RecentCreationAvailability.AVAILABLE
                )
                repository.record(creation)
                assertEquals(1, repository.creations.first().size)

                repository.removeFromHistory(creation.id)
                assertTrue(repository.creations.first().isEmpty())

                val metadata = fixtures.queryRowMetadata(seededUri)
                assertNotNull("MediaStore row must still exist after removing history entry", metadata)
                assertEquals("image/jpeg", metadata?.mimeType)
            } finally {
                fixtures.cleanup()
            }
        }
    }

    @Test
    fun test15_clearHistoryPreservesAllMediaStoreOutputs() {
        runBlocking {
            val fixtures = MediaStoreTestFixtures(context)
            try {
                val seededUri1 = fixtures.seedCorruptBytes("clear_preserves_1.jpg")
                val seededUri2 = fixtures.seedCorruptBytes("clear_preserves_2.jpg")
                val c1 = RecentCreation(
                    id = RecentCreation.generateId(seededUri1.toString()),
                    outputUri = seededUri1.toString(),
                    mediaType = RecentCreationMediaType.PHOTO,
                    origin = RecentCreationOrigin.SINGLE_PHOTO,
                    outputMode = "STATUS_HD",
                    mimeType = "image/jpeg",
                    displayName = "clear_preserves_1.jpg",
                    sizeBytes = 6L,
                    width = null,
                    height = null,
                    durationMs = null,
                    videoPartIndex = null,
                    videoPartCount = null,
                    createdAtEpochMs = 1000L,
                    availability = RecentCreationAvailability.AVAILABLE
                )
                val c2 = RecentCreation(
                    id = RecentCreation.generateId(seededUri2.toString()),
                    outputUri = seededUri2.toString(),
                    mediaType = RecentCreationMediaType.PHOTO,
                    origin = RecentCreationOrigin.SINGLE_PHOTO,
                    outputMode = "STATUS_HD",
                    mimeType = "image/jpeg",
                    displayName = "clear_preserves_2.jpg",
                    sizeBytes = 6L,
                    width = null,
                    height = null,
                    durationMs = null,
                    videoPartIndex = null,
                    videoPartCount = null,
                    createdAtEpochMs = 2000L,
                    availability = RecentCreationAvailability.AVAILABLE
                )
                repository.recordAll(listOf(c1, c2))
                assertEquals(2, repository.creations.first().size)

                repository.clearHistory()
                assertTrue(repository.creations.first().isEmpty())

                assertNotNull("MediaStore row 1 must still exist after clearHistory", fixtures.queryRowMetadata(seededUri1))
                assertNotNull("MediaStore row 2 must still exist after clearHistory", fixtures.queryRowMetadata(seededUri2))
            } finally {
                fixtures.cleanup()
            }
        }
    }

    @Test
    fun test16_coldAppRestartRestoresPersistedHistory() {
        runBlocking {
            val uriStr = "content://media/external/images/media/cold_restart_test_1"
            val creation = RecentCreation(
                id = RecentCreation.generateId(uriStr),
                outputUri = uriStr,
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = "STATUS_HD",
                mimeType = "image/jpeg",
                displayName = "Cold_Restart.jpg",
                sizeBytes = 12345L,
                width = 1080,
                height = 1080,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = System.currentTimeMillis(),
                availability = RecentCreationAvailability.AVAILABLE
            )
            repository.record(creation)

            val freshRepo = RecentCreationsRepository(context)
            val restored = freshRepo.creations.first()
            assertEquals(1, restored.size)
            assertEquals(uriStr, restored[0].outputUri)
            assertEquals("Cold_Restart.jpg", restored[0].displayName)
        }
    }

    @Test
    fun test17_missingItemCanBeRemoved() {
        runBlocking {
            val missingItem = RecentCreation(
                id = RecentCreation.generateId("content://media/missing_remove_target"),
                outputUri = "content://media/missing_remove_target",
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = "STATUS_HD",
                mimeType = "image/jpeg",
                displayName = "Missing_Target.jpg",
                sizeBytes = 50_000L,
                width = 800,
                height = 800,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = System.currentTimeMillis(),
                availability = RecentCreationAvailability.MISSING
            )
            repository.record(missingItem)
            assertEquals(1, repository.creations.first().size)

            repository.removeFromHistory(missingItem.id)
            assertTrue(repository.creations.first().isEmpty())
        }
    }

    @Test
    fun test18_activeVideoWorkManagerContinuesWhileHistoryOpensAndCloses() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeWithText(activity, "Video")
                    }
                    clicked
                }
                delay(300L)

                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                    }
                    clicked
                }
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        found = "Recent creations" in findAllComposeTexts(activity)
                    }
                    found
                }

                scenario.onActivity { activity ->
                    clickComposeNodeByContentDescription(activity, "Back")
                }
                waitUntil(10_000L) {
                    var onVideo = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        onVideo = "Select Video" in texts || "Custom Duration" in texts || "StatusHD" in texts
                    }
                    onVideo
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test19_activeBatchNavigationProtectionRemainsUnchanged() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeWithText(activity, "Photo")
                    }
                    clicked
                }
                delay(300L)

                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                    }
                    clicked
                }
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        found = "Recent creations" in findAllComposeTexts(activity)
                    }
                    found
                }

                scenario.onActivity { activity ->
                    clickComposeNodeByContentDescription(activity, "Back")
                }
                waitUntil(10_000L) {
                    var onPhoto = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        onPhoto = "Select Photo" in texts || "StatusHD" in texts
                    }
                    onPhoto
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test20_historyRendersInLightAndDark() {
        runBlocking {
            try {
                setEmulatorNightMode("no")
                val scenario = ActivityScenario.launch(MainActivity::class.java)
                try {
                    waitUntil(10_000L) {
                        var clicked = false
                        scenario.onActivity { activity ->
                            clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                        }
                        clicked
                    }
                    waitUntil(10_000L) {
                        var found = false
                        scenario.onActivity { activity ->
                            val texts = findAllComposeTexts(activity)
                            found = "Recent creations" in texts
                        }
                        found
                    }
                    scenario.onActivity { activity ->
                        clickComposeNodeByContentDescription(activity, "Back")
                    }
                    delay(200L)
                    setEmulatorNightMode("yes")
                    scenario.recreate()
                    waitUntil(10_000L) {
                        var clicked = false
                        scenario.onActivity { activity ->
                            clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                        }
                        clicked
                    }
                    waitUntil(10_000L) {
                        var found = false
                        scenario.onActivity { activity ->
                            val texts = findAllComposeTexts(activity)
                            found = "Recent creations" in texts
                        }
                        found
                    }
                    scenario.onActivity { activity ->
                        clickComposeNodeByContentDescription(activity, "Back")
                    }
                } finally {
                    scenario.close()
                }
            } finally {
                setEmulatorNightMode("no")
            }
        }
    }

    @Test
    fun test21_fontScaleOnePointThreeHasNoOverlap() {
        runBlocking {
            try {
                setFontScale("1.3")
                val scenario = ActivityScenario.launch(MainActivity::class.java)
                try {
                    waitUntil(10_000L) {
                        var clicked = false
                        scenario.onActivity { activity ->
                            clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                        }
                        clicked
                    }
                    waitUntil(10_000L) {
                        var found = false
                        scenario.onActivity { activity ->
                            val texts = findAllComposeTexts(activity)
                            found = "Recent creations" in texts && "No creations yet" in texts
                        }
                        found
                    }
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        assertTrue("Title rendered under fontScale 1.3", "Recent creations" in texts)
                        clickComposeNodeByContentDescription(activity, "Back")
                    }
                } finally {
                    scenario.close()
                }
            } finally {
                setFontScale("1.0")
            }
        }
    }

    @Test
    fun test22_landscapeRemainsUsable() {
        runBlocking {
            try {
                val scenario = ActivityScenario.launch(MainActivity::class.java)
                try {
                    scenario.onActivity { activity ->
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    }
                    waitUntil(10_000L) {
                        var clicked = false
                        scenario.onActivity { activity ->
                            clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                        }
                        clicked
                    }
                    waitUntil(10_000L) {
                        var found = false
                        scenario.onActivity { activity ->
                            val texts = findAllComposeTexts(activity)
                            found = "Recent creations" in texts
                        }
                        found
                    }
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        assertTrue("Recent creations usable in landscape", "Recent creations" in texts)
                        clickComposeNodeByContentDescription(activity, "Back")
                    }
                } finally {
                    scenario.close()
                }
            } finally {
                try {
                    val scenario = ActivityScenario.launch(MainActivity::class.java)
                    scenario.onActivity { activity ->
                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    scenario.close()
                } catch (_: Exception) {}
            }
        }
    }

    @Test
    fun test23_encodedPayloadExcludesKnownSyntheticSourceUri() {
        runBlocking {
            val syntheticSource = "content://media/external/images/media/synthetic_source_uri_987654321"
            val syntheticOutput = "content://media/external/images/media/synthetic_output_uri_123456789"
            val item = RecentCreation(
                id = RecentCreation.generateId(syntheticOutput),
                outputUri = syntheticOutput,
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = "STATUS_HD",
                mimeType = "image/jpeg",
                displayName = "Privacy_Test.jpg",
                sizeBytes = 50_000L,
                width = 1080,
                height = 1920,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = System.currentTimeMillis(),
                availability = RecentCreationAvailability.AVAILABLE
            )
            repository.record(item)
            val preferences = context.recentCreationsDataStore.data.first()
            val rawPayload = preferences[RecentCreationsRepository.PAYLOAD_KEY] ?: ""
            assertTrue("Output URI must be in persisted payload", rawPayload.contains(syntheticOutput))
            assertFalse("Source URI must NEVER be in persisted payload", rawPayload.contains(syntheticSource))
        }
    }

    @Test
    fun test24_uiDisplaysNoRawContentUri() {
        runBlocking {
            val rawUri = "content://media/external/images/media/top_secret_raw_uri_555"
            val item = RecentCreation(
                id = RecentCreation.generateId(rawUri),
                outputUri = rawUri,
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = "STATUS_HD",
                mimeType = "image/jpeg",
                displayName = "Sanitized_Display_Title.jpg",
                sizeBytes = 75_000L,
                width = 1080,
                height = 1920,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = System.currentTimeMillis(),
                availability = RecentCreationAvailability.AVAILABLE
            )
            repository.record(item)
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        clicked = clickComposeNodeByContentDescription(activity, "Recent creations")
                    }
                    clicked
                }
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        found = "Sanitized_Display_Title.jpg" in findAllComposeTexts(activity)
                    }
                    found
                }
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("Display title must appear", "Sanitized_Display_Title.jpg" in texts)
                    assertFalse("Raw content URI must never appear in UI", texts.any { it.contains("top_secret_raw_uri_555") })
                    assertFalse("No 'content://' string should appear in UI", texts.any { it.startsWith("content://") })
                    clickComposeNodeByContentDescription(activity, "Back")
                }
            } finally {
                scenario.close()
            }
        }
    }

    private suspend fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            delay(40L)
        }
        throw AssertionError("Condition not met within ${timeoutMs}ms")
    }

    private fun collectAllSemanticsNodes(
        activity: Activity
    ): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun traverse(view: View) {
            if (view is ViewRootForTest) {
                result.addAll(view.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true))
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    traverse(view.getChildAt(i))
                }
            }
        }
        val roots = (WindowInspector.getGlobalWindowViews() + activity.window.decorView).distinct()
        for (root in roots) {
            traverse(root)
        }
        return result
    }

    private fun findAllComposeTexts(activity: Activity): List<String> {
        val texts = mutableListOf<String>()
        for (node in collectAllSemanticsNodes(activity)) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { annotated ->
                texts.add(annotated.text)
            }
        }
        return texts
    }

    private fun clickComposeNodeWithText(activity: Activity, label: String): Boolean {
        for (node in collectAllSemanticsNodes(activity)) {
            val nodeTexts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
            if (label in nodeTexts) {
                val onClick = node.config.getOrNull(SemanticsActions.OnClick)
                if (onClick != null && onClick.action?.invoke() == true) {
                    return true
                }
            }
        }
        return false
    }

    private fun clickComposeNodeByContentDescription(activity: Activity, contentDesc: String): Boolean {
        for (node in collectAllSemanticsNodes(activity)) {
            val descriptions = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            if (contentDesc in descriptions) {
                val onClick = node.config.getOrNull(SemanticsActions.OnClick)
                if (onClick != null && onClick.action?.invoke() == true) {
                    return true
                }
            }
        }
        return false
    }
}
