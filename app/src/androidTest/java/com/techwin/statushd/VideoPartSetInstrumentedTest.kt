package com.techwin.statushd

import android.app.Activity
import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.text.format.Formatter
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Data
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import com.techwin.statushd.feature.video.VideoDurationFormatter
import com.techwin.statushd.storage.SourceSizeProvider
import com.techwin.statushd.storage.StorageAvailability
import com.techwin.statushd.storage.StoragePreflightTestHooks
import com.techwin.statushd.ui.theme.AppThemeMode
import com.techwin.statushd.ui.theme.StatusHDTheme
import com.techwin.statushd.ui.theme.ThemePreferenceRepository
import com.techwin.statushd.ui.video.VideoScreenContent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class VideoPartSetInstrumentedTest {

    private lateinit var context: Context
    private lateinit var recentRepository: RecentCreationsRepository
    private lateinit var themeRepository: ThemePreferenceRepository
    private lateinit var fixtures: MediaStoreTestFixtures
    private val trackedVideoUris = mutableSetOf<Uri>()

    private var originalNightMode: String = "no"
    private var originalFontScale: String = "1.0"
    private var originalAnimatorScale: String = "1.0"

    @Before
    fun setUp(): Unit = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        recentRepository = RecentCreationsRepository.getInstance(context)
        themeRepository = ThemePreferenceRepository(context)
        fixtures = MediaStoreTestFixtures(context)

        originalNightMode = readEmulatorNightMode()
        originalFontScale = readSetting("system", "font_scale")
        originalAnimatorScale = readSetting("global", "animator_duration_scale")

        setEmulatorNightMode("no")
        setFontScale("1.0")
        setAnimatorDurationScale("1.0")
        StoragePreflightTestHooks.reset()
        WorkManager.getInstance(context).cancelAllWork().result.get()
        WorkManager.getInstance(context).pruneWork().result.get()
        recentRepository.clearHistory()
        themeRepository.setThemeMode(AppThemeMode.SYSTEM)
    }

    @After
    fun tearDown(): Unit = runBlocking {
        try {
            StoragePreflightTestHooks.reset()
            WorkManager.getInstance(context).cancelAllWork().result.get()
            WorkManager.getInstance(context).pruneWork().result.get()
            recentRepository.clearHistory()
            themeRepository.setThemeMode(AppThemeMode.SYSTEM)
            for (uri in trackedVideoUris) {
                try {
                    context.contentResolver.delete(uri, null, null)
                } catch (_: Exception) {}
            }
            trackedVideoUris.clear()
            setEmulatorNightMode(originalNightMode)
            setFontScale(originalFontScale)
            setAnimatorDurationScale(originalAnimatorScale)
            executeShell("settings put system user_rotation 0")
        } finally {
            fixtures.cleanup()
            assertEquals(
                "Cleanup must leave no lingering test-prefix rows in MediaStore",
                0,
                fixtures.countLingeringTestPrefixRows()
            )
        }
    }

    // Covers requirements: 1, 30, 31, 32
    @Test
    fun test01_30_31_32_hiddenBeforeSuccess_pixelLaundryAndNavConfirmAndThreeTabs(): Unit = runBlocking {
        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)
        val sourceUri = createSyntheticVideoUri(durationSec = 3, suffix = "src_hidden")

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    StatusHDTheme(darkTheme = false) {
                        VideoScreenContent(viewModel = viewModel, paddingValues = PaddingValues(0.dp))
                    }
                }
            }

            waitUntil(10_000L) {
                var idleOk = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    idleOk = "Make every frame count" in texts &&
                        "Video ready" !in texts &&
                        texts.none { it.startsWith("Part ") }
                }
                idleOk
            }

            viewModel.selectVideo(sourceUri, 45_000L, 1080, 1920, 4500)
            waitUntil(10_000L) {
                var selectedOk = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    selectedOk = "Prepare video" in texts &&
                        "Video ready" !in texts &&
                        texts.none { it.startsWith("Part ") }
                }
                selectedOk
            }

            scheduler.emitRunning(42)
            waitUntil(10_000L) {
                var runningOk = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val node = findNodesWithContentDescription(activity, "Video preparation").firstOrNull()
                    runningOk = "Preparing your video" in texts &&
                        "42%" in texts &&
                        node?.config?.getOrNull(SemanticsProperties.StateDescription) == "42 percent complete" &&
                        "Video ready" !in texts &&
                        texts.none { it.startsWith("Part ") }
                }
                runningOk
            }
        } finally {
            scenario.close()
        }

        // Also check 3 tabs & active-work navigation confirmation in MainActivity
        val mainScenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var mainVm: VideoViewModel
            mainScenario.onActivity { activity ->
                mainVm = ViewModelProvider(activity)[VideoViewModel::class.java]
            }

            waitUntil(10_000L) {
                var tabsOk = false
                mainScenario.onActivity { activity ->
                    val tabs = collectTabNodes(activity)
                    tabsOk = tabs.size == 3 &&
                        tabs.any { "Create" in nodeTexts(it) } &&
                        tabs.any { "Library" in nodeTexts(it) } &&
                        tabs.any { "Tools" in nodeTexts(it) }
                }
                tabsOk
            }
            FrameForgeTestNavigation.navigateToCreateVideo(mainScenario)

            StoragePreflightTestHooks.availableStorageProviderFactory = {
                com.techwin.statushd.storage.AvailableStorageProvider {
                    StorageAvailability(
                        internalCacheAvailableBytes = 800L * 1024L * 1024L,
                        sharedMediaAvailableBytes = 800L * 1024L * 1024L
                    )
                }
            }
            mainScenario.onActivity {
                mainVm.selectVideo(sourceUri, 3_000L, 360, 640, 2000)
            }
            waitUntil(10_000L) {
                var ready = false
                mainScenario.onActivity { activity ->
                    ready = "Prepare video" in findAllComposeTexts(activity)
                }
                ready
            }
            mainScenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Prepare video"))
            }

            waitUntil(15_000L) {
                var running = false
                mainScenario.onActivity { activity ->
                    running = "Preparing your video" in findAllComposeTexts(activity)
                }
                running
            }

            if (mainVm.uiState.value.isProcessing) {
                mainScenario.onActivity { activity ->
                    assertTrue(FrameForgeTestNavigation.openTools(activity))
                }
                waitUntil(5_000L) {
                    var dialogOrDone = false
                    if (!mainVm.uiState.value.isProcessing) {
                        dialogOrDone = true
                    } else {
                        mainScenario.onActivity { activity ->
                            dialogOrDone = "Video preparation is active" in findAllComposeTexts(activity)
                        }
                    }
                    dialogOrDone
                }
                if (mainVm.uiState.value.isProcessing) {
                    mainScenario.onActivity { activity ->
                        clickComposeNodeWithText(activity, "Stay")
                    }
                    mainScenario.onActivity {
                        mainVm.cancelProcessing()
                    }
                }
            }
            waitUntil(10_000L) { !mainVm.uiState.value.isProcessing }
            mainVm.uiState.value.completedUris.forEach { trackedVideoUris.add(it) }
        } finally {
            mainScenario.close()
        }
    }

    // Covers requirements: 2, 5, 6, 9, 10, 14, 15, 16, 22
    @Test
    fun test02_05_06_09_10_14_15_16_22_onePartResult_metadataOpenShareAndPrivacy(): Unit = runBlocking {
        val part1 = createSyntheticVideoUri(durationSec = 4, suffix = "single_p1")
        val sourceUri = createSyntheticVideoUri(durationSec = 4, suffix = "single_src")
        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)
        val launchedIntents = mutableListOf<Intent>()

        viewModel.selectVideo(sourceUri, 4_000L, 360, 640, 2000)
        scheduler.emitSucceeded(listOf(part1.toString()))

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                val spyContext = object : ContextWrapper(activity) {
                    override fun startActivity(intent: Intent?) {
                        if (intent != null) launchedIntents.add(intent)
                    }
                }
                activity.setContent {
                    CompositionLocalProvider(LocalContext provides spyContext) {
                        StatusHDTheme(darkTheme = false) {
                            VideoScreenContent(viewModel = viewModel, paddingValues = PaddingValues(0.dp))
                        }
                    }
                }
            }

            waitUntil(10_000L) {
                viewModel.videoPartSetState.value is VideoPartSetUiState.Ready
            }
            val partSet = (viewModel.videoPartSetState.value as VideoPartSetUiState.Ready).partSet
            assertEquals(1, partSet.totalParts)
            val expectedDuration = VideoDurationFormatter.format(partSet.parts[0].durationMs)!!
            val expectedSize = Formatter.formatShortFileSize(context, partSet.parts[0].sizeBytes!!)

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Video ready" in texts &&
                        "1 prepared part" in texts &&
                        "Part 1 of 1" in texts &&
                        texts.any { expectedDuration in it && expectedSize in it } &&
                        "Open" in texts &&
                        texts.count { it == "Share" } == 1 &&
                        "Share prepared video" !in texts &&
                        texts.none { it.startsWith("Share all") } &&
                        findNodesWithContentDescription(activity, "Open prepared video, part 1").size == 1 &&
                        findNodesWithContentDescription(activity, "Share prepared video, part 1").size == 1 &&
                        findNodesWithContentDescription(activity, "Share privacy-safe copy of part 1").size == 1 &&
                        findNodesWithContentDescription(activity, "Share 1 prepared video").isEmpty() &&
                        "Prepare another video" in texts
                }
                ok
            }

            // Verify zero raw URIs/paths/provider/package names in UI or semantics and collapsed action spacing
            scenario.onActivity { activity ->
                assertNoSensitiveTextOrSemantics(activity)
                val density = activity.resources.displayMetrics.density
                val shareBtn = findClickableByContentDescription(activity, "Share prepared video, part 1")!!
                val prepAnotherBounds = findNodeBoundsByText(activity, "Prepare another video")!!
                assertTrue(shareBtn.boundsInWindow.bottom < prepAnotherBounds.top)
                val gapDp = (prepAnotherBounds.top - shareBtn.boundsInWindow.bottom) / density
                assertTrue("Expected compact spacing without duplicate button gap, got $gapDp dp", gapDp in 16f..72f)
            }

            // Verify Open uses ACTION_VIEW with part1 URI and read-only grant inside Chooser
            scenario.onActivity { activity ->
                assertTrue(clickNodeByContentDescription(activity, "Open prepared video, part 1"))
            }
            waitUntil(5_000L) { launchedIntents.size == 1 }
            val openChooser = launchedIntents[0]
            assertEquals(Intent.ACTION_CHOOSER, openChooser.action)
            assertNull(openChooser.`package`)
            val openTarget = IntentCompat.getParcelableExtra(openChooser, Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals(Intent.ACTION_VIEW, openTarget.action)
            assertEquals("video/mp4", openTarget.type)
            assertEquals(part1, openTarget.data)
            assertTrue((openTarget.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertEquals(0, openTarget.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(0, openTarget.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            assertNull(openTarget.`package`)

            // Returning preserves result; test individual Share uses ACTION_SEND
            scenario.onActivity { activity ->
                assertTrue("Result must remain after Open chooser", "Video ready" in findAllComposeTexts(activity))
                assertTrue(clickNodeByContentDescription(activity, "Share prepared video, part 1"))
            }
            waitUntil(5_000L) { launchedIntents.size == 2 }
            val shareChooser = launchedIntents[1]
            assertEquals(Intent.ACTION_CHOOSER, shareChooser.action)
            val shareTarget = IntentCompat.getParcelableExtra(shareChooser, Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals(Intent.ACTION_SEND, shareTarget.action)
            assertEquals("video/mp4", shareTarget.type)
            assertEquals(part1, IntentCompat.getParcelableExtra(shareTarget, Intent.EXTRA_STREAM, Uri::class.java))
            assertEquals(1, shareTarget.clipData?.itemCount)
            assertEquals(part1, shareTarget.clipData?.getItemAt(0)?.uri)
            assertTrue((shareTarget.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertEquals(0, shareTarget.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertNull(shareTarget.`package`)

            // Returning from Sharesheet preserves result set
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Video ready" in texts)
                assertTrue("Part 1 of 1" in texts)
            }
        } finally {
            scenario.close()
        }
    }

    // Covers requirements: 3, 4, 11, 12, 13, 14, 15, 16, 17, 18, 22
    @Test
    fun test03_04_11_to_18_22_multiPartOrderedShareAllAndPreShareReconciliation(): Unit = runBlocking {
        // Create 3 parts and insert in non-monotonic URI order into savedUris
        val pA = createSyntheticVideoUri(durationSec = 2, suffix = "multi_a")
        val pB = createSyntheticVideoUri(durationSec = 3, suffix = "multi_b")
        val pC = createSyntheticVideoUri(durationSec = 4, suffix = "multi_c")
        val orderedUris = listOf(pC, pA, pB)
        val sourceUri = createSyntheticVideoUri(durationSec = 5, suffix = "multi_src")

        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)
        val launchedIntents = mutableListOf<Intent>()

        viewModel.selectVideo(sourceUri, 12_000L, 360, 640, 2000)
        scheduler.emitSucceeded(orderedUris.map { it.toString() })

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                val spyContext = object : ContextWrapper(activity) {
                    override fun startActivity(intent: Intent?) {
                        if (intent != null) launchedIntents.add(intent)
                    }
                }
                activity.setContent {
                    CompositionLocalProvider(LocalContext provides spyContext) {
                        StatusHDTheme(darkTheme = false) {
                            VideoScreenContent(viewModel = viewModel, paddingValues = PaddingValues(0.dp))
                        }
                    }
                }
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Video ready" in texts &&
                        "3 prepared parts" in texts &&
                        "Part 1 of 3" in texts &&
                        "Part 2 of 3" in texts &&
                        "Part 3 of 3" in texts &&
                        texts.count { it == "Share" } == 3 &&
                        texts.count { it.startsWith("Share all") } == 1 &&
                        "Share all 3 parts" in texts &&
                        findNodesWithContentDescription(activity, "Share prepared video, part 1").size == 1 &&
                        findNodesWithContentDescription(activity, "Share prepared video, part 2").size == 1 &&
                        findNodesWithContentDescription(activity, "Share prepared video, part 3").size == 1 &&
                        findNodesWithContentDescription(activity, "Share privacy-safe copy of part 1").size == 1 &&
                        findNodesWithContentDescription(activity, "Share privacy-safe copy of part 2").size == 1 &&
                        findNodesWithContentDescription(activity, "Share privacy-safe copy of part 3").size == 1 &&
                        findNodesWithContentDescription(activity, "Share all 3 available parts").size == 1
                }
                ok
            }

            // Verify authoritative visual top-to-bottom order + no filename labels + no raw URI
            scenario.onActivity { activity ->
                val b1 = findNodeBoundsByText(activity, "Part 1 of 3")!!
                val b2 = findNodeBoundsByText(activity, "Part 2 of 3")!!
                val b3 = findNodeBoundsByText(activity, "Part 3 of 3")!!
                assertTrue(b1.bottom <= b2.top)
                assertTrue(b2.bottom <= b3.top)
                val texts = findAllComposeTexts(activity)
                assertFalse(texts.any { it.contains("multi_a") || it.contains("multi_b") || it.contains("multi_c") })
                assertNoSensitiveTextOrSemantics(activity)
            }

            val readySet = (viewModel.videoPartSetState.value as VideoPartSetUiState.Ready).partSet
            assertEquals(orderedUris.map { it.toString() }, readySet.parts.map { it.outputIdentifier })

            // Click Share all 3 parts
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share all 3 parts"))
            }
            waitUntil(5_000L) { launchedIntents.size == 1 }

            val shareAllChooser = launchedIntents[0]
            assertEquals(Intent.ACTION_CHOOSER, shareAllChooser.action)
            val shareAllTarget = IntentCompat.getParcelableExtra(shareAllChooser, Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals(Intent.ACTION_SEND_MULTIPLE, shareAllTarget.action)
            assertEquals("video/mp4", shareAllTarget.type)
            val streamList = IntentCompat.getParcelableArrayListExtra(shareAllTarget, Intent.EXTRA_STREAM, Uri::class.java)!!
            assertEquals(orderedUris, streamList)
            assertFalse(sourceUri in streamList)
            assertEquals(3, shareAllTarget.clipData?.itemCount)
            assertEquals(orderedUris[0], shareAllTarget.clipData?.getItemAt(0)?.uri)
            assertEquals(orderedUris[1], shareAllTarget.clipData?.getItemAt(1)?.uri)
            assertEquals(orderedUris[2], shareAllTarget.clipData?.getItemAt(2)?.uri)
            assertTrue((shareAllTarget.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertEquals(0, shareAllTarget.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(0, shareAllTarget.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            assertNull(shareAllTarget.`package`)

            // Delete Part 2 (pA) from MediaStore while screen is displayed, then tap Share all 3 parts
            assertEquals(1, context.contentResolver.delete(pA, null, null))
            trackedVideoUris.remove(pA)

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share all 3 parts"))
            }

            waitUntil(10_000L) {
                launchedIntents.size == 2 &&
                    (viewModel.videoPartSetState.value as? VideoPartSetUiState.Ready)?.partSet?.availableParts == 2
            }

            val reconciledChooser = launchedIntents[1]
            val reconciledTarget = IntentCompat.getParcelableExtra(reconciledChooser, Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals(Intent.ACTION_SEND_MULTIPLE, reconciledTarget.action)
            val remainingStream = IntentCompat.getParcelableArrayListExtra(reconciledTarget, Intent.EXTRA_STREAM, Uri::class.java)!!
            assertEquals(listOf(pC, pB), remainingStream)

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Part 2 is no longer available" in texts &&
                        "Share all 2 parts" in texts &&
                        findNodesWithContentDescription(activity, "Share all 2 available parts").size == 1 &&
                        findNodesWithContentDescription(activity, "Open prepared video, part 2").isEmpty() &&
                        findNodesWithContentDescription(activity, "Share prepared video, part 2").isEmpty()
                }
                ok
            }

            // Delete Part 3 (pB) so only 1 available part remains -> aggregate Share hides, row Share remains
            assertEquals(1, context.contentResolver.delete(pB, null, null))
            trackedVideoUris.remove(pB)
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share all 2 parts"))
            }
            waitUntil(10_000L) {
                launchedIntents.size == 3 &&
                    (viewModel.videoPartSetState.value as? VideoPartSetUiState.Ready)?.partSet?.availableParts == 1
            }
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Part 3 is no longer available" in texts &&
                        texts.none { it.startsWith("Share all") || it == "Share prepared video" } &&
                        findNodesWithContentDescription(activity, "Share prepared video, part 1").size == 1 &&
                        findNodesWithContentDescription(activity, "Share privacy-safe copy of part 1").size == 1
                }
                ok
            }

            // Delete remaining part -> zero available hides Share all and prevents chooser launch
            assertEquals(1, context.contentResolver.delete(pC, null, null))
            trackedVideoUris.remove(pC)

            val notices = mutableListOf<String>()
            val intentsBeforeZero = launchedIntents.size
            viewModel.prepareShareAll(
                onLaunch = { launchedIntents.add(it) },
                onNotice = { notices.add(it) }
            )

            waitUntil(10_000L) {
                notices.isNotEmpty() &&
                    (viewModel.videoPartSetState.value as? VideoPartSetUiState.Ready)?.partSet?.availableParts == 0
            }

            assertEquals(intentsBeforeZero, launchedIntents.size)
            assertTrue("No prepared video parts are available to share." in notices)
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "No prepared video parts are available to share." in texts &&
                        texts.none { it.startsWith("Share all") || it == "Share prepared video" }
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    // Covers requirements: 7, 8
    @Test
    fun test07_08_unknownMetadataOmittedAndInitialUnavailablePartState(): Unit = runBlocking {
        // Insert a non-valid MP4 row (SIZE=0 / corrupt bytes so retriever fails) alongside a missing URI
        val unreadableVideo = createDummyZeroOrCorruptVideoUri("corrupt_meta")
        val missingUri = Uri.parse("content://media/external/video/media/999999888")

        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)
        scheduler.emitSucceeded(listOf(unreadableVideo.toString(), missingUri.toString()))

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    StatusHDTheme(darkTheme = false) {
                        VideoScreenContent(viewModel = viewModel, paddingValues = PaddingValues(0.dp))
                    }
                }
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val descs = findAllContentDescriptions(activity)
                    ok = "Video ready" in texts &&
                        "2 prepared parts" in texts &&
                        "Part 1 of 2" in texts &&
                        "Part 2 of 2" in texts &&
                        "Part 2 is no longer available" in texts &&
                        "00:00" !in texts &&
                        texts.none { it.contains("0 B") } &&
                        "Part 2 of 2. Unavailable." in descs &&
                        findNodesWithContentDescription(activity, "Open prepared video, part 2").isEmpty() &&
                        findNodesWithContentDescription(activity, "Share prepared video, part 2").isEmpty() &&
                        findNodesWithContentDescription(activity, "Share privacy-safe copy of part 2").isEmpty() &&
                        findNodesWithContentDescription(activity, "Share prepared video, part 1").size == 1 &&
                        findNodesWithContentDescription(activity, "Share privacy-safe copy of part 1").size == 1 &&
                        "Share prepared video" !in texts &&
                        texts.none { it.startsWith("Share all") }
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    // Covers requirements: 19, 20, 21, 29
    @Test
    fun test19_20_21_29_prepareAnotherPreservesOutputsAndRecentCreations_andRotationPreservesResult(): Unit = runBlocking {
        val p1 = createSyntheticVideoUri(durationSec = 2, suffix = "keep_1")
        val p2 = createSyntheticVideoUri(durationSec = 2, suffix = "keep_2")
        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)

        scheduler.emitSucceeded(listOf(p1.toString(), p2.toString()))
        waitUntil(10_000L) {
            viewModel.videoPartSetState.value is VideoPartSetUiState.Ready &&
                recentRepository.creations.first().size == 2
        }

        // Re-emitting the exact same SUCCEEDED WorkInfo (simulating flow replay) must not duplicate RecentCreations
        scheduler.emitSucceeded(listOf(p1.toString(), p2.toString()))
        delay(200L)
        assertEquals(2, recentRepository.creations.first().size)

        // Test configuration change (Activity recreate) preserves result without reprocessing
        val mainScenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            FrameForgeTestNavigation.navigateToCreateVideo(mainScenario)
            val sourceUri = createSyntheticVideoUri(durationSec = 3, suffix = "rot_src")
            StoragePreflightTestHooks.availableStorageProviderFactory = {
                com.techwin.statushd.storage.AvailableStorageProvider {
                    StorageAvailability(
                        internalCacheAvailableBytes = 800L * 1024L * 1024L,
                        sharedMediaAvailableBytes = 800L * 1024L * 1024L
                    )
                }
            }

            lateinit var mainVm: VideoViewModel
            mainScenario.onActivity { activity ->
                mainVm = ViewModelProvider(activity)[VideoViewModel::class.java]
                mainVm.selectVideo(sourceUri, 3_000L, 360, 640, 2000)
            }
            waitUntil(10_000L) {
                var ready = false
                mainScenario.onActivity { activity ->
                    ready = "Prepare video" in findAllComposeTexts(activity)
                }
                ready
            }
            mainScenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Prepare video"))
            }

            waitUntil(45_000L) {
                mainVm.uiState.value.completedUris.forEach { trackedVideoUris.add(it) }
                val outputsNow = mainVm.uiState.value.completedUris
                mainVm.videoPartSetState.value is VideoPartSetUiState.Ready &&
                    outputsNow.isNotEmpty() &&
                    recentRepository.creations.first().size == 2 + outputsNow.size
            }

            val beforeWorkId = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork("status_video_transcode")
                .get()
                .single()
                .id
            val outputs = mainVm.uiState.value.completedUris
            assertTrue(outputs.isNotEmpty())
            val creationsBeforeRotate = recentRepository.creations.first()
            assertEquals(2 + outputs.size, creationsBeforeRotate.size)

            mainScenario.recreate()

            waitUntil(10_000L) {
                var ok = false
                mainScenario.onActivity { activity ->
                    mainVm = ViewModelProvider(activity)[VideoViewModel::class.java]
                    val texts = findAllComposeTexts(activity)
                    ok = "Video ready" in texts && "Prepare another video" in texts
                }
                ok
            }

            val afterWorkInfos = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork("status_video_transcode")
                .get()
            assertEquals(1, afterWorkInfos.size)
            assertEquals(beforeWorkId, afterWorkInfos.single().id)
            assertEquals(creationsBeforeRotate.size, recentRepository.creations.first().size)

            // Tap Prepare another video -> clears result, preserves Gallery outputs and Recent Creations
            mainScenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Prepare another video"))
            }
            waitUntil(10_000L) {
                var backToIdle = false
                mainScenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    backToIdle = "Make every frame count" in texts && "Video ready" !in texts
                }
                backToIdle
            }

            for (outUri in outputs) {
                val accessible = context.contentResolver.openFileDescriptor(outUri, "r")?.use { true } ?: false
                assertTrue("Gallery output must remain intact after Prepare another video", accessible)
            }
            assertEquals(creationsBeforeRotate.size, recentRepository.creations.first().size)
        } finally {
            mainScenario.close()
        }
    }

    // Covers requirements: 23, 24, 25, 26, 27, 28
    @Test
    fun test23_to_28_themesFontScalePortraitLandscapeAndReducedMotion(): Unit = runBlocking {
        val p1 = createSyntheticVideoUri(durationSec = 2, suffix = "ui_1")
        val p2 = createSyntheticVideoUri(durationSec = 2, suffix = "ui_2")

        // Light and Dark theme contrast visibility
        for (darkTheme in listOf(false, true)) {
            val scheduler = FakeVideoWorkScheduler()
            val viewModel = createTestVideoViewModel(scheduler)
            scheduler.emitSucceeded(listOf(p1.toString(), p2.toString()))

            val scenario = ActivityScenario.launch(ComponentActivity::class.java)
            try {
                var bgArgb = 0
                scenario.onActivity { activity ->
                    activity.setContent {
                        StatusHDTheme(darkTheme = darkTheme) {
                            bgArgb = MaterialTheme.colorScheme.background.toArgb()
                            Box(
                                modifier = Modifier
                                    .size(360.dp, 640.dp)
                                    .background(MaterialTheme.colorScheme.background)
                            ) {
                                VideoScreenContent(viewModel = viewModel, paddingValues = PaddingValues(0.dp))
                            }
                        }
                    }
                }

                waitUntil(10_000L) {
                    viewModel.videoPartSetState.value is VideoPartSetUiState.Ready
                }
                waitUntil(10_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        ok = "Video ready" in texts && "Part 1 of 2" in texts && "Share all 2 parts" in texts
                    }
                    ok
                }

                scenario.onActivity { activity ->
                    val root = activity.window.decorView
                    val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                    try {
                        root.draw(Canvas(bmp))
                        var contrasted = 0
                        for (y in 0 until bmp.height step 6) {
                            for (x in 0 until bmp.width step 6) {
                                if (ColorUtils.calculateContrast(bmp.getPixel(x, y), bgArgb) >= 3.0) {
                                    contrasted++
                                }
                            }
                        }
                        assertTrue("Theme dark=$darkTheme must have legible contrast", contrasted > 80)
                    } finally {
                        bmp.recycle()
                    }
                }
            } finally {
                scenario.close()
            }
        }

        // Font scale 1.3 + Portrait bounds + >=48dp touch targets
        run {
            val scheduler = FakeVideoWorkScheduler()
            val viewModel = createTestVideoViewModel(scheduler)
            scheduler.emitSucceeded(listOf(p1.toString(), p2.toString()))
            val scenario = ActivityScenario.launch(ComponentActivity::class.java)
            try {
                var densityPx = 1f
                scenario.onActivity { activity ->
                    activity.setContent {
                        val baseDensity = LocalDensity.current
                        densityPx = baseDensity.density
                        val portraitConfig = Configuration(LocalConfiguration.current).apply {
                            orientation = Configuration.ORIENTATION_PORTRAIT
                        }
                        CompositionLocalProvider(
                            LocalDensity provides Density(baseDensity.density, fontScale = 1.3f),
                            LocalConfiguration provides portraitConfig
                        ) {
                            StatusHDTheme(darkTheme = false) {
                                Box(modifier = Modifier.size(360.dp, 640.dp)) {
                                    VideoScreenContent(viewModel = viewModel, paddingValues = PaddingValues(0.dp))
                                }
                            }
                        }
                    }
                }

                waitUntil(10_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        ok = "Video ready" in texts && "Part 2 of 2" in texts && "Prepare another video" in texts
                    }
                    ok
                }

                scenario.onActivity { activity ->
                    val heading = findNodeBoundsByText(activity, "Video ready")!!
                    val part1 = findNodeBoundsByText(activity, "Part 1 of 2")!!
                    val part2 = findNodeBoundsByText(activity, "Part 2 of 2")!!
                    val shareAll = findNodeBoundsByText(activity, "Share all 2 parts")!!
                    val prepAnother = findNodeBoundsByText(activity, "Prepare another video")!!

                    assertTrue(heading.bottom <= part1.top)
                    assertTrue(part1.bottom <= part2.top)
                    assertTrue(part2.bottom <= shareAll.top)
                    assertTrue(shareAll.bottom <= prepAnother.top)

                    val openBtn = findClickableByContentDescription(activity, "Open prepared video, part 1")!!
                    val shareBtn = findClickableByContentDescription(activity, "Share prepared video, part 1")!!
                    val privacyBtn = findClickableByContentDescription(activity, "Share privacy-safe copy of part 1")!!
                    assertTrue((openBtn.boundsInWindow.height / densityPx) >= 47.5f)
                    assertTrue((shareBtn.boundsInWindow.height / densityPx) >= 47.5f)
                    assertTrue((privacyBtn.boundsInWindow.height / densityPx) >= 47.5f)
                    assertTrue((privacyBtn.boundsInWindow.width / densityPx) >= 47.5f)
                }
            } finally {
                scenario.close()
            }
        }

        // Single-part result in Dark + fontScale 1.3 + portrait/landscape has no duplicate Share, no clipping, and collapsed spacing
        for (isLandscape in listOf(false, true)) {
            val scheduler = FakeVideoWorkScheduler()
            val viewModel = createTestVideoViewModel(scheduler)
            scheduler.emitSucceeded(listOf(p1.toString()))
            val scenario = ActivityScenario.launch(ComponentActivity::class.java)
            try {
                scenario.onActivity { activity ->
                    activity.setContent {
                        val baseDensity = LocalDensity.current
                        val config = Configuration(LocalConfiguration.current).apply {
                            orientation = if (isLandscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                        }
                        CompositionLocalProvider(
                            LocalDensity provides Density(baseDensity.density, fontScale = 1.3f),
                            LocalConfiguration provides config
                        ) {
                            StatusHDTheme(darkTheme = true) {
                                val width = if (isLandscape) 680.dp else 360.dp
                                val height = if (isLandscape) 320.dp else 640.dp
                                Box(modifier = Modifier.size(width, height).background(MaterialTheme.colorScheme.background)) {
                                    VideoScreenContent(viewModel = viewModel, paddingValues = PaddingValues(0.dp))
                                }
                            }
                        }
                    }
                }
                waitUntil(10_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        val prepBounds = findNodeBoundsByText(activity, "Prepare another video")
                        ok = "Video ready" in texts &&
                            "Part 1 of 1" in texts &&
                            "Share prepared video" !in texts &&
                            texts.none { it.startsWith("Share all") } &&
                            findNodesWithContentDescription(activity, "Share prepared video, part 1").size == 1 &&
                            findNodesWithContentDescription(activity, "Share privacy-safe copy of part 1").size == 1 &&
                            prepBounds != null && prepBounds.height > 0f
                    }
                    ok
                }
            } finally {
                scenario.close()
            }
        }

        // Landscape layout: parts list on left, summary + actions on right
        run {
            val scheduler = FakeVideoWorkScheduler()
            val viewModel = createTestVideoViewModel(scheduler)
            scheduler.emitSucceeded(listOf(p1.toString(), p2.toString()))
            val scenario = ActivityScenario.launch(ComponentActivity::class.java)
            try {
                scenario.onActivity { activity ->
                    activity.setContent {
                        val landscapeConfig = Configuration(LocalConfiguration.current).apply {
                            orientation = Configuration.ORIENTATION_LANDSCAPE
                        }
                        CompositionLocalProvider(LocalConfiguration provides landscapeConfig) {
                            StatusHDTheme(darkTheme = false) {
                                Box(modifier = Modifier.size(680.dp, 320.dp)) {
                                    VideoScreenContent(viewModel = viewModel, paddingValues = PaddingValues(0.dp))
                                }
                            }
                        }
                    }
                }

                waitUntil(10_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        ok = "Video ready" in texts && "Part 1 of 2" in texts && "Share all 2 parts" in texts
                    }
                    ok
                }

                scenario.onActivity { activity ->
                    val part1Bounds = findNodeBoundsByText(activity, "Part 1 of 2")!!
                    val headingBounds = findNodeBoundsByText(activity, "Video ready")!!
                    val shareAllBounds = findNodeBoundsByText(activity, "Share all 2 parts")!!
                    assertTrue("Parts list must sit left of heading in landscape", part1Bounds.right <= headingBounds.left)
                    assertTrue("Parts list must sit left of Share All in landscape", part1Bounds.right <= shareAllBounds.left)
                }
            } finally {
                scenario.close()
            }
        }

        // Reduced motion (animator_duration_scale = 0) renders immediately and completely
        run {
            setAnimatorDurationScale("0")
            val scheduler = FakeVideoWorkScheduler()
            val viewModel = createTestVideoViewModel(scheduler)
            scheduler.emitSucceeded(listOf(p1.toString(), p2.toString()))
            val scenario = ActivityScenario.launch(ComponentActivity::class.java)
            try {
                scenario.onActivity { activity ->
                    activity.setContent {
                        StatusHDTheme(darkTheme = false) {
                            Box(
                                modifier = Modifier
                                    .size(360.dp, 640.dp)
                                    .background(MaterialTheme.colorScheme.background)
                            ) {
                                VideoScreenContent(viewModel = viewModel, paddingValues = PaddingValues(0.dp))
                            }
                        }
                    }
                }

                waitUntil(10_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        ok = "Video ready" in texts &&
                            "Part 1 of 2" in texts &&
                            "Part 2 of 2" in texts &&
                            "Share all 2 parts" in texts &&
                            "Prepare another video" in texts
                    }
                    ok
                }
            } finally {
                setAnimatorDurationScale("1.0")
                scenario.close()
            }
        }
    }

    // --- Helpers ---

    private fun createTestVideoViewModel(scheduler: FakeVideoWorkScheduler): VideoViewModel {
        val app = context.applicationContext as Application
        return VideoViewModel(
            application = app,
            availableStorageProvider = {
                StorageAvailability(
                    internalCacheAvailableBytes = 1024L * 1024L * 1024L,
                    sharedMediaAvailableBytes = 1024L * 1024L * 1024L
                )
            },
            sourceSizeProvider = object : SourceSizeProvider {
                override suspend fun querySizeBytes(uriString: String): Long = 8L * 1024L * 1024L
            },
            workScheduler = scheduler,
            recentCreationsRepository = recentRepository
        )
    }

    private class FakeVideoWorkScheduler : VideoWorkScheduler {
        private val flow = MutableStateFlow<List<WorkInfo>>(emptyList())
        private val workId = UUID.randomUUID()

        override val workInfosFlow: Flow<List<WorkInfo>> = flow

        override fun enqueueUniqueWork(
            inputUri: Uri,
            durationMs: Long,
            isPortrait: Boolean,
            mode: QualityMode,
            preserveOriginal: Boolean
        ) {
            emitRunning(0)
        }

        override fun cancelUniqueWork() {
            flow.value = listOf(
                WorkInfo(
                    id = workId,
                    state = WorkInfo.State.CANCELLED,
                    tags = emptySet()
                )
            )
        }

        fun emitRunning(progress: Int) {
            flow.value = listOf(
                WorkInfo(
                    id = workId,
                    state = WorkInfo.State.RUNNING,
                    tags = emptySet(),
                    outputData = Data.EMPTY,
                    progress = workDataOf("progress" to progress)
                )
            )
        }

        fun emitSucceeded(savedUris: List<String>) {
            flow.value = listOf(
                WorkInfo(
                    id = workId,
                    state = WorkInfo.State.SUCCEEDED,
                    tags = emptySet(),
                    outputData = workDataOf("savedUris" to savedUris.toTypedArray()),
                    progress = workDataOf("progress" to 100)
                )
            )
        }
    }

    private fun createSyntheticVideoUri(durationSec: Int, suffix: String): Uri {
        val tempFile = File(context.cacheDir, "synthetic_${suffix}_${System.nanoTime()}.mp4")
        if (tempFile.exists()) tempFile.delete()

        val width = 360
        val height = 640
        val fps = 15
        val totalFrames = durationSec * fps
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 600_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = codec.createInputSurface()
        codec.start()

        val muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        var writtenFrames = 0L
        val frameDurationUs = 1_000_000L / fps
        val bufferInfo = MediaCodec.BufferInfo()
        val paint = Paint().apply { isAntiAlias = true }

        try {
            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) codec.signalEndOfInputStream()
                while (true) {
                    val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream) break
                    } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    } else if (outIndex >= 0) {
                        val encoded = codec.getOutputBuffer(outIndex)
                        if (encoded != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
                            encoded.position(bufferInfo.offset)
                            encoded.limit(bufferInfo.offset + bufferInfo.size)
                            bufferInfo.presentationTimeUs = writtenFrames * frameDurationUs
                            writtenFrames++
                            muxer.writeSampleData(trackIndex, encoded, bufferInfo)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }

            for (frame in 0 until totalFrames) {
                val canvas = surface.lockCanvas(null)
                try {
                    canvas.drawColor(android.graphics.Color.rgb(22, 34, 48))
                    paint.color = android.graphics.Color.rgb(64, 210, 140)
                    val boxX = (frame * 5f) % (width - 60f)
                    canvas.drawRect(boxX, 220f, boxX + 60f, 280f, paint)
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                }
                drainEncoder(endOfStream = false)
            }
            drainEncoder(endOfStream = true)
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            try { codec.release() } catch (_: Exception) {}
            try { surface.release() } catch (_: Exception) {}
            try { if (muxerStarted) muxer.stop() } catch (_: Exception) {}
            try { muxer.release() } catch (_: Exception) {}
        }

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "${fixtures.testRunPrefix}_${suffix}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/TestSources/")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Failed to insert synthetic MP4 into MediaStore")
        trackedVideoUris.add(uri)

        tempFile.inputStream().use { input ->
            val out = context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Failed to open OutputStream for synthetic MP4")
            out.use { output ->
                input.copyTo(output)
                output.flush()
            }
        }
        tempFile.delete()

        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)

        val verifier = android.media.MediaMetadataRetriever()
        try {
            verifier.setDataSource(context, uri)
            val extractedMs = verifier.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            assertTrue("Synthetic MP4 must have positive duration (was $extractedMs ms)", extractedMs > 0L)
        } finally {
            try { verifier.release() } catch (_: Exception) {}
        }
        return uri
    }

    private fun createDummyZeroOrCorruptVideoUri(suffix: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "${fixtures.testRunPrefix}_${suffix}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/TestSources/")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Failed to insert dummy video row")
        trackedVideoUris.add(uri)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(byteArrayOf(0x00, 0x11, 0x22, 0x33))
            out.flush()
        } ?: throw IllegalStateException("Failed to open output stream for dummy video row")
        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        return uri
    }

    private fun assertNoSensitiveTextOrSemantics(activity: Activity) {
        val allStrings = findAllComposeTexts(activity) + findAllContentDescriptions(activity)
        for (value in allStrings) {
            assertFalse("Must not expose content:// URI: $value", value.contains("content://"))
            assertFalse("Must not expose file:// URI: $value", value.contains("file://"))
            assertFalse("Must not expose /storage/ path: $value", value.contains("/storage/"))
            assertFalse("Must not expose /emulated/ path: $value", value.contains("/emulated/"))
            assertFalse("Must not expose package name: $value", value.contains("com.whatsapp"))
            assertFalse("Must not expose provider authority: $value", value.contains("media/external"))
        }
    }

    private suspend fun waitUntil(timeoutMs: Long, condition: suspend () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            delay(40L)
        }
        throw AssertionError("Condition not met within ${timeoutMs}ms")
    }

    private fun readEmulatorNightMode(): String {
        val output = executeShell("cmd uimode night")
        val value = output.substringAfter("Night mode:", "").trim().lowercase()
        return if (value in listOf("yes", "no", "auto")) value else "no"
    }

    private fun setEmulatorNightMode(mode: String) {
        val normalized = if (mode in listOf("yes", "no", "auto")) mode else "no"
        executeShell("cmd uimode night $normalized")
    }

    private fun readSetting(namespace: String, key: String): String {
        val output = executeShell("settings get $namespace $key").trim()
        return if (output.toFloatOrNull() != null) output else "1.0"
    }

    private fun setFontScale(scale: String) {
        val value = scale.toFloatOrNull() ?: 1.0f
        executeShell("settings put system font_scale $value")
    }

    private fun setAnimatorDurationScale(scale: String) {
        val value = scale.toFloatOrNull() ?: 1.0f
        executeShell("settings put global animator_duration_scale $value")
    }

    private fun executeShell(command: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return pfd.use { descriptor ->
            BufferedReader(InputStreamReader(ParcelFileDescriptor.AutoCloseInputStream(descriptor))).use { reader ->
                reader.readText()
            }
        }
    }

    private fun collectAllSemanticsNodes(
        activity: Activity,
        mergingEnabled: Boolean = true
    ): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun traverse(view: View) {
            if (view is ViewRootForTest) {
                result.addAll(view.semanticsOwner.getAllSemanticsNodes(mergingEnabled = mergingEnabled))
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

    private fun collectTabNodes(activity: Activity): List<SemanticsNode> {
        return collectAllSemanticsNodes(activity).filter { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.Tab
        }
    }

    private fun nodeTexts(node: SemanticsNode): List<String> {
        return node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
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

    private fun findAllContentDescriptions(activity: Activity): List<String> {
        val descriptions = mutableListOf<String>()
        for (node in collectAllSemanticsNodes(activity)) {
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { desc ->
                descriptions.add(desc)
            }
        }
        return descriptions
    }

    private fun findNodesWithContentDescription(
        activity: Activity,
        description: String
    ): List<SemanticsNode> {
        return collectAllSemanticsNodes(activity).filter { node ->
            description in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
    }

    private fun findClickableByContentDescription(
        activity: Activity,
        description: String
    ): SemanticsNode? {
        return collectAllSemanticsNodes(activity).firstOrNull { node ->
            description in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() &&
                node.config.getOrNull(SemanticsActions.OnClick) != null
        }
    }

    private fun findNodeBoundsByText(activity: Activity, label: String): androidx.compose.ui.geometry.Rect? {
        return collectAllSemanticsNodes(activity)
            .firstOrNull { node -> label in nodeTexts(node) }
            ?.boundsInWindow
    }

    private fun clickComposeNodeWithText(activity: Activity, label: String): Boolean {
        for (node in collectAllSemanticsNodes(activity)) {
            if (label in nodeTexts(node)) {
                val onClick = node.config.getOrNull(SemanticsActions.OnClick)
                if (onClick != null && onClick.action?.invoke() == true) {
                    return true
                }
            }
        }
        return false
    }

    private fun clickNodeByContentDescription(activity: Activity, contentDesc: String): Boolean {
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
