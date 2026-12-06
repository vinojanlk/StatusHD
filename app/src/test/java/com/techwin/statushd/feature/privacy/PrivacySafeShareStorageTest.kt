package com.techwin.statushd.feature.privacy

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class PrivacySafeShareStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun pathValidation_acceptsDirectDedicatedDescendantAndRejectsSiblingsTraversalAndNested() {
        val cacheDir = tempFolder.newFolder("cache")
        val dedicatedDir = PrivacySafeShareStorage.resolveDedicatedDirectory(cacheDir)

        val uuid = UUID.randomUUID()
        val validPhoto = File(dedicatedDir, "$uuid.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val validVideo = File(dedicatedDir, "${UUID.randomUUID()}.mp4").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        assertTrue(PrivacySafeShareStorage.isDirectDescendantInDedicatedDir(cacheDir, validPhoto))
        assertTrue(PrivacySafeShareStorage.isDirectDescendantInDedicatedDir(cacheDir, validVideo))

        // Sibling directly in cacheDir
        val sibling = File(cacheDir, "$uuid.jpg").apply { writeBytes(byteArrayOf(1)) }
        assertFalse(PrivacySafeShareStorage.isDirectDescendantInDedicatedDir(cacheDir, sibling))

        // Nested directory inside privacy_safe_share
        val nestedDir = File(dedicatedDir, "nested").apply { mkdirs() }
        val nestedFile = File(nestedDir, "$uuid.jpg").apply { writeBytes(byteArrayOf(1)) }
        assertFalse(PrivacySafeShareStorage.isDirectDescendantInDedicatedDir(cacheDir, nestedFile))

        // Path traversal escaping back to cacheDir
        val traversal = File(dedicatedDir, "../$uuid.jpg")
        assertFalse(PrivacySafeShareStorage.isDirectDescendantInDedicatedDir(cacheDir, traversal))

        // Non-opaque filename inside privacy_safe_share
        val nonOpaque = File(dedicatedDir, "StatusHD_2026_original.jpg").apply { writeBytes(byteArrayOf(1)) }
        assertFalse(PrivacySafeShareStorage.isDirectDescendantInDedicatedDir(cacheDir, nonOpaque))
    }

    @Test
    fun promoteStagedFile_movesIntoDedicatedDirAndCleansSource() {
        val cacheDir = tempFolder.newFolder("cache")
        val workDir = PrivacySafeShareStorage.resolveWorkDirectory(cacheDir)
        val staged = File(workDir, "staged.jpg").apply { writeBytes(byteArrayOf(10, 20, 30)) }

        val promoted = PrivacySafeShareStorage.promoteStagedFile(
            cacheDir = cacheDir,
            stagedFile = staged,
            mediaType = PrivacySafeMediaType.PHOTO
        )

        assertTrue(promoted.exists())
        assertEquals(3L, promoted.length())
        assertTrue(PrivacySafeShareStorage.isDirectDescendantInDedicatedDir(cacheDir, promoted))
        assertFalse(staged.exists())

        PrivacySafeShareStorage.cleanupWorkDirectory(workDir)
        assertFalse(workDir.exists())
    }

    @Test
    fun cleanupStaleCopies_deletesOnlyStaleFilesInsideDedicatedDirectory() {
        val cacheDir = tempFolder.newFolder("cache")
        val dedicatedDir = PrivacySafeShareStorage.resolveDedicatedDirectory(cacheDir)
        val now = 1_700_100_000_000L

        val stalePhoto = File(dedicatedDir, "${UUID.randomUUID()}.jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3))
            setLastModified(now - PrivacySafeSharePolicy.STALE_MAX_AGE_MS - 1_000L)
        }
        val freshVideo = File(dedicatedDir, "${UUID.randomUUID()}.mp4").apply {
            writeBytes(byteArrayOf(4, 5, 6))
            setLastModified(now - 60_000L)
        }
        val siblingCacheFile = File(cacheDir, "input_video.mp4").apply {
            writeBytes(byteArrayOf(7, 8, 9))
            setLastModified(now - PrivacySafeSharePolicy.STALE_MAX_AGE_MS * 3)
        }

        val deletedCount = PrivacySafeShareStorage.cleanupStaleCopies(cacheDir, nowEpochMs = now)

        assertEquals(1, deletedCount)
        assertFalse(stalePhoto.exists())
        assertTrue(freshVideo.exists())
        assertTrue(siblingCacheFile.exists())
    }

    @Test
    fun coordinator_preparesSharesAndCleansUpOnCancelOrLaunchFailure(): Unit = runBlocking {
        val cacheDir = tempFolder.newFolder("cache")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val gate = CompletableDeferred<Unit>()
            var createdFile: File? = null
            var deletedFile: File? = null
            var staleCleanupCalls = 0

            val fakeGateway = object : PrivacySafeShareGateway {
                override suspend fun createCopy(request: PrivacySafeShareRequest): PrivacySafeCopyResult {
                    gate.await()
                    val target = PrivacySafeShareStorage.createTargetFile(cacheDir, request.mediaType)
                    target.writeBytes(byteArrayOf(1, 2, 3, 4))
                    createdFile = target
                    return PrivacySafeCopyResult.Success(
                        temporaryFile = target,
                        shareUriString = "content://com.techwin.statushd.fileprovider/privacy_safe_share/${target.name}"
                    )
                }

                override suspend fun cleanupStaleCopies() {
                    staleCleanupCalls++
                }

                override fun deleteTemporaryCopy(file: File?) {
                    deletedFile = file
                    PrivacySafeShareStorage.deleteTemporaryCopyQuietly(cacheDir, file)
                }
            }

            val coordinator = PrivacySafeShareCoordinator(
                scope = scope,
                gateway = fakeGateway,
                ioDispatcher = Dispatchers.IO
            )
            val request = PrivacySafeSharePolicy.createRequest(
                outputIdentifier = "content://media/external/images/media/42",
                mediaType = PrivacySafeMediaType.PHOTO
            )!!

            coordinator.openPrompt(request)
            assertTrue(coordinator.state.value is PrivacySafeShareState.Prompt)

            coordinator.startPreparation()
            assertTrue(coordinator.state.value is PrivacySafeShareState.Preparing)

            // Complete preparation -> Ready, temporary file preserved
            gate.complete(Unit)
            val deadline = System.currentTimeMillis() + 3_000L
            while (coordinator.state.value !is PrivacySafeShareState.Ready && System.currentTimeMillis() < deadline) {
                delay(10)
            }
            val ready = coordinator.state.value as? PrivacySafeShareState.Ready
            assertNotNull(ready)
            assertNotNull(createdFile)
            assertTrue(createdFile!!.exists())
            assertTrue(staleCleanupCalls >= 1)

            // Mark launched transitions to Idle and leaves temporary file intact for share target
            val launchedFile = coordinator.markLaunched()
            assertEquals(createdFile, launchedFile)
            assertTrue(coordinator.state.value is PrivacySafeShareState.Idle)
            assertTrue(createdFile!!.exists())

            // Cleanup only if unlaunched (e.g. no share app found)
            coordinator.cleanupUnlaunchedFile(launchedFile)
            val cleanupDeadline = System.currentTimeMillis() + 3_000L
            while (createdFile!!.exists() && System.currentTimeMillis() < cleanupDeadline) {
                delay(10)
            }
            assertEquals(createdFile, deletedFile)
            assertFalse(createdFile!!.exists())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun coordinator_cancelDuringPreparation_transitionsToCanceled(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val started = CompletableDeferred<Unit>()
            val neverComplete = CompletableDeferred<Unit>()
            var wasCanceled = false

            val fakeGateway = object : PrivacySafeShareGateway {
                override suspend fun createCopy(request: PrivacySafeShareRequest): PrivacySafeCopyResult {
                    started.complete(Unit)
                    try {
                        neverComplete.await()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        wasCanceled = true
                        throw e
                    }
                    return PrivacySafeCopyResult.Unavailable
                }

                override suspend fun cleanupStaleCopies() = Unit
                override fun deleteTemporaryCopy(file: File?) = Unit
            }

            val coordinator = PrivacySafeShareCoordinator(
                scope = scope,
                gateway = fakeGateway,
                ioDispatcher = Dispatchers.IO
            )
            val request = PrivacySafeSharePolicy.createRequest(
                outputIdentifier = "content://media/external/video/media/99",
                mediaType = PrivacySafeMediaType.VIDEO
            )!!

            coordinator.openPrompt(request)
            coordinator.startPreparation()
            started.await()

            coordinator.cancel()
            assertEquals(PrivacySafeShareState.Canceled, coordinator.state.value)

            val deadline = System.currentTimeMillis() + 3_000L
            while (!wasCanceled && System.currentTimeMillis() < deadline) {
                delay(10)
            }
            assertTrue(wasCanceled)
        } finally {
            scope.cancel()
        }
    }
}
