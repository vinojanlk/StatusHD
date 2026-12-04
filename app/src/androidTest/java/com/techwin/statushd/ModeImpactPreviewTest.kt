package com.techwin.statushd

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.techwin.statushd.ui.photo.PhotoScreenContent
import com.techwin.statushd.ui.photo.BatchPhotoScreenContent
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull

@RunWith(AndroidJUnit4::class)
class ModeImpactPreviewTest {

    private lateinit var context: Context
    private lateinit var fixtures: MediaStoreTestFixtures

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        fixtures = MediaStoreTestFixtures(context)
    }

    @After
    fun tearDown() = runBlocking {
        fixtures.cleanup()
    }

    @Test
    fun testModeImpactPreview() = runBlocking {
        val landscapeUri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val smallUri = fixtures.seedAsset("small_500x500.jpg")

        var viewModel: PhotoViewModel? = null
        var batchViewModel: BatchPhotoViewModel? = null
        var isDarkMode by mutableStateOf(false)
        var fontScale by mutableStateOf(1.0f)
        var isLandscape by mutableStateOf(false)
        var showBatch by mutableStateOf(false)
        var isReducedMotion by mutableStateOf(false)

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    val baseConfig = LocalConfiguration.current
                    val customConfig = Configuration(baseConfig).apply {
                        orientation = if (isLandscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                    }
                    val currentDensity = LocalDensity.current
                    CompositionLocalProvider(
                        LocalConfiguration provides customConfig,
                        LocalDensity provides Density(currentDensity.density, fontScale = fontScale)
                    ) {
                        MaterialTheme(colorScheme = if (isDarkMode) darkColorScheme() else lightColorScheme()) {
                            if (viewModel == null) {
                                viewModel = ViewModelProvider(activity)[PhotoViewModel::class.java]
                            }
                            if (batchViewModel == null) {
                                batchViewModel = ViewModelProvider(activity)[BatchPhotoViewModel::class.java]
                            }

                            if (showBatch) {
                                BatchPhotoScreenContent(
                                    viewModel = batchViewModel!!,
                                    paddingValues = PaddingValues(0.dp),
                                    onBack = {},
                                    onViewCreations = {}
                                )
                            } else {
                                PhotoScreenContent(
                                    viewModel = viewModel!!,
                                    paddingValues = PaddingValues(0.dp),
                                    onNavigateToBatch = { _ -> }
                                )
                            }
                        }
                    }
                }
            }

            waitUntil(5000L) {
                var hidden = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    hidden = "Original 4000 × 3000" !in texts && "Original dimensions preserved" !in texts
                }
                hidden
            }

            scenario.onActivity { viewModel!!.selectPhoto(landscapeUri) }
            waitUntil(5000L) { viewModel!!.uiState.value is PhotoUiState.Selected }

            waitUntil(5000L) {
                var found = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    found = "Original 4000 × 3000 → Prepared 1440 × 1080" in texts
                }
                found
            }

            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Original 4000 × 3000 → Prepared 1440 × 1080" in texts)
                assertTrue("1440 × 1080" in texts)
            }

            scenario.onActivity { viewModel!!.setMode(PhotoQualityMode.SMALLER_FILE) }
            waitUntil(5000L) {
                var found = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val node = findNodeByContentDescription(activity, "Smaller File. Output 1440 by 1080 pixels. Quality 80.")
                    found = "Original 4000 × 3000 → Prepared 1440 × 1080" in texts && node != null
                }
                found
            }

            scenario.onActivity { viewModel!!.startProcessing() }
            waitUntil(5000L) {
                var hidden = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    hidden = "Original 4000 × 3000 → Prepared 1440 × 1080" !in texts
                }
                hidden
            }

            waitUntil(15000L) { viewModel!!.uiState.value is PhotoUiState.Saved }

            scenario.onActivity { viewModel!!.openProof() }
            waitUntil(5000L) {
                var deckOpened = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    deckOpened = "Photo Proof Deck" in texts
                }
                deckOpened
            }

            scenario.onActivity { viewModel!!.reset() }
            waitUntil(5000L) { viewModel!!.uiState.value is PhotoUiState.Idle }
            waitUntil(5000L) {
                var hidden = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    hidden = "Original 4000 × 3000" !in texts
                }
                hidden
            }

            scenario.onActivity { viewModel!!.selectPhoto(smallUri) }
            waitUntil(5000L) { viewModel!!.uiState.value is PhotoUiState.Selected }
            waitUntil(5000L) {
                var found = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    found = "Original dimensions preserved" in texts
                }
                found
            }

            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                texts.forEach {
                    assertFalse(it.contains("content://"))
                    assertFalse(it.contains("/storage/"))
                }
            }

            scenario.onActivity { activity ->
                val selectedNode = findNodeByContentDescription(activity, "Status HD. Original dimensions preserved at 500 by 500 pixels. Quality 90.")
                assertTrue(selectedNode != null)
                assertTrue(selectedNode?.config?.getOrNull(SemanticsProperties.Selected) == true)
            }

            scenario.onActivity {
                isDarkMode = true
                fontScale = 1.3f
                isLandscape = true
                isReducedMotion = true
            }
            waitUntil(5000L) {
                var found = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    found = "Original dimensions preserved" in texts
                }
                found
            }

            scenario.onActivity { showBatch = true }
            scenario.onActivity {
                batchViewModel!!.initializeQueue(listOf(landscapeUri.toString(), smallUri.toString()))
            }
            waitUntil(5000L) {
                var batchLoaded = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    batchLoaded = "Choose your output" in texts && "Original 4000 × 3000" !in texts && "Original dimensions preserved" !in texts
                }
                batchLoaded
            }
        } finally {
            scenario.close()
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
}
