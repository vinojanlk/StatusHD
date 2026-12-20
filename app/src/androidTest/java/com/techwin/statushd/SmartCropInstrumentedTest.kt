package com.techwin.statushd

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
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
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import com.techwin.statushd.ui.photo.PhotoScreenContent
import com.techwin.statushd.ui.photo.SmartCropPreview
import kotlinx.coroutines.delay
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
import java.io.File

@RunWith(AndroidJUnit4::class)
class SmartCropInstrumentedTest {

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
    fun test01_to_07_openFromProofDeckRatiosDimensionsAndNoExportOrShare(): Unit = runBlocking {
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
            waitUntil(10_000L) {
                recentRepository.creations.first().any { it.outputUri == saved.outputUri.toString() }
            }
            val creationsBefore = recentRepository.creations.first()
            val publishedBefore = fixtures.queryPublishedOutputsIn("Pictures/StatusHD/")
            val outputMetaBefore = fixtures.queryRowMetadata(saved.outputUri)
            val outputBoundsBefore = fixtures.decodeOutputBounds(saved.outputUri)

            // Open Photo Proof Deck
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
                    ready = "Photo Proof Deck" in texts && "Preview crop" in texts
                }
                ready
            }

            // 1. Open Smart Crop from Photo Proof Deck
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Preview crop"))
            }

            // 2. Prepared photo preview appears & 3. Original selected initially
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val viewport = findNodeByContentDescription(activity, "Smart crop preview")
                    val origTab = findSmartCropTabNodeByText(activity, "Original")
                    val isOrigSelected = origTab?.config?.getOrNull(SemanticsProperties.Selected) == true
                    val stateDesc = viewport?.config?.getOrNull(SemanticsProperties.StateDescription)
                    ready = "Smart Crop" in texts &&
                        viewport != null &&
                        stateDesc == "Full original image selected" &&
                        isOrigSelected &&
                        "Full original image selected" in texts
                }
                ready
            }

            // 24. No export/share/save/publish/platform-brand actions exist inside Smart Crop
            scenario.onActivity { activity ->
                val smartCropTexts = findSubtreeTextsByTitle(activity, "Smart Crop")
                val forbiddenWords = listOf("share", "export", "save", "publish", "whatsapp", "instagram")
                for (text in smartCropTexts) {
                    val lower = text.lowercase()
                    forbiddenWords.forEach { forbidden ->
                        assertFalse("Unexpected action or platform text '$text' contains '$forbidden'", lower.contains(forbidden))
                    }
                }
                // Explicitly confirm no Share/Export clickable button exists in Smart Crop
                assertFalse("Share prepared output" in smartCropTexts)
                assertFalse("Open prepared output" in smartCropTexts)
            }

            // 4, 5, 6, 7. Select 9:16, 4:5, 1:1 and verify crop dimensions update
            val expectedOriginal = "${saved.outputWidth} × ${saved.outputHeight}"
            scenario.onActivity { activity ->
                assertTrue(expectedOriginal in findAllComposeTexts(activity))
                assertTrue(clickComposeNodeWithText(activity, "9:16"))
            }
            val expected916 = SmartCropGeometry.calculatePixelDimensions(
                SmartCropGeometry.createInitialState(saved.outputWidth, saved.outputHeight, CropAspectRatio.PORTRAIT_9_16)
            )
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val tab916 = findSmartCropTabNodeByText(activity, "9:16")
                    val texts = findAllComposeTexts(activity)
                    ok = tab916?.config?.getOrNull(SemanticsProperties.Selected) == true &&
                        "${expected916.width} × ${expected916.height}" in texts
                }
                ok
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "4:5"))
            }
            val expected45 = SmartCropGeometry.calculatePixelDimensions(
                SmartCropGeometry.createInitialState(saved.outputWidth, saved.outputHeight, CropAspectRatio.PORTRAIT_4_5)
            )
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val tab45 = findSmartCropTabNodeByText(activity, "4:5")
                    val texts = findAllComposeTexts(activity)
                    ok = tab45?.config?.getOrNull(SemanticsProperties.Selected) == true &&
                        "${expected45.width} × ${expected45.height}" in texts
                }
                ok
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "1:1"))
            }
            val expected11 = SmartCropGeometry.calculatePixelDimensions(
                SmartCropGeometry.createInitialState(saved.outputWidth, saved.outputHeight, CropAspectRatio.SQUARE_1_1)
            )
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val tab11 = findSmartCropTabNodeByText(activity, "1:1")
                    val texts = findAllComposeTexts(activity)
                    ok = tab11?.config?.getOrNull(SemanticsProperties.Selected) == true &&
                        "${expected11.width} × ${expected11.height}" in texts
                }
                ok
            }

            // 14. Closing returns to Photo Proof Deck
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeByContentDescription(activity, "Close Smart Crop"))
            }
            waitUntil(10_000L) {
                var returned = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    returned = "Smart Crop" !in texts && "Photo Proof Deck" in texts
                }
                returned
            }

            // 15, 16, 17. Original output unchanged, no Gallery insertion, no Recent Creations insertion
            assertTrue(fixtures.reopenOutput(saved.outputUri))
            assertEquals(outputBoundsBefore, fixtures.decodeOutputBounds(saved.outputUri))
            assertEquals(outputMetaBefore?.size, fixtures.queryRowMetadata(saved.outputUri)?.size)
            assertEquals(publishedBefore.size, fixtures.queryPublishedOutputsIn("Pictures/StatusHD/").size)
            assertEquals(creationsBefore, recentRepository.creations.first())
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test08_to_13_dragClampResetAndAccessibleMovementActions(): Unit = runBlocking {
        val landscapeUri = fixtures.seedAsset("landscape_4000x3000.jpg")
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

            val saved = prepareSinglePhotoThroughViewModel(scenario, viewModel, landscapeUri)
            scenario.onActivity {
                viewModel.openProof()
                viewModel.openSmartCrop()
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val viewport = findNodeByContentDescription(activity, "Smart crop preview")
                    val stateDesc = viewport?.config?.getOrNull(SemanticsProperties.StateDescription)
                    ok = "Smart Crop" in findAllComposeTexts(activity) &&
                        stateDesc == "Full original image selected"
                }
                ok
            }

            // 11. Original ratio has no movement actions
            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val actions = viewport.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                assertTrue("Original ratio must have no movement actions", actions.isEmpty())
            }

            // Switch to 1:1 on landscape
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "1:1"))
            }
            val centered11 = SmartCropGeometry.calculateCenteredCrop(
                saved.outputWidth,
                saved.outputHeight,
                CropAspectRatio.SQUARE_1_1
            )
            waitUntil(10_000L) {
                var ready11 = false
                scenario.onActivity { activity ->
                    val viewport = findNodeByContentDescription(activity, "Smart crop preview")
                    val actions = viewport?.config?.getOrNull(SemanticsActions.CustomActions).orEmpty()
                    ready11 = viewModel.smartCropState.value.cropState?.selectedRatio == CropAspectRatio.SQUARE_1_1 &&
                        actions.any { it.label == "Move left" }
                }
                ready11
            }

            // Horizontal custom actions enabled on landscape 1:1
            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val actions = viewport.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                val labels = actions.map { it.label }
                assertTrue("Move left present", "Move left" in labels)
                assertTrue("Move right present", "Move right" in labels)
                assertFalse("Move up absent on landscape square", "Move up" in labels)
                assertFalse("Move down absent on landscape square", "Move down" in labels)
            }

            // 8. Real horizontal drag moves crop
            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val viewRoot = findViewRootForCompose(activity)!!
                val bounds = viewport.boundsInRoot
                val startX = bounds.center.x
                val startY = bounds.center.y
                val downTime = SystemClock.uptimeMillis()

                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startX, startY, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, startX + 60f, startY, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_MOVE, startX + 120f, startY, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 48, MotionEvent.ACTION_UP, startX + 120f, startY, 0)
                )
            }

            waitUntil(10_000L) {
                val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                crop != null && crop.left > centered11.left + 0.01
            }

            // 9. Huge drag right clamps cleanly at right edge (right == 1.0)
            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val viewRoot = findViewRootForCompose(activity)!!
                val bounds = viewport.boundsInRoot
                val startX = bounds.center.x
                val startY = bounds.center.y
                val downTime = SystemClock.uptimeMillis()

                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startX, startY, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, startX + 2000f, startY, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_UP, startX + 2000f, startY, 0)
                )
            }

            waitUntil(10_000L) {
                val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                crop != null && kotlin.math.abs(crop.right - 1.0) < 1e-6 && SmartCropGeometry.isWithinValidBounds(crop)
            }

            // 10. Reset centers crop
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Reset crop"))
            }
            waitUntil(10_000L) {
                val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                crop != null && kotlin.math.abs(crop.left - centered11.left) < 1e-6
            }

            // 12 & 13. Accessibility custom actions on viewport (Move left, Move right, Center crop)
            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val actions = viewport.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                val moveLeft = actions.firstOrNull { it.label == "Move left" }
                assertNotNull("Expected Move left custom action", moveLeft)
                assertTrue(moveLeft!!.action.invoke())
            }
            waitUntil(10_000L) {
                val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                crop != null && crop.left < centered11.left - 0.01
            }

            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val actions = viewport.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                val centerAction = actions.firstOrNull { it.label == "Center crop" }
                assertNotNull("Expected Center crop custom action", centerAction)
                assertTrue(centerAction!!.action.invoke())
            }
            waitUntil(10_000L) {
                val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                crop != null && kotlin.math.abs(crop.left - centered11.left) < 1e-6
            }

            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val actions = viewport.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                val moveRight = actions.firstOrNull { it.label == "Move right" }
                assertNotNull("Expected Move right custom action", moveRight)
                assertTrue(moveRight!!.action.invoke())
            }
            waitUntil(10_000L) {
                val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                crop != null && crop.left > centered11.left + 0.01
            }

            // TalkBack CustomAccessibilityAction Center crop on viewport
            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val actions = viewport.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                val centerAction = actions.firstOrNull { it.label == "Center crop" }
                assertNotNull("Expected TalkBack Center crop custom action", centerAction)
                assertTrue(centerAction!!.action.invoke())
            }
            waitUntil(10_000L) {
                val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                crop != null && kotlin.math.abs(crop.left - centered11.left) < 1e-6
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test12_verticalMoveUpDownActionsOnPortraitPhoto(): Unit = runBlocking {
        val portraitUri = fixtures.seedAsset("portrait_2400x3200.jpg")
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

            val saved = prepareSinglePhotoThroughViewModel(scenario, viewModel, portraitUri)
            scenario.onActivity {
                viewModel.openProof()
                viewModel.openSmartCrop()
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val viewport = findNodeByContentDescription(activity, "Smart crop preview")
                    ok = "Smart Crop" in findAllComposeTexts(activity) &&
                        viewport?.config?.getOrNull(SemanticsProperties.StateDescription) == "Full original image selected"
                }
                ok
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "1:1"))
            }
            val centered11 = SmartCropGeometry.calculateCenteredCrop(
                saved.outputWidth,
                saved.outputHeight,
                CropAspectRatio.SQUARE_1_1
            )
            waitUntil(10_000L) {
                var ready11 = false
                scenario.onActivity { activity ->
                    val viewport = findNodeByContentDescription(activity, "Smart crop preview")
                    val actions = viewport?.config?.getOrNull(SemanticsActions.CustomActions).orEmpty()
                    ready11 = viewModel.smartCropState.value.cropState?.selectedRatio == CropAspectRatio.SQUARE_1_1 &&
                        actions.any { it.label == "Move up" }
                }
                ready11
            }

            // Vertical drag shifts crop vertically without escaping bounds
            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val viewRoot = findViewRootForCompose(activity)!!
                val bounds = viewport.boundsInRoot
                val startX = bounds.center.x
                val startY = bounds.center.y
                val downTime = SystemClock.uptimeMillis()

                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startX, startY, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, startX, startY - 60f, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_MOVE, startX, startY - 120f, 0)
                )
                viewRoot.dispatchTouchEvent(
                    MotionEvent.obtain(downTime, downTime + 48, MotionEvent.ACTION_UP, startX, startY - 120f, 0)
                )
            }
            waitUntil(10_000L) {
                val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                crop != null && crop.top < centered11.top - 0.01
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Reset crop"))
            }
            waitUntil(10_000L) {
                var resetReady = false
                scenario.onActivity { activity ->
                    val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                    resetReady = crop != null &&
                        kotlin.math.abs(crop.top - centered11.top) < 1e-6
                }
                resetReady
            }

            // Vertical custom actions present, horizontal absent on portrait 1:1
            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val actions = viewport.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                val labels = actions.map { it.label }
                assertFalse("Move left absent on portrait 1:1", "Move left" in labels)
                assertFalse("Move right absent on portrait 1:1", "Move right" in labels)
                assertTrue("Move up present on portrait 1:1", "Move up" in labels)
                assertTrue("Move down present on portrait 1:1", "Move down" in labels)

                val moveUpAction = actions.first { it.label == "Move up" }
                assertTrue(moveUpAction.action.invoke())
            }

            waitUntil(10_000L) {
                val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                crop != null && crop.top < centered11.top - 0.01
            }

            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val actions = viewport.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                val moveDownAction = actions.first { it.label == "Move down" }
                assertTrue(moveDownAction.action.invoke())
                assertTrue(moveDownAction.action.invoke())
            }

            waitUntil(10_000L) {
                val crop = viewModel.smartCropState.value.cropState?.normalizedCrop
                crop != null && crop.top > centered11.top + 0.01
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test18_to_22_reducedMotionThemesFontScalePortraitLandscapeAndNoRawUri(): Unit = runBlocking {
        val sourceUri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val loader = ProofPreviewLoader(context)
        var cropState by mutableStateOf(
            SmartCropUiState(
                isOpen = true,
                cropState = SmartCropGeometry.createInitialState(1440, 1080, CropAspectRatio.PORTRAIT_4_5),
                outputAvailable = true
            )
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
                                SmartCropPreview(
                                    smartCropState = cropState,
                                    outputUri = sourceUri,
                                    loadPreview = { cap -> loader.load(sourceUri, cap) },
                                    onClose = {},
                                    onSelectRatio = { ratio ->
                                        cropState = cropState.copy(
                                            cropState = SmartCropGeometry.selectRatio(cropState.cropState!!, ratio)
                                        )
                                    },
                                    onDragDelta = { dx, dy, vw, vh ->
                                        cropState = cropState.copy(
                                            cropState = SmartCropGeometry.moveByViewportDelta(
                                                cropState.cropState!!,
                                                dx,
                                                dy,
                                                vw,
                                                vh
                                            )
                                        )
                                    },
                                    onMoveStep = { dir ->
                                        cropState = cropState.copy(
                                            cropState = SmartCropGeometry.moveByStep(cropState.cropState!!, dir)
                                        )
                                    },
                                    onReset = {
                                        cropState = cropState.copy(
                                            cropState = SmartCropGeometry.reset(cropState.cropState!!)
                                        )
                                    },
                                    onPrepareCropped = {},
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
                    ok = "Smart Crop" in texts && "Crop details" in texts && "864 × 1080" in texts
                }
                ok
            }

            // 18. No raw URI, path, or test prefix leaked anywhere in UI texts or semantics
            scenario.onActivity { activity ->
                val allTexts = findAllComposeTexts(activity) + findAllComposeDescriptions(activity)
                allTexts.forEach { text ->
                    assertFalse("Raw URI leaked: $text", text.contains("content://"))
                    assertFalse("Storage path leaked: $text", text.contains("/storage/"))
                    assertFalse("Test prefix leaked: $text", text.contains(fixtures.testRunPrefix))
                }
            }

            // 19, 20, 21, 22. Dark theme + fontScale 1.3 + landscape + reducedMotion
            scenario.onActivity {
                darkMode = true
                fontScale = 1.3f
                landscapeMode = true
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Smart Crop" in texts &&
                        "Reset crop" in texts &&
                        "864 × 1080" in texts
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test23_configurationChangeRetainsRatioAndCropPosition(): Unit = runBlocking {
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
                var clicked = false
                scenario.onActivity { activity ->
                    clicked = clickComposeNodeWithText(activity, "Preview crop")
                }
                clicked
            }

            waitUntil(10_000L) {
                var open = false
                scenario.onActivity { activity ->
                    open = "Smart Crop" in findAllComposeTexts(activity) &&
                        findNodeByContentDescription(activity, "Smart crop preview") != null
                }
                open
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "4:5"))
            }
            waitUntil(10_000L) {
                viewModel.smartCropState.value.cropState?.selectedRatio == CropAspectRatio.PORTRAIT_4_5
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeByContentDescription(activity, "Move right"))
            }
            val expectedCrop = viewModel.smartCropState.value.cropState!!.normalizedCrop

            // Recreate MainActivity to simulate configuration change
            scenario.recreate()

            waitUntil(10_000L) {
                var retained = false
                scenario.onActivity { activity ->
                    val recreatedVm = ViewModelProvider(activity)[PhotoViewModel::class.java]
                    val retainedCrop = recreatedVm.smartCropState.value.cropState
                    val texts = findAllComposeTexts(activity)
                    retained = "Smart Crop" in texts &&
                        recreatedVm.smartCropState.value.isOpen &&
                        retainedCrop?.selectedRatio == CropAspectRatio.PORTRAIT_4_5 &&
                        retainedCrop.normalizedCrop == expectedCrop
                }
                retained
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test25_squareSmallImage_fitsHorizontallyWithoutUpscale(): Unit = runBlocking {
        val squareUri = fixtures.seedAsset("small_500x500.jpg")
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

            val saved = prepareSinglePhotoThroughViewModel(scenario, viewModel, squareUri)
            assertEquals(500, saved.outputWidth)
            assertEquals(500, saved.outputHeight)

            scenario.onActivity {
                viewModel.openProof()
                viewModel.openSmartCrop()
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Smart Crop" in findAllComposeTexts(activity) && "500 × 500" in findAllComposeTexts(activity)
                }
                ok
            }

            // 1:1 on square image fills 500x500 with no movement actions
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "1:1"))
            }
            waitUntil(10_000L) {
                viewModel.smartCropState.value.cropState?.selectedRatio == CropAspectRatio.SQUARE_1_1
            }
            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val actions = viewport.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                assertTrue("1:1 on square image has no movement actions", actions.isEmpty())
                assertTrue(clickComposeNodeWithText(activity, "4:5"))
            }
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = viewModel.smartCropState.value.cropState?.selectedRatio == CropAspectRatio.PORTRAIT_4_5 &&
                        "400 × 500" in findAllComposeTexts(activity)
                }
                ok
            }
            scenario.onActivity { activity ->
                val viewport = findNodeByContentDescription(activity, "Smart crop preview")!!
                val actions = viewport.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                val labels = actions.map { it.label }
                assertTrue("Move left present for 4:5 on square", "Move left" in labels)
                assertFalse("Move up absent for 4:5 on square", "Move up" in labels)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test26_exifRotatedJpeg_usesPostExifPortraitDimensionsAndPreview(): Unit = runBlocking {
        val tempExifFile = File(context.cacheDir, "${fixtures.testRunPrefix}_exif_rot90.jpg")
        val rawLandscape = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        Canvas(rawLandscape).apply {
            drawColor(Color.DKGRAY)
            val paint = Paint().apply { color = Color.CYAN }
            drawRect(0f, 0f, 500f, 1200f, paint)
        }
        try {
            tempExifFile.outputStream().use { out ->
                assertTrue(rawLandscape.compress(Bitmap.CompressFormat.JPEG, 92, out))
            }
            rawLandscape.recycle()

            ExifInterface(tempExifFile.absolutePath).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "${fixtures.testRunPrefix}_exif_rot90.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/TestSources/")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val exifUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            fixtures.trackUri(exifUri)
            tempExifFile.inputStream().use { input ->
                context.contentResolver.openOutputStream(exifUri)!!.use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(exifUri, values, null, null)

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

                val saved = prepareSinglePhotoThroughViewModel(scenario, viewModel, exifUri)
                // 1600x1200 rotated 90 deg => 1200x1600 portrait => StatusHD 1080x1440 portrait
                assertTrue("Expected portrait output dimensions, got ${saved.outputWidth}x${saved.outputHeight}", saved.outputWidth < saved.outputHeight)
                assertEquals(1080, saved.outputWidth)
                assertEquals(1440, saved.outputHeight)

                scenario.onActivity {
                    viewModel.openProof()
                    viewModel.openSmartCrop()
                }
                waitUntil(10_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        ok = "Smart Crop" in findAllComposeTexts(activity) && "1080 × 1440" in findAllComposeTexts(activity)
                    }
                    ok
                }
                scenario.onActivity { activity ->
                    assertTrue(clickComposeNodeWithText(activity, "9:16"))
                }
                waitUntil(10_000L) {
                    viewModel.smartCropState.value.cropState?.selectedRatio == CropAspectRatio.PORTRAIT_9_16
                }
                // Portrait 1080x1440 cropped to 9:16 trims horizontally -> 810x1440
                waitUntil(10_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        ok = "810 × 1440" in findAllComposeTexts(activity)
                    }
                    ok
                }
            } finally {
                scenario.close()
            }
        } finally {
            if (!rawLandscape.isRecycled) rawLandscape.recycle()
            tempExifFile.delete()
        }
    }

    @Test
    fun test27_transparentPngAndWebpPreview_renderWithoutCrash(): Unit = runBlocking {
        val pngFile = File(context.cacheDir, "${fixtures.testRunPrefix}_alpha.png")
        val webpFile = File(context.cacheDir, "${fixtures.testRunPrefix}_sample.webp")
        val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.TRANSPARENT)
            val paint = Paint().apply { color = Color.GREEN }
            drawRect(100f, 100f, 700f, 500f, paint)
        }
        try {
            pngFile.outputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
            val webpFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            webpFile.outputStream().use { out ->
                assertTrue(bitmap.compress(webpFormat, 90, out))
            }
            bitmap.recycle()

            val loader = ProofPreviewLoader(context)
            var currentUri by mutableStateOf(Uri.fromFile(pngFile))
            var cropState by mutableStateOf(
                SmartCropUiState(
                    isOpen = true,
                    cropState = SmartCropGeometry.createInitialState(800, 600, CropAspectRatio.SQUARE_1_1),
                    outputAvailable = true
                )
            )

            val scenario = ActivityScenario.launch(ComponentActivity::class.java)
            try {
                scenario.onActivity { activity ->
                    activity.setContent {
                        MaterialTheme {
                            SmartCropPreview(
                                smartCropState = cropState,
                                outputUri = currentUri,
                                loadPreview = { cap -> loader.load(currentUri, cap) },
                                onClose = {},
                                onSelectRatio = {},
                                onDragDelta = { _, _, _, _ -> },
                                onMoveStep = {},
                                onReset = {},
                                onPrepareCropped = {},
                                reducedMotion = true
                            )
                        }
                    }
                }

                waitUntil(10_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        ok = "800 × 600" in texts && "600 × 600" in texts &&
                            "The preview could not be shown. Your saved photo is still unchanged." !in texts
                    }
                    ok
                }

                // Switch to WebP preview
                scenario.onActivity {
                    currentUri = Uri.fromFile(webpFile)
                }
                waitUntil(10_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        val viewport = findNodeByContentDescription(activity, "Smart crop preview")
                        val desc = viewport?.config?.getOrNull(SemanticsProperties.StateDescription)
                        ok = desc == "1:1 crop, 600 by 600 pixels"
                    }
                    ok
                }
            } finally {
                scenario.close()
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
            pngFile.delete()
            webpFile.delete()
        }
    }

    @Test
    fun test28_unavailableDecodeFailedAndNullState_renderExpectedFallbacks(): Unit = runBlocking {
        var currentUri by mutableStateOf(Uri.parse("content://statushd.test/missing"))
        var previewResult: ProofPreviewResult by mutableStateOf(ProofPreviewResult.Unavailable)
        var cropState by mutableStateOf(
            SmartCropUiState(
                isOpen = true,
                cropState = SmartCropGeometry.createInitialState(1080, 1080, CropAspectRatio.ORIGINAL),
                outputAvailable = true
            )
        )

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        SmartCropPreview(
                            smartCropState = cropState,
                            outputUri = currentUri,
                            loadPreview = { previewResult },
                            onClose = {},
                            onSelectRatio = {},
                            onDragDelta = { _, _, _, _ -> },
                            onMoveStep = {},
                            onReset = {},
                            onPrepareCropped = {},
                            reducedMotion = true
                        )
                    }
                }
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "The prepared photo cannot be found. It may have been moved or deleted." in findAllComposeTexts(activity)
                }
                ok
            }

            scenario.onActivity {
                previewResult = ProofPreviewResult.DecodeFailed
                currentUri = Uri.parse("content://statushd.test/corrupt")
                cropState = cropState.copy(outputAvailable = true)
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "The preview could not be shown. Your saved photo is still unchanged." in findAllComposeTexts(activity)
                }
                ok
            }

            scenario.onActivity {
                cropState = SmartCropUiState(isOpen = true, cropState = null, outputAvailable = true)
            }
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "The prepared photo cannot be found. It may have been moved or deleted." in findAllComposeTexts(activity)
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test29_processingFailureAndCancelKeepSmartCropClosed_andBackgroundForegroundPreservesCrop(): Unit = runBlocking {
        val corruptUri = fixtures.seedAsset("corrupt.jpg")
        val validUri = fixtures.seedAsset("landscape_4000x3000.jpg")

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
                viewModel.selectPhoto(corruptUri)
            }

            waitUntil(10_000L) {
                viewModel.uiState.value is PhotoUiState.Idle && !viewModel.smartCropState.value.isOpen
            }
            assertNull(viewModel.smartCropState.value.cropState)

            // Cancel during processing keeps Smart Crop closed
            scenario.onActivity { viewModel.selectPhoto(validUri) }
            waitUntil(10_000L) { viewModel.uiState.value is PhotoUiState.Selected }
            scenario.onActivity {
                viewModel.startProcessing()
                viewModel.cancelProcessing()
            }
            waitUntil(10_000L) {
                viewModel.uiState.value is PhotoUiState.Selected && !viewModel.smartCropState.value.isOpen
            }
            assertNull(viewModel.smartCropState.value.cropState)

            // Valid photo -> open Smart Crop -> select 9:16 & move -> background/foreground retains state
            prepareSinglePhotoThroughViewModel(scenario, viewModel, validUri)
            scenario.onActivity {
                viewModel.openProof()
                viewModel.openSmartCrop()
            }
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Smart Crop" in findAllComposeTexts(activity) && viewModel.smartCropState.value.isOpen
                }
                ok
            }
            scenario.onActivity {
                viewModel.selectSmartCropRatio(CropAspectRatio.PORTRAIT_9_16)
                viewModel.moveSmartCropByStep(CropMoveDirection.RIGHT)
            }
            val expectedCrop = viewModel.smartCropState.value.cropState!!.normalizedCrop

            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)

            waitUntil(10_000L) {
                var retained = false
                scenario.onActivity { activity ->
                    val vm = ViewModelProvider(activity)[PhotoViewModel::class.java]
                    val current = vm.smartCropState.value
                    retained = current.isOpen &&
                        current.cropState?.selectedRatio == CropAspectRatio.PORTRAIT_9_16 &&
                        current.cropState.normalizedCrop == expectedCrop &&
                        "Smart Crop" in findAllComposeTexts(activity)
                }
                retained
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test31_handleResizingAutoSwitchesRatioToCustomAndPersists(): Unit = runBlocking {
        val validUri = fixtures.seedAsset("landscape_4000x3000.jpg")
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

            prepareSinglePhotoThroughViewModel(scenario, viewModel, validUri)
            scenario.onActivity {
                viewModel.openProof()
                viewModel.openSmartCrop()
            }
            waitUntil(10_000L) {
                viewModel.smartCropState.value.isOpen
            }

            // Select 9:16 preset ratio
            scenario.onActivity {
                viewModel.selectSmartCropRatio(CropAspectRatio.PORTRAIT_9_16)
            }
            waitUntil(10_000L) {
                viewModel.smartCropState.value.cropState?.selectedRatio == CropAspectRatio.PORTRAIT_9_16
            }

            // Resize handle manually
            scenario.onActivity {
                viewModel.resizeSmartCropFrame(CropDragHandle.TOP_LEFT, -0.05, -0.05)
            }
            waitUntil(10_000L) {
                viewModel.smartCropState.value.cropState?.selectedRatio == CropAspectRatio.CUSTOM
            }

            // Verify "Custom" option is selected in UI state
            scenario.onActivity { activity ->
                val customTab = findSmartCropTabNodeByText(activity, "Custom")
                val isCustomSelected = customTab?.config?.getOrNull(SemanticsProperties.Selected) == true
                assertTrue("Custom tab must be selected after manual resize", isCustomSelected)
            }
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

    private suspend fun waitUntil(timeoutMs: Long, condition: suspend () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            delay(40L)
        }
        throw AssertionError("Condition not met within ${timeoutMs}ms")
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

    private fun findAllComposeDescriptions(activity: Activity): List<String> {
        val descs = mutableListOf<String>()
        for (node in collectAllSemanticsNodes(activity)) {
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.let { descs.addAll(it) }
            node.config.getOrNull(SemanticsProperties.StateDescription)?.let { descs.add(it) }
        }
        return descs
    }

    private fun findSubtreeTextsByTitle(activity: Activity, title: String): List<String> {
        val allNodes = collectAllSemanticsNodes(activity)
        val smartCropIndex = allNodes.indexOfFirst { title in nodeTexts(it) }
        if (smartCropIndex < 0) return emptyList()
        return allNodes.drop(smartCropIndex).flatMap { nodeTexts(it) }
    }

    private fun findNodeByContentDescription(activity: Activity, contentDesc: String): SemanticsNode? {
        return collectAllSemanticsNodes(activity).firstOrNull { node ->
            val descs = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            contentDesc in descs
        }
    }

    private fun findSmartCropTabNodeByText(activity: Activity, label: String): SemanticsNode? {
        val allNodes = collectAllSemanticsNodes(activity)
        val smartCropIndex = allNodes.indexOfFirst { "Smart Crop" in nodeTexts(it) }
        if (smartCropIndex < 0) return null
        return allNodes.drop(smartCropIndex).firstOrNull { node ->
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
