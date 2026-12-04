package com.techwin.statushd

import android.app.Activity
import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.semantics.LiveRegionMode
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
import androidx.test.platform.app.InstrumentationRegistry
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import com.techwin.statushd.feature.recent.RecentCreationsViewModel
import com.techwin.statushd.ui.components.FlowDeckMotion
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

@RunWith(AndroidJUnit4::class)
class RecentMultiSelectShareTest {

    private lateinit var context: Context
    private lateinit var fixtures: MediaStoreTestFixtures
    private lateinit var repository: RecentCreationsRepository
    private val trackedVideoUris = mutableSetOf<Uri>()

    @Before
    fun setUp(): Unit = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        fixtures = MediaStoreTestFixtures(context)
        repository = RecentCreationsRepository.getInstance(context)
        repository.clearHistory()
        executeShell("settings put global animator_duration_scale 1")
    }

    @After
    fun tearDown(): Unit = runBlocking {
        try {
            repository.clearHistory()
            for (videoUri in trackedVideoUris.toSet()) {
                try {
                    context.contentResolver.delete(videoUri, null, null)
                } catch (_: Exception) {}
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

    private fun executeShell(command: String) {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        try {
            pfd.close()
        } catch (_: Exception) {}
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
        uri: String,
        mediaType: RecentCreationMediaType,
        displayName: String,
        createdAtEpochMs: Long,
        availability: RecentCreationAvailability = RecentCreationAvailability.AVAILABLE
    ) = RecentCreation(
        id = RecentCreation.generateId(uri),
        outputUri = uri,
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
        durationMs = if (mediaType == RecentCreationMediaType.VIDEO) 15_000L else null,
        videoPartIndex = null,
        videoPartCount = null,
        createdAtEpochMs = createdAtEpochMs,
        availability = availability
    )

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

    private fun findAllNodesByContentDescription(activity: Activity, contentDesc: String): List<SemanticsNode> {
        return collectAllSemanticsNodes(activity).filter { node ->
            val descs = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            contentDesc in descs
        }
    }

    private fun findNodeByContentDescription(activity: Activity, contentDesc: String): SemanticsNode? {
        return findAllNodesByContentDescription(activity, contentDesc).firstOrNull()
    }

    private fun findNodeByText(activity: Activity, text: String): SemanticsNode? {
        return collectAllSemanticsNodes(activity).firstOrNull { node ->
            val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
            text in texts
        }
    }

    private fun assertNoRawUriOrPathInUi(activity: Activity) {
        for (node in collectAllSemanticsNodes(activity, mergingEnabled = false)) {
            val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
            val descs = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            (texts + descs).forEach { value ->
                assertFalse("Raw content URI leaked: $value", value.contains("content://"))
                assertFalse("Storage path leaked: $value", value.contains("/storage/"))
                assertFalse("Test prefix leaked: $value", value.contains(fixtures.testRunPrefix))
            }
        }
    }

    @Test
    fun test01_normalScreenUnchangedAndIndividualActionsWorkOutsideSelection(): Unit = runBlocking {
        val p1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val p2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val now = System.currentTimeMillis()
        val launchedIntents = mutableListOf<Intent>()

        repository.recordAll(
            listOf(
                createCreation(p1.toString(), RecentCreationMediaType.PHOTO, "Normal_First.jpg", now),
                createCreation(p2.toString(), RecentCreationMediaType.PHOTO, "Normal_Second.jpg", now - 1000),
                createCreation(
                    "content://media/missing_normal",
                    RecentCreationMediaType.PHOTO,
                    "Missing_Normal.jpg",
                    now - 2000,
                    RecentCreationAvailability.MISSING
                )
            )
        )

        val viewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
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
                            RecentCreationsScreen(onBack = {}, viewModel = viewModel)
                        }
                    }
                }
            }

            waitUntil(5_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "Recent creations" in texts &&
                        "Normal_First.jpg" in texts &&
                        "Missing_Normal.jpg" in texts &&
                        "File no longer available" in texts
                }
                ready
            }

            scenario.onActivity { activity ->
                assertNoRawUriOrPathInUi(activity)
                val openNode = findNodeByText(activity, "Open")
                assertNotNull(openNode)
                openNode!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) { launchedIntents.size == 1 }
            val openChooser = launchedIntents[0]
            assertEquals(Intent.ACTION_CHOOSER, openChooser.action)
            val openTarget = IntentCompat.getParcelableExtra(openChooser, Intent.EXTRA_INTENT, Intent::class.java)
            assertEquals(Intent.ACTION_VIEW, openTarget?.action)
            assertEquals(p1, openTarget?.data)

            scenario.onActivity { activity ->
                val shareNode = findNodeByText(activity, "Share")
                assertNotNull(shareNode)
                shareNode!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) { launchedIntents.size == 2 }
            val singleShareChooser = launchedIntents[1]
            assertEquals(Intent.ACTION_CHOOSER, singleShareChooser.action)
            val singleShareTarget = IntentCompat.getParcelableExtra(singleShareChooser, Intent.EXTRA_INTENT, Intent::class.java)
            assertEquals(Intent.ACTION_SEND, singleShareTarget?.action)
            assertEquals(p1, IntentCompat.getParcelableExtra(singleShareTarget!!, Intent.EXTRA_STREAM, Uri::class.java))

            // Individual Remove works outside selection mode
            scenario.onActivity { activity ->
                val removeNode = findNodeByContentDescription(activity, "Remove from history")
                assertNotNull(removeNode)
                removeNode!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var removed = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    removed = "Normal_First.jpg" !in texts && "Normal_Second.jpg" in texts
                }
                removed
            }

            // Clear history works unchanged outside selection mode
            scenario.onActivity { activity ->
                val clearNode = findNodeByContentDescription(activity, "Clear all creations")
                assertNotNull(clearNode)
                clearNode!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var dialogShown = false
                scenario.onActivity { activity ->
                    dialogShown = findNodeByText(activity, "Clear recent creations?") != null
                }
                dialogShown
            }

            scenario.onActivity { activity ->
                val confirm = findNodeByText(activity, "Clear list")
                assertNotNull(confirm)
                confirm!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var empty = false
                scenario.onActivity { activity ->
                    empty = "No creations yet" in findAllComposeTexts(activity)
                }
                empty
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test02_selectionEntryToggleSemanticsSelectAllClearAndBackExit(): Unit = runBlocking {
        val p1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val p2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val p3 = fixtures.seedAsset("small_500x500.jpg")
        val now = System.currentTimeMillis()

        repository.recordAll(
            listOf(
                createCreation(p1.toString(), RecentCreationMediaType.PHOTO, "Select_1.jpg", now),
                createCreation(p2.toString(), RecentCreationMediaType.PHOTO, "Select_2.jpg", now - 1000),
                createCreation(p3.toString(), RecentCreationMediaType.PHOTO, "Select_3.jpg", now - 2000),
                createCreation(
                    "content://media/missing_sel",
                    RecentCreationMediaType.PHOTO,
                    "Missing_Sel.jpg",
                    now - 3000,
                    RecentCreationAvailability.MISSING
                )
            )
        )

        var normalBackCount = 0
        val viewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        BackHandler(enabled = true) {
                            normalBackCount++
                        }
                        RecentCreationsScreen(onBack = { normalBackCount++ }, viewModel = viewModel)
                    }
                }
            }

            waitUntil(5_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = findNodeByText(activity, "Recent creations") != null &&
                        findNodeByText(activity, "Select_1.jpg") != null
                }
                ready
            }

            // Unavailable item cannot enter selection mode
            scenario.onActivity { activity ->
                val unavailableCard = findNodeByContentDescription(
                    activity,
                    "Prepared photo. Unavailable. Cannot be selected."
                )
                assertNotNull(unavailableCard)
                unavailableCard!!.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke()
                assertNull(findNodeByText(activity, "1 selected"))
                assertNotNull(findNodeByText(activity, "Recent creations"))
            }

            // Long press available item enters selection mode
            scenario.onActivity { activity ->
                val card = findNodeByContentDescription(
                    activity,
                    "Prepared photo. Available. Double tap to open. Long press to select."
                )
                assertNotNull(card)
                card!!.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var entered = false
                scenario.onActivity { activity ->
                    entered = findNodeByText(activity, "1 selected") != null
                }
                entered
            }

            // Verify selected semantics, liveRegion, and no duplicate check indicator TalkBack semantics
            scenario.onActivity { activity ->
                val selectedCard = findNodeByContentDescription(activity, "Prepared photo. Selected.")
                assertNotNull(selectedCard)
                assertEquals(true, selectedCard!!.config.getOrNull(SemanticsProperties.Selected))

                val countNode = findNodeByText(activity, "1 selected")
                assertNotNull(countNode)
                assertEquals(LiveRegionMode.Polite, countNode!!.config.getOrNull(SemanticsProperties.LiveRegion))

                val unmergedDescs = collectAllSemanticsNodes(activity, mergingEnabled = false)
                    .flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
                assertFalse(unmergedDescs.any { it.contains("check", ignoreCase = true) })
            }

            // Add second selection
            scenario.onActivity { activity ->
                val availableCard = findNodeByContentDescription(activity, "Prepared photo. Available.")
                assertNotNull(availableCard)
                availableCard!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var count2 = false
                scenario.onActivity { activity ->
                    count2 = findNodeByText(activity, "2 selected") != null
                }
                count2
            }

            // Deselect one item
            scenario.onActivity { activity ->
                val selectedCard = findNodeByContentDescription(activity, "Prepared photo. Selected.")
                assertNotNull(selectedCard)
                selectedCard!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var count1 = false
                scenario.onActivity { activity ->
                    count1 = findNodeByText(activity, "1 selected") != null
                }
                count1
            }

            // Select all includes only AVAILABLE items (3 of 4) and excludes missing
            scenario.onActivity { activity ->
                val selectAll = findNodeByContentDescription(activity, "Select all")
                assertNotNull(selectAll)
                selectAll!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var count3 = false
                scenario.onActivity { activity ->
                    count3 = findNodeByText(activity, "3 selected") != null &&
                        findNodeByContentDescription(activity, "Share 3 selected items") != null
                }
                count3
            }

            scenario.onActivity { activity ->
                val unavailableCard = findNodeByContentDescription(
                    activity,
                    "Prepared photo. Unavailable. Cannot be selected."
                )
                assertNotNull(unavailableCard)
                assertFalse(unavailableCard!!.config.getOrNull(SemanticsProperties.Selected) == true)
            }

            // Clear selection sets 0 selected and disables Share
            scenario.onActivity { activity ->
                val clearSelection = findNodeByContentDescription(activity, "Clear selection")
                assertNotNull(clearSelection)
                clearSelection!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var cleared = false
                scenario.onActivity { activity ->
                    val shareNode = findNodeByContentDescription(activity, "Share 0 selected items")
                    cleared = findNodeByText(activity, "0 selected") != null &&
                        shareNode != null &&
                        shareNode.config.getOrNull(SemanticsProperties.Disabled) != null
                }
                cleared
            }

            // Select one item, then press Back -> must exit selection mode first without calling normal Back
            scenario.onActivity { activity ->
                val availableCard = findNodeByContentDescription(activity, "Prepared photo. Available.")
                assertNotNull(availableCard)
                availableCard!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var count1 = false
                scenario.onActivity { activity ->
                    count1 = findNodeByText(activity, "1 selected") != null
                }
                count1
            }

            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
            }

            waitUntil(5_000L) {
                var exited = false
                scenario.onActivity { activity ->
                    exited = findNodeByText(activity, "Recent creations") != null &&
                        findNodeByText(activity, "1 selected") == null
                }
                exited
            }
            assertEquals("First Back must exit selection mode without triggering outer Back", 0, normalBackCount)

            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
            }
            assertEquals("Second Back in normal mode invokes outer Back", 1, normalBackCount)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test03_singlePhotoShareAndChooserReturnPreservesSelection(): Unit = runBlocking {
        val p1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val p2 = fixtures.seedAsset("small_500x500.jpg")
        val now = System.currentTimeMillis()
        val launchedIntents = mutableListOf<Intent>()

        repository.recordAll(
            listOf(
                createCreation(p1.toString(), RecentCreationMediaType.PHOTO, "Single_Share_1.jpg", now),
                createCreation(p2.toString(), RecentCreationMediaType.PHOTO, "Single_Share_2.jpg", now - 1000)
            )
        )

        val viewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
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
                            RecentCreationsScreen(onBack = {}, viewModel = viewModel)
                        }
                    }
                }
            }

            waitUntil(5_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = findNodeByText(activity, "Single_Share_1.jpg") != null
                }
                ready
            }

            scenario.onActivity { activity ->
                val card = findNodeByContentDescription(
                    activity,
                    "Prepared photo. Available. Double tap to open. Long press to select."
                )
                assertNotNull(card)
                card!!.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var selected = false
                scenario.onActivity { activity ->
                    selected = findNodeByContentDescription(activity, "Share selected item") != null
                }
                selected
            }

            scenario.onActivity { activity ->
                val shareBtn = findNodeByContentDescription(activity, "Share selected item")
                assertNotNull(shareBtn)
                shareBtn!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(5_000L) { launchedIntents.size == 1 }
            val chooser = launchedIntents[0]
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)
            assertTrue((chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertEquals(0, chooser.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(0, chooser.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)

            val target = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
            assertNotNull(target)
            assertEquals(Intent.ACTION_SEND, target!!.action)
            assertEquals("image/jpeg", target.type)
            assertNull(target.`package`)
            assertTrue((target.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertEquals(0, target.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(0, target.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)

            val streamUri = IntentCompat.getParcelableExtra(target, Intent.EXTRA_STREAM, Uri::class.java)
            assertEquals(p1, streamUri)
            assertNotNull(target.clipData)
            assertEquals(1, target.clipData!!.itemCount)
            assertEquals(p1, target.clipData!!.getItemAt(0).uri)

            // Returning from chooser preserves selection
            scenario.onActivity { activity ->
                assertNotNull(findNodeByText(activity, "1 selected"))
                assertNotNull(findNodeByContentDescription(activity, "Prepared photo. Selected."))
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test04_multiPhotoMultiVideoAndMixedMediaIntentsAndOrder(): Unit = runBlocking {
        val p1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val p2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val v1 = seedVideoRow("multi_v1.mp4")
        val v2 = seedVideoRow("multi_v2.mp4")
        val now = System.currentTimeMillis()
        val launchedIntents = mutableListOf<Intent>()

        repository.recordAll(
            listOf(
                createCreation(p1.toString(), RecentCreationMediaType.PHOTO, "Photo_1.jpg", now),
                createCreation(p2.toString(), RecentCreationMediaType.PHOTO, "Photo_2.jpg", now - 1000),
                createCreation(v1.toString(), RecentCreationMediaType.VIDEO, "Video_1.mp4", now - 2000),
                createCreation(v2.toString(), RecentCreationMediaType.VIDEO, "Video_2.mp4", now - 3000)
            )
        )

        val viewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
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
                            RecentCreationsScreen(onBack = {}, viewModel = viewModel)
                        }
                    }
                }
            }

            waitUntil(5_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = findNodeByText(activity, "Photo_1.jpg") != null &&
                        findNodeByText(activity, "Video_2.mp4") != null
                }
                ready
            }

            // 1. Mixed media (Select all -> 2 photos + 2 videos -> */* in newest-first order)
            scenario.onActivity { activity ->
                val card = findNodeByContentDescription(
                    activity,
                    "Prepared photo. Available. Double tap to open. Long press to select."
                )
                assertNotNull(card)
                card!!.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke()
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity -> ok = findNodeByText(activity, "1 selected") != null }
                ok
            }
            scenario.onActivity { activity ->
                findNodeByContentDescription(activity, "Select all")!!
                    .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity -> ok = findNodeByText(activity, "4 selected") != null }
                ok
            }
            scenario.onActivity { activity ->
                findNodeByContentDescription(activity, "Share 4 selected items")!!
                    .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            waitUntil(5_000L) { launchedIntents.size == 1 }

            val mixedTarget = IntentCompat.getParcelableExtra(launchedIntents[0], Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals(Intent.ACTION_SEND_MULTIPLE, mixedTarget.action)
            assertEquals("*/*", mixedTarget.type)
            val mixedStream = IntentCompat.getParcelableArrayListExtra(mixedTarget, Intent.EXTRA_STREAM, Uri::class.java)
            assertEquals(listOf(p1, p2, v1, v2), mixedStream)
            assertEquals(4, mixedTarget.clipData?.itemCount)
            for (i in 0 until 4) {
                assertEquals(mixedStream!![i], mixedTarget.clipData!!.getItemAt(i).uri)
            }
            assertTrue((mixedTarget.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertEquals(0, mixedTarget.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(0, mixedTarget.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)

            // 2. Photos only (deselect both videos one tap at a time)
            repeat(2) { idx ->
                val expectedCount = 4 - (idx + 1)
                scenario.onActivity { activity ->
                    val selectedVideo = findNodeByContentDescription(activity, "Prepared video. Selected.")
                    assertNotNull(selectedVideo)
                    selectedVideo!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                }
                waitUntil(5_000L) {
                    var ok = false
                    scenario.onActivity { activity -> ok = findNodeByText(activity, "$expectedCount selected") != null }
                    ok
                }
            }
            scenario.onActivity { activity ->
                findNodeByContentDescription(activity, "Share 2 selected items")!!
                    .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            waitUntil(5_000L) { launchedIntents.size == 2 }

            val photoTarget = IntentCompat.getParcelableExtra(launchedIntents[1], Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals(Intent.ACTION_SEND_MULTIPLE, photoTarget.action)
            assertEquals("image/jpeg", photoTarget.type)
            val photoStream = IntentCompat.getParcelableArrayListExtra(photoTarget, Intent.EXTRA_STREAM, Uri::class.java)
            assertEquals(listOf(p1, p2), photoStream)
            assertEquals(2, photoTarget.clipData?.itemCount)
            assertEquals(p1, photoTarget.clipData!!.getItemAt(0).uri)
            assertEquals(p2, photoTarget.clipData!!.getItemAt(1).uri)

            // 3. Videos only (deselect both photos -> exits selection mode, then long-press first video and tap second video)
            repeat(2) { idx ->
                val expectedCount = 2 - (idx + 1)
                scenario.onActivity { activity ->
                    val selectedPhoto = findNodeByContentDescription(activity, "Prepared photo. Selected.")
                    assertNotNull(selectedPhoto)
                    selectedPhoto!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                }
                waitUntil(5_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        ok = if (expectedCount > 0) {
                            findNodeByText(activity, "$expectedCount selected") != null
                        } else {
                            findNodeByText(activity, "Recent creations") != null
                        }
                    }
                    ok
                }
            }
            scenario.onActivity { activity ->
                val firstVideo = findNodeByContentDescription(
                    activity,
                    "Prepared video. Available. Double tap to open. Long press to select."
                )
                assertNotNull(firstVideo)
                firstVideo!!.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke()
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity -> ok = findNodeByText(activity, "1 selected") != null }
                ok
            }
            scenario.onActivity { activity ->
                val secondVideo = findNodeByContentDescription(activity, "Prepared video. Available.")
                assertNotNull(secondVideo)
                secondVideo!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = findNodeByText(activity, "2 selected") != null &&
                        findAllNodesByContentDescription(activity, "Prepared video. Selected.").size == 2
                }
                ok
            }
            scenario.onActivity { activity ->
                findNodeByContentDescription(activity, "Share 2 selected items")!!
                    .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            waitUntil(5_000L) { launchedIntents.size == 3 }

            val videoTarget = IntentCompat.getParcelableExtra(launchedIntents[2], Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals(Intent.ACTION_SEND_MULTIPLE, videoTarget.action)
            assertEquals("video/mp4", videoTarget.type)
            val videoStream = IntentCompat.getParcelableArrayListExtra(videoTarget, Intent.EXTRA_STREAM, Uri::class.java)
            assertEquals(listOf(v1, v2), videoStream)
            assertEquals(2, videoTarget.clipData?.itemCount)
            assertEquals(v1, videoTarget.clipData!!.getItemAt(0).uri)
            assertEquals(v2, videoTarget.clipData!!.getItemAt(1).uri)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test05_unavailableReconciliationAndZeroRemainingPreventsChooser(): Unit = runBlocking {
        val p1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val p2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val now = System.currentTimeMillis()
        val launchedIntents = mutableListOf<Intent>()

        repository.recordAll(
            listOf(
                createCreation(p1.toString(), RecentCreationMediaType.PHOTO, "Recon_1.jpg", now),
                createCreation(p2.toString(), RecentCreationMediaType.PHOTO, "Recon_2.jpg", now - 1000)
            )
        )

        val viewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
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
                            RecentCreationsScreen(onBack = {}, viewModel = viewModel)
                        }
                    }
                }
            }

            waitUntil(5_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = findNodeByText(activity, "Recon_1.jpg") != null &&
                        findNodeByText(activity, "Recon_2.jpg") != null
                }
                ready
            }

            // Select both items
            scenario.onActivity { activity ->
                findNodeByContentDescription(
                    activity,
                    "Prepared photo. Available. Double tap to open. Long press to select."
                )!!.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke()
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity -> ok = findNodeByText(activity, "1 selected") != null }
                ok
            }
            scenario.onActivity { activity ->
                findNodeByContentDescription(activity, "Select all")!!
                    .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity -> ok = findNodeByText(activity, "2 selected") != null }
                ok
            }

            // Delete p2 externally without pre-reconciling -> Share must reconcile live and share only p1
            context.contentResolver.delete(p2, null, null)

            scenario.onActivity { activity ->
                val shareBtn = findNodeByContentDescription(activity, "Share 2 selected items")
                assertNotNull(shareBtn)
                shareBtn!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            waitUntil(5_000L) {
                launchedIntents.size == 1 &&
                    viewModel.filteredCreations.value.count { it.availability == RecentCreationAvailability.MISSING } == 1
            }
            val partialTarget = IntentCompat.getParcelableExtra(launchedIntents[0], Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals(Intent.ACTION_SEND, partialTarget.action)
            assertEquals(p1, IntentCompat.getParcelableExtra(partialTarget, Intent.EXTRA_STREAM, Uri::class.java))

            // Delete p1 externally as well -> Share must reconcile live, prevent chooser, and preserve history
            context.contentResolver.delete(p1, null, null)

            scenario.onActivity { activity ->
                val shareBtn = findNodeByContentDescription(activity, "Share selected item")
                assertNotNull(shareBtn)
                shareBtn!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            waitUntil(5_000L) {
                viewModel.filteredCreations.value.count { it.availability == RecentCreationAvailability.MISSING } == 2
            }
            delay(200L)
            assertEquals("Zero remaining outputs must prevent chooser launch", 1, launchedIntents.size)
            assertEquals("History entries must not be deleted automatically", 2, repository.creations.first().size)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test06_lightDarkFontScale13PortraitLandscapeAndReducedMotion(): Unit = runBlocking {
        val p1 = fixtures.seedAsset("small_500x500.jpg")
        val p2 = fixtures.seedAsset("portrait_2400x3200.jpg")
        val now = System.currentTimeMillis()

        repository.recordAll(
            listOf(
                createCreation(p1.toString(), RecentCreationMediaType.PHOTO, "Responsive_1.jpg", now),
                createCreation(p2.toString(), RecentCreationMediaType.PHOTO, "Responsive_2.jpg", now - 1000)
            )
        )

        var darkMode by mutableStateOf(false)
        var fontScale by mutableStateOf(1.0f)
        var landscapeMode by mutableStateOf(false)

        executeShell("settings put global animator_duration_scale 0")

        val viewModel = RecentCreationsViewModel(context.applicationContext as Application, repository)
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                assertTrue(FlowDeckMotion.isReducedMotionEnabled(activity))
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
                                RecentCreationsScreen(onBack = {}, viewModel = viewModel)
                            }
                        }
                    }
                }
            }

            waitUntil(5_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = findNodeByText(activity, "Responsive_1.jpg") != null
                }
                ready
            }

            // Light + Portrait + fontScale 1.0 + Reduced motion
            scenario.onActivity { activity ->
                findNodeByContentDescription(
                    activity,
                    "Prepared photo. Available. Double tap to open. Long press to select."
                )!!.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val minTargetPx = with(Density(activity)) { 48.dp.toPx() }
                    val closeBtn = findNodeByContentDescription(activity, "Close selection")
                    val selectAllBtn = findNodeByContentDescription(activity, "Select all")
                    val shareBtn = findNodeByContentDescription(activity, "Share selected item")
                    ok = findNodeByText(activity, "1 selected") != null &&
                        closeBtn != null && closeBtn.boundsInRoot.height >= minTargetPx - 1f &&
                        selectAllBtn != null && selectAllBtn.boundsInRoot.height >= minTargetPx - 1f &&
                        shareBtn != null && shareBtn.boundsInRoot.height >= minTargetPx - 1f
                }
                ok
            }

            // Switch to Dark + Landscape + fontScale 1.3
            scenario.onActivity {
                darkMode = true
                fontScale = 1.3f
                landscapeMode = true
            }

            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    assertNoRawUriOrPathInUi(activity)
                    val minTargetPx = with(Density(activity)) { 48.dp.toPx() }
                    val shareBtn = findNodeByContentDescription(activity, "Share selected item")
                    ok = findNodeByText(activity, "1 selected") != null &&
                        findNodeByText(activity, "Responsive_1.jpg") != null &&
                        shareBtn != null &&
                        shareBtn.boundsInRoot.width >= minTargetPx - 1f &&
                        shareBtn.boundsInRoot.height >= minTargetPx - 1f
                }
                ok
            }
        } finally {
            executeShell("settings put global animator_duration_scale 1")
            scenario.close()
        }
    }

    @Test
    fun test07_configurationChangePreservesSelectedIdsWithoutUri(): Unit = runBlocking {
        val p1 = fixtures.seedAsset("landscape_4000x3000.jpg")
        val p2 = fixtures.seedAsset("small_500x500.jpg")
        val now = System.currentTimeMillis()
        val id1 = RecentCreation.generateId(p1.toString())
        assertFalse("Creation ID must be a stable hash, not a URI", id1.contains("content://"))

        repository.recordAll(
            listOf(
                createCreation(p1.toString(), RecentCreationMediaType.PHOTO, "Config_1.jpg", now),
                createCreation(p2.toString(), RecentCreationMediaType.PHOTO, "Config_2.jpg", now - 1000)
            )
        )

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var clicked = false
                scenario.onActivity { activity ->
                    val btn = findNodeByContentDescription(activity, "Recent creations")
                    if (btn != null) {
                        clicked = btn.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
                    }
                }
                clicked
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = findNodeByText(activity, "Recent creations") != null &&
                        findNodeByText(activity, "Config_1.jpg") != null &&
                        findNodeByContentDescription(
                            activity,
                            "Prepared photo. Available. Double tap to open. Long press to select."
                        ) != null
                }
                ready
            }

            scenario.onActivity { activity ->
                val card = findNodeByContentDescription(
                    activity,
                    "Prepared photo. Available. Double tap to open. Long press to select."
                )
                assertNotNull(card)
                card!!.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke()
            }

            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = findNodeByText(activity, "1 selected") != null
                }
                ok
            }

            scenario.recreate()

            waitUntil(10_000L) {
                var restored = false
                scenario.onActivity { activity ->
                    restored = findNodeByText(activity, "1 selected") != null &&
                        findNodeByContentDescription(activity, "Prepared photo. Selected.") != null
                }
                restored
            }

            scenario.onActivity { activity ->
                assertNoRawUriOrPathInUi(activity)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test08_activeVideoAndBatchNavigationProtectionUnchanged(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var clicked = false
                scenario.onActivity { activity ->
                    val videoTab = findNodeByText(activity, "Video")
                    if (videoTab != null) {
                        clicked = videoTab.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
                    }
                }
                clicked
            }

            waitUntil(10_000L) {
                var clicked = false
                scenario.onActivity { activity ->
                    val btn = findNodeByContentDescription(activity, "Recent creations")
                    if (btn != null) {
                        clicked = btn.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
                    }
                }
                clicked
            }

            waitUntil(10_000L) {
                var found = false
                scenario.onActivity { activity ->
                    found = findNodeByText(activity, "Recent creations") != null
                }
                found
            }

            scenario.onActivity { activity ->
                findNodeByContentDescription(activity, "Back")!!
                    .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }

            waitUntil(10_000L) {
                var onVideo = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    onVideo = "Select Video" in texts || "Custom Duration" in texts || "StatusHD" in texts
                }
                onVideo
            }

            // Switch to Photo tab, open Recent creations, return to Photo tab
            scenario.onActivity { activity ->
                findNodeByText(activity, "Photo")
                    ?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            waitUntil(10_000L) {
                var clicked = false
                scenario.onActivity { activity ->
                    val btn = findNodeByContentDescription(activity, "Recent creations")
                    if (btn != null) {
                        clicked = btn.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
                    }
                }
                clicked
            }
            waitUntil(10_000L) {
                var found = false
                scenario.onActivity { activity ->
                    found = findNodeByText(activity, "Recent creations") != null
                }
                found
            }
            scenario.onActivity { activity ->
                findNodeByContentDescription(activity, "Back")!!
                    .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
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
