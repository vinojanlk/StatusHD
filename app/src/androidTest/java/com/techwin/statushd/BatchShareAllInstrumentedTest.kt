package com.techwin.statushd

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.SystemClock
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import com.techwin.statushd.storage.AvailableStorageProvider
import com.techwin.statushd.storage.StorageAvailability
import com.techwin.statushd.ui.photo.BatchPhotoScreenContent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BatchShareAllInstrumentedTest {

    private lateinit var context: Context
    private lateinit var fixtures: MediaStoreTestFixtures
    private lateinit var recentRepository: RecentCreationsRepository

    private val generousStorage = AvailableStorageProvider {
        StorageAvailability(
            internalCacheAvailableBytes = 10_000_000_000L,
            sharedMediaAvailableBytes = 10_000_000_000L
        )
    }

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
    fun test01_and_02_shareButtonHiddenDuringProcessingAndWhenZeroSucceeded(): Unit = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val realPreparer = AndroidPhotoPreparer(PhotoProcessor(context))

        val controllablePreparer = object : PhotoPreparer {
            private var callCount = 0
            override suspend fun prepare(
                sourceUri: String,
                mode: PhotoQualityMode,
                destination: PhotoDestination
            ): BatchPhotoPreparationResult {
                callCount++
                if (callCount == 2) {
                    secondStarted.complete(Unit)
                    gate.await()
                }
                return realPreparer.prepare(sourceUri, mode, destination)
            }
        }

        val src1 = fixtures.seedAsset("small_500x500.jpg")
        val src2 = fixtures.seedAsset("small_500x500.jpg")

        val viewModel = BatchPhotoViewModel(
            application = context as Application,
            availableStorageProvider = generousStorage,
            preparer = controllablePreparer,
            ioDispatcher = Dispatchers.IO,
            recentCreationsRepository = recentRepository
        )
        viewModel.initializeQueue(listOf(src1.toString(), src2.toString()))

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        BatchPhotoScreenContent(
                            viewModel = viewModel,
                            paddingValues = PaddingValues(0.dp),
                            onBack = {}, onViewCreations = {}
                        )
                    }
                }
            }

            waitUntil(10_000L) {
                viewModel.snapshot.value?.state == BatchState.Draft
            }

            viewModel.startBatch(PhotoQualityMode.STATUS_HD)
            secondStarted.await()

            // First item is Done while second item is Processing -> button must remain hidden
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val snap = viewModel.snapshot.value
                    val texts = findAllComposeTexts(activity)
                    ok = snap?.state == BatchState.Running &&
                        snap.items.any { it.state == ItemState.Done } &&
                        texts.none { it.startsWith("Share") }
                }
                ok
            }

            gate.complete(Unit)
            waitUntil(15_000L) { viewModel.snapshot.value?.state == BatchState.Finished }
            trackDoneOutputs(viewModel.snapshot.value!!)

            // Now test zero succeeded -> hidden
            val corrupt1 = fixtures.seedAsset("corrupt.jpg", mimeType = "image/jpeg")
            val corrupt2 = fixtures.seedAsset("corrupt.jpg", mimeType = "image/jpeg")
            val zeroVm = BatchPhotoViewModel(
                application = context as Application,
                availableStorageProvider = generousStorage,
                preparer = realPreparer,
                ioDispatcher = Dispatchers.IO,
                recentCreationsRepository = recentRepository
            )
            zeroVm.initializeQueue(listOf(corrupt1.toString(), corrupt2.toString()))

            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        BatchPhotoScreenContent(
                            viewModel = zeroVm,
                            paddingValues = PaddingValues(0.dp),
                            onBack = {}, onViewCreations = {}
                        )
                    }
                }
            }

            waitUntil(10_000L) { zeroVm.snapshot.value?.state == BatchState.Draft }
            zeroVm.startBatch(PhotoQualityMode.STATUS_HD)
            waitUntil(15_000L) { zeroVm.snapshot.value?.state == BatchState.Finished }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Batch completed with issues" in texts && texts.none { it.startsWith("Share") }
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test03_06_10_11_12_oneSuccessShowsShareResultCreatesActionSendChooserAndPreservesBatch(): Unit = runBlocking {
        val validUri = fixtures.seedAsset("small_500x500.jpg")
        val corruptUri = fixtures.seedAsset("corrupt.jpg", mimeType = "image/jpeg")
        val launchedIntents = mutableListOf<Intent>()

        val viewModel = BatchPhotoViewModel(
            application = context as Application,
            availableStorageProvider = generousStorage,
            preparer = AndroidPhotoPreparer(PhotoProcessor(context)),
            ioDispatcher = Dispatchers.IO,
            recentCreationsRepository = recentRepository
        )
        viewModel.initializeQueue(listOf(validUri.toString(), corruptUri.toString()))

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
                            BatchPhotoScreenContent(
                                viewModel = viewModel,
                                paddingValues = PaddingValues(0.dp),
                                onBack = {}, onViewCreations = {}
                            )
                        }
                    }
                }
            }

            waitUntil(10_000L) { viewModel.snapshot.value?.state == BatchState.Draft }
            viewModel.startBatch(PhotoQualityMode.STATUS_HD)
            waitUntil(15_000L) { viewModel.snapshot.value?.state == BatchState.Finished }

            val finishedSnap = viewModel.snapshot.value!!
            trackDoneOutputs(finishedSnap)
            val expectedOutputUri = Uri.parse(finishedSnap.items[0].outputData!!.outputIdentifier)

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val node = findNodeByText(activity, "Share result")
                    val cd = node?.config?.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                    val minHeightPx = with(Density(activity)) { 48.dp.toPx() }
                    ok = "Share result" in texts &&
                        "Share prepared photo" in cd &&
                        node != null &&
                        node.boundsInRoot.height >= minHeightPx - 1f
                }
                ok
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share result"))
            }

            waitUntil(10_000L) { launchedIntents.size == 1 }
            val chooser = launchedIntents[0]
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)

            val target = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
            assertNotNull(target)
            assertEquals(Intent.ACTION_SEND, target!!.action)
            assertEquals("image/jpeg", target.type)
            assertTrue((target.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

            val streamUri = IntentCompat.getParcelableExtra(target, Intent.EXTRA_STREAM, Uri::class.java)
            assertEquals(expectedOutputUri, streamUri)
            assertNotNull(target.clipData)
            assertEquals(1, target.clipData!!.itemCount)
            assertEquals(expectedOutputUri, target.clipData!!.getItemAt(0).uri)
            assertFalse(target.toString().contains(validUri.toString()))

            // Simulating canceled chooser leaves batch result intact
            scenario.onActivity { activity ->
                val snapAfter = viewModel.snapshot.value
                assertEquals(BatchState.Finished, snapAfter?.state)
                assertEquals(ItemState.Done, snapAfter?.items?.get(0)?.state)
                assertEquals(ItemState.Failed, snapAfter?.items?.get(1)?.state)
                assertTrue("Share result" in findAllComposeTexts(activity))
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test04_05_07_08_09_10_11_multipleSuccessesAndMixedBatchCreateOrderedSendMultiple(): Unit = runBlocking {
        val valid1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val corrupt = fixtures.seedAsset("corrupt.jpg", mimeType = "image/jpeg")
        val png = fixtures.seedAsset("misleading_png.jpg", mimeType = "image/jpeg")
        val valid2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val valid3 = fixtures.seedAsset("small_500x500.jpg")
        val launchedIntents = mutableListOf<Intent>()

        val viewModel = BatchPhotoViewModel(
            application = context as Application,
            availableStorageProvider = generousStorage,
            preparer = AndroidPhotoPreparer(PhotoProcessor(context)),
            ioDispatcher = Dispatchers.IO,
            recentCreationsRepository = recentRepository
        )
        viewModel.initializeQueue(
            listOf(
                valid1.toString(),
                corrupt.toString(),
                png.toString(),
                valid2.toString(),
                valid3.toString()
            )
        )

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
                            BatchPhotoScreenContent(
                                viewModel = viewModel,
                                paddingValues = PaddingValues(0.dp),
                                onBack = {}, onViewCreations = {}
                            )
                        }
                    }
                }
            }

            waitUntil(10_000L) { viewModel.snapshot.value?.state == BatchState.Draft }
            viewModel.startBatch(PhotoQualityMode.STATUS_HD)
            waitUntil(25_000L) { viewModel.snapshot.value?.state == BatchState.Finished }

            val finishedSnap = viewModel.snapshot.value!!
            trackDoneOutputs(finishedSnap)

            val expectedOrderedUris = listOf(0, 3, 4).map { idx ->
                assertEquals(ItemState.Done, finishedSnap.items[idx].state)
                Uri.parse(finishedSnap.items[idx].outputData!!.outputIdentifier)
            }
            assertEquals(ItemState.Failed, finishedSnap.items[1].state)
            assertEquals(ItemState.Skipped, finishedSnap.items[2].state)

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val node = findNodeByText(activity, "Share all (3)")
                    val cd = node?.config?.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                    ok = "Share all (3)" in texts && "Share all 3 prepared photos" in cd
                }
                ok
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share all (3)"))
            }

            waitUntil(10_000L) { launchedIntents.size == 1 }
            val chooser = launchedIntents[0]
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)

            val target = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
            assertNotNull(target)
            assertEquals(Intent.ACTION_SEND_MULTIPLE, target!!.action)
            assertEquals("image/jpeg", target.type)
            assertTrue((target.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

            val streamUris = IntentCompat.getParcelableArrayListExtra(target, Intent.EXTRA_STREAM, Uri::class.java)
            assertNotNull(streamUris)
            assertEquals(expectedOrderedUris, streamUris)

            assertNotNull(target.clipData)
            assertEquals(expectedOrderedUris.size, target.clipData!!.itemCount)
            for (i in expectedOrderedUris.indices) {
                assertEquals(expectedOrderedUris[i], target.clipData!!.getItemAt(i).uri)
            }

            val serializedTarget = target.toString()
            listOf(valid1, corrupt, png, valid2, valid3).forEach { src ->
                assertFalse("Source URI leaked into share intent: $src", serializedTarget.contains(src.toString()))
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test13_14_15_16_noRawUriShownAndLightDarkFontScale13PortraitLandscape(): Unit = runBlocking {
        val src1 = fixtures.seedAsset("small_500x500.jpg")
        val src2 = fixtures.seedAsset("portrait_2400x3200.jpg")

        val viewModel = BatchPhotoViewModel(
            application = context as Application,
            availableStorageProvider = generousStorage,
            preparer = AndroidPhotoPreparer(PhotoProcessor(context)),
            ioDispatcher = Dispatchers.IO,
            recentCreationsRepository = recentRepository
        )
        viewModel.initializeQueue(listOf(src1.toString(), src2.toString()))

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
                                BatchPhotoScreenContent(
                                    viewModel = viewModel,
                                    paddingValues = PaddingValues(0.dp),
                                    onBack = {}, onViewCreations = {}
                                )
                            }
                        }
                    }
                }
            }

            waitUntil(10_000L) { viewModel.snapshot.value?.state == BatchState.Draft }
            viewModel.startBatch(PhotoQualityMode.STATUS_HD)
            waitUntil(20_000L) { viewModel.snapshot.value?.state == BatchState.Finished }
            trackDoneOutputs(viewModel.snapshot.value!!)

            // Light + Portrait + fontScale 1.0
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Share all (2)" in texts && "View creations" in texts && "Prepare another batch" in texts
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

            // Switch to Dark + fontScale 1.3 + Landscape
            scenario.onActivity {
                darkMode = true
                fontScale = 1.3f
                landscapeMode = true
            }

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val shareNode = findNodeByText(activity, "Share all (2)")
                    val galleryNode = findNodeByText(activity, "View creations")
                    val anotherNode = findNodeByText(activity, "Prepare another batch")
                    val minHeightPx = with(Density(activity)) { 48.dp.toPx() }
                    ok = shareNode != null &&
                        galleryNode != null &&
                        anotherNode != null &&
                        shareNode.boundsInRoot.height >= minHeightPx - 1f &&
                        "Share all (2)" in texts
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    private fun trackDoneOutputs(snapshot: BatchPhotoQueueSnapshot) {
        snapshot.items.forEach { item ->
            val out = item.outputData?.outputIdentifier
            if (!out.isNullOrBlank()) {
                fixtures.trackUri(Uri.parse(out))
            }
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

    private fun findNodeByText(activity: Activity, label: String): SemanticsNode? {
        return collectAllSemanticsNodes(activity).firstOrNull { node ->
            label in nodeTexts(node)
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
}
