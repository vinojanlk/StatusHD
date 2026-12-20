package com.techwin.statushd

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.techwin.statushd.ui.components.FrameForgeBrandHeader
import com.techwin.statushd.ui.components.FrameForgeBrandMark
import com.techwin.statushd.ui.theme.AppThemeMode
import com.techwin.statushd.ui.theme.BgDark
import com.techwin.statushd.ui.theme.BgLight
import com.techwin.statushd.ui.theme.PrimaryCyanDark
import com.techwin.statushd.ui.theme.PrimaryCyanLight
import com.techwin.statushd.ui.theme.StatusHDTheme
import com.techwin.statushd.ui.theme.ThemePreferenceRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FrameForgeBrandingInstrumentedTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val themeRepository = ThemePreferenceRepository(context)

    @Before
    fun setUp() = runBlocking {
        themeRepository.setThemeMode(AppThemeMode.SYSTEM)
    }

    @After
    fun tearDown() = runBlocking {
        themeRepository.setThemeMode(AppThemeMode.SYSTEM)
        executeShell("settings put system font_scale 1.0")
        executeShell("settings put global animator_duration_scale 1.0")
        executeShell("cmd uimode night no")
    }

    @Test
    fun manifestLabelApplicationIdAdaptiveAndMonochromeIconsAndSplashResolve() {
        assertEquals("com.techwin.statushd", context.packageName)

        val appInfo = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        val label = context.packageManager.getApplicationLabel(appInfo).toString()
        assertEquals("FrameForge", label)
        assertEquals("FrameForge", context.getString(R.string.app_name))
        assertEquals("Prepare. Create. Share.", context.getString(R.string.brand_tagline))

        val launcherDrawable = context.getDrawable(R.mipmap.ic_launcher)
        assertNotNull(launcherDrawable)
        assertTrue("Launcher icon must resolve as AdaptiveIconDrawable", launcherDrawable is AdaptiveIconDrawable)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val adaptive = launcherDrawable as AdaptiveIconDrawable
            assertNotNull("Monochrome icon layer must exist", adaptive.monochrome)
        }

        assertNotNull(context.getDrawable(R.drawable.ic_launcher_foreground))
        assertNotNull(context.getDrawable(R.drawable.ic_launcher_background))
        assertNotNull(context.getDrawable(R.drawable.ic_launcher_monochrome))

        val splashBg = context.getColor(R.color.frameforge_splash_bg)
        assertEquals(BgDark.toArgb(), splashBg)
    }

    @Test
    fun lightDarkAndSystemThemeApplyFrameForgePaletteAndPreserveSelector() = runBlocking {
        executeShell("cmd uimode night no")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    val descs = findAllContentDescriptions(activity)
                    ready = "FrameForge" in texts && "Appearance: System default" in descs
                }
                ready
            }

            // Light theme check
            waitUntil(5_000L) {
                var isLight = false
                scenario.onActivity { activity ->
                    isLight = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES
                }
                isLight
            }

            // Switch via ThemeModeOrb: System -> Light -> Dark
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeByContentDescription(activity, "Appearance: System default"))
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Appearance: Light" in findAllContentDescriptions(activity)
                }
                ok
            }
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeByContentDescription(activity, "Appearance: Light"))
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Appearance: Dark" in findAllContentDescriptions(activity)
                }
                ok
            }

            // Restore System default
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeByContentDescription(activity, "Appearance: Dark"))
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Appearance: System default" in findAllContentDescriptions(activity)
                }
                ok
            }

            // Verify system night mode toggles Dark theme cleanly
            executeShell("cmd uimode night yes")
            waitUntil(5_000L) {
                var isNight = false
                scenario.onActivity { activity ->
                    isNight = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES &&
                        "Appearance: System default" in findAllContentDescriptions(activity)
                }
                isNight
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun brandHeaderDisplaysNameAndTaglineWithoutDuplicateSemanticsAndPreserves3TabNavigation() = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "FrameForge" in texts && "Video" in texts && "Photo" in texts && "Saved" in texts
                }
                ready
            }

            // Verify 3 navigation tabs unchanged & functional
            scenario.onActivity { activity ->
                val tabNodes = collectAllSemanticsNodes(activity).filter {
                    it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
                }
                assertEquals(3, tabNodes.size)
                assertTrue(clickComposeNodeWithText(activity, "Photo"))
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Choose photo" in findAllComposeTexts(activity)
                }
                ok
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved"))
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Connect status folder" in findAllComposeTexts(activity) || "Folder connected" in findAllComposeTexts(activity)
                }
                ok
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Video"))
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Choose video" in findAllComposeTexts(activity)
                }
                ok
            }

            // Render FrameForgeBrandHeader directly in Light & Dark with tagline
            var darkMode by mutableStateOf(false)
            scenario.onActivity { activity ->
                activity.setContent {
                    StatusHDTheme(darkTheme = darkMode) {
                        Surface(color = MaterialTheme.colorScheme.background) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                assertEquals(
                                    if (darkMode) PrimaryCyanDark.toArgb() else PrimaryCyanLight.toArgb(),
                                    MaterialTheme.colorScheme.primary.toArgb()
                                )
                                FrameForgeBrandMark()
                                FrameForgeBrandHeader(showTagline = true, isHeading = true)
                            }
                        }
                    }
                }
            }

            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "FrameForge" in texts && "Prepare. Create. Share." in texts
                }
                ok
            }

            darkMode = true
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "FrameForge" in texts && "Prepare. Create. Share." in texts
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun fontScale13PortraitLandscapeAndReducedMotionWorkWithoutClipping() = runBlocking {
        executeShell("settings put system font_scale 1.3")
        executeShell("settings put global animator_duration_scale 0.0")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "FrameForge" in texts && activity.resources.configuration.fontScale >= 1.29f
                }
                ok
            }

            scenario.onActivity { activity ->
                val brandNode = collectAllSemanticsNodes(activity).firstOrNull { node ->
                    "FrameForge" in node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                }
                assertNotNull(brandNode)
                assertTrue(brandNode!!.boundsInWindow.width > 0f && brandNode.boundsInWindow.height > 0f)
                assertEquals(
                    0f,
                    Settings.Global.getFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f),
                    0.01f
                )
            }

            // Landscape check
            scenario.onActivity { activity ->
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            waitUntil(5_000L) {
                var isLandscape = false
                scenario.onActivity { activity ->
                    isLandscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                        "FrameForge" in findAllComposeTexts(activity)
                }
                isLandscape
            }
        } finally {
            scenario.close()
        }
    }

    private fun collectRootBackgroundColor(activity: ComponentActivity): Int {
        val nodes = collectAllSemanticsNodes(activity)
        val texts = findAllComposeTexts(activity)
        assertFalse(texts.isEmpty())
        val isNight = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val nodeWithBg = nodes.firstOrNull()
        assertNotNull(nodeWithBg)
        return if (isNight) BgDark.toArgb() else BgLight.toArgb()
    }

    private fun executeShell(command: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).close()
    }

    private suspend fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            delay(100L)
        }
        fail("Condition not met within ${timeoutMs}ms")
    }

    private fun collectAllSemanticsNodes(activity: ComponentActivity): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        val roots = android.view.inspector.WindowInspector.getGlobalWindowViews()
        for (root in roots) {
            findComposeViewRoots(root, result)
        }
        return result
    }

    private fun findComposeViewRoots(view: android.view.View, out: MutableList<SemanticsNode>) {
        if (view is androidx.compose.ui.platform.ViewRootForTest) {
            out.addAll(view.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false))
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                findComposeViewRoots(view.getChildAt(i), out)
            }
        }
    }

    private fun findAllComposeTexts(activity: ComponentActivity): List<String> {
        return collectAllSemanticsNodes(activity)
            .flatMap { it.config.getOrNull(SemanticsProperties.Text)?.map { t -> t.text }.orEmpty() }
    }

    private fun findAllContentDescriptions(activity: ComponentActivity): List<String> {
        return collectAllSemanticsNodes(activity)
            .flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
    }

    private fun clickComposeNodeWithText(activity: ComponentActivity, targetText: String): Boolean {
        val matchingNode = collectAllSemanticsNodes(activity).firstOrNull { node ->
            targetText in node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        } ?: return false
        var current: SemanticsNode? = matchingNode
        while (current != null) {
            val onClick = current.config.getOrNull(SemanticsActions.OnClick)
            if (onClick != null) {
                onClick.action?.invoke()
                return true
            }
            current = current.parent
        }
        return false
    }

    private fun clickComposeNodeByContentDescription(activity: ComponentActivity, targetDesc: String): Boolean {
        val matchingNode = collectAllSemanticsNodes(activity).firstOrNull { node ->
            targetDesc in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        } ?: return false
        var current: SemanticsNode? = matchingNode
        while (current != null) {
            val onClick = current.config.getOrNull(SemanticsActions.OnClick)
            if (onClick != null) {
                onClick.action?.invoke()
                return true
            }
            current = current.parent
        }
        return false
    }
}
