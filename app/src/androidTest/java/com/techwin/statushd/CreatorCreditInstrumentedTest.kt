package com.techwin.statushd

import android.app.Activity
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.techwin.statushd.ui.components.VinojanSignaturePlate
import com.techwin.statushd.ui.theme.StatusHDTheme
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
import java.io.BufferedReader
import java.io.InputStreamReader

@RunWith(AndroidJUnit4::class)
class CreatorCreditInstrumentedTest {

    @Before
    fun setUp() {
        setEmulatorNightMode("no")
        setFontScale("1.0")
        setUserRotation(0)
        setAnimatorDurationScale(1.0f)
        SystemClock.sleep(200)
    }

    @After
    fun tearDown() {
        setEmulatorNightMode("no")
        setFontScale("1.0")
        setUserRotation(0)
        setAnimatorDurationScale(1.0f)
        SystemClock.sleep(200)
    }

    @Test
    fun test1_aboutDisplaysDesignedAndBuiltBy() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        found = "DESIGNED & BUILT BY" in findAllComposeTexts(activity)
                    }
                    found
                }
                scenario.onActivity { activity ->
                    assertTrue(
                        "About sheet must display 'DESIGNED & BUILT BY'",
                        "DESIGNED & BUILT BY" in findAllComposeTexts(activity),
                    )
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test2_aboutDisplaysVinojan() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        found = "VINOJAN" in findAllComposeTexts(activity)
                    }
                    found
                }
                scenario.onActivity { activity ->
                    assertTrue(
                        "About sheet must display 'VINOJAN'",
                        "VINOJAN" in findAllComposeTexts(activity),
                    )
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test3_androidKotlinAndJetpackComposeAreVisible() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        found = "Android" in texts && "Kotlin" in texts && "Jetpack Compose" in texts
                    }
                    found
                }
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("About sheet must display 'Android'", "Android" in texts)
                    assertTrue("About sheet must display 'Kotlin'", "Kotlin" in texts)
                    assertTrue("About sheet must display 'Jetpack Compose'", "Jetpack Compose" in texts)
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test4_independentStudentProjectIsVisible() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        found = "Independent student project" in findAllComposeTexts(activity)
                    }
                    found
                }
                scenario.onActivity { activity ->
                    assertTrue(
                        "About sheet must display 'Independent student project'",
                        "Independent student project" in findAllComposeTexts(activity),
                    )
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test5_accessibilityExposesFullVinojanImmediately() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        val mergedNodes = collectAllSemanticsNodes(activity, mergingEnabled = true)
                        val expectedDesc =
                            "Designed and built by Vinojan. Android, Kotlin, and Jetpack Compose. Independent student project."
                        found = mergedNodes.any { node ->
                            val desc = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                            expectedDesc in desc
                        }
                    }
                    found
                }
                scenario.onActivity { activity ->
                    val mergedNodes = collectAllSemanticsNodes(activity, mergingEnabled = true)
                    val expectedDesc =
                        "Designed and built by Vinojan. Android, Kotlin, and Jetpack Compose. Independent student project."
                    val matching = mergedNodes.filter { node ->
                        val desc = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                        expectedDesc in desc
                    }
                    assertEquals("Must expose exactly one merged semantic group", 1, matching.size)
                    val node = matching.first()
                    val desc = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: ""
                    assertTrue("Semantic description must contain 'Vinojan'", desc.contains("Vinojan"))
                    val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                    assertTrue("Merged node texts must contain 'VINOJAN'", "VINOJAN" in texts)
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test6_noPartialNameSemanticsExistDuringReveal() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                scenario.onActivity { activity ->
                    val unmergedNodes = collectAllSemanticsNodes(activity, mergingEnabled = false)
                    val partials = listOf("V", "VI", "VIN", "VINO", "VINOJ", "VINOJA")
                    for (node in unmergedNodes) {
                        val nodeTexts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                        for (text in nodeTexts) {
                            assertFalse(
                                "No partial spelling semantics of Vinojan should exist: found '$text'",
                                text.trim().uppercase() in partials,
                            )
                        }
                    }
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test7_sparkleIsDecorative() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        found = "VINOJAN" in findAllComposeTexts(activity)
                    }
                    found
                }
                scenario.onActivity { activity ->
                    val mergedNodes = collectAllSemanticsNodes(activity, mergingEnabled = true)
                    val iconNodes = mergedNodes.filter { node ->
                        val desc = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                        val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                        desc.any { it.contains("AutoAwesome", ignoreCase = true) || it.contains("Sparkle", ignoreCase = true) } ||
                            texts.any { it.contains("AutoAwesome", ignoreCase = true) || it.contains("Sparkle", ignoreCase = true) }
                    }
                    assertTrue("Decorative sparkle must not expose separate accessibility node", iconNodes.isEmpty())
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test8_technologyChipsAreNotSeparateControls() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        found = "Android" in texts && "Kotlin" in texts && "Jetpack Compose" in texts
                    }
                    found
                }
                scenario.onActivity { activity ->
                    val unmergedNodes = collectAllSemanticsNodes(activity, mergingEnabled = false)
                    val chipNodes = unmergedNodes.filter { node ->
                        val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                        texts.any { it == "Android" || it == "Kotlin" || it == "Jetpack Compose" }
                    }
                    for (node in chipNodes) {
                        assertFalse("Chip node must not have click action", node.config.contains(SemanticsActions.OnClick))
                        assertFalse("Chip node must not have Role", node.config.contains(SemanticsProperties.Role))
                    }
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test9_animationRunsOncePerAboutOpening() {
        runBlocking {
            var runCount = 0
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                scenario.onActivity { activity ->
                    activity.setContent {
                        StatusHDTheme {
                            VinojanSignaturePlate(
                                onAnimationStart = { runCount++ },
                            )
                        }
                    }
                }
                waitUntil(10_000L) {
                    runCount >= 1
                }
                assertEquals("Animation must run exactly once on opening", 1, runCount)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test10_ordinaryRecompositionDoesNotRestartReveal() {
        runBlocking {
            var runCount = 0
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                val recomposeTrigger = mutableStateOf(0)
                scenario.onActivity { activity ->
                    activity.setContent {
                        StatusHDTheme {
                            val count = recomposeTrigger.value
                            Column {
                                Text("Recomposition step: $count")
                                VinojanSignaturePlate(
                                    onAnimationStart = { runCount++ },
                                )
                            }
                        }
                    }
                }
                waitUntil(10_000L) {
                    runCount >= 1
                }
                assertEquals(1, runCount)

                scenario.onActivity {
                    recomposeTrigger.value = 1
                }
                delay(100L)
                scenario.onActivity {
                    recomposeTrigger.value = 2
                }
                delay(300L)
                assertEquals(
                    "Ordinary recomposition must not restart animation",
                    1,
                    runCount,
                )
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test11_closingAndReopeningAboutRestartsRevealOnce() {
        runBlocking {
            var runCount = 0
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                val showPlate = mutableStateOf(true)
                scenario.onActivity { activity ->
                    activity.setContent {
                        StatusHDTheme {
                            if (showPlate.value) {
                                VinojanSignaturePlate(
                                    onAnimationStart = { runCount++ },
                                )
                            }
                        }
                    }
                }
                waitUntil(10_000L) {
                    runCount >= 1
                }
                assertEquals(1, runCount)

                scenario.onActivity {
                    showPlate.value = false
                }
                delay(200L)

                scenario.onActivity {
                    showPlate.value = true
                }
                waitUntil(10_000L) {
                    runCount >= 2
                }
                assertEquals(
                    "Reopening must restart reveal once (count = 2)",
                    2,
                    runCount,
                )
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test12_animatorScaleZeroShowsCompletedStaticPlate() {
        runBlocking {
            setAnimatorDurationScale(0.0f)
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        found = "VINOJAN" in findAllComposeTexts(activity)
                    }
                    found
                }
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("DESIGNED & BUILT BY visible in reduced motion", "DESIGNED & BUILT BY" in texts)
                    assertTrue("VINOJAN visible in reduced motion", "VINOJAN" in texts)
                    assertTrue("Android visible in reduced motion", "Android" in texts)
                    assertTrue("Kotlin visible in reduced motion", "Kotlin" in texts)
                    assertTrue("Jetpack Compose visible in reduced motion", "Jetpack Compose" in texts)
                    assertTrue("Independent student project visible in reduced motion", "Independent student project" in texts)
                }
                dismissAboutSheet(scenario)
            } finally {
                setAnimatorDurationScale(1.0f)
                scenario.close()
            }
        }
    }

    @Test
    fun test13_lightModeSignatureIsReadable() {
        runBlocking {
            setEmulatorNightMode("no")
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var ready = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        val bounds = findUnmergedTextBoundsInWindow(activity, "VINOJAN")
                        ready = "About FrameForge" in texts && "VINOJAN" in texts && bounds != null && bounds.width() > 0
                    }
                    ready
                }
                delay(200L)
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("About FrameForge title present in Light mode", "About FrameForge" in texts)
                    assertTrue("DESIGNED & BUILT BY present in Light mode", "DESIGNED & BUILT BY" in texts)
                    assertTrue("VINOJAN present in Light mode", "VINOJAN" in texts)
                    assertTrue("Independent student project present in Light mode", "Independent student project" in texts)

                    val vinojanBounds = findUnmergedTextBoundsInWindow(activity, "VINOJAN")
                    assertNotNull("VINOJAN bounds must be valid in Light mode", vinojanBounds)
                    assertTrue("VINOJAN width must be positive in Light mode", vinojanBounds!!.width() > 0)
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test14_darkModeSignatureIsReadable() {
        runBlocking {
            setEmulatorNightMode("yes")
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var ready = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        val bounds = findUnmergedTextBoundsInWindow(activity, "VINOJAN")
                        ready = "About FrameForge" in texts && "VINOJAN" in texts && bounds != null && bounds.width() > 0
                    }
                    ready
                }
                delay(200L)
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("About FrameForge title present in Dark mode", "About FrameForge" in texts)
                    assertTrue("DESIGNED & BUILT BY present in Dark mode", "DESIGNED & BUILT BY" in texts)
                    assertTrue("VINOJAN present in Dark mode", "VINOJAN" in texts)
                    assertTrue("Independent student project present in Dark mode", "Independent student project" in texts)

                    val vinojanBounds = findUnmergedTextBoundsInWindow(activity, "VINOJAN")
                    assertNotNull("VINOJAN bounds must be valid in Dark mode", vinojanBounds)
                    assertTrue("VINOJAN width must be positive in Dark mode", vinojanBounds!!.width() > 0)
                }
                dismissAboutSheet(scenario)
            } finally {
                setEmulatorNightMode("no")
                scenario.close()
            }
        }
    }

    @Test
    fun test15_fontScale1_3DoesNotClip() {
        runBlocking {
            setFontScale("1.3")
            delay(300L)
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var ready = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        ready = "About FrameForge" in texts && "VINOJAN" in texts
                    }
                    ready
                }
                delay(200L)
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertTrue("DESIGNED & BUILT BY displayed at font scale 1.3", "DESIGNED & BUILT BY" in texts)
                    assertTrue("VINOJAN displayed at font scale 1.3", "VINOJAN" in texts)
                    assertTrue("Android displayed at font scale 1.3", "Android" in texts)
                    assertTrue("Kotlin displayed at font scale 1.3", "Kotlin" in texts)
                    assertTrue("Jetpack Compose displayed at font scale 1.3", "Jetpack Compose" in texts)
                    assertTrue("Independent student project displayed at font scale 1.3", "Independent student project" in texts)

                    val overlineBounds = findUnmergedTextBoundsInWindow(activity, "DESIGNED & BUILT BY")
                    val vinojanBounds = findUnmergedTextBoundsInWindow(activity, "VINOJAN")
                    val androidBounds = findUnmergedTextBoundsInWindow(activity, "Android")
                    val projectBounds = findUnmergedTextBoundsInWindow(activity, "Independent student project")

                    assertNotNull(overlineBounds)
                    assertNotNull(vinojanBounds)
                    assertNotNull(androidBounds)
                    assertNotNull(projectBounds)

                    assertTrue(
                        "Overline bottom (${overlineBounds!!.bottom}) <= Vinojan top (${vinojanBounds!!.top})",
                        overlineBounds.bottom <= vinojanBounds.top,
                    )
                    assertTrue(
                        "Vinojan bottom (${vinojanBounds.bottom}) <= Android chip top (${androidBounds!!.top})",
                        vinojanBounds.bottom <= androidBounds.top,
                    )
                    assertTrue(
                        "Android chip bottom (${androidBounds.bottom}) <= Project text top (${projectBounds!!.top})",
                        androidBounds.bottom <= projectBounds.top,
                    )
                }
                dismissAboutSheet(scenario)
            } finally {
                setFontScale("1.0")
                delay(300L)
                scenario.close()
            }
        }
    }

    @Test
    fun test16_portraitLayoutRemainsScrollable() {
        runBlocking {
            setUserRotation(0)
            setFontScale("1.0")
            delay(300L)
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var ready = false
                    scenario.onActivity { activity ->
                        ready = "VINOJAN" in findAllComposeTexts(activity)
                    }
                    ready
                }
                delay(200L)
                scenario.onActivity { activity ->
                    val hasScrollable = collectAllSemanticsNodes(activity, mergingEnabled = true).any { node ->
                        node.config.contains(SemanticsProperties.VerticalScrollAxisRange) ||
                            node.config.contains(SemanticsActions.ScrollBy)
                    }
                    assertTrue("About sheet content must remain scrollable in portrait", hasScrollable)
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test17_landscapeLayoutRemainsScrollable() {
        runBlocking {
            setUserRotation(1)
            delay(600L)
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var ready = false
                    scenario.onActivity { activity ->
                        ready = "About FrameForge" in findAllComposeTexts(activity) &&
                            "VINOJAN" in findAllComposeTexts(activity)
                    }
                    ready
                }
                delay(200L)
                scenario.onActivity { activity ->
                    val hasScrollable = collectAllSemanticsNodes(activity, mergingEnabled = true).any { node ->
                        node.config.contains(SemanticsProperties.VerticalScrollAxisRange) ||
                            node.config.contains(SemanticsActions.ScrollBy)
                    }
                    assertTrue("About sheet must be scrollable in landscape", hasScrollable)
                }
                dismissAboutSheet(scenario)
            } finally {
                setUserRotation(0)
                delay(500L)
                scenario.close()
            }
        }
    }

    @Test
    fun test18_creatorCreditIsAbsentFromVideo() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var ready = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        ready = "Choose video" in texts || "StatusHD" in texts
                    }
                    ready
                }
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertFalse("DESIGNED & BUILT BY must be absent from Video screen", "DESIGNED & BUILT BY" in texts)
                    assertFalse("VINOJAN must be absent from Video screen", "VINOJAN" in texts)
                    assertFalse(
                        "Independent student project must be absent from Video screen",
                        "Independent student project" in texts,
                    )
                    assertFalse("Old creator credit must be absent from Video screen", "Crafted by Vinojan" in texts)
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test19_creatorCreditIsAbsentFromPhoto() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                clickTabAndWaitForText(scenario, "Photo", "Choose photo")
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertFalse("DESIGNED & BUILT BY must be absent from Photo screen", "DESIGNED & BUILT BY" in texts)
                    assertFalse("VINOJAN must be absent from Photo screen", "VINOJAN" in texts)
                    assertFalse(
                        "Independent student project must be absent from Photo screen",
                        "Independent student project" in texts,
                    )
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test20_creatorCreditIsAbsentFromSaved() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                clickTabAndWaitForText(scenario, "Saved", "Saved")
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertFalse("DESIGNED & BUILT BY must be absent from Saved screen", "DESIGNED & BUILT BY" in texts)
                    assertFalse("VINOJAN must be absent from Saved screen", "VINOJAN" in texts)
                    assertFalse(
                        "Independent student project must be absent from Saved screen",
                        "Independent student project" in texts,
                    )
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test21_oldVideoFooterIsAbsent() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                waitUntil(10_000L) {
                    var ready = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        ready = "Choose video" in texts || "StatusHD" in texts
                    }
                    ready
                }
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    assertFalse(
                        "Old video footer 'Final upload quality is controlled by the receiving platform.' must be absent",
                        "Final upload quality is controlled by the receiving platform." in texts,
                    )
                }
            } finally {
                scenario.close()
            }
        }
    }

    @Test
    fun test22_aboutCompressionDisclaimerRemains() {
        runBlocking {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                openAboutSheet(scenario)
                waitUntil(10_000L) {
                    var found = false
                    scenario.onActivity { activity ->
                        found = "Messaging platforms may apply additional compression." in findAllComposeTexts(activity)
                    }
                    found
                }
                scenario.onActivity { activity ->
                    assertTrue(
                        "About sheet must retain 'Messaging platforms may apply additional compression.'",
                        "Messaging platforms may apply additional compression." in findAllComposeTexts(activity),
                    )
                }
                dismissAboutSheet(scenario)
            } finally {
                scenario.close()
            }
        }
    }

    private suspend fun openAboutSheet(scenario: ActivityScenario<MainActivity>) {
        waitUntil(10_000L) {
            var opened = false
            scenario.onActivity { activity ->
                if ("About FrameForge" in findAllComposeTexts(activity)) {
                    opened = true
                } else {
                    clickComposeNodeByContentDescription(activity, "About")
                }
            }
            opened
        }
    }

    private suspend fun dismissAboutSheet(scenario: ActivityScenario<MainActivity>) {
        executeShell("input keyevent 4")
        waitUntil(10_000L) {
            var dismissed = false
            scenario.onActivity { activity ->
                dismissed = "About FrameForge" !in findAllComposeTexts(activity)
            }
            dismissed
        }
    }

    private suspend fun clickTabAndWaitForText(
        scenario: ActivityScenario<MainActivity>,
        tabLabel: String,
        expectedText: String,
    ) {
        waitUntil(10_000L) {
            var done = false
            scenario.onActivity { activity ->
                val texts = findAllComposeTexts(activity)
                if (expectedText in texts) {
                    done = true
                } else {
                    clickComposeNodeWithText(activity, tabLabel)
                }
            }
            done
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

    private fun setEmulatorNightMode(mode: String) {
        val normalized = when (mode) {
            "yes", "no", "auto" -> mode
            else -> "no"
        }
        executeShell("cmd uimode night $normalized")
    }

    private fun setFontScale(scale: String) {
        val value = scale.toFloatOrNull() ?: 1.0f
        executeShell("settings put system font_scale $value")
    }

    private fun setAnimatorDurationScale(scale: Float) {
        executeShell("settings put global animator_duration_scale $scale")
    }

    private fun setUserRotation(rotation: Int) {
        if (rotation == 0) {
            executeShell("cmd window user-rotation lock 0")
        } else {
            executeShell("cmd window user-rotation lock $rotation")
        }
    }

    private fun executeShell(command: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return pfd.use { descriptor ->
            BufferedReader(InputStreamReader(android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor))).use { reader ->
                reader.readText()
            }
        }
    }

    private fun collectAllSemanticsNodes(
        activity: Activity,
        mergingEnabled: Boolean = true,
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
        for (node in collectAllSemanticsNodes(activity, mergingEnabled = true)) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { annotated ->
                texts.add(annotated.text)
            }
        }
        return texts
    }

    private fun findUnmergedTextBoundsInWindow(activity: Activity, label: String): Rect? {
        for (node in collectAllSemanticsNodes(activity, mergingEnabled = false)) {
            val nodeTexts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
            if (nodeTexts.any { it == label || it.contains(label) }) {
                val rect = node.boundsInWindow
                return Rect(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt())
            }
        }
        return null
    }

    private fun clickComposeNodeWithText(activity: Activity, label: String): Boolean {
        for (node in collectAllSemanticsNodes(activity, mergingEnabled = true)) {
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

    private fun clickComposeNodeByContentDescription(activity: Activity, contentDesc: String): Boolean {
        for (node in collectAllSemanticsNodes(activity, mergingEnabled = true)) {
            val descriptions = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            if (contentDesc in descriptions) {
                val onClick = node.config.getOrNull(SemanticsActions.OnClick)
                if (onClick != null && onClick.action?.invoke() == true) {
                    return true
                }
            }
        }
        return false
    }
}
