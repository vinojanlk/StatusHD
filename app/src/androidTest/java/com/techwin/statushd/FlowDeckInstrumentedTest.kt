package com.techwin.statushd

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import com.techwin.statushd.feature.status.SavedFolderAccessValidator
import com.techwin.statushd.feature.status.SavedStatusDigestStore
import com.techwin.statushd.feature.status.SavedStatusViewModel
import com.techwin.statushd.ui.theme.AppThemeMode
import com.techwin.statushd.ui.theme.PrimaryContainerDark
import com.techwin.statushd.ui.theme.PrimaryContainerLight
import com.techwin.statushd.ui.theme.SurfaceContainerLowLight
import com.techwin.statushd.ui.theme.SurfaceDark
import com.techwin.statushd.ui.theme.ThemePreferenceRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private class FlowDeckFakeFolderValidator : SavedFolderAccessValidator {
    override fun hasPersistedReadPermission(context: Context, treeUri: Uri): Boolean {
        return !treeUri.toString().contains("ExpiredStatuses")
    }

    override fun takePersistablePermission(context: Context, treeUri: Uri) {
        // Safe no-op for synthetic androidTest tree URIs
    }
}

@RunWith(AndroidJUnit4::class)
class FlowDeckInstrumentedTest {

    private lateinit var context: Context
    private lateinit var fixtures: MediaStoreTestFixtures
    private lateinit var recentRepository: RecentCreationsRepository
    private lateinit var digestStore: SavedStatusDigestStore
    private lateinit var themeRepository: ThemePreferenceRepository
    private val fakeValidator = FlowDeckFakeFolderValidator()

    private var originalNightMode: String = "no"
    private var originalFontScale: String = "1.0"
    private var originalAnimatorScale: String = "1.0"

    @Before
    fun setUp(): Unit = runBlocking<Unit> {
        context = ApplicationProvider.getApplicationContext()
        fixtures = MediaStoreTestFixtures(context)
        recentRepository = RecentCreationsRepository.getInstance(context)
        digestStore = SavedStatusDigestStore(context)
        themeRepository = ThemePreferenceRepository(context)

        originalNightMode = readEmulatorNightMode()
        originalFontScale = readSetting("system", "font_scale")
        originalAnimatorScale = readSetting("global", "animator_duration_scale")

        setEmulatorNightMode("no")
        setFontScale("1.0")
        setAnimatorDurationScale("1.0")
        recentRepository.clearHistory()
        digestStore.clearFolderInfo()
        themeRepository.setThemeMode(AppThemeMode.SYSTEM)
    }

    @After
    fun tearDown(): Unit = runBlocking<Unit> {
        try {
            recentRepository.clearHistory()
            digestStore.clearFolderInfo()
            themeRepository.setThemeMode(AppThemeMode.SYSTEM)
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

    @Test
    fun test01_videoIdle_showsFlowDeckHeaderModeRailAndThreeTabs(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "VIDEO" in texts &&
                        "Make every frame count" in texts &&
                        "Choose video" in texts &&
                        "Private by design" in texts &&
                        "Choose your output" in texts &&
                        "Full HD Detail" in texts &&
                        "HD Longer" in texts &&
                        "Video" in texts &&
                        "Photo" in texts &&
                        "Saved" in texts
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test02_photoIdle_morphsHeaderAndShowsBatchAction(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            clickTabAndWaitForText(scenario, "Photo", "Sharper photos, lighter files")
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("PHOTO" in texts)
                assertTrue("Choose photo" in texts)
                assertTrue("Personal metadata is not copied" in texts)
                assertTrue("Choose multiple photos" in texts)
                assertTrue("Status HD" in texts)
                assertTrue("Smaller File" in texts)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test03_savedDisconnected_showsPortalBoundaryAndCopy(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            clickTabAndWaitForText(scenario, "Saved", "Connect your status folder")
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("SAVED" in texts)
                assertTrue("Connect status folder" in texts)
                assertTrue("Keep a copy of viewed media" in texts)
                assertTrue("Choose folder" in texts)
                assertTrue("You only grant access to the folder you select." in texts)
                assertTrue("Save only media you own or have permission to keep." in texts)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test04_flowNavigationBar_glidesAcrossExactThreeTabsWithSemantics(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var tabsOk = false
                scenario.onActivity { activity ->
                    val tabNodes = collectTabNodes(activity)
                    tabsOk = tabNodes.size == 3 &&
                        tabNodes.any { "Video" in nodeTexts(it) && it.config.getOrNull(SemanticsProperties.Selected) == true } &&
                        tabNodes.any { "Photo" in nodeTexts(it) && it.config.getOrNull(SemanticsProperties.Selected) == false } &&
                        tabNodes.any { "Saved" in nodeTexts(it) && it.config.getOrNull(SemanticsProperties.Selected) == false }
                }
                tabsOk
            }

            clickTabAndWaitForText(scenario, "Photo", "Sharper photos, lighter files")
            waitUntil(10_000L) {
                var selected = false
                scenario.onActivity { activity ->
                    val tabNodes = collectTabNodes(activity)
                    selected = tabNodes.any { "Photo" in nodeTexts(it) && it.config.getOrNull(SemanticsProperties.Selected) == true }
                }
                selected
            }

            clickTabAndWaitForText(scenario, "Saved", "Connect your status folder")
            waitUntil(10_000L) {
                var selected = false
                scenario.onActivity { activity ->
                    val tabNodes = collectTabNodes(activity)
                    selected = tabNodes.any { "Saved" in nodeTexts(it) && it.config.getOrNull(SemanticsProperties.Selected) == true }
                }
                selected
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test05_topBar_hidesSubtitleOnNarrowPortraitAndShowsAllControls(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val descs = findAllContentDescriptions(activity)
                    ok = "StatusHD" in texts &&
                        "Private media preparation" !in texts &&
                        "Recent creations" in descs &&
                        "Appearance: System default" in descs &&
                        "About" in descs
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test06_topBar_showsSubtitleOnExpandedLandscapeWidth(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val descs = findAllContentDescriptions(activity)
                    ok = "StatusHD" in texts &&
                        "Private media preparation" in texts &&
                        "Recent creations" in descs &&
                        "Appearance: System default" in descs &&
                        "About" in descs
                }
                ok
            }
        } finally {
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            scenario.close()
        }
    }

    @Test
    fun test07_recentRibbon_hiddenWhenNoCreationsExist(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Make every frame count" in texts &&
                        "Recent" !in texts &&
                        "See all" !in texts
                }
                ok
            }
            clickTabAndWaitForText(scenario, "Photo", "Sharper photos, lighter files")
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertFalse("Recent" in texts)
                assertFalse("See all" in texts)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test08_recentRibbon_showsUpToThreeAvailableCreationsAndExcludesMissing(): Unit = runBlocking<Unit> {
        val uri1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val uri2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val uri3 = fixtures.seedAsset("small_500x500.jpg")
        val uri4 = fixtures.seedAsset("landscape_4000x3000.jpg")

        val now = System.currentTimeMillis()
        recentRepository.recordAllIfAbsent(
            listOf(
                RecentCreation(
                    id = "avail_1",
                    outputUri = uri1.toString(),
                    mediaType = RecentCreationMediaType.PHOTO,
                    origin = RecentCreationOrigin.SINGLE_PHOTO,
                    outputMode = "STATUS_HD",
                    mimeType = "image/jpeg",
                    displayName = "Ribbon_Photo_One.jpg",
                    sizeBytes = 200_000L,
                    width = 1440,
                    height = 1080,
                    durationMs = null,
                    videoPartIndex = null,
                    videoPartCount = null,
                    createdAtEpochMs = now + 4000,
                    availability = RecentCreationAvailability.AVAILABLE
                ),
                RecentCreation(
                    id = "missing_uri",
                    outputUri = "content://media/external/images/media/999999999",
                    mediaType = RecentCreationMediaType.PHOTO,
                    origin = RecentCreationOrigin.SINGLE_PHOTO,
                    outputMode = "STATUS_HD",
                    mimeType = "image/jpeg",
                    displayName = "Should_Not_Show_Missing.jpg",
                    sizeBytes = 100_000L,
                    width = 800,
                    height = 800,
                    durationMs = null,
                    videoPartIndex = null,
                    videoPartCount = null,
                    createdAtEpochMs = now + 5000,
                    availability = RecentCreationAvailability.AVAILABLE
                ),
                RecentCreation(
                    id = "avail_2",
                    outputUri = uri2.toString(),
                    mediaType = RecentCreationMediaType.VIDEO,
                    origin = RecentCreationOrigin.VIDEO,
                    outputMode = "FULL_HD",
                    mimeType = "video/mp4",
                    displayName = "content://storage/emulated/0/unsafe_clip.mp4",
                    sizeBytes = 900_000L,
                    width = 1080,
                    height = 1920,
                    durationMs = 28_000L,
                    videoPartIndex = 1,
                    videoPartCount = 2,
                    createdAtEpochMs = now + 3000,
                    availability = RecentCreationAvailability.AVAILABLE
                ),
                RecentCreation(
                    id = "avail_3",
                    outputUri = uri3.toString(),
                    mediaType = RecentCreationMediaType.PHOTO,
                    origin = RecentCreationOrigin.BATCH_PHOTO,
                    outputMode = "SMALLER_FILE",
                    mimeType = "image/jpeg",
                    displayName = "Ribbon_Photo_Three.jpg",
                    sizeBytes = 120_000L,
                    width = 500,
                    height = 500,
                    durationMs = null,
                    videoPartIndex = null,
                    videoPartCount = null,
                    createdAtEpochMs = now + 2000,
                    availability = RecentCreationAvailability.AVAILABLE
                ),
                RecentCreation(
                    id = "avail_4",
                    outputUri = uri4.toString(),
                    mediaType = RecentCreationMediaType.PHOTO,
                    origin = RecentCreationOrigin.SINGLE_PHOTO,
                    outputMode = "STATUS_HD",
                    mimeType = "image/jpeg",
                    displayName = "Ribbon_Photo_Fourth_Capped.jpg",
                    sizeBytes = 200_000L,
                    width = 1080,
                    height = 1080,
                    durationMs = null,
                    videoPartIndex = null,
                    videoPartCount = null,
                    createdAtEpochMs = now + 1000,
                    availability = RecentCreationAvailability.AVAILABLE
                )
            )
        )

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val descs = findAllContentDescriptions(activity)
                    ok = "Recent" in texts &&
                        "See all" in texts &&
                        "Ribbon_Photo_One.jpg" in texts &&
                        "Prepared video" in texts &&
                        "Should_Not_Show_Missing.jpg" !in texts &&
                        "Ribbon_Photo_Fourth_Capped.jpg" !in texts &&
                        descs.any { it.startsWith("Photo: Ribbon_Photo_One.jpg") } &&
                        descs.any { it.startsWith("Video: Prepared video") } &&
                        texts.none { it.contains("content://") || it.contains("/emulated/") }
                }
                ok
            }

            waitUntil(5_000L) {
                var scrolled = false
                scenario.onActivity { activity ->
                    val horizontalRibbon = collectAllSemanticsNodes(activity).firstOrNull { node ->
                        node.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
                    }
                    scrolled = horizontalRibbon?.config?.getOrNull(SemanticsActions.ScrollToIndex)?.action?.invoke(2) == true ||
                        horizontalRibbon?.config?.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(800f, 0f) == true
                }
                scrolled
            }

            waitUntil(5_000L) {
                var thirdVisible = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    thirdVisible = "Ribbon_Photo_Three.jpg" in texts &&
                        "Should_Not_Show_Missing.jpg" !in texts &&
                        "Ribbon_Photo_Fourth_Capped.jpg" !in texts &&
                        texts.none { it.contains("content://") || it.contains("/emulated/") }
                }
                thirdVisible
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test09_recentRibbon_tapSeeAllOpensRecentCreationsScreen(): Unit = runBlocking<Unit> {
        val uri1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        recentRepository.recordAllIfAbsent(
            listOf(
                RecentCreation(
                    id = "see_all_1",
                    outputUri = uri1.toString(),
                    mediaType = RecentCreationMediaType.PHOTO,
                    origin = RecentCreationOrigin.SINGLE_PHOTO,
                    outputMode = "STATUS_HD",
                    mimeType = "image/jpeg",
                    displayName = "SeeAll_Test.jpg",
                    sizeBytes = 150_000L,
                    width = 1440,
                    height = 1080,
                    durationMs = null,
                    videoPartIndex = null,
                    videoPartCount = null,
                    createdAtEpochMs = System.currentTimeMillis(),
                    availability = RecentCreationAvailability.AVAILABLE
                )
            )
        )

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var clicked = false
                scenario.onActivity { activity ->
                    if ("See all" in findAllComposeTexts(activity)) {
                        clicked = clickComposeNodeWithText(activity, "See all")
                    }
                }
                clicked
            }

            waitUntil(10_000L) {
                var onRecent = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    onRecent = "Recent creations" in texts && "SeeAll_Test.jpg" in texts
                }
                onRecent
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test10_videoSelected_showsReadyMediaDockAndDynamicModeEstimates(): Unit = runBlocking<Unit> {
        val uri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                ViewModelProvider(activity)[VideoViewModel::class.java].selectVideo(
                    uri = uri,
                    duration = 75_000L,
                    width = 1080,
                    height = 1920,
                    bitrateKbps = 5000
                )
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Selected Video" in texts &&
                        "1080 × 1920 • 75s • 3 parts" in texts &&
                        "Estimated output: 3 parts" in texts &&
                        "Prepare video" in texts
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test11_videoSelected_switchingToHdLongUpdatesRailSelectionAndDock(): Unit = runBlocking<Unit> {
        val uri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                ViewModelProvider(activity)[VideoViewModel::class.java].selectVideo(
                    uri = uri,
                    duration = 75_000L,
                    width = 1080,
                    height = 1920,
                    bitrateKbps = 5000
                )
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "HD Longer" in findAllComposeTexts(activity)
                }
                ready
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "HD Longer"))
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val hdSelected = findCardBoundsByTitle(activity, "HD Longer", expectSelected = true) != null
                    ok = hdSelected &&
                        "1080 × 1920 • 75s • 2 parts" in texts &&
                        "Estimated output: 2 parts" in texts
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test12_photoSelected_showsReadyMediaDockAndModeSwitching(): Unit = runBlocking<Unit> {
        val uri = fixtures.seedAsset("portrait_2400x3200.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            clickTabAndWaitForText(scenario, "Photo", "Choose photo")
            scenario.onActivity { activity ->
                ViewModelProvider(activity)[PhotoViewModel::class.java].selectPhoto(uri)
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Prepare photo" in texts &&
                        "Choose another photo" in texts &&
                        "QUALITY 90" in texts
                }
                ok
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Smaller File"))
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val smallerSelected = findCardBoundsByTitle(activity, "Smaller File", expectSelected = true) != null
                    ok = smallerSelected && "QUALITY 80" in findAllComposeTexts(activity)
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test13_photoProcessingAndSaved_showsCompressionArtworkAndResultCard(): Unit = runBlocking<Unit> {
        val uri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        var photoViewModel: PhotoViewModel? = null
        try {
            clickTabAndWaitForText(scenario, "Photo", "Choose photo")
            scenario.onActivity { activity ->
                val vm = ViewModelProvider(activity)[PhotoViewModel::class.java]
                photoViewModel = vm
                vm.selectPhoto(uri)
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Prepare photo" in findAllComposeTexts(activity)
                }
                ready
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Prepare photo"))
            }

            waitUntil(20_000L) {
                val state = photoViewModel?.uiState?.value
                if (state is PhotoUiState.Saved) {
                    fixtures.trackUri(state.outputUri)
                }
                var savedUi = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    savedUi = "Photo ready" in texts &&
                        "Saved to Pictures/StatusHD" in texts &&
                        "Share photo" in texts &&
                        "Choose another photo" in texts
                }
                savedUi
            }
        } finally {
            val savedState = photoViewModel?.uiState?.value as? PhotoUiState.Saved
            if (savedState != null) {
                fixtures.trackUri(savedState.outputUri)
            }
            scenario.close()
        }
    }

    @Test
    fun test14_batchDraft_showsQueueAndReadyMediaDockWithModeRail(): Unit = runBlocking<Unit> {
        val uri1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val uri2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            launchBatchDraft(scenario, listOf(uri1, uri2))

            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Batch Preparation" in texts)
                assertTrue("2 photos selected" in texts)
                assertTrue("Photo 1" in texts)
                assertTrue("Photo 2" in texts)
                assertTrue("Status HD" in texts)
                assertTrue("Smaller File" in texts)
                assertTrue("Prepare 2 photos" in texts)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test15_batchDraft_removeItemUpdatesCountAndExitsWhenBelowTwo(): Unit = runBlocking<Unit> {
        val uri1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val uri2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val uri3 = fixtures.seedAsset("small_500x500.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            launchBatchDraft(scenario, listOf(uri1, uri2, uri3))

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeByContentDescription(activity, "Remove item"))
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "2 photos selected" in texts && "Prepare 2 photos" in texts
                }
                ok
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeByContentDescription(activity, "Remove item"))
            }

            waitUntil(10_000L) {
                var backToPhoto = false
                scenario.onActivity { activity ->
                    backToPhoto = "Sharper photos, lighter files" in findAllComposeTexts(activity)
                }
                backToPhoto
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test16_batchRunningAndFinished_showsStatusRowsAndSummary(): Unit = runBlocking<Unit> {
        val uri1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val uri2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        var batchViewModel: BatchPhotoViewModel? = null
        try {
            launchBatchDraft(scenario, listOf(uri1, uri2))
            scenario.onActivity { activity ->
                batchViewModel = ViewModelProvider(activity)[BatchPhotoViewModel::class.java]
                assertTrue(clickComposeNodeWithText(activity, "Prepare 2 photos"))
            }

            waitUntil(25_000L) {
                val snap = batchViewModel?.snapshot?.value
                snap?.items?.forEach { item ->
                    item.outputData?.outputIdentifier?.let { fixtures.trackUri(Uri.parse(it)) }
                }
                var done = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    done = snap?.state == BatchState.Finished &&
                        "Batch complete" in texts &&
                        "Prepared: 2" in texts &&
                        "Done" in texts &&
                        "View creations" in texts &&
                        "Prepare another batch" in texts
                }
                done
            }
        } finally {
            batchViewModel?.snapshot?.value?.items?.forEach { item ->
                item.outputData?.outputIdentifier?.let { fixtures.trackUri(Uri.parse(it)) }
            }
            scenario.close()
        }
    }

    @Test
    fun test17_batchActive_bottomTabNavigationTriggersStopDialog(): Unit = runBlocking<Unit> {
        val uris = (1..8).map { fixtures.seedAsset("landscape_4000x3000.jpg") }
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        var batchViewModel: BatchPhotoViewModel? = null
        try {
            launchBatchDraft(scenario, uris)

            val runningSignal = CompletableDeferred<Unit>()
            lateinit var vm: BatchPhotoViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[BatchPhotoViewModel::class.java]
                batchViewModel = vm
            }
            val observerJob = launch(Dispatchers.Main.immediate) {
                vm.snapshot.collect { snap ->
                    if (snap?.state == BatchState.Running) {
                        runningSignal.complete(Unit)
                    }
                }
            }
            try {
                scenario.onActivity { activity ->
                    assertTrue(clickComposeNodeWithText(activity, "Prepare 8 photos"))
                }
                withTimeout(10.seconds) { runningSignal.await() }
            } finally {
                observerJob.cancel()
            }

            if (vm.snapshot.value?.state == BatchState.Running) {
                scenario.onActivity { activity ->
                    clickComposeNodeWithText(activity, "Video")
                }

                waitUntil(5_000L) {
                    var dialogOrDone = false
                    if (vm.snapshot.value?.state != BatchState.Running) {
                        dialogOrDone = true
                    } else {
                        scenario.onActivity { activity ->
                            val texts = findAllComposeTexts(activity)
                            dialogOrDone = "Batch processing is active" in texts &&
                                "Stop batch processing after current photo and leave?" in texts &&
                                "Stop after current and leave" in texts &&
                                "Stay" in texts
                        }
                    }
                    dialogOrDone
                }

                if (vm.snapshot.value?.state == BatchState.Running) {
                    scenario.onActivity { activity ->
                        clickComposeNodeWithText(activity, "Stay")
                    }
                }
            }

            // Wait for batch to finish cleanly so all output URIs are tracked for cleanup
            waitUntil(35_000L) {
                vm.snapshot.value?.state == BatchState.Finished
            }
        } finally {
            batchViewModel?.snapshot?.value?.items?.forEach { item ->
                item.outputData?.outputIdentifier?.let { fixtures.trackUri(Uri.parse(it)) }
            }
            scenario.close()
        }
    }

    @Test
    fun test18_savedConnected_showsCompactBarHeaderAndEmptyState(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply {
                    accessValidator = fakeValidator
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Connect status folder" in findAllComposeTexts(activity)
                }
                ready
            }

            val testTreeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses")
            scenario.onActivity {
                savedViewModel.selectFolder(testTreeUri, "Statuses")
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val descs = findAllContentDescriptions(activity)
                    ok = "Folder connected" in texts &&
                        "No status media found" in texts &&
                        "Refresh" in texts &&
                        "Change folder" in texts &&
                        "Refresh folder" in descs &&
                        "More options" in descs
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test19_savedConnected_folderDetailsAndDisconnectFlows(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply {
                    accessValidator = fakeValidator
                }
            }

            val testTreeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses")
            scenario.onActivity {
                savedViewModel.selectFolder(testTreeUri, "Statuses")
            }

            waitUntil(10_000L) {
                var connected = false
                scenario.onActivity { activity ->
                    connected = "Folder connected" in findAllComposeTexts(activity)
                }
                connected
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeByContentDescription(activity, "More options"))
            }
            waitUntil(5_000L) {
                var hasMenu = false
                scenario.onActivity { activity -> hasMenu = "Disconnect folder" in findAllComposeTexts(activity) }
                hasMenu
            }
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Disconnect folder"))
            }
            waitUntil(5_000L) {
                var hasDialog = false
                scenario.onActivity { activity -> hasDialog = "Disconnect folder?" in findAllComposeTexts(activity) }
                hasDialog
            }
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Disconnect"))
            }
            waitUntil(10_000L) {
                var disconnected = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    disconnected = "Connect your status folder" in texts && "Folder connected" !in texts
                }
                disconnected
            }
            assertNull(digestStore.selectedTreeUri.first())
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test20_savedExpired_showsBrokenLinkPortalAndReauthorizeAction(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply {
                    accessValidator = fakeValidator
                }
            }

            val expiredTreeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AExpiredStatuses")
            digestStore.saveFolderInfo(expiredTreeUri.toString(), "ExpiredStatuses")
            scenario.onActivity { savedViewModel.checkAndLoadFolder() }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Folder access expired" in texts &&
                        "Choose the folder again to restore access." in texts &&
                        "Choose folder again" in texts
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test21_lightTheme_contrastAndSemanticColorsAcrossDestinations(): Unit = runBlocking<Unit> {
        setEmulatorNightMode("no")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntilScreenTheme(scenario, expectDark = false)
            waitUntilQualityCardColors(
                scenario = scenario,
                selectedCardTitle = "Full HD Detail",
                unselectedCardTitle = "HD Longer",
                expectedSelectedColor = PrimaryContainerLight.toArgb(),
                expectedUnselectedColor = SurfaceContainerLowLight.toArgb()
            )
            clickTabAndWaitForText(scenario, "Photo", "Sharper photos, lighter files")
            waitUntilScreenTheme(scenario, expectDark = false)
            clickTabAndWaitForText(scenario, "Saved", "Connect your status folder")
            waitUntilScreenTheme(scenario, expectDark = false)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test22_darkTheme_contrastAndSemanticColorsAcrossDestinations(): Unit = runBlocking<Unit> {
        setEmulatorNightMode("yes")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntilScreenTheme(scenario, expectDark = true)
            waitUntilQualityCardColors(
                scenario = scenario,
                selectedCardTitle = "Full HD Detail",
                unselectedCardTitle = "HD Longer",
                expectedSelectedColor = PrimaryContainerDark.toArgb(),
                expectedUnselectedColor = SurfaceDark.toArgb()
            )
            clickTabAndWaitForText(scenario, "Photo", "Sharper photos, lighter files")
            waitUntilScreenTheme(scenario, expectDark = true)
            clickTabAndWaitForText(scenario, "Saved", "Connect your status folder")
            waitUntilScreenTheme(scenario, expectDark = true)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test23_fontScale13_preventsOverlapAndClippingAcrossMainTabs(): Unit = runBlocking<Unit> {
        setFontScale("1.3")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var valid = false
                scenario.onActivity { activity ->
                    val title = findUnmergedTextBoundsInWindow(activity, "Full HD Detail")
                    val badge = findUnmergedTextBoundsInWindow(activity, "1080P")
                    val primary = findUnmergedTextBoundsInWindow(activity, "Best for fine detail")
                    val secondary = findUnmergedTextBoundsInWindow(activity, "30-second parts")
                    valid = title != null && badge != null && primary != null && secondary != null &&
                        title.height() > 0 && badge.height() > 0 &&
                        title.bottom <= badge.top && badge.bottom <= primary.top && primary.bottom <= secondary.top
                }
                valid
            }

            clickTabAndWaitForText(scenario, "Photo", "Sharper photos, lighter files")
            waitUntil(10_000L) {
                var valid = false
                scenario.onActivity { activity ->
                    val title = findUnmergedTextBoundsInWindow(activity, "Status HD")
                    val badge = findUnmergedTextBoundsInWindow(activity, "QUALITY 90")
                    val primary = findUnmergedTextBoundsInWindow(activity, "Higher detail")
                    valid = title != null && badge != null && primary != null &&
                        title.bottom <= badge.top && badge.bottom <= primary.top
                }
                valid
            }

            clickTabAndWaitForText(scenario, "Saved", "Connect your status folder")
            waitUntil(10_000L) {
                var valid = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    valid = "Connect your status folder" in texts && "Choose folder" in texts
                }
                valid
            }
        } finally {
            setFontScale("1.0")
            scenario.close()
        }
    }

    @Test
    fun test24_landscapeOrientation_adaptsHeaderAndBatchLayoutWithoutClipping(): Unit = runBlocking<Unit> {
        val uri1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val uri2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val chooseBounds = findComposeNodeBoundsInWindow(activity, "Choose video")
                    ok = "Make every frame count" in texts &&
                        chooseBounds != null &&
                        chooseBounds.height() > 0
                }
                ok
            }

            launchBatchDraft(scenario, listOf(uri1, uri2))

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val prepareBounds = findComposeNodeBoundsInWindow(activity, "Prepare 2 photos")
                    ok = "Batch Preparation" in texts &&
                        "Status HD" in texts &&
                        prepareBounds != null &&
                        prepareBounds.height() > 0
                }
                ok
            }
        } finally {
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            scenario.close()
        }
    }

    @Test
    fun test25_reducedMotion_animatorDurationScaleZero_preservesNavigationAndSelection(): Unit = runBlocking<Unit> {
        setAnimatorDurationScale("0")
        val uri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity -> ready = "Make every frame count" in findAllComposeTexts(activity) }
                ready
            }

            clickTabAndWaitForText(scenario, "Photo", "Sharper photos, lighter files")
            scenario.onActivity { activity ->
                ViewModelProvider(activity)[PhotoViewModel::class.java].selectPhoto(uri)
            }
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity -> ready = "Prepare photo" in findAllComposeTexts(activity) }
                ready
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Smaller File"))
            }
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = findCardBoundsByTitle(activity, "Smaller File", expectSelected = true) != null
                }
                ok
            }

            clickTabAndWaitForText(scenario, "Saved", "Connect your status folder")
        } finally {
            setAnimatorDurationScale("1.0")
            scenario.close()
        }
    }

    @Test
    fun test26_aboutSheet_preservesCreatorCreditAndDisclaimerAbsentFromMainTabs(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity -> ready = "Make every frame count" in findAllComposeTexts(activity) }
                ready
            }
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertFalse("VINOJAN" in texts)
                assertFalse("DESIGNED & BUILT BY" in texts)
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeByContentDescription(activity, "About"))
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "About StatusHD" in texts &&
                        "DESIGNED & BUILT BY" in texts &&
                        "VINOJAN" in texts &&
                        "Independent student project" in texts
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test27_touchTargets_meetMinimum48dpAcrossFlowDeckControls(): Unit = runBlocking<Unit> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val density = activity.resources.displayMetrics.density
                    val chooseVideo = findClickableNodeByText(activity, "Choose video")
                    val fullHd = findClickableNodeByText(activity, "Full HD Detail")
                    val photoTab = findClickableNodeByText(activity, "Photo")
                    val aboutBtn = findClickableNodeByContentDesc(activity, "About")
                    val recentBtn = findClickableNodeByContentDesc(activity, "Recent creations")
                    val themeBtn = findClickableNodeByContentDesc(activity, "Appearance: System default")

                    val nodes = listOfNotNull(chooseVideo, fullHd, photoTab, aboutBtn, recentBtn, themeBtn)
                    ok = nodes.size == 6 && nodes.all { node ->
                        (node.boundsInWindow.height / density) >= 47.5f &&
                            (node.boundsInWindow.width / density) >= 47.5f
                    }
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test28_noRawSourceUrisOrFilesystemPathsOrPackageNamesExposed(): Unit = runBlocking<Unit> {
        val uri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                ViewModelProvider(activity)[PhotoViewModel::class.java].selectPhoto(uri)
                ViewModelProvider(activity)[VideoViewModel::class.java].selectVideo(uri, 20_000L, 1080, 1920, 4000)
            }

            for ((tab, marker) in listOf(
                "Video" to "Prepare video",
                "Photo" to "Prepare photo",
                "Saved" to "Connect your status folder"
            )) {
                clickTabAndWaitForText(scenario, tab, marker)
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertFalse("Must not expose content:// URI on $tab", texts.any { it.contains("content://") })
                    assertFalse("Must not expose file:// URI on $tab", texts.any { it.contains("file://") })
                    assertFalse("Must not expose /storage/ path on $tab", texts.any { it.contains("/storage/") })
                    assertFalse("Must not expose com.whatsapp on $tab", texts.any { it.contains("com.whatsapp") })
                }
            }
        } finally {
            scenario.close()
        }
    }

    // --- Helpers ---

    private suspend fun launchBatchDraft(scenario: ActivityScenario<MainActivity>, uris: List<Uri>) {
        clickTabAndWaitForText(scenario, "Photo", "Prepare multiple photos")
        val clip = ClipData.newUri(context.contentResolver, "batch_photos", uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        val resultIntent = Intent().apply { clipData = clip }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = instrumentation.addMonitor(
            null as IntentFilter?,
            Instrumentation.ActivityResult(Activity.RESULT_OK, resultIntent),
            true
        )
        try {
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Prepare multiple photos"))
            }
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Batch Preparation" in findAllComposeTexts(activity)
                }
                ready
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    private suspend fun clickTabAndWaitForText(
        scenario: ActivityScenario<MainActivity>,
        tabLabel: String,
        expectedText: String
    ) {
        waitUntil(10_000L) {
            var done = false
            scenario.onActivity { activity ->
                if (expectedText in findAllComposeTexts(activity)) {
                    done = true
                } else {
                    clickComposeNodeWithText(activity, tabLabel)
                }
            }
            done
        }
    }

    private suspend fun waitUntilScreenTheme(
        scenario: ActivityScenario<MainActivity>,
        expectDark: Boolean
    ) {
        waitUntil(10_000L) {
            var capturedBitmap: Bitmap? = null
            var lightStatusBars = false
            var lightNavBars = false

            scenario.onActivity { activity ->
                val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                lightStatusBars = controller.isAppearanceLightStatusBars
                lightNavBars = controller.isAppearanceLightNavigationBars
                capturedBitmap = captureWindowBitmap(activity)
            }

            val bitmap = capturedBitmap ?: return@waitUntil false
            try {
                val sampleX = 10.coerceIn(0, bitmap.width - 1)
                val sampleY = (bitmap.height / 2).coerceIn(0, bitmap.height - 1)
                val luminance = ColorUtils.calculateLuminance(bitmap.getPixel(sampleX, sampleY))
                if (expectDark) {
                    luminance < 0.25 && !lightStatusBars && !lightNavBars
                } else {
                    luminance > 0.70 && lightStatusBars && lightNavBars
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private suspend fun waitUntilQualityCardColors(
        scenario: ActivityScenario<MainActivity>,
        selectedCardTitle: String,
        unselectedCardTitle: String,
        expectedSelectedColor: Int,
        expectedUnselectedColor: Int
    ) {
        waitUntil(10_000L) {
            var matched = false
            var bitmap: Bitmap? = null
            var selBounds: Rect? = null
            var unselBounds: Rect? = null

            scenario.onActivity { activity ->
                selBounds = findCardBoundsByTitle(activity, selectedCardTitle, expectSelected = true)
                unselBounds = findCardBoundsByTitle(activity, unselectedCardTitle, expectSelected = false)
                if (selBounds != null && unselBounds != null) {
                    bitmap = captureWindowBitmap(activity)
                }
            }

            val bmp = bitmap ?: return@waitUntil false
            val sb = selBounds
            val ub = unselBounds
            if (sb == null || ub == null) {
                bmp.recycle()
                return@waitUntil false
            }

            try {
                val selPixel = bmp.getPixel(
                    (sb.left + 20).coerceIn(0, bmp.width - 1),
                    (sb.bottom - 20).coerceIn(0, bmp.height - 1)
                )
                val unselPixel = bmp.getPixel(
                    (ub.left + 20).coerceIn(0, bmp.width - 1),
                    (ub.bottom - 20).coerceIn(0, bmp.height - 1)
                )
                matched = colorsClose(selPixel, expectedSelectedColor) &&
                    colorsClose(unselPixel, expectedUnselectedColor)
            } finally {
                bmp.recycle()
            }
            matched
        }
    }

    private fun colorsClose(actual: Int, expected: Int, tolerance: Int = 18): Boolean {
        val dr = abs(android.graphics.Color.red(actual) - android.graphics.Color.red(expected))
        val dg = abs(android.graphics.Color.green(actual) - android.graphics.Color.green(expected))
        val db = abs(android.graphics.Color.blue(actual) - android.graphics.Color.blue(expected))
        return dr <= tolerance && dg <= tolerance && db <= tolerance
    }

    private fun captureWindowBitmap(activity: Activity): Bitmap? {
        val decor = activity.window.decorView
        val width = decor.width
        val height = decor.height
        if (width <= 0 || height <= 0) return null

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val handlerThread = HandlerThread("FlowDeckPixelCopy").apply { start() }
        return try {
            val latch = CountDownLatch(1)
            var copyResult = PixelCopy.ERROR_UNKNOWN
            PixelCopy.request(
                activity.window,
                bitmap,
                { result ->
                    copyResult = result
                    latch.countDown()
                },
                Handler(handlerThread.looper)
            )
            val completed = latch.await(2, TimeUnit.SECONDS)
            if (!completed || copyResult != PixelCopy.SUCCESS) {
                bitmap.recycle()
                null
            } else {
                bitmap
            }
        } finally {
            handlerThread.quitSafely()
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

    private fun findUnmergedTextBoundsInWindow(activity: Activity, label: String): Rect? {
        for (node in collectAllSemanticsNodes(activity, mergingEnabled = false)) {
            val nodeTexts = nodeTexts(node)
            if (label in nodeTexts && node.children.isEmpty()) {
                val rect = node.boundsInWindow
                return Rect(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt())
            }
        }
        return null
    }

    private fun findComposeNodeBoundsInWindow(activity: Activity, label: String): Rect? {
        for (node in collectAllSemanticsNodes(activity)) {
            if (label in nodeTexts(node)) {
                val rect = node.boundsInWindow
                return Rect(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt())
            }
        }
        return null
    }

    private fun findCardBoundsByTitle(activity: Activity, title: String, expectSelected: Boolean): Rect? {
        for (node in collectAllSemanticsNodes(activity)) {
            val selectedProp = node.config.getOrNull(SemanticsProperties.Selected)
            if (title in nodeTexts(node) && selectedProp == expectSelected) {
                val rect = node.boundsInWindow
                return Rect(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt())
            }
        }
        return null
    }

    private fun findClickableNodeByText(activity: Activity, label: String): SemanticsNode? {
        return collectAllSemanticsNodes(activity).firstOrNull { node ->
            label in nodeTexts(node) && node.config.getOrNull(SemanticsActions.OnClick) != null
        }
    }

    private fun findClickableNodeByContentDesc(activity: Activity, desc: String): SemanticsNode? {
        return collectAllSemanticsNodes(activity).firstOrNull { node ->
            val descs = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            desc in descs && node.config.getOrNull(SemanticsActions.OnClick) != null
        }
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
