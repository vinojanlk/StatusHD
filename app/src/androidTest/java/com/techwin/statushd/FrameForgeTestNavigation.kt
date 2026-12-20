package com.techwin.statushd

import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import kotlinx.coroutines.delay
import org.junit.Assert.fail

internal object FrameForgeTestNavigation {

    suspend fun navigateToCreatePhoto(scenario: ActivityScenario<MainActivity>, timeoutMs: Long = 10_000L) {
        clickAndWait(scenario, timeoutMs) { activity ->
            val texts = allTexts(activity)
            if ("Choose photo" in texts || "Prepare photo" in texts || "Preparing photo" in texts || "Photo ready" in texts) {
                return@clickAndWait true
            }
            openCreatePhoto(activity)
            false
        }
    }

    suspend fun navigateToCreateVideo(scenario: ActivityScenario<MainActivity>, timeoutMs: Long = 10_000L) {
        clickAndWait(scenario, timeoutMs) { activity ->
            val texts = allTexts(activity)
            if ("Choose video" in texts || "Prepare video" in texts || "Preparing your video" in texts || "Video ready" in texts) {
                return@clickAndWait true
            }
            openCreateVideo(activity)
            false
        }
    }

    suspend fun navigateToLibrarySaved(scenario: ActivityScenario<MainActivity>, timeoutMs: Long = 10_000L) {
        clickAndWait(scenario, timeoutMs) { activity ->
            val texts = allTexts(activity)
            if ("Connect status folder" in texts || "Folder connected" in texts || "Folder access expired" in texts) {
                return@clickAndWait true
            }
            openLibrarySaved(activity)
            false
        }
    }

    suspend fun navigateToLibraryRecent(scenario: ActivityScenario<MainActivity>, timeoutMs: Long = 10_000L) {
        clickAndWait(scenario, timeoutMs) { activity ->
            val texts = allTexts(activity)
            if ("Recent Creations" in texts && "Saved Statuses" in texts && "Connect status folder" !in texts) {
                return@clickAndWait true
            }
            openLibraryRecent(activity)
            false
        }
    }

    private suspend fun clickAndWait(
        scenario: ActivityScenario<MainActivity>,
        timeoutMs: Long,
        action: (ComponentActivity) -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            var done = false
            scenario.onActivity { activity ->
                done = action(activity)
            }
            if (done) return
            delay(100L)
        }
        fail("Navigation action did not complete within ${timeoutMs}ms")
    }

    fun openCreateLanding(activity: ComponentActivity): Boolean {
        return clickByText(activity, "Create")
    }

    fun openCreatePhoto(activity: ComponentActivity): Boolean {
        val texts = allTexts(activity)
        if ("Choose photo" in texts) return true
        if ("Photo" in texts && "Batch" in texts && "Video" in texts) {
            return clickByText(activity, "Photo")
        }
        if ("Choose video" in texts || "Prepare video" in texts || "Preparing your video" in texts || "Video ready" in texts ||
            "Choose multiple photos" in texts || "Batch Preparation" in texts
        ) {
            activity.onBackPressedDispatcher.onBackPressed()
            return false
        }
        clickByText(activity, "Create")
        return false
    }

    fun openCreateBatch(activity: ComponentActivity): Boolean {
        val texts = allTexts(activity)
        if ("Choose multiple photos" in texts) return true
        if ("Photo" in texts && "Batch" in texts && "Video" in texts) {
            return clickByText(activity, "Batch")
        }
        if ("Choose photo" in texts || "Prepare photo" in texts || "Preparing photo" in texts || "Photo ready" in texts ||
            "Choose video" in texts || "Prepare video" in texts || "Preparing your video" in texts || "Video ready" in texts
        ) {
            activity.onBackPressedDispatcher.onBackPressed()
            return false
        }
        clickByText(activity, "Create")
        return false
    }

    fun openCreateVideo(activity: ComponentActivity): Boolean {
        val texts = allTexts(activity)
        if ("Choose video" in texts) return true
        if ("Photo" in texts && "Batch" in texts && "Video" in texts) {
            return clickByText(activity, "Video")
        }
        if ("Choose photo" in texts || "Prepare photo" in texts || "Preparing photo" in texts || "Photo ready" in texts ||
            "Choose multiple photos" in texts || "Batch Preparation" in texts
        ) {
            activity.onBackPressedDispatcher.onBackPressed()
            return false
        }
        clickByText(activity, "Create")
        return false
    }

    fun openLibraryRecent(activity: ComponentActivity): Boolean {
        val texts = allTexts(activity)
        if ("Recent Creations" in texts && "Saved Statuses" in texts) {
            return clickByText(activity, "Recent Creations")
        }
        clickByText(activity, "Library")
        return false
    }

    fun openLibrarySaved(activity: ComponentActivity): Boolean {
        val texts = allTexts(activity)
        if ("Recent Creations" in texts && "Saved Statuses" in texts) {
            return clickByText(activity, "Saved Statuses")
        }
        clickByText(activity, "Library")
        return false
    }

    fun openTools(activity: ComponentActivity): Boolean {
        return clickByText(activity, "Tools")
    }

    private fun allTexts(activity: ComponentActivity): List<String> {
        return collectNodes(activity).flatMap {
            it.config.getOrNull(SemanticsProperties.Text)?.map { t -> t.text }.orEmpty()
        }
    }

    private fun clickByText(activity: ComponentActivity, targetText: String): Boolean {
        val matchingNode = collectNodes(activity).firstOrNull { node ->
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

    private fun collectNodes(activity: ComponentActivity): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        val roots = WindowInspector.getGlobalWindowViews()
        for (root in roots) {
            findComposeRoots(root, result)
        }
        return result
    }

    private fun findComposeRoots(view: View, out: MutableList<SemanticsNode>) {
        if (view is ViewRootForTest) {
            out.addAll(view.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false))
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findComposeRoots(view.getChildAt(i), out)
            }
        }
    }
}
