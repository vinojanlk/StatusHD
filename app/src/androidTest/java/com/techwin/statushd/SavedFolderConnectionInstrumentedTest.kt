package com.techwin.statushd

import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SavedFolderConnectionInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val digestStore by lazy { SavedStatusDigestStore(context) }
    private val themeRepository by lazy { ThemePreferenceRepository(context) }

    private val fakeValidator = object : SavedFolderAccessValidator {
        override fun hasPersistedReadPermission(context: android.content.Context, treeUri: Uri): Boolean = true
        override fun takePersistablePermission(context: android.content.Context, treeUri: Uri) {}
    }

    @Before
    fun setUp(): Unit = runBlocking {
        themeRepository.setThemeMode(AppThemeMode.LIGHT)
        digestStore.clearFolderInfo()
    }

    @After
    fun tearDown(): Unit = runBlocking {
        themeRepository.setThemeMode(AppThemeMode.SYSTEM)
        digestStore.clearFolderInfo()
    }

    @Test
    fun test01_initialState_launchesLibrarySavedScreen(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            FrameForgeTestNavigation.navigateToLibrarySaved(scenario)

            var ready = false
            val deadline = System.currentTimeMillis() + 10_000L
            while (System.currentTimeMillis() < deadline && !ready) {
                scenario.onActivity { activity ->
                    ready = activity.window.decorView != null
                }
                delay(50L)
            }
            assertTrue("Activity must launch cleanly", ready)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test02_selectFolder_persistsTreeUriAndFolderName(): Unit = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            FrameForgeTestNavigation.navigateToLibrarySaved(scenario)
            lateinit var savedViewModel: SavedStatusViewModel
            scenario.onActivity { activity ->
                savedViewModel = ViewModelProvider(activity)[SavedStatusViewModel::class.java].apply { accessValidator = fakeValidator }
            }

            val testTreeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ATestStatuses")
            scenario.onActivity {
                savedViewModel.selectFolder(testTreeUri, "Statuses")
            }

            val deadline = System.currentTimeMillis() + 10_000L
            while (System.currentTimeMillis() < deadline && digestStore.selectedTreeUri.first() == null) {
                delay(50L)
            }

            assertEquals("Tree URI must be persisted", testTreeUri.toString(), digestStore.selectedTreeUri.first())
            assertEquals("Folder name must be persisted", "Statuses", digestStore.selectedFolderName.first())
        } finally {
            scenario.close()
        }
    }
}
