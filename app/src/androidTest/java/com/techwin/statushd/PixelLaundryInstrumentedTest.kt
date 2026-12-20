package com.techwin.statushd

import android.app.Activity
import android.content.ContentValues
import android.content.Context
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
import com.techwin.statushd.storage.SourceSizeProvider
import com.techwin.statushd.storage.StorageAvailability
import com.techwin.statushd.storage.StoragePreflightTestHooks
import com.techwin.statushd.ui.components.PixelLaundryArtwork
import com.techwin.statushd.ui.theme.AppThemeMode
import com.techwin.statushd.ui.theme.StatusHDTheme
import com.techwin.statushd.ui.theme.ThemePreferenceRepository
import com.techwin.statushd.ui.video.VideoScreenContent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

@RunWith(AndroidJUnit4::class)
class PixelLaundryInstrumentedTest {

    private lateinit var context: Context
    private lateinit var repository: ThemePreferenceRepository
    private lateinit var fixtures: MediaStoreTestFixtures
    private var originalNightMode: String = "no"
    private var originalFontScale: String = "1.0"
    private var originalAnimatorScale: String = "1.0"
    private val trackedVideoUris = mutableSetOf<Uri>()

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        repository = ThemePreferenceRepository(context)
        fixtures = MediaStoreTestFixtures(context)
        originalNightMode = readEmulatorNightMode()
        originalFontScale = readFontScale()
        originalAnimatorScale = readAnimatorDurationScale()
        StoragePreflightTestHooks.reset()
        WorkManager.getInstance(context).cancelAllWork().result.get()
        WorkManager.getInstance(context).pruneWork().result.get()
        repository.setThemeMode(AppThemeMode.SYSTEM)
    }

    @After
    fun tearDown() = runBlocking {
        try {
            StoragePreflightTestHooks.reset()
            WorkManager.getInstance(context).cancelAllWork().result.get()
            WorkManager.getInstance(context).pruneWork().result.get()
            for (uri in trackedVideoUris) {
                try {
                    context.contentResolver.delete(uri, null, null)
                } catch (_: Exception) {}
            }
            trackedVideoUris.clear()
            repository.setThemeMode(AppThemeMode.SYSTEM)
            setEmulatorNightMode(originalNightMode)
            setFontScale(originalFontScale)
            setAnimatorDurationScale(originalAnimatorScale)
        } finally {
            fixtures.cleanup()
            assertEquals(
                "Cleanup must leave no lingering test-prefix rows in MediaStore",
                0,
                fixtures.countLingeringTestPrefixRows()
            )
        }
    }

    @Test
    fun processingUi_showsOnlyTitleRealPercentageAndCancel_noStageLabelsOrPlayfulText(): Unit = runBlocking {
        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)
        viewModel.selectVideo(Uri.parse("content://statushd.test/video.mp4"), 45_000L, 1080, 1920, 4500)
        scheduler.emitRunning(34)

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
                    ok = "Preparing your video" in texts && "34%" in texts && "Cancel" in texts
                }
                ok
            }

            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                val forbidden = listOf(
                    "Prepare video",
                    "Preparing",
                    "Encoding",
                    "Saving",
                    "ETA",
                    "remaining",
                    "WhatsApp",
                    "laundry",
                    "sock",
                    "Mbps",
                    "fps"
                )
                for (word in forbidden) {
                    assertFalse("Forbidden text '$word' must not appear", word in texts)
                }
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun artwork_exposesOneMergedProgressNode_andDecorativeChildrenAreNotFocusable(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    StatusHDTheme(darkTheme = false) {
                        PixelLaundryArtwork(
                            progressPercent = 47,
                            expectedPartCount = 2
                        )
                    }
                }
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = findNodesWithContentDescription(activity, "Video preparation").isNotEmpty()
                }
                ok
            }

            scenario.onActivity { activity ->
                val mergedMatches = findNodesWithContentDescription(activity, "Video preparation", mergingEnabled = true)
                assertEquals(1, mergedMatches.size)
                val node = mergedMatches.first()
                assertEquals("47 percent complete", node.config.getOrNull(SemanticsProperties.StateDescription))
                assertEquals(
                    ProgressBarRangeInfo(0.47f, 0f..1f),
                    node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
                )
                assertFalse(SemanticsProperties.Focused in node.config)
                assertFalse(SemanticsActions.OnClick in node.config)
                assertTrue(node.children.isEmpty())

                // Unmerged tree must also have no separate decorative focusable/clickable targets
                val unmergedNodes = collectAllSemanticsNodes(activity, mergingEnabled = false)
                val focusableCount = unmergedNodes.count { SemanticsProperties.Focused in it.config }
                assertEquals(0, focusableCount)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun progressClampingAndUnchangedStability_reflectedInSemanticsAndUi(): Unit = runBlocking {
        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)
        viewModel.selectVideo(Uri.parse("content://statushd.test/video.mp4"), 30_000L, 1080, 1920, 4500)
        scheduler.emitRunning(-12)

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
                    val node = findNodesWithContentDescription(activity, "Video preparation").firstOrNull()
                    ok = "0%" in texts &&
                        node?.config?.getOrNull(SemanticsProperties.StateDescription) == "0 percent complete" &&
                        node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) == ProgressBarRangeInfo(0f, 0f..1f)
                }
                ok
            }

            scheduler.emitRunning(135)
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val node = findNodesWithContentDescription(activity, "Video preparation").firstOrNull()
                    ok = "100%" in texts &&
                        node?.config?.getOrNull(SemanticsProperties.StateDescription) == "100 percent complete" &&
                        node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) == ProgressBarRangeInfo(1f, 0f..1f)
                }
                ok
            }

            scheduler.emitRunning(42)
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "42%" in findAllComposeTexts(activity)
                }
                ok
            }

            // Wait 1.2s with no progress update and verify scene progress remains stable at 42%
            delay(1_200.milliseconds)
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                val node = findNodesWithContentDescription(activity, "Video preparation").firstOrNull()
                assertTrue("42%" in texts)
                assertEquals("42 percent complete", node?.config?.getOrNull(SemanticsProperties.StateDescription))
                assertEquals(
                    ProgressBarRangeInfo(0.42f, 0f..1f),
                    node?.config?.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
                )
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun animationDisabled_sceneRemainsCompleteAndReflectsProgress(): Unit = runBlocking {
        setAnimatorDurationScale("0")
        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)
        viewModel.selectVideo(Uri.parse("content://statushd.test/video.mp4"), 60_000L, 1080, 1920, 4500)
        scheduler.emitRunning(65)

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
                    val node = findNodesWithContentDescription(activity, "Video preparation").firstOrNull()
                    ok = "Preparing your video" in texts &&
                        "65%" in texts &&
                        "Cancel" in texts &&
                        node?.config?.getOrNull(SemanticsProperties.StateDescription) == "65 percent complete" &&
                        node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) == ProgressBarRangeInfo(0.65f, 0f..1f)
                }
                ok
            }

            scenario.onActivity { activity ->
                val rootView = activity.window.decorView
                val bitmap = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
                try {
                    rootView.draw(Canvas(bitmap))
                    assertTrue("Reduced-motion artwork must render visible geometry", countDistinctColors(bitmap) > 3)
                } finally {
                    bitmap.recycle()
                }
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun lightAndDarkTheme_artworkRemainsVisible() = runBlocking {
        verifyThemeArtworkVisibility(darkTheme = false)
        verifyThemeArtworkVisibility(darkTheme = true)
    }

    private suspend fun verifyThemeArtworkVisibility(darkTheme: Boolean) {
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            var bgArgb = 0
            scenario.onActivity { activity ->
                activity.setContent {
                    StatusHDTheme(darkTheme = darkTheme) {
                        bgArgb = MaterialTheme.colorScheme.background.toArgb()
                        Box(
                            modifier = Modifier
                                .size(260.dp)
                                .background(MaterialTheme.colorScheme.background),
                            contentAlignment = Alignment.Center
                        ) {
                            PixelLaundryArtwork(
                                progressPercent = 55,
                                expectedPartCount = 3,
                                artworkSize = 240.dp
                            )
                        }
                    }
                }
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val node = findNodesWithContentDescription(activity, "Video preparation").firstOrNull()
                    ok = node != null && node.boundsInWindow.width > 0f && node.boundsInWindow.height > 0f
                }
                ok
            }

            scenario.onActivity { activity ->
                val node = findNodesWithContentDescription(activity, "Video preparation").first()
                val rect = node.boundsInWindow
                val rootView = activity.window.decorView
                val bitmap = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
                try {
                    rootView.draw(Canvas(bitmap))
                    var contrastedPixels = 0
                    val left = rect.left.toInt().coerceIn(0, bitmap.width - 1)
                    val right = rect.right.toInt().coerceIn(left, bitmap.width - 1)
                    val top = rect.top.toInt().coerceIn(0, bitmap.height - 1)
                    val bottom = rect.bottom.toInt().coerceIn(top, bitmap.height - 1)
                    for (y in top..bottom step 4) {
                        for (x in left..right step 4) {
                            val pixel = bitmap.getPixel(x, y)
                            if (ColorUtils.calculateContrast(pixel, bgArgb) >= 1.25) {
                                contrastedPixels++
                            }
                        }
                    }
                    assertTrue(
                        "Artwork in ${if (darkTheme) "dark" else "light"} theme must remain clearly visible against background (contrasted=$contrastedPixels)",
                        contrastedPixels > 120
                    )
                } finally {
                    bitmap.recycle()
                }
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun fontScale13_andPortraitBounds_haveNoOverlap(): Unit = runBlocking {
        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)
        viewModel.selectVideo(Uri.parse("content://statushd.test/video.mp4"), 55_000L, 1080, 1920, 4500)
        scheduler.emitRunning(50)

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            var densityPx = 1f
            scenario.onActivity { activity ->
                activity.setContent {
                    val baseDensity = LocalDensity.current
                    densityPx = baseDensity.density
                    val baseConfig = LocalConfiguration.current
                    val portraitConfig = Configuration(baseConfig).apply {
                        orientation = Configuration.ORIENTATION_PORTRAIT
                    }
                    CompositionLocalProvider(
                        LocalDensity provides Density(baseDensity.density, fontScale = 1.3f),
                        LocalConfiguration provides portraitConfig
                    ) {
                        StatusHDTheme(darkTheme = false) {
                            Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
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
                    ok = "Preparing your video" in texts && "50%" in texts && "Cancel" in texts
                }
                ok
            }

            scenario.onActivity { activity ->
                val titleBounds = findNodeBoundsByText(activity, "Preparing your video")!!
                val artworkBounds = findNodesWithContentDescription(activity, "Video preparation").first().boundsInWindow
                val pctBounds = findNodeBoundsByText(activity, "50%")!!
                val cancelBounds = findNodeBoundsByText(activity, "Cancel")!!

                assertTrue("Title must be above artwork", titleBounds.bottom <= artworkBounds.top)
                assertTrue("Artwork must be above percentage", artworkBounds.bottom <= pctBounds.top)
                assertTrue("Percentage must be above Cancel", pctBounds.bottom <= cancelBounds.top)

                val artworkWidthDp = artworkBounds.width / densityPx
                assertTrue("Portrait artwork width must be 230..280dp (was $artworkWidthDp)", artworkWidthDp in 230f..280f)
                assertTrue("Cancel touch height must be >= 48dp", (cancelBounds.height / densityPx) >= 48f)
                assertFalse("Prepare video" in findAllComposeTexts(activity))
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun landscapeBounds_placeArtworkLeftAndControlsRight_withoutOverlap(): Unit = runBlocking {
        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)
        viewModel.selectVideo(Uri.parse("content://statushd.test/video.mp4"), 55_000L, 1080, 1920, 4500)
        scheduler.emitRunning(75)

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            var densityPx = 1f
            scenario.onActivity { activity ->
                activity.setContent {
                    densityPx = LocalDensity.current.density
                    val baseConfig = LocalConfiguration.current
                    val landscapeConfig = Configuration(baseConfig).apply {
                        orientation = Configuration.ORIENTATION_LANDSCAPE
                    }
                    CompositionLocalProvider(LocalConfiguration provides landscapeConfig) {
                        StatusHDTheme(darkTheme = false) {
                            Box(modifier = Modifier.size(width = 680.dp, height = 320.dp)) {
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
                    ok = "Preparing your video" in texts && "75%" in texts && "Cancel" in texts
                }
                ok
            }

            scenario.onActivity { activity ->
                val artworkBounds = findNodesWithContentDescription(activity, "Video preparation").first().boundsInWindow
                val titleBounds = findNodeBoundsByText(activity, "Preparing your video")!!
                val pctBounds = findNodeBoundsByText(activity, "75%")!!
                val cancelBounds = findNodeBoundsByText(activity, "Cancel")!!

                assertTrue("Artwork must sit left of title in landscape", artworkBounds.right <= titleBounds.left)
                assertTrue("Artwork must sit left of percentage in landscape", artworkBounds.right <= pctBounds.left)
                assertTrue("Artwork must sit left of Cancel in landscape", artworkBounds.right <= cancelBounds.left)
                assertTrue("Title must stay above percentage", titleBounds.bottom <= pctBounds.top)
                assertTrue("Percentage must stay above Cancel", pctBounds.bottom <= cancelBounds.top)

                val artworkWidthDp = artworkBounds.width / densityPx
                assertTrue("Landscape artwork width must be 190..230dp (was $artworkWidthDp)", artworkWidthDp in 190f..230f)
                assertTrue("Cancel touch height must be >= 48dp", (cancelBounds.height / densityPx) >= 48f)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun cancelButton_invokesWorkCancellationOnce(): Unit = runBlocking {
        val scheduler = FakeVideoWorkScheduler()
        val viewModel = createTestVideoViewModel(scheduler)
        viewModel.selectVideo(Uri.parse("content://statushd.test/video.mp4"), 40_000L, 1080, 1920, 4500)
        scheduler.emitRunning(28)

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
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Cancel" in findAllComposeTexts(activity)
                }
                ready
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Cancel"))
            }

            assertEquals(1, scheduler.cancelCalls)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun syntheticVideoWorkManager_rotationPreservesWork_backgroundNavAndCancelWork(): Unit = runBlocking {
        val videoUri = createAndPublishSyntheticMp4()
        StoragePreflightTestHooks.availableStorageProviderFactory = {
            com.techwin.statushd.storage.AvailableStorageProvider {
                StorageAvailability(
                    internalCacheAvailableBytes = 800L * 1024L * 1024L,
                    sharedMediaAvailableBytes = 800L * 1024L * 1024L
                )
            }
        }

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            FrameForgeTestNavigation.navigateToCreateVideo(scenario)
            lateinit var videoViewModel: VideoViewModel
            scenario.onActivity { activity ->
                videoViewModel = ViewModelProvider(activity)[VideoViewModel::class.java]
                videoViewModel.selectVideo(videoUri, 4_000L, 360, 640, 4500)
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Prepare video" in findAllComposeTexts(activity)
                }
                ready
            }

            scenario.onActivity { activity ->
                clickComposeNodeWithText(activity, "Prepare video")
            }

            // Confirm processing UI appears, stage labels and Prepare video bar are absent
            waitUntil(15_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val descs = findAllContentDescriptions(activity)
                    ok = "Preparing your video" in texts &&
                        "Cancel" in texts &&
                        "Video preparation" in descs &&
                        "Prepare video" !in texts &&
                        "Preparing" !in texts &&
                        "Encoding" !in texts &&
                        "Saving" !in texts
                }
                ok
            }

            val initialInfos = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork("status_video_transcode")
                .get()
            assertTrue(initialInfos.isNotEmpty())
            val initialWorkId = initialInfos.first().id

            // Rotate / recreate Activity and confirm WorkManager is NOT restarted
            scenario.recreate()

            waitUntil(10_000L) {
                var recreatedOk = false
                scenario.onActivity { activity ->
                    videoViewModel = ViewModelProvider(activity)[VideoViewModel::class.java]
                    val texts = findAllComposeTexts(activity)
                    recreatedOk = "Preparing your video" in texts || "Video ready" in texts
                }
                recreatedOk
            }

            val afterRotateInfos = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork("status_video_transcode")
                .get()
            assertEquals(1, afterRotateInfos.size)
            assertEquals(initialWorkId, afterRotateInfos.first().id)

            // If still processing, verify background-navigation dialog & Cancel
            val isStillProcessing = videoViewModel.uiState.value.isProcessing
            if (isStillProcessing) {
                scenario.onActivity { activity ->
                    assertTrue(FrameForgeTestNavigation.openTools(activity))
                }

                waitUntil(10_000L) {
                    var hasDialog = false
                    scenario.onActivity { activity ->
                        hasDialog = "Video preparation is active" in findAllComposeTexts(activity)
                    }
                    hasDialog
                }

                scenario.onActivity { activity ->
                    assertTrue(clickComposeNodeWithText(activity, "Continue in background"))
                }

                waitUntil(10_000L) {
                    var onTools = false
                    scenario.onActivity { activity ->
                        onTools = "Smart Crop" in findAllComposeTexts(activity)
                    }
                    onTools
                }

                // Work was not cancelled by Continue in background
                val duringBgInfos = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork("status_video_transcode")
                    .get()
                assertTrue(duringBgInfos.first().state != WorkInfo.State.CANCELLED)

                // Return to Video workflow
                FrameForgeTestNavigation.navigateToCreateVideo(scenario)

                waitUntil(10_000L) {
                    var onVideo = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        onVideo = "Preparing your video" in texts || "Video ready" in texts
                    }
                    onVideo
                }

                if (videoViewModel.uiState.value.isProcessing) {
                    scenario.onActivity { activity ->
                        clickComposeNodeWithText(activity, "Cancel")
                    }
                    waitUntil(10_000L) {
                        val infos = WorkManager.getInstance(context)
                            .getWorkInfosForUniqueWork("status_video_transcode")
                            .get()
                        infos.firstOrNull()?.state == WorkInfo.State.CANCELLED ||
                            !videoViewModel.uiState.value.isProcessing
                    }
                }
            }

            // Track any published output URIs so tearDown removes them cleanly
            videoViewModel.uiState.value.completedUris.forEach { trackedVideoUris.add(it) }
        } finally {
            scenario.close()
        }
    }

    private fun createTestVideoViewModel(scheduler: FakeVideoWorkScheduler): VideoViewModel {
        val app = context.applicationContext as android.app.Application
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
            workScheduler = scheduler
        )
    }

    private class FakeVideoWorkScheduler : VideoWorkScheduler {
        private val flow = MutableStateFlow<List<WorkInfo>>(emptyList())
        private val workId = UUID.randomUUID()
        var cancelCalls = 0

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
            cancelCalls++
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
    }

    private fun createAndPublishSyntheticMp4(): Uri {
        val tempFile = File(context.cacheDir, "synthetic_test_input.mp4")
        if (tempFile.exists()) tempFile.delete()

        val width = 360
        val height = 640
        val fps = 30
        val totalFrames = 120 // 4 seconds
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 1_200_000)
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
                    canvas.drawColor(android.graphics.Color.rgb(24, 34, 52))
                    paint.color = android.graphics.Color.rgb(55, 222, 131)
                    val boxX = (frame * 3f) % (width - 80f)
                    canvas.drawRect(boxX, 200f, boxX + 80f, 280f, paint)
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
            put(MediaStore.Video.Media.DISPLAY_NAME, "${fixtures.testRunPrefix}_synthetic.mp4")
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
        return uri
    }

    private fun countDistinctColors(bitmap: Bitmap): Int {
        val set = HashSet<Int>()
        for (y in 0 until bitmap.height step 6) {
            for (x in 0 until bitmap.width step 6) {
                set.add(bitmap.getPixel(x, y))
                if (set.size > 16) return set.size
            }
        }
        return set.size
    }

    private suspend fun waitUntil(timeoutMs: Long, condition: suspend () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            delay(40.milliseconds)
        }
        throw AssertionError("Condition not met within ${timeoutMs}ms")
    }

    private fun readEmulatorNightMode(): String {
        val output = executeShell("cmd uimode night")
        val value = output.substringAfter("Night mode:", "").trim().lowercase()
        return when (value) {
            "yes", "no", "auto" -> value
            else -> "no"
        }
    }

    private fun setEmulatorNightMode(mode: String) {
        val normalized = when (mode) {
            "yes", "no", "auto" -> mode
            else -> "no"
        }
        executeShell("cmd uimode night $normalized")
    }

    private fun readFontScale(): String {
        val output = executeShell("settings get system font_scale").trim()
        return if (output.toFloatOrNull() != null) output else "1.0"
    }

    private fun setFontScale(scale: String) {
        val value = scale.toFloatOrNull() ?: 1.0f
        executeShell("settings put system font_scale $value")
    }

    private fun readAnimatorDurationScale(): String {
        val output = executeShell("settings get global animator_duration_scale").trim()
        return if (output.toFloatOrNull() != null) output else "1.0"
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

    private fun collectSemanticsFromRoot(root: View, mergingEnabled: Boolean): List<SemanticsNode> {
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
        traverse(root)
        return result
    }

    private fun collectAllSemanticsNodes(
        activity: Activity,
        mergingEnabled: Boolean = true
    ): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        val roots = (WindowInspector.getGlobalWindowViews() + activity.window.decorView).distinct()
        for (root in roots) {
            result.addAll(collectSemanticsFromRoot(root, mergingEnabled))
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
        description: String,
        mergingEnabled: Boolean = true
    ): List<SemanticsNode> {
        return collectAllSemanticsNodes(activity, mergingEnabled).filter { node ->
            description in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
    }

    private fun findNodeBoundsByText(activity: Activity, label: String): androidx.compose.ui.geometry.Rect? {
        return collectAllSemanticsNodes(activity, mergingEnabled = true)
            .firstOrNull { node ->
                label in node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
            }?.boundsInWindow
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
}
