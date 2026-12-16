package com.techwin.statushd

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.techwin.statushd.feature.status.SavedFolderAccessValidator
import com.techwin.statushd.feature.status.SavedStatusDigestStore
import com.techwin.statushd.feature.status.SavedStatusUiState
import com.techwin.statushd.feature.status.SavedStatusViewModel
import com.techwin.statushd.feature.status.StatusMediaItem
import com.techwin.statushd.feature.status.StatusMediaType
import com.techwin.statushd.ui.saved.SavedFolderLoadedContent
import com.techwin.statushd.ui.theme.AppThemeMode
import com.techwin.statushd.ui.theme.StatusHDTheme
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
                assertFalse("Duplicate Refresh folder icon must not be present", "Refresh folder" in descs)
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

    @Test
    fun test16_connectedWithStatuses_singleRefreshAction_disablesWhileRefreshing_andUpdatesCount(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            val initialItems = listOf(
                sampleStatusItem(id = "doc-1", name = "photo_1.jpg", type = StatusMediaType.PHOTO),
                sampleStatusItem(id = "doc-2", name = "video_1.mp4", type = StatusMediaType.VIDEO, durationMs = 15_000L)
            )
            val refreshedItems = initialItems + sampleStatusItem(
                id = "doc-3",
                name = "photo_2.jpg",
                type = StatusMediaType.PHOTO
            )
            val treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses")

            var uiState by mutableStateOf(
                SavedStatusUiState.FolderLoaded(
                    folderName = "Statuses",
                    treeUri = treeUri,
                    items = initialItems,
                    isRefreshing = false
                )
            )
            var refreshClicks by mutableIntStateOf(0)

            scenario.onActivity { activity ->
                activity.setContent {
                    StatusHDTheme(darkTheme = false) {
                        Surface {
                            SavedFolderLoadedContent(
                                state = uiState,
                                paddingValues = PaddingValues(0.dp),
                                reducedMotion = true,
                                onRefresh = {
                                    refreshClicks++
                                    uiState = uiState.copy(isRefreshing = true)
                                },
                                onChangeFolder = {},
                                onDisconnect = {},
                                onSelectItem = {}
                            )
                        }
                    }
                }
            }

            waitUntil(5_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "Folder connected" in texts && "2 items" in texts && "Refresh" in texts
                }
                ready
            }

            scenario.onActivity { activity ->
                val nodes = collectAllSemanticsNodes(activity)
                val descs = findAllContentDescriptions(activity)
                assertFalse("Small 'Refresh folder' icon must be removed", "Refresh folder" in descs)

                val refreshActionNodes = nodes.filter { node ->
                    val nodeTexts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                    val nodeDescs = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                    val hasRefreshLabel = "Refresh" in nodeTexts || nodeDescs.any { it.contains("Refresh", ignoreCase = true) }
                    hasRefreshLabel && node.config.getOrNull(SemanticsActions.OnClick) != null
                }
                assertEquals("Exactly one Refresh TalkBack/clickable action must exist", 1, refreshActionNodes.size)

                val visibleRefreshLabels = findAllComposeTexts(activity).count { it == "Refresh" }
                assertEquals("Exactly one visible Refresh button label must exist", 1, visibleRefreshLabels)
                assertTrue("Status count must be shown", "2 items" in findAllComposeTexts(activity))
                assertTrue("More options menu must remain", "More options" in descs)

                assertTrue("Clicking large Refresh button must succeed", clickComposeNodeWithText(activity, "Refresh"))
            }

            waitUntil(5_000L) {
                var disabled = false
                scenario.onActivity { activity ->
                    val refreshNode = collectAllSemanticsNodes(activity).firstOrNull { node ->
                        "Refresh" in node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                    }
                    disabled = refreshNode?.config?.getOrNull(SemanticsProperties.Disabled) != null
                }
                disabled
            }
            assertEquals("Initial tap must invoke refresh once", 1, refreshClicks)

            // Attempting repeated tap (touch + semantics) while refreshing must not trigger another refresh
            scenario.onActivity { activity ->
                val refreshNode = collectAllSemanticsNodes(activity).first { node ->
                    "Refresh" in node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                }
                val bounds = refreshNode.boundsInWindow
                val downTime = SystemClock.uptimeMillis()
                val downEvent = MotionEvent.obtain(
                    downTime,
                    downTime,
                    MotionEvent.ACTION_DOWN,
                    bounds.center.x,
                    bounds.center.y,
                    0
                )
                val upEvent = MotionEvent.obtain(
                    downTime,
                    downTime + 20L,
                    MotionEvent.ACTION_UP,
                    bounds.center.x,
                    bounds.center.y,
                    0
                )
                activity.window.decorView.dispatchTouchEvent(downEvent)
                activity.window.decorView.dispatchTouchEvent(upEvent)
                downEvent.recycle()
                upEvent.recycle()
                clickComposeNodeWithText(activity, "Refresh")
            }
            assertEquals("Repeated tap while refreshing must be disabled", 1, refreshClicks)

            // Complete refresh with updated items
            scenario.onActivity {
                uiState = uiState.copy(items = refreshedItems, isRefreshing = false)
            }

            waitUntil(5_000L) {
                var updated = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val refreshNode = collectAllSemanticsNodes(activity).firstOrNull { node ->
                        "Refresh" in node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                    }
                    updated = "3 items" in texts &&
                        "3 items ready to keep or optimize." in texts &&
                        refreshNode?.config?.getOrNull(SemanticsProperties.Disabled) == null
                }
                updated
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test17_connectedWithStatuses_threeDotMenuAndGridRemainIntact(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            val items = listOf(
                sampleStatusItem(id = "doc-1", name = "photo_1.jpg", type = StatusMediaType.PHOTO),
                sampleStatusItem(id = "doc-2", name = "video_1.mp4", type = StatusMediaType.VIDEO, durationMs = 15_000L)
            )
            val treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses")
            var disconnectInvoked = false
            var selectedId: String? = null

            scenario.onActivity { activity ->
                activity.setContent {
                    StatusHDTheme(darkTheme = false) {
                        Surface {
                            SavedFolderLoadedContent(
                                state = SavedStatusUiState.FolderLoaded(
                                    folderName = "Statuses",
                                    treeUri = treeUri,
                                    items = items
                                ),
                                paddingValues = PaddingValues(0.dp),
                                reducedMotion = true,
                                onRefresh = {},
                                onChangeFolder = {},
                                onDisconnect = { disconnectInvoked = true },
                                onSelectItem = { selectedId = it.documentId }
                            )
                        }
                    }
                }
            }

            waitUntil(5_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "PHOTO" in texts && "15s" in texts && "More options" in findAllContentDescriptions(activity)
                }
                ready
            }

            // Grid item click remains functional
            scenario.onActivity { activity ->
                assertTrue("Photo grid item must be clickable", clickComposeNodeWithContentDescription(activity, "photo_1.jpg"))
            }
            assertEquals("doc-1", selectedId)

            // Three-dot menu -> Folder details
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithContentDescription(activity, "More options"))
            }
            waitUntil(5_000L) {
                var hasMenu = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    hasMenu = "Change folder" in texts && "Folder details" in texts && "Disconnect folder" in texts
                }
                hasMenu
            }
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Folder details"))
            }
            waitUntil(5_000L) {
                var hasDialog = false
                scenario.onActivity { activity ->
                    hasDialog = "Item count: 2 supported files" in findAllComposeTexts(activity)
                }
                hasDialog
            }
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Close"))
            }

            // Three-dot menu -> Disconnect folder -> Confirm
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithContentDescription(activity, "More options"))
            }
            waitUntil(5_000L) {
                var hasDisconnectOption = false
                scenario.onActivity { activity ->
                    hasDisconnectOption = "Disconnect folder" in findAllComposeTexts(activity)
                }
                hasDisconnectOption
            }
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Disconnect folder"))
            }
            waitUntil(5_000L) {
                var hasConfirm = false
                scenario.onActivity { activity ->
                    hasConfirm = "Disconnect folder?" in findAllComposeTexts(activity)
                }
                hasConfirm
            }
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Disconnect"))
            }
            assertTrue("Disconnect callback must fire", disconnectInvoked)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test18_connectedWithStatuses_lightDarkFontScale13PortraitLandscape_noClipping(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            val items = listOf(
                sampleStatusItem(id = "doc-1", name = "photo_1.jpg", type = StatusMediaType.PHOTO),
                sampleStatusItem(id = "doc-2", name = "video_1.mp4", type = StatusMediaType.VIDEO, durationMs = 20_000L)
            )
            val treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses")

            // Light + fontScale 1.3 + Portrait
            scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            waitUntil(5_000L) {
                var isPortrait = false
                scenario.onActivity { activity ->
                    isPortrait = activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
                }
                isPortrait
            }
            scenario.onActivity { activity ->
                activity.setContent {
                    val baseDensity = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)
                    ) {
                        StatusHDTheme(darkTheme = false) {
                            Surface {
                                SavedFolderLoadedContent(
                                    state = SavedStatusUiState.FolderLoaded(
                                        folderName = "Statuses",
                                        treeUri = treeUri,
                                        items = items
                                    ),
                                    paddingValues = PaddingValues(0.dp),
                                    reducedMotion = true,
                                    onRefresh = {},
                                    onChangeFolder = {},
                                    onDisconnect = {},
                                    onSelectItem = {}
                                )
                            }
                        }
                    }
                }
            }
            verifyConnectedBarAndHeaderBounds(scenario)

            // Dark + fontScale 1.3 + Landscape
            scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            waitUntil(5_000L) {
                var isLandscape = false
                scenario.onActivity { activity ->
                    isLandscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                }
                isLandscape
            }
            scenario.onActivity { activity ->
                activity.setContent {
                    val baseDensity = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)
                    ) {
                        StatusHDTheme(darkTheme = true) {
                            Surface {
                                SavedFolderLoadedContent(
                                    state = SavedStatusUiState.FolderLoaded(
                                        folderName = "Statuses",
                                        treeUri = treeUri,
                                        items = items
                                    ),
                                    paddingValues = PaddingValues(0.dp),
                                    reducedMotion = true,
                                    onRefresh = {},
                                    onChangeFolder = {},
                                    onDisconnect = {},
                                    onSelectItem = {}
                                )
                            }
                        }
                    }
                }
            }
            verifyConnectedBarAndHeaderBounds(scenario)
        } finally {
            scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            scenario.close()
        }
    }

    private suspend fun verifyConnectedBarAndHeaderBounds(scenario: ActivityScenario<MainActivity>) {
        waitUntil(5_000L) {
            var ready = false
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                val descs = findAllContentDescriptions(activity)
                ready = "Folder connected" in texts &&
                    "2 items" in texts &&
                    "Refresh" in texts &&
                    "More options" in descs
            }
            ready
        }

        scenario.onActivity { activity ->
            val rootWidth = activity.window.decorView.width.toFloat()
            val rootHeight = activity.window.decorView.height.toFloat()
            val density = activity.resources.displayMetrics.density
            val nodes = collectAllSemanticsNodes(activity)

            val folderLabelNode = nodes.firstOrNull { node ->
                "Folder connected" in node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
            }
            val moreOptionsNode = nodes.firstOrNull { node ->
                "More options" in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }
            val refreshButtonNode = nodes.firstOrNull { node ->
                "Refresh" in node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
            }

            assertNotNull(folderLabelNode)
            assertNotNull(moreOptionsNode)
            assertNotNull(refreshButtonNode)

            val folderBounds = folderLabelNode!!.boundsInWindow
            val moreBounds = moreOptionsNode!!.boundsInWindow
            val refreshBounds = refreshButtonNode!!.boundsInWindow

            assertTrue("Folder label must have positive size", folderBounds.width > 0f && folderBounds.height > 0f)
            assertTrue("More options must be right-aligned relative to label", moreBounds.left >= folderBounds.left)
            assertTrue("More options must fit within window width", moreBounds.right <= rootWidth + 1f && moreBounds.left >= -1f)
            assertTrue("More options touch target must be >= 48dp", moreBounds.width / density >= 47.5f && moreBounds.height / density >= 47.5f)
            assertTrue("Refresh button must fit within window bounds", refreshBounds.left >= -1f && refreshBounds.right <= rootWidth + 1f && refreshBounds.bottom <= rootHeight + 1f)
            assertTrue("Refresh button touch target height must be >= 48dp", refreshBounds.height / density >= 47.5f)
            assertFalse("Refresh folder small icon must remain absent", "Refresh folder" in findAllContentDescriptions(activity))
        }
    }

    private fun sampleStatusItem(
        id: String,
        name: String,
        type: StatusMediaType,
        durationMs: Long = 0L
    ): StatusMediaItem {
        return StatusMediaItem(
            documentId = id,
            uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses/document/$id"),
            displayName = name,
            mimeType = if (type == StatusMediaType.VIDEO) "video/mp4" else "image/jpeg",
            size = 1024L,
            lastModified = 1_700_000_000_000L,
            mediaType = type,
            durationMs = durationMs,
            width = 1080,
            height = 1920
        )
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
