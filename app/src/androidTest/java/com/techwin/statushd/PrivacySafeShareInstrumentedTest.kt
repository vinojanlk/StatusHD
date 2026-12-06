package com.techwin.statushd

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.core.graphics.ColorUtils
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.techwin.statushd.feature.privacy.PrivacySafeCopyResult
import com.techwin.statushd.feature.privacy.PrivacySafeMediaType
import com.techwin.statushd.feature.privacy.PrivacySafePhotoCopier
import com.techwin.statushd.feature.privacy.PrivacySafeShareCopy
import com.techwin.statushd.feature.privacy.PrivacySafeShareGateway
import com.techwin.statushd.feature.privacy.PrivacySafeSharePolicy
import com.techwin.statushd.feature.privacy.PrivacySafeShareRequest
import com.techwin.statushd.feature.privacy.PrivacySafeShareState
import com.techwin.statushd.feature.privacy.PrivacySafeShareStorage
import com.techwin.statushd.feature.privacy.PrivacySafeShareViewModel
import com.techwin.statushd.feature.privacy.PrivacySafeVideoCopier
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import com.techwin.statushd.storage.AvailableStorageProvider
import com.techwin.statushd.storage.SourceSizeProvider
import com.techwin.statushd.storage.StorageAvailability
import com.techwin.statushd.storage.StoragePreflightTestHooks
import com.techwin.statushd.ui.components.PrivacySafeShareDialog
import com.techwin.statushd.ui.photo.PhotoScreenContent
import com.techwin.statushd.ui.recent.RecentCreationsScreen
import com.techwin.statushd.ui.theme.AppThemeMode
import com.techwin.statushd.ui.theme.StatusHDTheme
import com.techwin.statushd.ui.theme.ThemePreferenceRepository
import com.techwin.statushd.ui.video.VideoScreenContent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PrivacySafeShareInstrumentedTest {

    private lateinit var context: Context
    private lateinit var fixtures: MediaStoreTestFixtures
    private lateinit var recentRepository: RecentCreationsRepository
    private lateinit var themeRepository: ThemePreferenceRepository
    private val trackedVideoUris = mutableSetOf<Uri>()

    private var originalNightMode: String = "no"
    private var originalFontScale: String = "1.0"
    private var originalAnimatorScale: String = "1.0"

    @Before
    fun setUp(): Unit = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        fixtures = MediaStoreTestFixtures(context)
        recentRepository = RecentCreationsRepository.getInstance(context)
        themeRepository = ThemePreferenceRepository(context)

        originalNightMode = readEmulatorNightMode()
        originalFontScale = readSetting("system", "font_scale")
        originalAnimatorScale = readSetting("global", "animator_duration_scale")

        setEmulatorNightMode("no")
        setFontScale("1.0")
        setAnimatorDurationScale("1.0")
        StoragePreflightTestHooks.reset()
        WorkManager.getInstance(context).cancelAllWork().result.get()
        WorkManager.getInstance(context).pruneWork().result.get()
        recentRepository.clearHistory()
        themeRepository.setThemeMode(AppThemeMode.SYSTEM)
        clearPrivacySafeTempDirs()
    }

    @After
    fun tearDown(): Unit = runBlocking {
        try {
            setEmulatorNightMode(originalNightMode)
            setFontScale(originalFontScale)
            setAnimatorDurationScale(originalAnimatorScale)
            executeShell("settings put system user_rotation 0")
            StoragePreflightTestHooks.reset()
            WorkManager.getInstance(context).cancelAllWork().result.get()
            WorkManager.getInstance(context).pruneWork().result.get()
            recentRepository.clearHistory()
            themeRepository.setThemeMode(AppThemeMode.SYSTEM)
            clearPrivacySafeTempDirs()
        } finally {
            trackedVideoUris.forEach { uri ->
                try {
                    context.contentResolver.delete(uri, null, null)
                } catch (_: Exception) {
                }
            }
            trackedVideoUris.clear()
            fixtures.cleanup()
            assertEquals(0, fixtures.countLingeringTestPrefixRows())
        }
    }

    @Test
    fun test01_providerConfiguration_andStrictPathConfinement() {
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_PROVIDERS.toLong())
        )
        val provider = packageInfo.providers?.firstOrNull {
            it.authority == "${context.packageName}.fileprovider"
        }
        assertNotNull("FileProvider must be declared in manifest", provider)
        assertEquals(FileProvider::class.java.name, provider!!.name)
        assertFalse("FileProvider must not be exported", provider.exported)
        assertTrue("FileProvider must support grantUriPermissions", provider.grantUriPermissions)

        // Verify valid file directly inside cacheDir/privacy_safe_share/<uuid>.jpg succeeds
        val validTarget = PrivacySafeShareStorage.createTargetFile(
            cacheDir = context.cacheDir,
            mediaType = PrivacySafeMediaType.PHOTO
        ).apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
        }
        val providerUri = PrivacySafeShareStorage.getShareableFileProviderUri(context, validTarget)
        assertEquals("content", providerUri.scheme)
        assertEquals("${context.packageName}.fileprovider", providerUri.authority)

        // Verify sibling file directly in cacheDir is rejected by BOTH Storage & FileProvider
        val siblingCacheFile = File(context.cacheDir, "${UUID.randomUUID()}.jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        try {
            var storageRejected = false
            try {
                PrivacySafeShareStorage.getShareableFileProviderUri(context, siblingCacheFile)
            } catch (_: IllegalArgumentException) {
                storageRejected = true
            }
            assertTrue("Sibling cache file must be rejected by storage helper", storageRejected)

            var providerRejected = false
            try {
                FileProvider.getUriForFile(context, PrivacySafeShareStorage.authorityFor(context), siblingCacheFile)
            } catch (_: IllegalArgumentException) {
                providerRejected = true
            }
            assertTrue("Sibling cache file must be rejected by FileProvider paths XML", providerRejected)
        } finally {
            siblingCacheFile.delete()
            validTarget.delete()
        }
    }

    @Test
    fun test02_photoPrivacySafeCopy_stripsOptionalMetadataPreservesOrientationAndOriginal(): Unit = runBlocking {
        val preparedPhotoUri = createPreparedPhotoWithMetadata(
            width = 800,
            height = 600,
            orientation = ExifInterface.ORIENTATION_ROTATE_90
        )
        val originalSize = queryFileSize(preparedPhotoUri)
        assertTrue(originalSize > 0L)

        // Confirm metadata exists on prepared input before creating privacy-safe copy
        context.contentResolver.openInputStream(preparedPhotoUri)!!.use { input ->
            val beforeExif = ExifInterface(input)
            assertEquals("TestCameraCorp", beforeExif.getAttribute(ExifInterface.TAG_MAKE))
            assertEquals("TestPhonePro", beforeExif.getAttribute(ExifInterface.TAG_MODEL))
            assertNotNull(beforeExif.latLong)
            assertEquals("PrivateComment", beforeExif.getAttribute(ExifInterface.TAG_USER_COMMENT))
        }

        val request = PrivacySafeSharePolicy.createRequest(
            outputIdentifier = preparedPhotoUri.toString(),
            mediaType = PrivacySafeMediaType.PHOTO,
            outputMode = PhotoQualityMode.SMALLER_FILE.name
        )!!
        assertEquals(80, request.jpegQuality)

        val result = PrivacySafePhotoCopier.createCopy(context, request)
        assertTrue("Photo copy should succeed: $result", result is PrivacySafeCopyResult.Success)
        val success = result as PrivacySafeCopyResult.Success

        assertTrue(PrivacySafeShareStorage.isDirectDescendantInDedicatedDir(context.cacheDir, success.temporaryFile))
        assertTrue(PrivacySafeSharePolicy.isOpaqueTemporaryFileName(success.temporaryFile.name))

        val shareUri = Uri.parse(success.shareUriString)
        assertEquals("content", shareUri.scheme)
        assertEquals(PrivacySafeShareStorage.authorityFor(context), shareUri.authority)

        // Check EXIF/metadata stripped on temporary copy
        context.contentResolver.openInputStream(shareUri)!!.use { input ->
            val afterExif = ExifInterface(input)
            assertNull(afterExif.latLong)
            assertNull(afterExif.getAttribute(ExifInterface.TAG_MAKE))
            assertNull(afterExif.getAttribute(ExifInterface.TAG_MODEL))
            assertNull(afterExif.getAttribute(ExifInterface.TAG_DATETIME))
            assertNull(afterExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
            assertNull(afterExif.getAttribute(ExifInterface.TAG_USER_COMMENT))
            assertNull(afterExif.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION))
            assertNull(afterExif.getAttribute(ExifInterface.TAG_SOFTWARE))
            assertFalse(afterExif.hasThumbnail())
        }

        // Orientation ROTATE_90 baked into pixel geometry (800x600 -> 600x800)
        val decoded = context.contentResolver.openInputStream(shareUri)!!.use { BitmapFactory.decodeStream(it) }
        assertNotNull(decoded)
        try {
            assertEquals(600, decoded!!.width)
            assertEquals(800, decoded.height)
        } finally {
            decoded?.recycle()
        }

        // Original prepared output remains completely unchanged
        assertEquals(originalSize, queryFileSize(preparedPhotoUri))
        context.contentResolver.openInputStream(preparedPhotoUri)!!.use { input ->
            val stillHasExif = ExifInterface(input)
            assertEquals("TestCameraCorp", stillHasExif.getAttribute(ExifInterface.TAG_MAKE))
            assertNotNull(stillHasExif.latLong)
        }
    }

    @Test
    fun test03_videoPrivacySafeCopy_stripsOptionalMetadataAndPlaysBack(): Unit = runBlocking {
        val preparedVideoUri = createSyntheticVideoWithMetadataUri(suffix = "privacy_vid")
        val originalSize = queryFileSize(preparedVideoUri)
        assertTrue(originalSize > 0L)

        // Confirm metadata exists on input before copy
        val beforeRetriever = MediaMetadataRetriever()
        try {
            beforeRetriever.setDataSource(context, preparedVideoUri)
            assertEquals("SecretTripTitle", beforeRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
            assertEquals("SecretAuthor", beforeRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
        } finally {
            try { beforeRetriever.release() } catch (_: Exception) {}
        }

        val request = PrivacySafeSharePolicy.createRequest(
            outputIdentifier = preparedVideoUri.toString(),
            mediaType = PrivacySafeMediaType.VIDEO
        )!!
        val result = PrivacySafeVideoCopier.createCopy(context, request)
        assertTrue("Video copy should succeed: $result", result is PrivacySafeCopyResult.Success)
        val success = result as PrivacySafeCopyResult.Success

        assertTrue(PrivacySafeShareStorage.isDirectDescendantInDedicatedDir(context.cacheDir, success.temporaryFile))
        assertTrue(success.temporaryFile.name.endsWith(".mp4"))

        val shareUri = Uri.parse(success.shareUriString)
        val afterRetriever = MediaMetadataRetriever()
        try {
            afterRetriever.setDataSource(context, shareUri)
            assertEquals("yes", afterRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO))
            assertNull(afterRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
            assertNull(afterRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
            assertNull(afterRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION))
            val durMs = afterRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            assertTrue("Remuxed video must have positive duration", durMs > 0L)
        } finally {
            try { afterRetriever.release() } catch (_: Exception) {}
        }

        // Verify playable via MediaPlayer
        val player = MediaPlayer()
        try {
            player.setDataSource(context, shareUri)
            player.prepare()
            assertTrue(player.videoWidth > 0)
            assertTrue(player.videoHeight > 0)
            assertTrue(player.duration > 0)
        } finally {
            player.release()
        }

        // Original video unchanged
        assertEquals(originalSize, queryFileSize(preparedVideoUri))
        val originalCheck = MediaMetadataRetriever()
        try {
            originalCheck.setDataSource(context, preparedVideoUri)
            assertEquals("SecretTripTitle", originalCheck.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
        } finally {
            try { originalCheck.release() } catch (_: Exception) {}
        }
    }

    @Test
    fun test04_photoSavedAndProofDeck_privacySafeShareFlowAndDirectSharePreserved(): Unit = runBlocking {
        val sourceUri = fixtures.seedAsset("landscape_4000x3000.jpg")
        val launchedIntents = mutableListOf<Intent>()
        lateinit var photoViewModel: PhotoViewModel

        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { activity ->
                val spyContext = object : ContextWrapper(activity) {
                    override fun startActivity(intent: Intent?) {
                        if (intent != null) launchedIntents.add(intent)
                    }
                }
                photoViewModel = ViewModelProvider(activity)[PhotoViewModel::class.java]
                activity.setContent {
                    CompositionLocalProvider(LocalContext provides spyContext) {
                        StatusHDTheme(darkTheme = false) {
                            PhotoScreenContent(
                                viewModel = photoViewModel,
                                paddingValues = PaddingValues(0.dp),
                                onNavigateToBatch = {}
                            )
                        }
                    }
                }
            }

            waitUntil(10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = "Sharper photos, lighter files" in findAllComposeTexts(activity)
                }
                ready
            }

            scenario.onActivity { photoViewModel.selectPhoto(sourceUri) }
            waitUntil(10_000L) { photoViewModel.uiState.value is PhotoUiState.Selected }

            scenario.onActivity { photoViewModel.startProcessing() }
            waitUntil(20_000L) { photoViewModel.uiState.value is PhotoUiState.Saved }
            val savedOutputUri = (photoViewModel.uiState.value as PhotoUiState.Saved).outputUri
            fixtures.trackUri(savedOutputUri)

            waitUntil(10_000L) {
                var ok = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    ok = "Share photo" in texts && "Share privacy-safe copy" in texts
                }
                ok
            }

            // 1. Existing direct share still sends prepared MediaStore output directly
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share photo"))
            }
            waitUntil(5_000L) { launchedIntents.size == 1 }
            val directTarget = IntentCompat.getParcelableExtra(launchedIntents[0], Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals(
                savedOutputUri,
                IntentCompat.getParcelableExtra(directTarget, Intent.EXTRA_STREAM, Uri::class.java)
            )

            // 2. Privacy-safe copy action opens prompt, prepares copy, and launches chooser with FileProvider URI
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share privacy-safe copy"))
            }
            waitUntil(5_000L) {
                var dialogVisible = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    dialogVisible = PrivacySafeShareCopy.TITLE in texts &&
                        PrivacySafeShareCopy.DESCRIPTION in texts &&
                        PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE in texts &&
                        PrivacySafeShareCopy.ACTION_CANCEL in texts
                    assertNoSensitiveTextOrSemantics(activity)
                }
                dialogVisible
            }

            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE))
            }

            waitUntil(15_000L) { launchedIntents.size == 2 }
            val privacyChooser = launchedIntents[1]
            assertEquals(Intent.ACTION_CHOOSER, privacyChooser.action)
            val privacyTarget = IntentCompat.getParcelableExtra(privacyChooser, Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals(Intent.ACTION_SEND, privacyTarget.action)
            assertEquals("image/jpeg", privacyTarget.type)
            val tempUri = IntentCompat.getParcelableExtra(privacyTarget, Intent.EXTRA_STREAM, Uri::class.java)!!
            assertEquals("content", tempUri.scheme)
            assertEquals(PrivacySafeShareStorage.authorityFor(context), tempUri.authority)
            assertTrue(tempUri != savedOutputUri)
            assertTrue((privacyTarget.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertEquals(0, privacyTarget.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(0, privacyTarget.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            assertNull(privacyTarget.`package`)

            // Fresh temporary file remains readable right after chooser launch
            val pfd = context.contentResolver.openFileDescriptor(tempUri, "r")
            assertNotNull(pfd)
            pfd!!.close()

            // 3. Proof Deck also exposes Share privacy-safe copy
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Compare original & prepared"))
            }
            waitUntil(10_000L) {
                var deckReady = false
                scenario.onActivity { activity ->
                    val texts = findAllComposeTexts(activity)
                    deckReady = "Photo Proof Deck" in texts && "Share privacy-safe copy" in texts
                }
                deckReady
            }
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share privacy-safe copy"))
            }
            waitUntil(5_000L) {
                var dialogVisible = false
                scenario.onActivity { activity ->
                    dialogVisible = PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE in findAllComposeTexts(activity)
                }
                dialogVisible
            }
            scenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE))
            }
            waitUntil(15_000L) { launchedIntents.size == 3 }
            val deckTarget = IntentCompat.getParcelableExtra(launchedIntents[2], Intent.EXTRA_INTENT, Intent::class.java)!!
            val deckTempUri = IntentCompat.getParcelableExtra(deckTarget, Intent.EXTRA_STREAM, Uri::class.java)!!
            assertEquals(PrivacySafeShareStorage.authorityFor(context), deckTempUri.authority)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun test05_videoPartSet_andRecentCreations_privacySafeShareFlowAndUnavailableHandling(): Unit = runBlocking {
        val part1Uri = createSyntheticVideoWithMetadataUri(suffix = "part1_vid")
        val photoUri = createPreparedPhotoWithMetadata(width = 400, height = 300, orientation = ExifInterface.ORIENTATION_NORMAL)
        val launchedIntents = mutableListOf<Intent>()

        val scheduler = FakeVideoWorkScheduler()
        val videoViewModel = createTestVideoViewModel(scheduler)
        scheduler.emitSucceeded(listOf(part1Uri.toString()))

        val videoScenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            videoScenario.onActivity { activity ->
                val spyContext = object : ContextWrapper(activity) {
                    override fun startActivity(intent: Intent?) {
                        if (intent != null) launchedIntents.add(intent)
                    }
                }
                activity.setContent {
                    CompositionLocalProvider(LocalContext provides spyContext) {
                        StatusHDTheme(darkTheme = false) {
                            VideoScreenContent(viewModel = videoViewModel, paddingValues = PaddingValues(0.dp))
                        }
                    }
                }
            }

            waitUntil(10_000L) {
                var ready = false
                videoScenario.onActivity { activity ->
                    ready = findNodesWithContentDescription(activity, "Share privacy-safe copy for Part 1").isNotEmpty()
                }
                ready
            }

            videoScenario.onActivity { activity ->
                assertTrue(clickNodeByContentDescription(activity, "Share privacy-safe copy for Part 1"))
            }
            waitUntil(5_000L) {
                var shown = false
                videoScenario.onActivity { activity ->
                    shown = PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE in findAllComposeTexts(activity)
                }
                shown
            }
            videoScenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE))
            }
            waitUntil(30_000L) { launchedIntents.size == 1 }
            val videoTarget = IntentCompat.getParcelableExtra(launchedIntents[0], Intent.EXTRA_INTENT, Intent::class.java)!!
            assertEquals("video/mp4", videoTarget.type)
            val tempVideoUri = IntentCompat.getParcelableExtra(videoTarget, Intent.EXTRA_STREAM, Uri::class.java)!!
            assertEquals(PrivacySafeShareStorage.authorityFor(context), tempVideoUri.authority)
            assertTrue((videoTarget.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertEquals(0, videoTarget.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertNull(videoTarget.`package`)
        } finally {
            videoScenario.close()
        }

        // Now test Recent Creations flow + unavailable file error
        recentRepository.clearHistory()
        recentRepository.record(
            RecentCreation(
                id = RecentCreation.generateId(photoUri.toString()),
                outputUri = photoUri.toString(),
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = PhotoQualityMode.STATUS_HD.name,
                mimeType = "image/jpeg",
                displayName = "StatusHD_test.jpg",
                sizeBytes = queryFileSize(photoUri),
                width = 400,
                height = 300,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = System.currentTimeMillis(),
                availability = RecentCreationAvailability.AVAILABLE
            )
        )
        val countBefore = recentRepository.creations.first().size

        val recentScenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            recentScenario.onActivity { activity ->
                val spyContext = object : ContextWrapper(activity) {
                    override fun startActivity(intent: Intent?) {
                        if (intent != null) launchedIntents.add(intent)
                    }
                }
                activity.setContent {
                    CompositionLocalProvider(LocalContext provides spyContext) {
                        StatusHDTheme(darkTheme = false) {
                            RecentCreationsScreen(onBack = {})
                        }
                    }
                }
            }

            waitUntil(10_000L) {
                var ready = false
                recentScenario.onActivity { activity ->
                    ready = "Share privacy-safe copy" in findAllComposeTexts(activity)
                }
                ready
            }

            recentScenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share privacy-safe copy"))
            }
            waitUntil(5_000L) {
                var shown = false
                recentScenario.onActivity { activity ->
                    shown = PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE in findAllComposeTexts(activity)
                }
                shown
            }
            recentScenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE))
            }
            waitUntil(15_000L) { launchedIntents.size == 2 }
            val recentTarget = IntentCompat.getParcelableExtra(launchedIntents[1], Intent.EXTRA_INTENT, Intent::class.java)!!
            val recentTempUri = IntentCompat.getParcelableExtra(recentTarget, Intent.EXTRA_STREAM, Uri::class.java)!!
            assertEquals(PrivacySafeShareStorage.authorityFor(context), recentTempUri.authority)
            assertEquals(countBefore, recentRepository.creations.first().size)

            // Delete underlying photo and attempt privacy-safe copy -> safe error shown
            context.contentResolver.delete(photoUri, null, null)
            recentScenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, "Share privacy-safe copy"))
            }
            waitUntil(5_000L) {
                var shown = false
                recentScenario.onActivity { activity ->
                    shown = PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE in findAllComposeTexts(activity)
                }
                shown
            }
            recentScenario.onActivity { activity ->
                assertTrue(clickComposeNodeWithText(activity, PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE))
            }
            waitUntil(10_000L) {
                var errorShown = false
                recentScenario.onActivity { activity ->
                    errorShown = PrivacySafeShareCopy.ERROR_UNAVAILABLE in findAllComposeTexts(activity)
                }
                errorShown
            }
        } finally {
            recentScenario.close()
        }
    }

    @Test
    fun test06_cancellationCleanup_staleCleanup_andAccessibilityLayouts(): Unit = runBlocking {
        // 1. Stale vs fresh cleanup
        val dedicatedDir = PrivacySafeShareStorage.resolveDedicatedDirectory(context.cacheDir)
        val now = System.currentTimeMillis()
        val staleFile = File(dedicatedDir, "${UUID.randomUUID()}.jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3))
            setLastModified(now - PrivacySafeSharePolicy.STALE_MAX_AGE_MS - 5_000L)
        }
        val freshFile = File(dedicatedDir, "${UUID.randomUUID()}.mp4").apply {
            writeBytes(byteArrayOf(4, 5, 6))
            setLastModified(now - 60_000L)
        }
        val deleted = PrivacySafeShareStorage.cleanupStaleCopies(context.cacheDir, nowEpochMs = now)
        assertEquals(1, deleted)
        assertFalse(staleFile.exists())
        assertTrue(freshFile.exists())
        freshFile.delete()

        // 2. Cancellation during preparation leaves no partial files
        val started = CompletableDeferred<Unit>()
        val blocker = CompletableDeferred<Unit>()
        val slowGateway = object : PrivacySafeShareGateway {
            override suspend fun createCopy(request: PrivacySafeShareRequest): PrivacySafeCopyResult {
                started.complete(Unit)
                blocker.await()
                return PrivacySafeCopyResult.Unavailable
            }
            override suspend fun cleanupStaleCopies() = Unit
            override fun deleteTemporaryCopy(file: File?) = Unit
        }
        val cancelVm = PrivacySafeShareViewModel(
            application = context.applicationContext as android.app.Application,
            gateway = slowGateway
        )
        val req = PrivacySafeSharePolicy.createRequest(
            outputIdentifier = "content://media/external/images/media/1234",
            mediaType = PrivacySafeMediaType.PHOTO
        )!!
        cancelVm.openPrompt(req)
        cancelVm.startPreparation()
        started.await()
        assertTrue(cancelVm.state.value is PrivacySafeShareState.Preparing)
        cancelVm.cancel()
        assertEquals(PrivacySafeShareState.Canceled, cancelVm.state.value)
        assertEquals(0, dedicatedDir.listFiles()?.size ?: 0)

        // 3. Light/Dark, font_scale 1.3, Landscape & 48dp touch targets on PrivacySafeShareDialog
        for (darkTheme in listOf(false, true)) {
            val scenario = ActivityScenario.launch(ComponentActivity::class.java)
            try {
                var bgArgb = 0
                scenario.onActivity { activity ->
                    val baseConfig = activity.resources.configuration
                    val config = Configuration(baseConfig).apply {
                        fontScale = 1.3f
                        orientation = Configuration.ORIENTATION_LANDSCAPE
                    }
                    activity.setContent {
                        CompositionLocalProvider(
                            LocalConfiguration provides config,
                            LocalDensity provides Density(
                                density = activity.resources.displayMetrics.density,
                                fontScale = 1.3f
                            )
                        ) {
                            StatusHDTheme(darkTheme = darkTheme) {
                                bgArgb = MaterialTheme.colorScheme.background.toArgb()
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background)
                                ) {
                                    PrivacySafeShareDialog(
                                        state = PrivacySafeShareState.Prompt(req),
                                        onPrepareAndShare = {},
                                        onCancel = {},
                                        onDismiss = {}
                                    )
                                }
                            }
                        }
                    }
                }

                waitUntil(5_000L) {
                    var ok = false
                    scenario.onActivity { activity ->
                        val texts = findAllComposeTexts(activity)
                        ok = PrivacySafeShareCopy.TITLE in texts &&
                            PrivacySafeShareCopy.DESCRIPTION in texts &&
                            PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE in texts &&
                            PrivacySafeShareCopy.ACTION_CANCEL in texts
                        if (ok) {
                            assertNoSensitiveTextOrSemantics(activity)
                            val densityPx = activity.resources.displayMetrics.density
                            val minTouchPx = 48f * densityPx - 1f
                            val nodes = collectAllSemanticsNodes(activity)
                            val prepareNode = nodes.firstOrNull {
                                PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE in nodeTexts(it)
                            }
                            val cancelNode = nodes.firstOrNull {
                                PrivacySafeShareCopy.ACTION_CANCEL in nodeTexts(it)
                            }
                            assertNotNull(prepareNode)
                            assertNotNull(cancelNode)
                            assertTrue(prepareNode!!.boundsInWindow.height >= minTouchPx)
                            assertTrue(cancelNode!!.boundsInWindow.height >= minTouchPx)
                        }
                    }
                    ok
                }

                // Check contrast against surface
                scenario.onActivity { activity ->
                    val dialogViews = WindowInspector.getGlobalWindowViews().filter { it.width > 0 && it.height > 0 }
                    assertTrue(dialogViews.isNotEmpty())
                    val targetView = dialogViews.last()
                    val bmp = Bitmap.createBitmap(targetView.width, targetView.height, Bitmap.Config.ARGB_8888)
                    try {
                        targetView.draw(Canvas(bmp))
                        var contrasted = 0
                        for (y in 0 until bmp.height step 8) {
                            for (x in 0 until bmp.width step 8) {
                                if (ColorUtils.calculateContrast(bmp.getPixel(x, y), bgArgb) >= 3.0) {
                                    contrasted++
                                }
                            }
                        }
                        assertTrue("Dialog dark=$darkTheme must render visible contrasted content", contrasted > 40)
                    } finally {
                        bmp.recycle()
                    }
                }
            } finally {
                scenario.close()
            }
        }
    }

    private fun createPreparedPhotoWithMetadata(
        width: Int,
        height: Int,
        orientation: Int
    ): Uri {
        val tempJpg = File(context.cacheDir, "seed_photo_${System.nanoTime()}.jpg")
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            canvas.drawColor(android.graphics.Color.rgb(30, 80, 140))
            val paint = Paint().apply { color = android.graphics.Color.rgb(240, 180, 60) }
            canvas.drawRect(40f, 40f, width / 2f, height / 2f, paint)
            tempJpg.outputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
                out.flush()
            }
        } finally {
            bmp.recycle()
        }

        val exif = ExifInterface(tempJpg.absolutePath)
        exif.setAttribute(ExifInterface.TAG_MAKE, "TestCameraCorp")
        exif.setAttribute(ExifInterface.TAG_MODEL, "TestPhonePro")
        exif.setAttribute(ExifInterface.TAG_DATETIME, "2025:05:10 14:30:00")
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2025:05:10 14:30:00")
        exif.setAttribute(ExifInterface.TAG_USER_COMMENT, "PrivateComment")
        exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, "PrivateDesc")
        exif.setAttribute(ExifInterface.TAG_SOFTWARE, "SecretFirmware 1.0")
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
        exif.setLatLong(37.7749, -122.4194)
        exif.saveAttributes()

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "${fixtures.testRunPrefix}_prepared.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/StatusHD/")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Failed to insert test prepared photo")
        fixtures.trackUri(uri)

        tempJpg.inputStream().use { input ->
            context.contentResolver.openOutputStream(uri)!!.use { out ->
                input.copyTo(out)
                out.flush()
            }
        }
        tempJpg.delete()

        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        return uri
    }

    private fun createSyntheticVideoWithMetadataUri(suffix: String): Uri {
        val rawFile = File(context.cacheDir, "raw_${suffix}_${System.nanoTime()}.mp4")
        val taggedFile = File(context.cacheDir, "tagged_${suffix}_${System.nanoTime()}.mp4")
        try {
            val width = 360
            val height = 640
            val fps = 15
            val totalFrames = 2 * fps
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 600_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()

            val muxer = MediaMuxer(rawFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var trackIndex = -1
            var muxerStarted = false
            val bufferInfo = MediaCodec.BufferInfo()
            val paint = Paint().apply { isAntiAlias = true }
            try {
                fun drain(eos: Boolean) {
                    if (eos) codec.signalEndOfInputStream()
                    while (true) {
                        val idx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                        if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                            if (!eos) break
                        } else if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            if (!muxerStarted) {
                                trackIndex = muxer.addTrack(codec.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        } else if (idx >= 0) {
                            val buf = codec.getOutputBuffer(idx)
                            if (buf != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
                                buf.position(bufferInfo.offset)
                                buf.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, buf, bufferInfo)
                            }
                            codec.releaseOutputBuffer(idx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
                for (frame in 0 until totalFrames) {
                    val canvas = surface.lockCanvas(null)
                    try {
                        canvas.drawColor(android.graphics.Color.rgb(22, 34, 48))
                        paint.color = android.graphics.Color.rgb(64, 210, 140)
                        canvas.drawRect((frame * 5f) % 260f, 200f, ((frame * 5f) % 260f) + 60f, 260f, paint)
                    } finally {
                        surface.unlockCanvasAndPost(canvas)
                    }
                    drain(false)
                }
                drain(true)
            } finally {
                try { codec.stop() } catch (_: Exception) {}
                try { codec.release() } catch (_: Exception) {}
                try { surface.release() } catch (_: Exception) {}
                try { if (muxerStarted) muxer.stop() } catch (_: Exception) {}
                try { muxer.release() } catch (_: Exception) {}
            }

            val session = FFmpegKit.executeWithArguments(
                arrayOf(
                    "-y",
                    "-i", rawFile.absolutePath,
                    "-c", "copy",
                    "-metadata", "title=SecretTripTitle",
                    "-metadata", "artist=SecretAuthor",
                    "-metadata", "comment=SecretComment",
                    "-metadata", "description=SecretDescription",
                    "-metadata", "location=+37.7749-122.4194/",
                    taggedFile.absolutePath
                )
            )
            assertTrue("FFmpeg tagging must succeed", ReturnCode.isSuccess(session.returnCode))

            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "${fixtures.testRunPrefix}_${suffix}.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/StatusHD/")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Failed to insert tagged MP4")
            trackedVideoUris.add(uri)

            taggedFile.inputStream().use { input ->
                context.contentResolver.openOutputStream(uri)!!.use { out ->
                    input.copyTo(out)
                    out.flush()
                }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            return uri
        } finally {
            rawFile.delete()
            taggedFile.delete()
        }
    }

    private fun queryFileSize(uri: Uri): Long {
        return context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
    }

    private fun clearPrivacySafeTempDirs() {
        File(context.cacheDir, PrivacySafeSharePolicy.SUBDIR_NAME).deleteRecursively()
        File(context.cacheDir, PrivacySafeSharePolicy.WORK_SUBDIR_NAME).deleteRecursively()
    }

    private class FakeVideoWorkScheduler : VideoWorkScheduler {
        private val flow = MutableStateFlow<List<WorkInfo>>(emptyList())
        override val workInfosFlow: Flow<List<WorkInfo>> = flow

        override fun enqueueUniqueWork(
            inputUri: Uri,
            durationMs: Long,
            isPortrait: Boolean,
            mode: QualityMode,
            preserveOriginal: Boolean
        ) = Unit

        override fun cancelUniqueWork() = Unit

        fun emitSucceeded(uris: List<String>) {
            flow.value = listOf(
                WorkInfo(
                    id = UUID.randomUUID(),
                    state = WorkInfo.State.SUCCEEDED,
                    tags = emptySet(),
                    outputData = workDataOf("savedUris" to uris.toTypedArray()),
                    progress = workDataOf("progress" to 100)
                )
            )
        }
    }

    private fun createTestVideoViewModel(scheduler: VideoWorkScheduler): VideoViewModel {
        val app = context.applicationContext as android.app.Application
        return VideoViewModel(
            application = app,
            availableStorageProvider = AvailableStorageProvider {
                StorageAvailability(
                    internalCacheAvailableBytes = 800L * 1024L * 1024L,
                    sharedMediaAvailableBytes = 800L * 1024L * 1024L
                )
            },
            sourceSizeProvider = object : SourceSizeProvider {
                override suspend fun querySizeBytes(uriString: String): Long? = 2_000_000L
            },
            workScheduler = scheduler,
            recentCreationsRepository = recentRepository
        )
    }

    private fun assertNoSensitiveTextOrSemantics(activity: Activity) {
        val allStrings = findAllComposeTexts(activity) + findAllContentDescriptions(activity)
        for (value in allStrings) {
            assertFalse("Must not expose content:// URI: $value", value.contains("content://"))
            assertFalse("Must not expose file:// URI: $value", value.contains("file://"))
            assertFalse("Must not expose /storage/ path: $value", value.contains("/storage/"))
            assertFalse("Must not expose /data/ path: $value", value.contains("/data/"))
            assertFalse("Must not expose cache dir path: $value", value.contains("privacy_safe_share"))
            assertFalse("Must not expose original filename: $value", value.contains("StatusHD_"))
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

    private fun readEmulatorNightMode(): String {
        val output = executeShell("cmd uimode night")
        val value = output.substringAfter("Night mode:", "").trim().lowercase()
        return if (value in listOf("yes", "no", "auto")) value else "no"
    }

    private fun setEmulatorNightMode(mode: String) {
        val normalized = if (mode in listOf("yes", "no", "auto")) mode else "no"
        executeShell("cmd uimode night $normalized")
    }

    private fun readSetting(namespace: String, key: String): String {
        val output = executeShell("settings get $namespace $key").trim()
        return if (output.toFloatOrNull() != null) output else "1.0"
    }

    private fun setFontScale(scale: String) {
        val value = scale.toFloatOrNull() ?: 1.0f
        executeShell("settings put system font_scale $value")
    }

    private fun setAnimatorDurationScale(scale: String) {
        val value = scale.toFloatOrNull() ?: 1.0f
        executeShell("settings put global animator_duration_scale $value")
    }

    private fun executeShell(command: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return pfd.use { descriptor ->
            BufferedReader(InputStreamReader(ParcelFileDescriptor.AutoCloseInputStream(descriptor))).use { reader ->
                reader.readText()
            }
        }
    }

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

    private fun findAllContentDescriptions(activity: Activity): List<String> {
        val descriptions = mutableListOf<String>()
        for (node in collectAllSemanticsNodes(activity)) {
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { desc ->
                descriptions.add(desc)
            }
        }
        return descriptions
    }

    private fun findNodesWithContentDescription(
        activity: Activity,
        description: String
    ): List<SemanticsNode> {
        return collectAllSemanticsNodes(activity).filter { node ->
            description in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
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

    private fun clickNodeByContentDescription(activity: Activity, contentDesc: String): Boolean {
        for (node in collectAllSemanticsNodes(activity)) {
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
