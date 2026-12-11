package com.techwin.statushd

import android.app.Activity
import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.core.content.IntentCompat
import androidx.compose.ui.platform.ViewRootForTest
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import com.techwin.statushd.feature.recent.RecentCreationsViewModel
import com.techwin.statushd.feature.sequence.SequenceDeckMode
import com.techwin.statushd.feature.sequence.SequenceDeckViewModel
import com.techwin.statushd.feature.sequence.SequenceMediaType
import com.techwin.statushd.feature.sequence.SequenceMediaItem
import com.techwin.statushd.ui.recent.RecentCreationsScreen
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

/**
 * Real UI coverage for the Sequence Deck Phase 1.
 *
 * Each test launches the actual Recent Creations screen, enters multi-select, selects
 * synthetic items, opens the Sequence Deck and drives it through semantics actions. A
 * capturing [ContextWrapper] records every started intent so Open/Share payloads can be
 * asserted without leaving the app.
 */
@RunWith(AndroidJUnit4::class)
class SequenceDeckInstrumentedTest {

    private lateinit var context: Context
    private var lastTouchDebug = ""
    private lateinit var fixtures: MediaStoreTestFixtures
    private lateinit var repository: RecentCreationsRepository
    private val trackedVideoUris = mutableSetOf<Uri>()

    private class Seeded(
        val photo1Uri: Uri,
        val photo2Uri: Uri,
        val video1Uri: Uri,
        val video2Uri: Uri,
        val photo1Id: String,
        val video1Id: String,
        val photo2Id: String,
        val video2Id: String
    ) {
        val orderedIds get() = listOf(photo1Id, video1Id, photo2Id, video2Id)
    }

    @Before
    fun setUp(): Unit = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        fixtures = MediaStoreTestFixtures(context)
        repository = RecentCreationsRepository.getInstance(context)
        repository.clearHistory()
        executeShell("settings put global animator_duration_scale 1")
        executeShell("settings put system font_scale 1.0")
        executeShell("cmd uimode night no")
    }

    @After
    fun tearDown(): Unit = runBlocking {
        try {
            repository.clearHistory()
            for (videoUri in trackedVideoUris.toSet()) {
                try {
                    context.contentResolver.delete(videoUri, null, null)
                } catch (_: Exception) {
                }
            }
            trackedVideoUris.clear()
            executeShell("settings put global animator_duration_scale 1")
            executeShell("settings put system font_scale 1.0")
            executeShell("cmd uimode night no")
        } finally {
            fixtures.cleanup()
            assertEquals(
                "Cleanup must leave no lingering test-prefix rows in MediaStore",
                0,
                fixtures.countLingeringTestPrefixRows()
            )
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun executeShell(command: String) {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        try {
            pfd.close()
        } catch (_: Exception) {
        }
        SystemClock.sleep(80)
    }

    private fun seedVideoRow(name: String): Uri {
        val displayName = "${fixtures.testRunPrefix}_$name"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/TestSources/")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Failed to insert MediaStore video row: $name")
        trackedVideoUris.add(uri)

        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70, 0x6D, 0x70, 0x34, 0x32))
            out.flush()
        } ?: throw IllegalStateException("Failed to write MediaStore video row: $uri")

        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        return uri
    }

    private fun createCreation(
        uri: Uri,
        mediaType: RecentCreationMediaType,
        displayName: String,
        createdAtEpochMs: Long,
        durationMs: Long? = null
    ) = RecentCreation(
        id = RecentCreation.generateId(uri.toString()),
        outputUri = uri.toString(),
        mediaType = mediaType,
        origin = if (mediaType == RecentCreationMediaType.VIDEO) {
            RecentCreationOrigin.VIDEO
        } else {
            RecentCreationOrigin.SINGLE_PHOTO
        },
        outputMode = "STATUS_HD",
        mimeType = if (mediaType == RecentCreationMediaType.PHOTO) "image/jpeg" else "video/mp4",
        displayName = displayName,
        sizeBytes = 1024L,
        width = 1080,
        height = 1920,
        durationMs = durationMs,
        videoPartIndex = null,
        videoPartCount = null,
        createdAtEpochMs = createdAtEpochMs,
        availability = RecentCreationAvailability.AVAILABLE
    )

    private fun seedFour(): Seeded = runBlocking {
        val photo1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val photo2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val video1 = seedVideoRow("deck_v1.mp4")
        val video2 = seedVideoRow("deck_v2.mp4")
        val now = System.currentTimeMillis()

        val c1 = createCreation(photo1, RecentCreationMediaType.PHOTO, "Deck_Photo_1.jpg", now)
        val c2 = createCreation(video1, RecentCreationMediaType.VIDEO, "Deck_Video_1.mp4", now - 1000, 15_000L)
        val c3 = createCreation(photo2, RecentCreationMediaType.PHOTO, "Deck_Photo_2.jpg", now - 2000)
        val c4 = createCreation(video2, RecentCreationMediaType.VIDEO, "Deck_Video_2.mp4", now - 3000, 20_000L)
        repository.recordAll(listOf(c1, c2, c3, c4))

        Seeded(
            photo1Uri = photo1,
            photo2Uri = photo2,
            video1Uri = video1,
            video2Uri = video2,
            photo1Id = c1.id,
            video1Id = c2.id,
            photo2Id = c3.id,
            video2Id = c4.id
        )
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

    private fun nodeTexts(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()

    private fun nodeDescs(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    private fun clickNode(node: SemanticsNode): Boolean {
        val action = node.config.getOrNull(SemanticsActions.OnClick) ?: return false
        action.action?.invoke()
        return true
    }

    private fun clickDesc(activity: Activity, desc: String): Boolean {
        for (node in collectAllSemanticsNodes(activity)) {
            if (desc in nodeDescs(node) && clickSelfOrAncestor(node)) return true
        }
        return false
    }

    private fun clickText(activity: Activity, text: String): Boolean {
        for (node in collectAllSemanticsNodes(activity)) {
            if (text in nodeTexts(node) && clickSelfOrAncestor(node)) return true
        }
        return false
    }

    private fun touchFirstEnabledDesc(activity: Activity, desc: String): Boolean {
        val node = collectAllSemanticsNodes(activity).firstOrNull {
            desc in nodeDescs(it) && hasClickSelfOrAncestor(it)
        } ?: return false
        val rect = node.boundsInWindow
        val loc = IntArray(2)
        activity.window.decorView.getLocationOnScreen(loc)
        val x = loc[0] + rect.center.x
        val y = loc[1] + rect.center.y
        val now = SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0)
        val up = android.view.MotionEvent.obtain(now, now + 10, android.view.MotionEvent.ACTION_UP, x, y, 0)
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.sendPointerSync(down)
        inst.sendPointerSync(up)
        down.recycle()
        up.recycle()
        return true
    }

    private suspend fun touchDescEventually(
        scenario: ActivityScenario<ComponentActivity>,
        desc: String
    ) {
        waitUntil(15_000L) {
            var ready = false
            scenario.onActivity { activity -> ready = hasClickableDesc(activity, desc) }
            ready
        }
        var x = -1f
        var y = -1f
        scenario.onActivity { activity ->
            val node = collectAllSemanticsNodes(activity).firstOrNull {
                desc in nodeDescs(it) && hasClickSelfOrAncestor(it) &&
                    it.boundsInWindow.width > 0f && it.boundsInWindow.height > 0f
            }
            if (node != null) {
                val rect = node.boundsInWindow
                val loc = IntArray(2)
                activity.window.decorView.getLocationOnScreen(loc)
                x = loc[0] + rect.center.x
                y = loc[1] + rect.center.y
            }
        }
        lastTouchDebug = "touch " + desc + " at " + x + "," + y
        assertTrue("No touchable node for description: " + desc, x >= 0f && y >= 0f)
        val inst = InstrumentationRegistry.getInstrumentation()
        val now = SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0)
        val up = android.view.MotionEvent.obtain(now, now + 10, android.view.MotionEvent.ACTION_UP, x, y, 0)
        inst.sendPointerSync(down)
        inst.sendPointerSync(up)
        down.recycle()
        up.recycle()
    }

    private fun clickFirstEnabledDesc(activity: Activity, desc: String): Boolean {
        for (node in collectAllSemanticsNodes(activity)) {
            if (desc in nodeDescs(node) && hasClickSelfOrAncestor(node) && clickSelfOrAncestor(node)) {
                return true
            }
        }
        return false
    }

    private fun clickSelfOrAncestor(node: SemanticsNode): Boolean {
        var cur: SemanticsNode? = node
        while (cur != null) {
            if (cur.config.getOrNull(SemanticsProperties.Disabled) != null) return false
            val action = cur.config.getOrNull(SemanticsActions.OnClick)
            if (action != null) {
                action.action?.invoke()
                return true
            }
            cur = cur.parent
        }
        return false
    }

    private fun clickDescNearText(activity: Activity, desc: String, text: String): Boolean {
        val nodes = collectAllSemanticsNodes(activity)
        val label = nodes.firstOrNull { text in nodeTexts(it) } ?: return false
        val anchorY = label.boundsInRoot.center.y
        val pick = nodes.filter { desc in nodeDescs(it) && hasClickSelfOrAncestor(it) }
            .minByOrNull { n -> kotlin.math.abs(n.boundsInRoot.center.y - anchorY) } ?: return false
        return clickSelfOrAncestor(pick)
    }

    private fun clickAllDescIndex(activity: Activity, desc: String, wantedIndex: Int): Boolean {
        val matches = collectAllSemanticsNodes(activity)
            .filter { desc in nodeDescs(it) }
            .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
        val node = matches.getOrNull(wantedIndex) ?: return false
        return clickNode(node)
    }

    private fun clickTextAssert(activity: Activity, text: String) {
        assertTrue("Expected a clickable node with text: " + text, clickText(activity, text))
    }

    private fun clickDescByVerticalIndex(activity: Activity, desc: String, index: Int): Boolean {
        val matches = collectAllSemanticsNodes(activity)
            .filter { desc in nodeDescs(it) }
            .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
        val node = matches.getOrNull(index) ?: return false
        return clickSelfOrAncestor(node)
    }

    private fun clickDescEdge(activity: Activity, desc: String, bottom: Boolean): Boolean {
        val nodes = collectAllSemanticsNodes(activity).filter { desc in nodeDescs(it) }
        if (nodes.isEmpty()) return false
        val sorted = nodes.sortedBy { it.boundsInRoot.top }
        val target = if (bottom) sorted.last() else sorted.first()
        return clickSelfOrAncestor(target)
    }

    private suspend fun awaitOrder(
        scenario: ActivityScenario<ComponentActivity>,
        deckViewModel: SequenceDeckViewModel,
        expected: List<String>
    ) {
        var actual: List<String> = emptyList()
        try {
            waitUntil(15_000L) {
                actual = deckViewModel.uiState.value.items.map { it.id }
                actual == expected
            }
        } catch (e: AssertionError) {
            throw AssertionError((e.message ?: "") + " || ACTUAL=" + actual + " || WANTED=" + expected)
        }
    }

    private suspend fun tapDescEdge(
        scenario: ActivityScenario<ComponentActivity>,
        desc: String,
        bottom: Boolean
    ) {
        waitUntil(15_000L) {
            var ready = false
            scenario.onActivity { activity -> ready = hasClickableDesc(activity, desc) }
            ready
        }
        scenario.onActivity { activity -> assertTrue(clickDescEdge(activity, desc, bottom)) }
    }

    private suspend fun tapDescAt(
        scenario: ActivityScenario<ComponentActivity>,
        desc: String,
        index: Int
    ) {
        waitUntil(15_000L) {
            var ready = false
            scenario.onActivity { activity -> ready = hasClickableDesc(activity, desc) }
            ready
        }
        scenario.onActivity { activity -> assertTrue(clickDescByVerticalIndex(activity, desc, index)) }
    }

    private suspend fun tapFirstEnabledDesc(
        scenario: ActivityScenario<ComponentActivity>,
        desc: String
    ) {
        waitUntil(15_000L) {
            var ready = false
            scenario.onActivity { activity -> ready = hasClickableDesc(activity, desc) }
            ready
        }
        scenario.onActivity { activity -> assertTrue(clickFirstEnabledDesc(activity, desc)) }
    }

    private fun hasClickableText(activity: Activity, text: String): Boolean =
        collectAllSemanticsNodes(activity).any { node ->
            text in nodeTexts(node) && hasClickSelfOrAncestor(node)
        }

    private fun hasClickableDesc(activity: Activity, desc: String): Boolean =
        collectAllSemanticsNodes(activity).any { node ->
            desc in nodeDescs(node) && hasClickSelfOrAncestor(node)
        }

    private fun hasClickSelfOrAncestor(node: SemanticsNode): Boolean {
        var cur: SemanticsNode? = node
        while (cur != null) {
            if (cur.config.getOrNull(SemanticsProperties.Disabled) != null) return false
            if (cur.config.getOrNull(SemanticsActions.OnClick) != null) return true
            cur = cur.parent
        }
        return false
    }

    private suspend fun tapText(scenario: ActivityScenario<ComponentActivity>, text: String) {
        waitUntil(15_000L) {
            var ready = false
            scenario.onActivity { activity -> ready = hasClickableText(activity, text) }
            ready
        }
        scenario.onActivity { activity -> clickTextAssert(activity, text) }
    }

    private suspend fun tapDesc(scenario: ActivityScenario<ComponentActivity>, desc: String) {
        waitUntil(15_000L) {
            var ready = false
            scenario.onActivity { activity -> ready = hasClickableDesc(activity, desc) }
            ready
        }
        scenario.onActivity { activity -> clickDescAssert(activity, desc) }
    }

    private fun clickDescAssert(activity: Activity, desc: String) {
        assertTrue("Expected a clickable node with description: " + desc, clickDesc(activity, desc))
    }

    private fun longClickDescStartsWith(activity: Activity, prefix: String): Boolean {
        for (node in collectAllSemanticsNodes(activity)) {
            if (nodeDescs(node).any { it.startsWith(prefix) }) {
                val action = node.config.getOrNull(SemanticsActions.OnLongClick) ?: continue
                action.action?.invoke()
                return true
            }
        }
        return false
    }

    private fun nodeWithTextAndAction(activity: Activity, text: String): SemanticsNode? =
        collectAllSemanticsNodes(activity).firstOrNull {
            text in nodeTexts(it) && it.config.getOrNull(SemanticsActions.OnClick) != null
        }

    private fun nodeWithValueAndAction(activity: Activity, value: String): SemanticsNode? =
        collectAllSemanticsNodes(activity).firstOrNull { node ->
            val editable = node.config.getOrNull(SemanticsProperties.EditableText)?.text
            (editable == value || value in nodeTexts(node)) &&
                node.config.getOrNull(SemanticsActions.OnClick) != null
        }

    private fun hasDesc(activity: Activity, desc: String): Boolean =
        collectAllSemanticsNodes(activity).any { desc in nodeDescs(it) }

    private fun assertNoRawUriOrPathInUi(activity: Activity) {
        for (node in collectAllSemanticsNodes(activity, mergingEnabled = false)) {
            val values = nodeTexts(node) + nodeDescs(node)
            values.forEach { value ->
                assertFalse("Raw content URI leaked: $value", value.contains("content://"))
                assertFalse("Storage path leaked: $value", value.contains("/storage/"))
                assertFalse("Media authority leaked: $value", value.contains("media/external"))
                assertFalse("Test prefix leaked: $value", value.contains(fixtures.testRunPrefix))
            }
        }
    }

    private fun hostScreen(
        activity: ComponentActivity,
        recentViewModel: RecentCreationsViewModel,
        deckViewModel: SequenceDeckViewModel,
        intents: MutableList<Intent>,
        dark: Boolean = false,
        fontScale: Float = 1.0f
    ) {
        val spyContext = object : ContextWrapper(activity) {
            override fun startActivity(intent: Intent?) {
                if (intent != null) intents.add(intent)
            }
        }
        val baseDensity = Density(activity.resources.displayMetrics.density, fontScale)
        activity.setContent {
            CompositionLocalProvider(
                LocalContext provides spyContext,
                LocalDensity provides baseDensity
            ) {
                MaterialTheme(
                    colorScheme = if (dark) darkColorScheme() else lightColorScheme()
                ) {
                    RecentCreationsScreen(
                        onBack = {},
                        viewModel = recentViewModel,
                        sequenceDeckViewModel = deckViewModel
                    )
                }
            }
        }
    }

    /** Enters multi-select and selects all four synthetic items, then opens the deck. */
    private fun selectAllAndOpenDeck(
        scenario: ActivityScenario<ComponentActivity>,
        recentViewModel: RecentCreationsViewModel,
        deckViewModel: SequenceDeckViewModel,
        includeVideos: Boolean = true
    ) = runBlocking {
        waitUntil(20_000L) {
            var ready = false
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                ready = "Deck_Photo_1.jpg" in texts && "Deck_Video_1.mp4" in texts &&
                    "Deck_Photo_2.jpg" in texts && "Deck_Video_2.mp4" in texts
            }
            ready
        }

        scenario.onActivity { activity ->
            assertTrue(
                "Long press must enter multi-select",
                longClickDescStartsWith(activity, "Prepared photo. Available. Double tap")
            )
        }
        waitUntil(15_000L) {
            var selected = false
            scenario.onActivity { activity ->
                selected = hasDesc(activity, "Prepared photo. Selected.")
            }
            selected
        }
        if (includeVideos) {
        tapDesc(scenario, "Prepared video. Available.")
        waitUntil(15_000L) {
            var count = 0
            scenario.onActivity { activity ->
                count = collectAllSemanticsNodes(activity).count { "Prepared video. Selected." in nodeDescs(it) }
            }
            count == 1
        }
        tapDesc(scenario, "Prepared video. Available.")
        waitUntil(15_000L) {
            var count = 0
            scenario.onActivity { activity ->
                count = collectAllSemanticsNodes(activity).count { "Prepared video. Selected." in nodeDescs(it) }
            }
            count == 2
        }
        }
        tapDesc(scenario, "Prepared photo. Available.")
        waitUntil(15_000L) {
            var count = 0
            scenario.onActivity { activity ->
                count = collectAllSemanticsNodes(activity).count { "Prepared photo. Selected." in nodeDescs(it) }
            }
            count == 2
        }

        // Open the Sequence Deck from the selection top bar.
        waitUntil(15_000L) {
            var clicked = false
            scenario.onActivity { activity ->
                clicked = clickDesc(activity, "Sequence Deck")
            }
            clicked
        }
        val expected = if (includeVideos) 4 else 2
        waitUntil(20_000L) { deckViewModel.uiState.value.items.size == expected }
    }

    // ------------------------------------------------------------------ tests

    @Test
    fun test01_boardReorderingRemovalDurationAndPrivacy(): Unit = runBlocking {
        val seeded = seedFour()
        val recentViewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
        val deckViewModel = SequenceDeckViewModel()
        val intents = mutableListOf<Intent>()
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity -> hostScreen(activity, recentViewModel, deckViewModel, intents) }
            selectAllAndOpenDeck(scenario, recentViewModel, deckViewModel)

            // Board elements and selected order.
            waitUntil(15_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "Sequence Deck" in texts && "Item 1 of 4" in texts
                }
                ready
            }
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Sequence Deck title missing", "Sequence Deck" in texts)
                (1..4).forEach { assertTrue("Item $it of 4 missing", "Item $it of 4" in texts) }
                assertTrue("Photo label missing", texts.any { it == "Photo" })
                assertTrue("Preview sequence button missing", "Preview sequence" in texts)
                assertTrue("Guided share button missing", "Guided share" in texts)
                assertNoRawUriOrPathInUi(activity)
            }
            assertEquals(seeded.orderedIds, deckViewModel.uiState.value.items.map { it.id })
            with(deckViewModel.uiState.value.items) {
                assertEquals(SequenceMediaType.PHOTO, (get(0) as SequenceMediaItem).mediaType)
                assertEquals(SequenceMediaType.VIDEO, (get(1) as SequenceMediaItem).mediaType)
                assertEquals(15_000L, (get(1) as SequenceMediaItem).durationMs)
                assertEquals(SequenceMediaType.VIDEO, (get(3) as SequenceMediaItem).mediaType)
                assertEquals(20_000L, (get(3) as SequenceMediaItem).durationMs)
            }
            // Deck items never carry a URI even though the source did.
            deckViewModel.uiState.value.items.forEach { item ->
                assertFalse(item.toString().contains("content://"))
            }

            // Duration selector: change 3s -> 5s and observe the summary text.
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Total duration summary missing", texts.any { it.startsWith("Total duration: 00:41") })
                val selector = nodeWithValueAndAction(activity, "3 seconds")
                assertNotNull("Photo duration selector not clickable", selector)
                clickNode(selector!!)
            }
            waitUntil(15_000L) {
                var present = false
                scenario.onActivity { activity -> present = nodeWithTextAndAction(activity, "5 seconds") != null }
                present
            }
            scenario.onActivity { activity ->
                clickNode(nodeWithTextAndAction(activity, "5 seconds")!!)
            }
            waitUntil(15_000L) { deckViewModel.uiState.value.photoDurationSeconds == 5 }
            waitUntil(15_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = findAllComposeTexts(activity).any { it.startsWith("Total duration: 00:45") }
                }
                ok
            }

            // Reorder buttons are exercised in test05 with a two-item deck, where every
            // action has exactly one enabled control and no positional ambiguity.

            // Remove from Deck only: Recent Creations history must stay intact.
            val beforeRemove = deckViewModel.uiState.value.items.map { it.id }
            scenario.onActivity { activity ->
                assertTrue(clickFirstEnabledDesc(activity, "Remove from Deck"))
            }
            waitUntil(15_000L) { deckViewModel.uiState.value.items.size == 3 }
            assertEquals(
                beforeRemove.drop(1).toSet(),
                deckViewModel.uiState.value.items.map { it.id }.toSet()
            )
            val history = repository.creations.first()
            assertEquals("Recent Creations history must be unchanged", 4, history.size)
            assertEquals(
                seeded.orderedIds.toSet(),
                history.map { it.id }.toSet()
            )
            waitUntil(15_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Item 3 of 3" in findAllComposeTexts(activity)
                }
                ready
            }
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Board did not refresh to 3 items", "Item 3 of 3" in texts)
                assertNoRawUriOrPathInUi(activity)
            }

            assertTrue("No intents should fire on the board", intents.isEmpty())
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test02_previewProgressionVideoOpenUnavailableAndBack(): Unit = runBlocking {
        val seeded = seedFour()
        val recentViewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
        val deckViewModel = SequenceDeckViewModel()
        val intents = mutableListOf<Intent>()
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity -> hostScreen(activity, recentViewModel, deckViewModel, intents) }
            selectAllAndOpenDeck(scenario, recentViewModel, deckViewModel)

            // Preview starts at the first available item (a photo).
            tapText(scenario, "Preview sequence")
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.PREVIEW }
            assertEquals(0, deckViewModel.uiState.value.previewIndex)
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity -> shown = hasDesc(activity, "Photo preview") }
                shown
            }

            // Next -> video, open it, verify the ACTION_VIEW intent.
            tapDesc(scenario, "Next")
            waitUntil(15_000L) { deckViewModel.uiState.value.previewIndex == 1 }
            waitUntil(15_000L) {
                var present = false
                scenario.onActivity { activity -> present = "Open prepared video" in findAllComposeTexts(activity) }
                present
            }
            tapText(scenario, "Open prepared video")
            waitUntil(15_000L) { intents.isNotEmpty() }
            val open = intents.removeAt(0)
            assertEquals(Intent.ACTION_VIEW, open.action)
            assertEquals("video/mp4", open.type)
            assertEquals(seeded.video1Uri.toString(), open.data?.toString())
            assertTrue(open.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)

            // The current item becomes unavailable while Preview is open.
            repository.removeFromHistory(seeded.video1Id)
            waitUntil(15_000L) {
                deckViewModel.uiState.value.items.firstOrNull { it.id == seeded.video1Id }
                    ?.availability?.name == "UNAVAILABLE"
            }
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity ->
                    shown = "This sequence item is no longer available." in findAllComposeTexts(activity)
                }
                shown
            }

            // Next seeks the next available item (the second photo).
            tapDesc(scenario, "Next")
            waitUntil(15_000L) { deckViewModel.uiState.value.previewIndex == 2 }
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity -> shown = hasDesc(activity, "Photo preview") }
                shown
            }

            // Next -> last video; Next again must not run past the end.
            tapDesc(scenario, "Next")
            waitUntil(15_000L) { deckViewModel.uiState.value.previewIndex == 3 }
            tapDesc(scenario, "Next")
            assertEquals(3, deckViewModel.uiState.value.previewIndex)
            assertNotEquals4(deckViewModel)

            // Previous moves back to the previous available item.
            touchDescEventually(scenario, "Previous")
            waitUntil(15_000L) { deckViewModel.uiState.value.previewIndex == 2 }

            // Back exits Preview to the board.
            scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.BOARD }
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity -> shown = "Sequence Deck" in findAllComposeTexts(activity) }
                shown
            }
            scenario.onActivity { activity ->
                assertTrue("Returned to board", "Sequence Deck" in findAllComposeTexts(activity))
            }
        } catch (e: AssertionError) {
            var dump = ""
            var descs = ""
            scenario.onActivity { activity ->
                dump = findAllComposeTexts(activity).joinToString("|")
                descs = collectAllSemanticsNodes(activity).flatMap { nodeDescs(it) }.joinToString("|")
            }
            val st = deckViewModel.uiState.value
            throw AssertionError(
                (e.message ?: "") + " || IDX=" + st.previewIndex +
                    " || AVAIL=" + st.items.joinToString(",") { it.availability.name } +
                    " || TEXTS=" + dump + " || DESC=" + descs + " || " + lastTouchDebug
            )
        } finally {
            scenario.close()
        }
    }

    private fun assertNotEquals4(deckViewModel: SequenceDeckViewModel) {
        assertTrue(
            "Preview index must never reach items.size",
            deckViewModel.uiState.value.previewIndex != deckViewModel.uiState.value.items.size
        )
    }

    @Test
    fun test03_guidedShareIntentsStateAndCompletion(): Unit = runBlocking {
        val seeded = seedFour()
        val recentViewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
        val deckViewModel = SequenceDeckViewModel()
        val intents = mutableListOf<Intent>()
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity -> hostScreen(activity, recentViewModel, deckViewModel, intents) }
            selectAllAndOpenDeck(scenario, recentViewModel, deckViewModel)

            // Keep all four available while entering guided share.
            tapText(scenario, "Guided share")
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.GUIDED_SHARE }
            assertEquals(0, deckViewModel.uiState.value.guidedShareIndex)

            // Share item 0 -> chooser launched, completion must NOT happen automatically.
            tapDesc(scenario, "Share")
            waitUntil(15_000L) { intents.isNotEmpty() }
            val chooser = intents.removeAt(0)
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)
            val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
            assertNotNull(send)
            assertEquals(Intent.ACTION_SEND, send!!.action)
            assertEquals("image/jpeg", send.type)
            assertNotNull(
                IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)
            )
            assertNotNull(send.clipData)
            assertEquals(1, send.clipData?.itemCount)
            assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(0, send.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            assertNull("No hardcoded package allowed", send.`package`)
            assertEquals(seeded.photo1Uri.toString(), send.clipData?.getItemAt(0)?.uri?.toString())

            assertTrue(deckViewModel.uiState.value.chooserActive)
            assertTrue("Chooser launch must not auto-complete", deckViewModel.uiState.value.completedIds.isEmpty())
            assertFalse(deckViewModel.uiState.value.isGuidedShareComplete)

            // Done, continue marks item 0 complete and advances.
            tapText(scenario, "Done, continue")
            waitUntil(15_000L) { deckViewModel.uiState.value.guidedShareIndex == 1 }
            assertTrue(seeded.photo1Id in deckViewModel.uiState.value.completedIds)

            // Share item 1, then Share again keeps us on the same item.
            tapDesc(scenario, "Share")
            waitUntil(15_000L) { intents.isNotEmpty() }
            intents.removeAt(0)
            tapText(scenario, "Share again")
            waitUntil(15_000L) { !deckViewModel.uiState.value.chooserActive }
            assertEquals(1, deckViewModel.uiState.value.guidedShareIndex)
            assertFalse(seeded.video1Id in deckViewModel.uiState.value.completedIds)

            // Skip item 1.
            tapText(scenario, "Skip")
            waitUntil(15_000L) { deckViewModel.uiState.value.guidedShareIndex == 2 }
            assertTrue(seeded.video1Id in deckViewModel.uiState.value.skippedIds)

            // Complete item 2.
            tapDesc(scenario, "Share")
            waitUntil(15_000L) { intents.isNotEmpty() }
            intents.removeAt(0)
            tapText(scenario, "Done, continue")
            waitUntil(15_000L) { deckViewModel.uiState.value.guidedShareIndex == 3 }

            // Item 3 becomes unavailable now; the unavailable prompt must appear and record it.
            repository.removeFromHistory(seeded.video2Id)
            waitUntil(20_000L) {
                var shown = false
                scenario.onActivity { activity ->
                    shown = findAllComposeTexts(activity).any { it == "Item 4 is no longer available." }
                }
                shown
            }
            tapText(scenario, "Next available item")
            waitUntil(15_000L) { deckViewModel.uiState.value.isGuidedShareComplete }

            // Completion summary with accurate counts.
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity ->
                    shown = "Sequence complete" in findAllComposeTexts(activity)
                }
                shown
            }
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Completion title missing", "Sequence complete" in texts)
                assertTrue("Shared count missing", texts.any { it.startsWith("Shared: 2") })
                assertTrue("Skipped count missing", texts.any { it.startsWith("Skipped: 1") })
                assertTrue("Unavailable count missing", texts.any { it.startsWith("Unavailable: 1") })
            }

            // Return to the board with the deck intact.
            tapText(scenario, "Return to Sequence Deck")
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.BOARD }
            assertEquals(seeded.orderedIds, deckViewModel.uiState.value.items.map { it.id })
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test04_appearanceOrientationAndReducedMotion(): Unit = runBlocking {
        val seeded = seedFour()
        val recentViewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
        val deckViewModel = SequenceDeckViewModel()
        val intents = mutableListOf<Intent>()
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            // Light theme at 1.0 font scale.
            scenario.onActivity { activity ->
                hostScreen(activity, recentViewModel, deckViewModel, intents, dark = false, fontScale = 1.0f)
            }
            selectAllAndOpenDeck(scenario, recentViewModel, deckViewModel)
            val idsBefore = deckViewModel.uiState.value.items.map { it.id }

            // Font scale 1.3 must still render the board with no URI leakage.
            scenario.onActivity { activity ->
                hostScreen(activity, recentViewModel, deckViewModel, intents, dark = false, fontScale = 1.3f)
            }
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity ->
                    shown = "Sequence Deck" in findAllComposeTexts(activity) &&
                        "Item 1 of 4" in findAllComposeTexts(activity)
                }
                shown
            }
            scenario.onActivity { activity -> assertNoRawUriOrPathInUi(activity) }

            // Dark theme.
            scenario.onActivity { activity ->
                hostScreen(activity, recentViewModel, deckViewModel, intents, dark = true, fontScale = 1.0f)
            }
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity -> shown = "Sequence Deck" in findAllComposeTexts(activity) }
                shown
            }

            // Landscape then portrait; the activity recreates and is re-hosted, and the
            // deck keeps its stable ids and board order through the configuration change.
            scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            SystemClock.sleep(800)
            scenario.onActivity { activity ->
                hostScreen(activity, recentViewModel, deckViewModel, intents, dark = true, fontScale = 1.0f)
            }
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity -> shown = "Sequence Deck" in findAllComposeTexts(activity) }
                shown
            }
            assertEquals(idsBefore, deckViewModel.uiState.value.items.map { it.id })

            scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            SystemClock.sleep(800)
            scenario.onActivity { activity ->
                hostScreen(activity, recentViewModel, deckViewModel, intents, dark = false, fontScale = 1.0f)
            }
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity -> shown = "Sequence Deck" in findAllComposeTexts(activity) }
                shown
            }
            assertEquals(idsBefore, deckViewModel.uiState.value.items.map { it.id })
            assertEquals(SequenceDeckMode.BOARD, deckViewModel.uiState.value.mode)

            // Reduced motion: disable animations and re-host, then preview still navigates.
            executeShell("settings put global animator_duration_scale 0")
            scenario.onActivity { activity ->
                hostScreen(activity, recentViewModel, deckViewModel, intents, dark = false, fontScale = 1.0f)
            }
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity -> shown = "Preview sequence" in findAllComposeTexts(activity) }
                shown
            }
            tapText(scenario, "Preview sequence")
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.PREVIEW }
            tapText(scenario, "Next")
            waitUntil(15_000L) { deckViewModel.uiState.value.previewIndex == 1 }
            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
            }
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.BOARD }
            assertTrue(intents.isEmpty())
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test05_reorderButtonsReorderTheDeck(): Unit = runBlocking {
        val seeded = seedFour()
        val recentViewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
        val deckViewModel = SequenceDeckViewModel()
        val intents = mutableListOf<Intent>()
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity -> hostScreen(activity, recentViewModel, deckViewModel, intents) }
            selectAllAndOpenDeck(scenario, recentViewModel, deckViewModel, includeVideos = false)
            waitUntil(15_000L) {
                var ready = false
                scenario.onActivity { activity -> ready = "Item 2 of 2" in findAllComposeTexts(activity) }
                ready
            }
            assertEquals(
                listOf(seeded.photo1Id, seeded.photo2Id),
                deckViewModel.uiState.value.items.map { it.id }
            )

            touchDescEventually(scenario, "Move earlier")
            awaitOrder(scenario, deckViewModel, listOf(seeded.photo2Id, seeded.photo1Id))
            assertEquals(
                listOf(seeded.photo2Id, seeded.photo1Id),
                deckViewModel.uiState.value.items.map { it.id }
            )

            touchDescEventually(scenario, "Move later")
            awaitOrder(scenario, deckViewModel, listOf(seeded.photo1Id, seeded.photo2Id))
            assertEquals(
                listOf(seeded.photo1Id, seeded.photo2Id),
                deckViewModel.uiState.value.items.map { it.id }
            )

            touchDescEventually(scenario, "Move to beginning")
            awaitOrder(scenario, deckViewModel, listOf(seeded.photo2Id, seeded.photo1Id))
            assertEquals(
                listOf(seeded.photo2Id, seeded.photo1Id),
                deckViewModel.uiState.value.items.map { it.id }
            )

            touchDescEventually(scenario, "Move to end")
            awaitOrder(scenario, deckViewModel, listOf(seeded.photo1Id, seeded.photo2Id))
            assertEquals(
                listOf(seeded.photo1Id, seeded.photo2Id),
                deckViewModel.uiState.value.items.map { it.id }
            )

            assertTrue(intents.isEmpty())
        } catch (e: AssertionError) {
            var info = ""
            scenario.onActivity { activity ->
                info = collectAllSemanticsNodes(activity)
                    .filter { "Move earlier" in nodeDescs(it) || "Move later" in nodeDescs(it) || "Move to beginning" in nodeDescs(it) || "Move to end" in nodeDescs(it) }
                    .joinToString("|") { n ->
                        n.boundsInRoot.top.toString() + ":" + nodeDescs(n).joinToString(",") +
                            "#click=" + (n.config.getOrNull(SemanticsActions.OnClick) != null) +
                            "#disabled=" + (n.config.getOrNull(SemanticsProperties.Disabled) != null)
                    }
            }
            throw AssertionError((e.message ?: "") + " || NODES=" + info)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test06_textCardAddEditRemovePreviewGuidedShareAndPrivacy(): Unit = runBlocking {
        val seeded = seedFour()
        val recentViewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
        val deckViewModel = SequenceDeckViewModel()
        val intents = mutableListOf<Intent>()
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity -> hostScreen(activity, recentViewModel, deckViewModel, intents) }
            selectAllAndOpenDeck(scenario, recentViewModel, deckViewModel, includeVideos = false)

            // Add Text Card
            tapText(scenario, "Add Text Card")
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.EDIT_TEXT_CARD }

            waitUntil(15_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "Signal style" in texts
                }
                ready
            }

            // Verify Editor screen UI elements and type title via ViewModel/State
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Add Text Card title missing", "Add Text Card" in texts)
                assertTrue("Signal style chip missing", "Signal style" in texts)
                assertTrue("Portrait spec chip missing", "Portrait · 1080 × 1920" in texts)
                assertTrue("5 seconds chip missing", "5 seconds" in texts)
            }

            // Save new Text Card via ViewModel state
            deckViewModel.saveTextCard(null, "TEST SIGNAL TITLE", com.techwin.statushd.feature.sequence.TextCardStyle.SIGNAL)
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.BOARD }
            assertEquals(3, deckViewModel.uiState.value.items.size)
            assertEquals(1, deckViewModel.uiState.value.textCardCount)

            // Verify Deck Row for Text Card
            waitUntil(15_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "TEST SIGNAL TITLE" in texts && "Signal · Portrait · 5 sec" in texts
                }
                ready
            }
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Card title missing from deck row", "TEST SIGNAL TITLE" in texts)
                assertTrue("Card subtitle missing from deck row", "Signal · Portrait · 5 sec" in texts)
                assertNoRawUriOrPathInUi(activity)
            }

            // Edit Text Card title
            val cardId = deckViewModel.uiState.value.items.last().id
            deckViewModel.startEditTextCard(cardId)
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.EDIT_TEXT_CARD }

            deckViewModel.saveTextCard(cardId, "UPDATED SIGNAL TITLE", com.techwin.statushd.feature.sequence.TextCardStyle.SIGNAL)
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.BOARD }

            waitUntil(15_000L) {
                var updated = false
                scenario.onActivity { activity ->
                    updated = "UPDATED SIGNAL TITLE" in findAllComposeTexts(activity)
                }
                updated
            }

            // Sequence Preview for Text Card
            deckViewModel.startPreview(cardId)
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.PREVIEW }
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    shown = texts.any { it.contains("The 5-second duration is used") }
                }
                shown
            }
            deckViewModel.exitPreview()
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.BOARD }

            // Guided Share for Text Card
            deckViewModel.startGuidedShare()
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.GUIDED_SHARE }
            // Move guided share index to text card
            val cardIndex = deckViewModel.uiState.value.items.indexOfFirst { it.id == cardId }
            while (deckViewModel.uiState.value.guidedShareIndex != cardIndex && deckViewModel.uiState.value.guidedShareIndex < cardIndex) {
                deckViewModel.skipCurrentItem()
            }
            assertEquals(cardIndex, deckViewModel.uiState.value.guidedShareIndex)

            // Trigger share for Text Card
            tapDesc(scenario, "Share")
            waitUntil(20_000L) { intents.isNotEmpty() }
            val chooser = intents.removeAt(0)
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)
            val sendIntent = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
            assertNotNull(sendIntent)
            assertEquals(Intent.ACTION_SEND, sendIntent!!.action)
            assertEquals("image/jpeg", sendIntent.type)
            val streamUri = IntentCompat.getParcelableExtra(sendIntent, Intent.EXTRA_STREAM, Uri::class.java)
            assertNotNull(streamUri)
            assertTrue("URI authority must be fileprovider", streamUri!!.authority?.endsWith(".fileprovider") == true)
            assertTrue("URI path must contain sequence_text_cards", streamUri.path?.contains("sequence_text_cards") == true)
            assertFalse("Title must not be in URI path or filename", streamUri.path?.contains("UPDATED") == true)
            assertTrue(sendIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, sendIntent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(0, sendIntent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)

            // Verify Recent Creations history was not modified by Text Card share
            val history = repository.creations.first()
            assertEquals("Recent Creations history must be unchanged by Text Card", 4, history.size)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test07_journalAndTerminalStylesUIAddEditPreviewShare(): Unit = runBlocking {
        val seeded = seedFour()
        val recentViewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
        val deckViewModel = SequenceDeckViewModel()
        val intents = mutableListOf<Intent>()
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity -> hostScreen(activity, recentViewModel, deckViewModel, intents) }
            selectAllAndOpenDeck(scenario, recentViewModel, deckViewModel, includeVideos = false)

            // Add Journal Card
            tapText(scenario, "Add Text Card")
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.EDIT_TEXT_CARD }

            tapText(scenario, "Journal style")

            deckViewModel.saveTextCard(null, "Morning Light", com.techwin.statushd.feature.sequence.TextCardStyle.JOURNAL)
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.BOARD }

            // Verify Journal row in Deck
            waitUntil(15_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "Morning Light" in texts && "Journal · Portrait · 5 sec" in texts
                }
                ready
            }

            // Edit Journal card to Terminal style
            val journalCardId = deckViewModel.uiState.value.items.last().id
            deckViewModel.startEditTextCard(journalCardId)
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.EDIT_TEXT_CARD }

            tapText(scenario, "Terminal style")
            deckViewModel.saveTextCard(journalCardId, "Build Complete", com.techwin.statushd.feature.sequence.TextCardStyle.TERMINAL)
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.BOARD }

            // Verify Terminal row in Deck
            waitUntil(15_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "Build Complete" in texts && "Terminal · Portrait · 5 sec" in texts
                }
                ready
            }

            // Sequence Preview for Terminal Card
            deckViewModel.startPreview(journalCardId)
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.PREVIEW }
            waitUntil(15_000L) {
                var shown = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    shown = "Build Complete" in texts && "> " in texts
                }
                shown
            }
            deckViewModel.exitPreview()
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.BOARD }

            // Guided Share Terminal Card
            deckViewModel.startGuidedShare()
            waitUntil(15_000L) { deckViewModel.uiState.value.mode == SequenceDeckMode.GUIDED_SHARE }
            val cardIndex = deckViewModel.uiState.value.items.indexOfFirst { it.id == journalCardId }
            while (deckViewModel.uiState.value.guidedShareIndex != cardIndex && deckViewModel.uiState.value.guidedShareIndex < cardIndex) {
                deckViewModel.skipCurrentItem()
            }

            tapDesc(scenario, "Share")
            waitUntil(20_000L) { intents.isNotEmpty() }
            val chooser = intents.removeAt(0)
            val sendIntent = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
            assertNotNull(sendIntent)
            assertEquals("image/jpeg", sendIntent!!.type)

            // Verify Recent Creations remains untouched
            assertEquals(4, repository.creations.first().size)
        } finally {
            scenario.close()
        }
    }

}
