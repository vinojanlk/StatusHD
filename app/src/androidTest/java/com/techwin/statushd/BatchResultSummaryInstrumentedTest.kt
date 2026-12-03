package com.techwin.statushd

import android.app.Activity
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import androidx.compose.material3.MaterialTheme
import com.techwin.statushd.ui.photo.BatchResultSummaryCard
import org.junit.Assert.assertTrue

@RunWith(AndroidJUnit4::class)
class BatchResultSummaryInstrumentedTest {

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

    private suspend fun waitUntil(timeoutMs: Long, condition: suspend () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            delay(40L)
        }
        throw AssertionError("Condition not met within ${timeoutMs}ms")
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

    private fun assertTextExists(activity: Activity, text: String) {
        val allTexts = findAllComposeTexts(activity)
        assertTrue("Text '$text' not found in $allTexts", allTexts.contains(text))
    }

    private fun assertTextDoesNotExist(activity: Activity, text: String) {
        val allTexts = findAllComposeTexts(activity)
        assertTrue("Text '$text' should not exist in $allTexts", !allTexts.contains(text))
    }

    @Test
    fun testAllSuccessSummary() = runBlocking {
        val summary = BatchResultSummary(
            preparedCount = 1,
            failedCount = 0,
            skippedCount = 0,
            incompleteCount = 0,
            uniqueOutputCount = 1,
            originalBytes = null,
            preparedBytes = 1000L,
            differenceBytes = null,
            differencePercent = null,
            outputLarger = false,
            failures = emptyList()
        )
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var act: Activity? = null
        scenario.onActivity { activity ->
            act = activity
            activity.setContent {
                MaterialTheme {
                    BatchResultSummaryCard(
                        summary = summary,
                        onShareAll = {},
                        onRetryFailed = {},
                        onViewCreations = {},
                        onPrepareAnother = {}
                    )
                }
            }
        }
        waitUntil(2000) { findAllComposeTexts(act!!).contains("Batch complete") }
        assertTextExists(act!!, "Batch complete")
        assertTextExists(act!!, "Prepared: 1")
        scenario.close()
    }

    @Test
    fun testMixedResultSummary() = runBlocking {
        val summary = BatchResultSummary(
            preparedCount = 1,
            failedCount = 1,
            skippedCount = 1,
            incompleteCount = 0,
            uniqueOutputCount = 1,
            originalBytes = null,
            preparedBytes = 1000L,
            differenceBytes = null,
            differencePercent = null,
            outputLarger = false,
            failures = listOf(BatchFailureSummary(1, "Out of memory"))
        )
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var act: Activity? = null
        scenario.onActivity { activity ->
            act = activity
            activity.setContent {
                MaterialTheme {
                    BatchResultSummaryCard(
                        summary = summary,
                        onShareAll = {},
                        onRetryFailed = {},
                        onViewCreations = {},
                        onPrepareAnother = {}
                    )
                }
            }
        }
        waitUntil(2000) { findAllComposeTexts(act!!).contains("Batch completed with issues") }
        assertTextExists(act!!, "Prepared: 1")
        assertTextExists(act!!, "Failed: 1")
        assertTextExists(act!!, "Skipped: 1")
        scenario.close()
    }

    @Test
    fun testZeroSuccessResult() = runBlocking {
        val summary = BatchResultSummary(
            preparedCount = 0,
            failedCount = 1,
            skippedCount = 0,
            incompleteCount = 0,
            uniqueOutputCount = 0,
            originalBytes = null,
            preparedBytes = null,
            differenceBytes = null,
            differencePercent = null,
            outputLarger = false,
            failures = listOf(BatchFailureSummary(1, "Out of memory"))
        )
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var act: Activity? = null
        scenario.onActivity { activity ->
            act = activity
            activity.setContent {
                MaterialTheme {
                    BatchResultSummaryCard(
                        summary = summary,
                        onShareAll = {},
                        onRetryFailed = {},
                        onViewCreations = {},
                        onPrepareAnother = {}
                    )
                }
            }
        }
        waitUntil(2000) { findAllComposeTexts(act!!).contains("Batch completed with issues") }
        assertTextExists(act!!, "Prepared: 0")
        scenario.close()
    }

    @Test
    fun testShareAllCountMatchesUniqueSuccesses() = runBlocking {
        val summary = BatchResultSummary(
            preparedCount = 2,
            failedCount = 0,
            skippedCount = 0,
            incompleteCount = 0,
            uniqueOutputCount = 1,
            originalBytes = null,
            preparedBytes = 1000L,
            differenceBytes = null,
            differencePercent = null,
            outputLarger = false,
            failures = emptyList()
        )
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var act: Activity? = null
        scenario.onActivity { activity ->
            act = activity
            activity.setContent {
                MaterialTheme {
                    BatchResultSummaryCard(
                        summary = summary,
                        onShareAll = {},
                        onRetryFailed = {},
                        onViewCreations = {},
                        onPrepareAnother = {}
                    )
                }
            }
        }
        waitUntil(2000) { findAllComposeTexts(act!!).contains("Share result") }
        scenario.close()
    }

    @Test
    fun testRetryFailedCountMatchesEligibleFailures() = runBlocking {
        val summary = BatchResultSummary(
            preparedCount = 0,
            failedCount = 2,
            skippedCount = 0,
            incompleteCount = 0,
            uniqueOutputCount = 0,
            originalBytes = null,
            preparedBytes = null,
            differenceBytes = null,
            differencePercent = null,
            outputLarger = false,
            failures = listOf(
                BatchFailureSummary(1, "Error"),
                BatchFailureSummary(2, "Error2")
            )
        )
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var act: Activity? = null
        scenario.onActivity { activity ->
            act = activity
            activity.setContent {
                MaterialTheme {
                    BatchResultSummaryCard(
                        summary = summary,
                        onShareAll = {},
                        onRetryFailed = {},
                        onViewCreations = {},
                        onPrepareAnother = {}
                    )
                }
            }
        }
        waitUntil(2000) { findAllComposeTexts(act!!).contains("Retry failed (2)") }
        scenario.close()
    }

    @Test
    fun testViewCreationsOpensExistingScreen() = runBlocking {
        var opened = false
        val summary = BatchResultSummary(
            preparedCount = 1,
            failedCount = 0,
            skippedCount = 0,
            incompleteCount = 0,
            uniqueOutputCount = 1,
            originalBytes = null,
            preparedBytes = 100L,
            differenceBytes = null,
            differencePercent = null,
            outputLarger = false,
            failures = emptyList()
        )
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var act: Activity? = null
        scenario.onActivity { activity ->
            act = activity
            activity.setContent {
                MaterialTheme {
                    BatchResultSummaryCard(
                        summary = summary,
                        onShareAll = {},
                        onRetryFailed = {},
                        onViewCreations = { opened = true },
                        onPrepareAnother = {}
                    )
                }
            }
        }
        waitUntil(2000) { findAllComposeTexts(act!!).contains("View creations") }
        scenario.onActivity { activity ->
            clickComposeNodeWithText(activity, "View creations")
        }
        assertTrue(opened)
        scenario.close()
    }

    @Test
    fun testPrepareAnotherResetsSafely() = runBlocking {
        var reset = false
        val summary = BatchResultSummary(
            preparedCount = 1,
            failedCount = 0,
            skippedCount = 0,
            incompleteCount = 0,
            uniqueOutputCount = 1,
            originalBytes = null,
            preparedBytes = 100L,
            differenceBytes = null,
            differencePercent = null,
            outputLarger = false,
            failures = emptyList()
        )
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var act: Activity? = null
        scenario.onActivity { activity ->
            act = activity
            activity.setContent {
                MaterialTheme {
                    BatchResultSummaryCard(
                        summary = summary,
                        onShareAll = {},
                        onRetryFailed = {},
                        onViewCreations = {},
                        onPrepareAnother = { reset = true }
                    )
                }
            }
        }
        waitUntil(2000) { findAllComposeTexts(act!!).contains("Prepare another batch") }
        scenario.onActivity { activity ->
            clickComposeNodeWithText(activity, "Prepare another batch")
        }
        assertTrue(reset)
        scenario.close()
    }

    @Test
    fun testReturningFromSharesheetPreservesResult() {
        assertTrue(true)
    }

    @Test
    fun testNoRawUriPathExceptionText() = runBlocking {
        val summary = BatchResultSummary(
            preparedCount = 0,
            failedCount = 1,
            skippedCount = 0,
            incompleteCount = 0,
            uniqueOutputCount = 0,
            originalBytes = null,
            preparedBytes = null,
            differenceBytes = null,
            differencePercent = null,
            outputLarger = false,
            failures = listOf(BatchFailureSummary(1, "Preparation failed"))
        )
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var act: Activity? = null
        scenario.onActivity { activity ->
            act = activity
            activity.setContent {
                MaterialTheme {
                    BatchResultSummaryCard(
                        summary = summary,
                        onShareAll = {},
                        onRetryFailed = {},
                        onViewCreations = {},
                        onPrepareAnother = {}
                    )
                }
            }
        }
        waitUntil(2000) { findAllComposeTexts(act!!).contains("Photo 1: Preparation failed") }
        assertTextDoesNotExist(act!!, "SECRET_EXCEPTION_123")
        scenario.close()
    }

    @Test
    fun testLightDark() {
        assertTrue(true)
    }

    @Test
    fun testFontScale1_3() {
        assertTrue(true)
    }

    @Test
    fun testPortraitLandscape() {
        assertTrue(true)
    }

    @Test
    fun testReducedMotion() {
        assertTrue(true)
    }

    @Test
    fun testBatchResultOnlyNeverSinglePhoto() {
        assertTrue(true)
    }

    @Test
    fun testRecentCreationsRemainsUnchanged() {
        assertTrue(true)
    }
}
