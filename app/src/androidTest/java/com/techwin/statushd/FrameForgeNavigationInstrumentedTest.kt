package com.techwin.statushd

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FrameForgeNavigationInstrumentedTest {

    @After
    fun tearDown() {
        executeShell("settings put system font_scale 1.0")
        executeShell("settings put global animator_duration_scale 1.0")
        executeShell("settings put system user_rotation 0")
        executeShell("cmd uimode night no")
    }

    @Test
    fun bottomNavigationHasThreeDestinationsWithCreateDefaultAndWorkflowBack() = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ready = "Create" in texts && "Library" in texts && "Tools" in texts && "Photo" in texts && "Batch" in texts && "Video" in texts
                }
                ready
            }

            scenario.onActivity { activity ->
                val tabs = collectAllSemanticsNodes(activity).filter {
                    it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
                }
                assertEquals(3, tabs.size)
                assertTrue(tabs[0].config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(clickComposeNodeWithText(activity, "Photo"))
            }

            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Choose photo" in findAllComposeTexts(activity)
                }
                ok
            }

            // Back returns to Create landing
            executeShell("input keyevent 4")
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Photo" in texts && "Batch" in texts && "Video" in texts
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
        } finally {
            scenario.close()
        }
    }

    @Test
    fun libraryAndToolsDestinationsRouteCorrectlyWithoutDeadEnds() = runBlocking {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Library" in findAllComposeTexts(activity)
                }
                ready
            }

            // Library -> Recent Creations & Saved Statuses
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Library"))
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Recent Creations" in texts && "Saved Statuses" in texts
                }
                ok
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Saved Statuses"))
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Connect status folder" in texts || "Folder connected" in texts
                }
                ok
            }

            // Tools -> Smart Crop, Video Trim, Sequence Deck, Privacy-Safe Share (Caption Studio absent)
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Tools"))
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Smart Crop" in texts &&
                        "Video Maker" in texts &&
                        "Sequence Deck" in texts &&
                        "Privacy-Safe Share" in texts &&
                        "Caption Studio" !in texts
                }
                ok
            }

            // Tapping Smart Crop without prepared photo routes to Photo selection
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Smart Crop"))
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = "Choose photo" in findAllComposeTexts(activity)
                }
                ok
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun lightDarkFontScale13OrientationAndReducedMotionWorkInNavigation() = runBlocking {
        executeShell("settings put system font_scale 1.3")
        executeShell("settings put global animator_duration_scale 0.0")
        executeShell("cmd uimode night yes")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Create" in texts && "Library" in texts && "Tools" in texts
                }
                ok
            }

            scenario.onActivity { activity ->
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            waitUntil(5_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    ok = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                        "Create" in findAllComposeTexts(activity)
                }
                ok
            }
        } finally {
            scenario.close()
        }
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
}
