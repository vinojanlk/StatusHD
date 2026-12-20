package com.techwin.statushd

import com.techwin.statushd.ui.components.FlowDeckDestination
import com.techwin.statushd.ui.theme.BgDark
import com.techwin.statushd.ui.theme.BgLight
import com.techwin.statushd.ui.theme.OutlineDark
import com.techwin.statushd.ui.theme.OutlineLight
import com.techwin.statushd.ui.theme.PrimaryCyanDark
import com.techwin.statushd.ui.theme.PrimaryCyanLight
import com.techwin.statushd.ui.theme.SecondaryAmberDark
import com.techwin.statushd.ui.theme.SecondaryAmberLight
import com.techwin.statushd.ui.theme.SurfaceDark
import com.techwin.statushd.ui.theme.SurfaceElevated
import com.techwin.statushd.ui.theme.SurfaceElevatedLight
import com.techwin.statushd.ui.theme.SurfaceLight
import com.techwin.statushd.ui.theme.TextPrimary
import com.techwin.statushd.ui.theme.TextPrimaryLight
import com.techwin.statushd.ui.theme.TextSecondary
import com.techwin.statushd.ui.theme.TextSecondaryLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FrameForgeBrandingTest {

    private fun findProjectRoot(): File {
        var current: File? = File(".").canonicalFile
        while (current != null) {
            if (File(current, "app/src/main/AndroidManifest.xml").exists()) {
                return current
            }
            current = current.parentFile
        }
        return File(".").canonicalFile
    }

    @Test
    fun buildGradlePreservesApplicationIdAndNamespace() {
        val gradle = File(findProjectRoot(), "app/build.gradle.kts").readText()
        assertTrue(gradle.contains("namespace = \"com.techwin.statushd\""))
        assertTrue(gradle.contains("applicationId = \"com.techwin.statushd\""))
    }

    @Test
    fun manifestPreservesFileProviderAndApiGatedMediaPermissions() {
        val manifest = File(findProjectRoot(), "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:label=\"@string/app_name\""))
        assertTrue(manifest.contains("android:authorities=\"\${applicationId}.fileprovider\""))
        assertFalse(manifest.contains("android.permission.INTERNET"))
        assertFalse(manifest.contains("MANAGE_EXTERNAL_STORAGE"))
        assertTrue(manifest.contains("android.permission.READ_MEDIA_IMAGES"))
        assertTrue(manifest.contains("android.permission.READ_MEDIA_VIDEO"))
        assertTrue(manifest.contains("android.permission.READ_MEDIA_VISUAL_USER_SELECTED"))
        assertTrue(manifest.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertTrue(manifest.contains("android:maxSdkVersion=\"32\""))
    }

    @Test
    fun stringsDefineFrameForgeNameAndTagline() {
        val strings = File(findProjectRoot(), "app/src/main/res/values/strings.xml").readText()
        assertTrue(strings.contains("<string name=\"app_name\">FrameForge</string>"))
        assertTrue(strings.contains("<string name=\"brand_tagline\">Prepare. Create. Share.</string>"))
    }

    @Test
    fun splashThemeV31UsesFrameForgeBackgroundAndIcon() {
        val splashTheme = File(findProjectRoot(), "app/src/main/res/values-v31/themes.xml")
        assertTrue("values-v31/themes.xml must exist", splashTheme.exists())
        val content = splashTheme.readText()
        assertTrue(content.contains("android:windowSplashScreenBackground"))
        assertTrue(content.contains("@color/frameforge_splash_bg"))
        assertTrue(content.contains("android:windowSplashScreenAnimatedIcon"))
        assertTrue(content.contains("@drawable/ic_launcher_foreground"))
    }

    @Test
    fun paletteTokensMatchFrameForgeSpecification() {
        assertEquals(0xFF101418UL, BgDark.value shr 32)
        assertEquals(0xFF192126UL, SurfaceDark.value shr 32)
        assertEquals(0xFF222D33UL, SurfaceElevated.value shr 32)
        assertEquals(0xFF55D9E8UL, PrimaryCyanDark.value shr 32)
        assertEquals(0xFFFFBF69UL, SecondaryAmberDark.value shr 32)
        assertEquals(0xFFF4F7F8UL, TextPrimary.value shr 32)
        assertEquals(0xFFAEBFC6UL, TextSecondary.value shr 32)
        assertEquals(0xFF40535BUL, OutlineDark.value shr 32)

        assertEquals(0xFFF5F8F9UL, BgLight.value shr 32)
        assertEquals(0xFFFFFFFFUL, SurfaceLight.value shr 32)
        assertEquals(0xFFE9F1F3UL, SurfaceElevatedLight.value shr 32)
        assertEquals(0xFF087E8BUL, PrimaryCyanLight.value shr 32)
        assertEquals(0xFFA96312UL, SecondaryAmberLight.value shr 32)
        assertEquals(0xFF152329UL, TextPrimaryLight.value shr 32)
        assertEquals(0xFF52646BUL, TextSecondaryLight.value shr 32)
        assertEquals(0xFFA8BCC3UL, OutlineLight.value shr 32)
    }

    @Test
    fun adaptiveAndMonochromeIconsAvoidTextAndUseSafeZone() {
        val resDir = File(findProjectRoot(), "app/src/main/res")
        val fg = File(resDir, "drawable/ic_launcher_foreground.xml").readText()
        val mono = File(resDir, "drawable/ic_launcher_monochrome.xml").readText()
        assertTrue(fg.contains("#FF55D9E8"))
        assertTrue(fg.contains("#FFFFBF69"))
        assertFalse(fg.contains("<text"))
        assertFalse(mono.contains("<text"))
        assertTrue(mono.contains("#FFFFFFFF"))
    }

    @Test
    fun navigationDestinationsRemainUnchangedInStage1() {
        assertEquals(3, FlowDeckDestination.entries.size)
        assertEquals(listOf("Video", "Photo", "Saved"), FlowDeckDestination.entries.map { it.navLabel })
    }
}
