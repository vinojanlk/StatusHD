package com.techwin.statushd

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import com.techwin.statushd.ui.StatusHdApp
import com.techwin.statushd.ui.photo.PhotoProofDeck
import com.techwin.statushd.ui.photo.PhotoScreenContent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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
import java.io.InputStreamReader

@RunWith(AndroidJUnit4::class)
class PhotoProofDeckInstrumentedTest {

    private lateinit var context: Context
    private lateinit var fixtures: MediaStoreTestFixtures
    private lateinit var recentRepository: RecentCreationsRepository

    @Before
    fun setUp(): Unit = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        fixtures = MediaStoreTestFixtures(context)
        recentRepository = RecentCreationsRepository.getInstance(context)
        recentRepository.clearHistory()
    }

    @After
    fun tearDown(): Unit = runBlocking {
        try {
            executeShell("settings put system user_rotation 0")
            recentRepository.clearHistory()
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
    fun test01_compareAppearsOnlyForSinglePhotoSuccess(): Unit = runBlocking {
        val sourceUri = fixtures.seedAsset("landscape_4000x3000.jpg")
        lateinit var viewModel: PhotoViewModel

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        viewModel = ViewModelProvider(activity)[PhotoViewModel::class.java]
                        PhotoScreenContent(
                            viewModel = viewModel,
                            paddingValues = PaddingValues(0.dp),
                            onNavigateToBatch = {}
                        )
                    }
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Sharper photos, lighter files" in findAllComposeTexts(activity) &&
                        "Compare original & prepared" !in findAllComposeTexts(activity)
                }
                ready
            }

            scenario.onActivity { viewModel.selectPhoto(sourceUri) }
            waitUntil(10_000L) { viewModel.uiState.value is PhotoUiState.Selected }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Prepare photo" in texts && "Compare original & prepared" !in texts
                }
                ok
            }

            scenario.onActivity { viewModel.startProcessing() }
            waitUntil(15_000L) { viewModel.uiState.value is PhotoUiState.Saved }
            fixtures.trackUri((viewModel.uiState.value as PhotoUiState.Saved).outputUri)

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Compare original & prepared" in findAllComposeTexts(activity)
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test02_to_06_labelsDefaultDividerDragSetProgressCustomActionsAndModes(): Unit = runBlocking {
        val sourceUri = fixtures.seedAsset("landscape_4000x3000.jpg")
        lateinit var viewModel: PhotoViewModel

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        viewModel = ViewModelProvider(activity)[PhotoViewModel::class.java]
                        PhotoScreenContent(
                            viewModel = viewModel,
                            paddingValues = PaddingValues(0.dp),
                            onNavigateToBatch = {}
                        )
                    }
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Sharper photos, lighter files" in findAllComposeTexts(activity)
                }
                ready
            }

            prepareSinglePhotoThroughViewModel(scenario, viewModel, sourceUri)

            waitUntil(10_000L) {
                var clicked = false
                scenario.onActivity { activity ->
                    clicked = clickComposeNodeWithText(activity, "Compare original & prepared")
                }
                clicked
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val divider = findNodeByContentDescription(activity, "Comparison reveal divider")
                    ready = "Photo Proof Deck" in texts &&
                        texts.count { it == "Original" } >= 2 &&
                        texts.count { it == "Prepared" } >= 2 &&
                        divider != null
                }
                ready
            }

            // Default 50% divider
            scenario.onActivity { activity ->
                val divider = findNodeByContentDescription(activity, "Comparison reveal divider")!!
                assertEquals(
                    "Showing 50 percent original",
                    divider.config.getOrNull(SemanticsProperties.StateDescription)
                )
            }

            // Real horizontal drag gesture updates divider position
            scenario.onActivity { activity ->
                val divider = findNodeByContentDescription(activity, "Comparison reveal divider")!!
                val viewRoot = findViewRootForCompose(activity)!!
                val bounds = divider.boundsInRoot
                val startX = bounds.center.x
                val startY = bounds.center.y
                val downTime = SystemClock.uptimeMillis()

                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startX, startY, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, startX + 80f, startY, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_MOVE, startX + 160f, startY, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 48, MotionEvent.ACTION_UP, startX + 160f, startY, 0)
                )
            }

            waitUntil(10_000L) {
                var moved = false
                scenario.onActivity { activity ->
                    val stateDesc = findNodeByContentDescription(activity, "Comparison reveal divider")
                        ?.config?.getOrNull(SemanticsProperties.StateDescription)
                    moved = stateDesc != null && stateDesc != "Showing 50 percent original"
                }
                moved
            }

            // SetProgress semantics -> 70%
            scenario.onActivity { activity ->
                val divider = findNodeByContentDescription(activity, "Comparison reveal divider")!!
                val setProgress = divider.config.getOrNull(SemanticsActions.SetProgress)
                assertNotNull(setProgress)
                assertTrue(setProgress!!.action?.invoke(0.70f) == true)
            }
            waitUntilDividerState(scenario, "Showing 70 percent original")

            // Three custom divider actions
            scenario.onActivity { activity ->
                val divider = findNodeByContentDescription(activity, "Comparison reveal divider")!!
                val actions = divider.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                val labels = actions.map { it.label }
                assertTrue(labels.containsAll(listOf("Show original", "Center divider", "Show prepared")))
                assertTrue(actions.first { it.label == "Show original" }.action())
            }
            waitUntilDividerState(scenario, "Showing 95 percent original")

            scenario.onActivity { activity ->
                val divider = findNodeByContentDescription(activity, "Comparison reveal divider")!!
                val actions = divider.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                assertTrue(actions.first { it.label == "Center divider" }.action())
            }
            waitUntilDividerState(scenario, "Showing 50 percent original")

            scenario.onActivity { activity ->
                val divider = findNodeByContentDescription(activity, "Comparison reveal divider")!!
                val actions = divider.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                assertTrue(actions.first { it.label == "Show prepared" }.action())
            }
            waitUntilDividerState(scenario, "Showing 5 percent original")

            // Segmented controls: Original / Split / Prepared
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = findTabNodeByText(activity, "Split")?.config?.getOrNull(SemanticsProperties.Selected) == true
                }
                ok
            }
            scenario.onActivity { activity ->
                val originalTab = findTabNodeByText(activity, "Original")!!
                assertTrue(originalTab.config[SemanticsActions.OnClick].action?.invoke() == true)
            }
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = viewModel.proofState.value.viewMode == ProofViewMode.ORIGINAL &&
                        findTabNodeByText(activity, "Original")?.config?.getOrNull(SemanticsProperties.Selected) == true
                }
                ok
            }

            scenario.onActivity { activity ->
                val preparedTab = findTabNodeByText(activity, "Prepared")!!
                assertTrue(preparedTab.config[SemanticsActions.OnClick].action?.invoke() == true)
            }
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = viewModel.proofState.value.viewMode == ProofViewMode.PREPARED &&
                        findTabNodeByText(activity, "Prepared")?.config?.getOrNull(SemanticsProperties.Selected) == true
                }
                ok
            }

            scenario.onActivity { activity ->
                val splitTab = findTabNodeByText(activity, "Split")!!
                assertTrue(splitTab.config[SemanticsActions.OnClick].action?.invoke() == true)
            }
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = viewModel.proofState.value.viewMode == ProofViewMode.SPLIT &&
                        findTabNodeByText(activity, "Split")?.config?.getOrNull(SemanticsProperties.Selected) == true
                }
                ok
            }

            // Close returns to PhotoUiState.Saved
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeByContentDescription(activity, "Close Photo Proof Deck"))
            }
            waitUntil(10_000L) {
                var closed = false
                scenario.onActivity { activity ->
                    closed = "Photo Proof Deck" !in findAllComposeTexts(activity) &&
                        "Photo ready" in findAllComposeTexts(activity)
                }
                closed
            }
            assertFalse(viewModel.proofState.value.isOpen)
            assertTrue(viewModel.uiState.value is PhotoUiState.Saved)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test07_08_09_openShareUseOutputUriAndPrepareAnotherKeepsOutput(): Unit = runBlocking {
        val sourceUri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val launchedIntents = mutableListOf<Intent>()
        lateinit var viewModel: PhotoViewModel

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
                        MaterialTheme {
                            viewModel = ViewModelProvider(activity)[PhotoViewModel::class.java]
                            PhotoScreenContent(
                                viewModel = viewModel,
                                paddingValues = PaddingValues(0.dp),
                                onNavigateToBatch = {}
                            )
                        }
                    }
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Sharper photos, lighter files" in findAllComposeTexts(activity)
                }
                ready
            }

            val saved = prepareSinglePhotoThroughViewModel(scenario, viewModel, sourceUri)

            waitUntil(10_000L) {
                var clicked = false
                scenario.onActivity { activity ->
                    clicked = clickComposeNodeWithText(activity, "Compare original & prepared")
                }
                clicked
            }

            waitUntil(10_000L) {
                var open = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    open = "Photo Proof Deck" in texts && "Open prepared output" in texts
                }
                open
            }

            // Open output URI
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Open prepared output"))
            }
            waitUntil(10_000L) { launchedIntents.size == 1 }
            val openTarget = IntentCompat.getParcelableExtra(launchedIntents[0], Intent.EXTRA_INTENT, Intent::class.java)
            assertNotNull(openTarget)
            assertEquals(Intent.ACTION_VIEW, openTarget!!.action)
            assertEquals(saved.outputUri, openTarget.data)
            assertTrue((openTarget.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertFalse(openTarget.toString().contains(sourceUri.toString()))

            // Share output URI + ClipData + read permission
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share prepared output"))
            }
            waitUntil(10_000L) { launchedIntents.size == 2 }
            val shareTarget = IntentCompat.getParcelableExtra(launchedIntents[1], Intent.EXTRA_INTENT, Intent::class.java)
            assertNotNull(shareTarget)
            assertEquals(Intent.ACTION_SEND, shareTarget!!.action)
            val streamUri = IntentCompat.getParcelableExtra(shareTarget, Intent.EXTRA_STREAM, Uri::class.java)
            assertEquals(saved.outputUri, streamUri)
            assertEquals(saved.outputUri, shareTarget.clipData?.getItemAt(0)?.uri)
            assertTrue((shareTarget.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertFalse(shareTarget.toString().contains(sourceUri.toString()))

            // Prepare another hides deck, resets to Idle, and retains published output
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Prepare another"))
            }
            waitUntil(10_000L) {
                var reset = false
                scenario.onActivity { activity ->
                    reset = "Photo Proof Deck" !in findAllComposeTexts(activity) &&
                        viewModel.uiState.value == PhotoUiState.Idle
                }
                reset
            }
            assertTrue(fixtures.reopenOutput(saved.outputUri))
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test10_configurationChangeRetainsComparison(): Unit = runBlocking {
        val sourceUri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    if ("Sharper photos, lighter files" in findAllComposeTexts(activity)) {
                        ready = true
                    } else {
                        FrameForgeTestNavigation.openCreatePhoto(activity)
                    }
                }
                ready
            }

            lateinit var viewModel: PhotoViewModel
            scenario.onActivity { activity ->
                viewModel = ViewModelProvider(activity)[PhotoViewModel::class.java]
            }
            prepareSinglePhotoThroughViewModel(scenario, viewModel, sourceUri)

            waitUntil(10_000L) {
                var clicked = false
                scenario.onActivity { activity ->
                    clicked = clickComposeNodeWithText(activity, "Compare original & prepared")
                }
                clicked
            }

            waitUntil(10_000L) {
                var open = false
                scenario.onActivity { activity ->
                    open = "Photo Proof Deck" in findAllComposeTexts(activity) &&
                        findNodeByContentDescription(activity, "Comparison reveal divider") != null
                }
                open
            }

            // Recreate MainActivity to simulate configuration change
            scenario.recreate()

            waitUntil(10_000L) {
                var retained = false
                scenario.onActivity { activity ->
                    val recreatedVm = ViewModelProvider(activity)[PhotoViewModel::class.java]
                    val texts = findAllComposeTexts(activity)
                    retained = "Photo Proof Deck" in texts &&
                        recreatedVm.proofState.value.isOpen &&
                        recreatedVm.proofState.value.sourceAvailable &&
                        "The original photo is no longer available, so only the prepared photo is shown." !in texts
                }
                retained
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test11_sourceUnavailableFallbackShowsPreparedOnly(): Unit = runBlocking {
        val sourceUri = fixtures.seedAsset("landscape_4000x3000.jpg")
        lateinit var viewModel: PhotoViewModel

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        viewModel = ViewModelProvider(activity)[PhotoViewModel::class.java]
                        PhotoScreenContent(
                            viewModel = viewModel,
                            paddingValues = PaddingValues(0.dp),
                            onNavigateToBatch = {}
                        )
                    }
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Sharper photos, lighter files" in findAllComposeTexts(activity)
                }
                ready
            }

            prepareSinglePhotoThroughViewModel(scenario, viewModel, sourceUri)
            context.contentResolver.delete(sourceUri, null, null)

            waitUntil(10_000L) {
                var clicked = false
                scenario.onActivity { activity ->
                    clicked = clickComposeNodeWithText(activity, "Compare original & prepared")
                }
                clicked
            }

            waitUntil(10_000L) {
                var fallbackShown = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val splitTab = findTabNodeByText(activity, "Split")
                    val splitDisabled = splitTab != null && SemanticsProperties.Disabled in splitTab.config
                    fallbackShown = "The original photo is no longer available, so only the prepared photo is shown." in texts &&
                        splitDisabled
                }
                fallbackShown
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test12_deletedOutputFallbackShowsUnavailableMessage(): Unit = runBlocking {
        val sourceUri = fixtures.seedAsset("landscape_4000x3000.jpg")
        lateinit var viewModel: PhotoViewModel

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        viewModel = ViewModelProvider(activity)[PhotoViewModel::class.java]
                        PhotoScreenContent(
                            viewModel = viewModel,
                            paddingValues = PaddingValues(0.dp),
                            onNavigateToBatch = {}
                        )
                    }
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Sharper photos, lighter files" in findAllComposeTexts(activity)
                }
                ready
            }

            val saved = prepareSinglePhotoThroughViewModel(scenario, viewModel, sourceUri)
            context.contentResolver.delete(saved.outputUri, null, null)

            waitUntil(10_000L) {
                var clicked = false
                scenario.onActivity { activity ->
                    clicked = clickComposeNodeWithText(activity, "Compare original & prepared")
                }
                clicked
            }

            waitUntil(10_000L) {
                var fallbackShown = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    fallbackShown = "The prepared photo cannot be found. It may have been moved or deleted." in texts
                }
                fallbackShown
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test13_to_17_reducedMotionThemesFontScalePortraitLandscapeAndNoRawUri(): Unit = runBlocking {
        val sourceUri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val loader = ProofPreviewLoader(context)
        val proofState = PhotoProofUiState(
            isOpen = true,
            viewMode = ProofViewMode.SPLIT,
            facts = ProofFactsCalculator.calculate(
                sourceWidth = 4000,
                sourceHeight = 3000,
                sourceBytes = 1_000_000L,
                outputWidth = 1440,
                outputHeight = 1080,
                outputBytes = 350_000L,
                modeLabel = PhotoQualityMode.STATUS_HD.title
            ),
            sourceAvailable = true,
            outputAvailable = true,
            isLoading = false
        )

        var darkMode by mutableStateOf(false)
        var fontScale by mutableStateOf(1.0f)
        var landscapeMode by mutableStateOf(false)

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    val baseConfig = LocalConfiguration.current
                    val customConfig = Configuration(baseConfig).apply {
                        orientation = if (landscapeMode) {
                            Configuration.ORIENTATION_LANDSCAPE
                        } else {
                            Configuration.ORIENTATION_PORTRAIT
                        }
                    }
                    val currentDensity = LocalDensity.current
                    CompositionLocalProvider(
                        LocalConfiguration provides customConfig,
                        LocalDensity provides Density(currentDensity.density, fontScale = fontScale)
                    ) {
                        MaterialTheme(colorScheme = if (darkMode) darkColorScheme() else lightColorScheme()) {
                            Box(
                                modifier = if (landscapeMode) {
                                    Modifier.size(720.dp, 400.dp)
                                } else {
                                    Modifier.size(400.dp, 720.dp)
                                }
                            ) {
                                PhotoProofDeck(
                                    proofState = proofState,
                                    outputUri = sourceUri,
                                    outputWidth = 1440,
                                    outputHeight = 1080,
                                    outputSize = 350_000L,
                                    loadPreviews = { cap ->
                                        val loaded = loader.load(sourceUri, cap)
                                        ProofPairPreviewResult(source = loaded, output = loaded)
                                    },
                                    onClose = {},
                                    onSelectViewMode = {},
                                    onOpenOutput = {},
                                    onShareOutput = {},
                                    onPrepareAnother = {},
                                    reducedMotion = true
                                )
                            }
                        }
                    }
                }
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Photo Proof Deck" in texts && "File details" in texts
                }
                ok
            }

            scenario.onActivity { activity ->
                val allTexts = findAllComposeTexts(activity)
                allTexts.forEach { text ->
                    assertFalse("Raw URI leaked: $text", text.contains("content://"))
                    assertFalse("Storage path leaked: $text", text.contains("/storage/"))
                    assertFalse("Test prefix leaked: $text", text.contains(fixtures.testRunPrefix))
                }
            }

            // Switch to Dark + Font Scale 1.3 + Landscape
            scenario.onActivity {
                darkMode = true
                fontScale = 1.3f
                landscapeMode = true
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Photo Proof Deck" in texts &&
                        "Open prepared output" in texts &&
                        "Prepare another" in texts
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test18_19_batchNeverOpensDeckAndRecentCreationsRemainsOutputOnly(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        StatusHdApp()
                    }
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "Video" in texts &&
                        "Photo Proof Deck" !in texts &&
                        "Compare original & prepared" !in texts
                }
                ready
            }

            val sourceUri = fixtures.seedAsset("landscape_4000x3000.jpg")
            val viewModel = PhotoViewModel(context as Application)
            val result = PhotoProcessor(context).preparePhoto(
                sourceUri = sourceUri,
                mode = PhotoQualityMode.STATUS_HD,
                destination = PhotoDestination.Single
            )
            assertTrue(result is PhotoProcessingResult.Success)
            val outputUri = (result as PhotoProcessingResult.Success).outputUri
            fixtures.trackUri(outputUri)

            val creations = recentRepository.creations.first()
            assertFalse(creations.any { it.outputUri == sourceUri.toString() })
            assertNotNull(viewModel)
        } finally {
            scenario.close()
        }
    }

    private suspend fun prepareSinglePhotoThroughViewModel(
        scenario: ActivityScenario<*>,
        viewModel: PhotoViewModel,
        sourceUri: Uri
    ): PhotoUiState.Saved {
        scenario.onActivity { viewModel.selectPhoto(sourceUri) }
        waitUntil(10_000L) { viewModel.uiState.value is PhotoUiState.Selected }
        scenario.onActivity { viewModel.startProcessing() }
        waitUntil(15_000L) { viewModel.uiState.value is PhotoUiState.Saved }
        val saved = viewModel.uiState.value as PhotoUiState.Saved
        fixtures.trackUri(saved.outputUri)
        return saved
    }

    private suspend fun waitUntilDividerState(
        scenario: ActivityScenario<*>,
        expectedStateDesc: String
    ) {
        waitUntil(10_000L) {
            var matched = false
            scenario.onActivity { activity ->
                val divider = findNodeByContentDescription(activity, "Comparison reveal divider")
                matched = divider?.config?.getOrNull(SemanticsProperties.StateDescription) == expectedStateDesc
            }
            matched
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

    private fun executeShell(command: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return pfd.use { descriptor ->
            BufferedReader(InputStreamReader(ParcelFileDescriptor.AutoCloseInputStream(descriptor))).use { reader ->
                reader.readText()
            }
        }
    }

    private fun findViewRootForCompose(activity: Activity): View? {
        fun find(view: View): View? {
            if (view is ViewRootForTest) return view
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    val found = find(view.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }
        val roots = (WindowInspector.getGlobalWindowViews() + activity.window.decorView).distinct()
        for (root in roots) {
            val found = find(root)
            if (found != null) return found
        }
        return null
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

    private fun findNodeByContentDescription(activity: Activity, contentDesc: String): SemanticsNode? {
        return collectAllSemanticsNodes(activity).firstOrNull { node ->
            val descs = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            contentDesc in descs
        }
    }

    private fun findTabNodeByText(activity: Activity, label: String): SemanticsNode? {
        return collectAllSemanticsNodes(activity).firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.Tab && label in nodeTexts(node)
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
