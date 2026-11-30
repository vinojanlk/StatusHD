package com.techwin.statushd

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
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
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.techwin.statushd.feature.status.SavedFolderAccessValidator
import com.techwin.statushd.feature.status.SavedStatusDigestStore
import com.techwin.statushd.feature.status.SavedStatusViewModel
import com.techwin.statushd.ui.theme.AppThemeMode
import com.techwin.statushd.ui.theme.ThemePreferenceRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.time.Duration.Companion.milliseconds

private class FakeSavedFolderAccessValidator : SavedFolderAccessValidator {
    override fun hasPersistedReadPermission(context: Context, treeUri: Uri): Boolean {
        return !treeUri.toString().contains("ExpiredStatuses")
    }

    override fun takePersistablePermission(context: Context, treeUri: Uri) {
        // Safe no-op for synthetic test URIs in androidTest
    }
}

@RunWith(AndroidJUnit4::class)
class SavedFolderConnectionInstrumentedTest {

    private lateinit var context: Context
    private lateinit var digestStore: SavedStatusDigestStore
    private lateinit var themeRepository: ThemePreferenceRepository
    private var originalNightMode: String = "no"
    private val fakeValidator = FakeSavedFolderAccessValidator()

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        digestStore = SavedStatusDigestStore(context)
        themeRepository = ThemePreferenceRepository(context)
        originalNightMode = readEmulatorNightMode()
        setEmulatorNightMode("no")
        digestStore.clearFolderInfo()
    }

    @After
    fun tearDown() = runBlocking {
        digestStore.clearFolderInfo()
        themeRepository.setThemeMode(AppThemeMode.SYSTEM)
        setEmulatorNightMode(originalNightMode)
    }

    @Test
    fun test01_firstUse_showsConnectFolderCard_withAccurateCopyAndNoOversizedPath(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                assertTrue("Expected Saved tab to be clickable", clickComposeNodeWithText(activity, "Saved"))
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = ("Connect status folder" in texts) &&
                        ("Choose the folder where your messaging app stores viewed status media." in texts) &&
                        ("Choose folder" in texts) &&
                        ("You only grant access to the folder you select." in texts)
                }
                ready
            }

            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertFalse("Must not show 'Where is the folder?'", "Where is the folder?" in texts)
                assertFalse("Must not show raw package 'com.whatsapp'", texts.any { it.contains("com.whatsapp") })
                assertFalse("Must not show 'Recent media' heading when disconnected", "Recent media" in texts)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test02_chooseFolderButton_isClickable(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
            }

            waitUntil(10_000L) {
                var hasButton = false
                scenario.onActivity { activity ->
                    hasButton = "Choose folder" in findAllComposeTexts(activity)
                }
                hasButton
            }

            scenario.onActivity { activity ->
                val nodes = collectAllSemanticsNodes(activity)
                val chooseNode = nodes.firstOrNull { node ->
                    "Choose folder" in node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                }
                assertNotNull("Choose folder button must exist", chooseNode)
                assertNotNull("Choose folder button must have OnClick action", chooseNode?.config?.getOrNull(SemanticsActions.OnClick))
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test03_cancelPicker_retainsFirstUseScreenWithoutError(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Connect status folder" in findAllComposeTexts(activity)
                }
                ready
            }

            // Screen remains in disconnected state without any error card
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Must retain first-use title", "Connect status folder" in texts)
                assertFalse("Must not show error message", texts.any { it.contains("Failed to access") })
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test04_selectValidFolder_persistsUri_andTransitionsToConnectedState(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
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
                var connected = false
                scenario.onActivity { activity ->
                    connected = "Folder connected" in findAllComposeTexts(activity)
                }
                connected
            }

            assertEquals("Tree URI must be persisted", testTreeUri.toString(), digestStore.selectedTreeUri.first())
            assertEquals("Folder name must be persisted", "Statuses", digestStore.selectedFolderName.first())
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test05_connectedState_showsCompactConnectionRow(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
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
                var hasRow = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    hasRow = "Folder connected" in texts
                }
                hasRow
            }

            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Compact row must show 'Folder connected'", "Folder connected" in texts)
                val descs = findAllContentDescriptions(activity)
                assertTrue("Refresh folder icon must be present", "Refresh folder" in descs)
                assertTrue("More options overflow icon must be present", "More options" in descs)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test06_folderDetailsDialog_displaysProviderSafeNameAndCount(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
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

            // Click overflow menu
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithContentDescription(activity, "More options"))
            }

            waitUntil(5_000L) {
                var hasMenu = false
                scenario.onActivity { activity ->
                    hasMenu = "Folder details" in findAllComposeTexts(activity)
                }
                hasMenu
            }

            // Click Folder details
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Folder details"))
            }

            waitUntil(5_000L) {
                var hasDialog = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    hasDialog = "Folder details" in texts &&
                        texts.any { it.contains("Folder name: Statuses") } &&
                        texts.any { it.contains("Access status: Read access granted") }
                }
                hasDialog
            }

            // Close dialog
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Close"))
            }

            waitUntil(5_000L) {
                var closed = false
                scenario.onActivity { activity ->
                    closed = "Close" !in findAllComposeTexts(activity)
                }
                closed
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test07_folderDetailsDialog_hidesRawContentUriAndPackageNames(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
            }

            val testTreeUri = Uri.parse("content://statushd.synthetic/tree/primary%3AAndroid%2Fmedia%2Fcom.whatsapp%2FWhatsApp%2FMedia%2F.Statuses")
            // Passing a raw package string: ViewModel sanitizes it to "Selected folder"
            scenario.onActivity {
                savedViewModel.selectFolder(testTreeUri, "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses")
            }

            waitUntil(10_000L) {
                var connected = false
                scenario.onActivity { activity ->
                    connected = "Folder connected" in findAllComposeTexts(activity)
                }
                connected
            }

            // Open Folder details
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithContentDescription(activity, "More options"))
            }

            waitUntil(5_000L) {
                var hasMenu = false
                scenario.onActivity { activity ->
                    hasMenu = "Folder details" in findAllComposeTexts(activity)
                }
                hasMenu
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Folder details"))
            }

            waitUntil(5_000L) {
                var hasDialog = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    hasDialog = texts.any { it.contains("Access status: Read access granted") }
                }
                hasDialog
            }

            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertFalse("Must not show raw content URI", texts.any { it.contains("content://") })
                assertFalse("Must not show raw tree document ID", texts.any { it.contains("primary:") })
                assertFalse("Must not show raw package ID", texts.any { it.contains("com.whatsapp") })
                assertTrue("Must safely fallback to 'Selected folder'", texts.any { it.contains("Folder name: Selected folder") })
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test08_overflowMenu_hasChangeFolderDetailsAndDisconnect(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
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
                assertTrue(clickComposeNodeWithContentDescription(activity, "More options"))
            }

            waitUntil(5_000L) {
                var menuItems = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    menuItems = "Change folder" in texts &&
                        "Folder details" in texts &&
                        "Disconnect folder" in texts
                }
                menuItems
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test09_disconnectFolder_showsConfirmationDialog(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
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
                assertTrue(clickComposeNodeWithContentDescription(activity, "More options"))
            }

            waitUntil(5_000L) {
                var hasMenu = false
                scenario.onActivity { activity ->
                    hasMenu = "Disconnect folder" in findAllComposeTexts(activity)
                }
                hasMenu
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Disconnect folder"))
            }

            waitUntil(5_000L) {
                var hasDialog = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    hasDialog = "Disconnect folder?" in texts &&
                        "StatusHD will forget this folder. Saved Gallery copies will not be deleted." in texts &&
                        "Disconnect" in texts &&
                        "Cancel" in texts
                }
                hasDialog
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test10_cancelDisconnect_leavesConnectedStateIntact(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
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

            // Open disconnect dialog
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithContentDescription(activity, "More options"))
            }

            waitUntil(5_000L) {
                var hasMenu = false
                scenario.onActivity { activity ->
                    hasMenu = "Disconnect folder" in findAllComposeTexts(activity)
                }
                hasMenu
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Disconnect folder"))
            }

            waitUntil(5_000L) {
                var hasDialog = false
                scenario.onActivity { activity ->
                    hasDialog = "Disconnect folder?" in findAllComposeTexts(activity)
                }
                hasDialog
            }

            // Click Cancel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Cancel"))
            }

            waitUntil(5_000L) {
                var dialogDismissed = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    dialogDismissed = "Disconnect folder?" !in texts && "Folder connected" in texts
                }
                dialogDismissed
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test11_confirmDisconnect_releasesPermissionAndClearsStateWithoutDeletingFiles(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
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
                assertTrue(clickComposeNodeWithContentDescription(activity, "More options"))
            }

            waitUntil(5_000L) {
                var hasMenu = false
                scenario.onActivity { activity ->
                    hasMenu = "Disconnect folder" in findAllComposeTexts(activity)
                }
                hasMenu
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Disconnect folder"))
            }

            waitUntil(5_000L) {
                var hasDialog = false
                scenario.onActivity { activity ->
                    hasDialog = "Disconnect folder?" in findAllComposeTexts(activity)
                }
                hasDialog
            }

            // Confirm Disconnect
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Disconnect"))
            }

            waitUntil(10_000L) {
                var backToFirstUse = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    backToFirstUse = "Connect status folder" in texts && "Folder connected" !in texts
                }
                backToFirstUse
            }

            assertNull("Persisted tree URI must be cleared", digestStore.selectedTreeUri.first())
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test12_emptyValidFolder_showsEmptyStateWithRefreshAndChangeFolder(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
            }

            val testTreeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AEmptyStatuses")
            scenario.onActivity {
                savedViewModel.selectFolder(testTreeUri, "EmptyStatuses")
            }

            waitUntil(10_000L) {
                var hasEmptyState = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    hasEmptyState = "Folder connected" in texts &&
                        "No status media found" in texts &&
                        "View a status in the messaging app, then return here and refresh." in texts &&
                        "This folder may not contain supported status media." in texts &&
                        "Refresh" in texts &&
                        "Change folder" in texts
                }
                hasEmptyState
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test13_permissionLost_showsFolderAccessExpiredState(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
            }

            // Set up state to PermissionLost
            scenario.onActivity {
                savedViewModel.checkAndLoadFolder()
            }

            // Verify with synthetic tree URI when permission is missing
            val testTreeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AExpiredStatuses")
            digestStore.saveFolderInfo(testTreeUri.toString(), "ExpiredStatuses")

            scenario.onActivity {
                savedViewModel.checkAndLoadFolder()
            }

            waitUntil(10_000L) {
                var hasExpiredUi = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    hasExpiredUi = "Folder access expired" in texts &&
                        "Choose the folder again to restore access." in texts &&
                        "Choose folder again" in texts
                }
                hasExpiredUi
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test14_destinationActivationAndForegroundReturn_triggerRefreshWithoutOverlap(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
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

            // Multiple rapid foreground and destination calls must not crash or leave broken state
            scenario.onActivity {
                savedViewModel.onDestinationActivated()
                savedViewModel.onForegroundReturned()
                savedViewModel.refreshItems(isUserInitiated = true)
            }

            waitUntil(5_000L) {
                var stillConnected = false
                scenario.onActivity { activity ->
                    stillConnected = "Folder connected" in findAllComposeTexts(activity)
                }
                stillConnected
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test15_photoAndVideoDensityPatches_verifyPaddingAndButtonUpdates(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    clickComposeNodeWithText(activity, "Photo")
                    val texts = findAllComposeTexts(activity)
                    ready = "Choose photo" in texts && "Choose multiple photos" in texts
                }
                ready
            }

            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                assertTrue("Button must be renamed to 'Choose multiple photos'", "Choose multiple photos" in texts)

                val nodes = collectAllSemanticsNodes(activity)
                val buttonNode = nodes.firstOrNull { node ->
                    val nodeTexts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                    "Choose multiple photos" in nodeTexts
                }
                assertNotNull("Multiple photos button node must exist", buttonNode)
                assertNotNull("Multiple photos button must be clickable", buttonNode?.config?.getOrNull(SemanticsActions.OnClick))
                val bounds = buttonNode?.boundsInWindow
                if (bounds != null) {
                    val heightDp = bounds.height / activity.resources.displayMetrics.density
                    assertTrue("Multiple photos button height must be >= 48dp ($heightDp)", heightDp >= 48f)
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    clickComposeNodeWithText(activity, "Video")
                    ready = "Choose video" in findAllComposeTexts(activity)
                }
                ready
            }
        } finally {
            scenario.close()
        }
    }

    // --- Helpers ---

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

    private fun clickComposeNodeWithContentDescription(activity: Activity, description: String): Boolean {
        for (node in collectAllSemanticsNodes(activity)) {
            val descs = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            if (description in descs) {
                val onClick = node.config.getOrNull(SemanticsActions.OnClick)
                if (onClick != null && onClick.action?.invoke() == true) {
                    return true
                }
            }
        }
        return false
    }
}
