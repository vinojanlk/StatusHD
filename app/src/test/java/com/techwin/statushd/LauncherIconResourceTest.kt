package com.techwin.statushd

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LauncherIconResourceTest {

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

    private fun getResDir(): File {
        val root = findProjectRoot()
        return File(root, "app/src/main/res")
    }

    @Test
    fun test1_manifestIconResolves() {
        assertNotEquals(0, R.mipmap.ic_launcher)
        val root = findProjectRoot()
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue("Manifest must declare android:icon", manifest.contains("android:icon=\"@mipmap/ic_launcher\""))
    }

    @Test
    fun test2_manifestRoundIconResolves() {
        assertNotEquals(0, R.mipmap.ic_launcher_round)
        val root = findProjectRoot()
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue("Manifest must declare android:roundIcon", manifest.contains("android:roundIcon=\"@mipmap/ic_launcher_round\""))
    }

    @Test
    fun test3_adaptiveIconXmlParses() {
        val resDir = getResDir()
        val adaptiveFolder = File(resDir, "mipmap-anydpi-v26").takeIf { it.exists() }
            ?: File(resDir, "mipmap-anydpi")
        assertTrue("Adaptive icon folder must exist", adaptiveFolder.exists())

        val launcherXml = File(adaptiveFolder, "ic_launcher.xml").readText()
        val roundXml = File(adaptiveFolder, "ic_launcher_round.xml").readText()

        listOf(launcherXml, roundXml).forEach { xml ->
            assertTrue("Must contain <adaptive-icon>", xml.contains("<adaptive-icon"))
            assertTrue("Must reference background", xml.contains("android:drawable=\"@drawable/ic_launcher_background\""))
            assertTrue("Must reference foreground", xml.contains("android:drawable=\"@drawable/ic_launcher_foreground\""))
            assertTrue("Must reference monochrome", xml.contains("android:drawable=\"@drawable/ic_launcher_monochrome\""))
        }
    }

    @Test
    fun test4_foregroundResourceResolves() {
        assertNotEquals(0, R.drawable.ic_launcher_foreground)
        val resDir = getResDir()
        val foregroundFile = File(resDir, "drawable/ic_launcher_foreground.xml")
        assertTrue("Foreground file must exist", foregroundFile.exists())
        val content = foregroundFile.readText()
        assertTrue("Must be a vector", content.contains("<vector"))
        assertTrue("Must have 108dp viewport", content.contains("android:viewportWidth=\"108\""))
    }

    @Test
    fun test5_backgroundResourceResolves() {
        assertNotEquals(0, R.drawable.ic_launcher_background)
        val resDir = getResDir()
        val backgroundFile = File(resDir, "drawable/ic_launcher_background.xml")
        assertTrue("Background file must exist", backgroundFile.exists())
        val content = backgroundFile.readText()
        assertTrue("Must be a vector", content.contains("<vector"))
        assertTrue("Must contain FrameForge charcoal gradient", content.contains("#FF192126") && content.contains("#FF101418"))
    }

    @Test
    fun test6_monochromeResourceResolves() {
        assertNotEquals(0, R.drawable.ic_launcher_monochrome)
        val resDir = getResDir()
        val monoFile = File(resDir, "drawable/ic_launcher_monochrome.xml")
        assertTrue("Monochrome file must exist", monoFile.exists())
        val content = monoFile.readText()
        assertTrue("Must be a vector", content.contains("<vector"))
        assertFalse("Monochrome must not have gradient", content.contains("<gradient"))
    }

    @Test
    fun test7_noIconResourceContainsBrandText() {
        val resDir = getResDir()
        val iconFiles = listOf(
            File(resDir, "drawable/ic_launcher_background.xml"),
            File(resDir, "drawable/ic_launcher_foreground.xml"),
            File(resDir, "drawable/ic_launcher_monochrome.xml")
        )
        iconFiles.forEach { file ->
            assertTrue("File ${file.name} must exist", file.exists())
            val text = file.readText().lowercase()
            assertFalse("${file.name} must not contain text 'statushd'", text.contains("statushd"))
            assertFalse("${file.name} must not contain text 'frameforge'", text.contains("frameforge"))
        }
    }

    @Test
    fun test8_applicationLabelIsFrameForge() {
        assertNotEquals(0, R.string.app_name)
        val root = findProjectRoot()
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue("Manifest must declare android:label=@string/app_name", manifest.contains("android:label=\"@string/app_name\""))
        val resDir = getResDir()
        val strings = File(resDir, "values/strings.xml").readText()
        assertTrue("strings.xml must define app_name as FrameForge", strings.contains("<string name=\"app_name\">FrameForge</string>"))
    }

    @Test
    fun test9_apkPackagesAllRequiredIconResources() {
        val resDir = getResDir()
        val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
        densities.forEach { density ->
            val folder = File(resDir, "mipmap-$density")
            assertTrue("mipmap-$density folder must exist", folder.exists())
            val launcher = File(folder, "ic_launcher.webp")
            val launcherRound = File(folder, "ic_launcher_round.webp")
            assertTrue("ic_launcher.webp must exist in $density", launcher.exists() && launcher.length() > 0)
            assertTrue("ic_launcher_round.webp must exist in $density", launcherRound.exists() && launcherRound.length() > 0)
        }
    }

    @Test
    fun test10_noOldLauncherArtworkRemainsReferenced() {
        val resDir = getResDir()
        val foregroundFile = File(resDir, "drawable/ic_launcher_foreground.xml")
        val backgroundFile = File(resDir, "drawable/ic_launcher_background.xml")

        val fgContent = foregroundFile.readText()
        val bgContent = backgroundFile.readText()

        // Check for old default Android Studio robot path and green grid
        assertFalse("Must not contain old Android robot path", fgContent.contains("65.3,45.828"))
        assertFalse("Must not contain old green grid color #3DDC84", bgContent.contains("#3DDC84"))
    }
}
