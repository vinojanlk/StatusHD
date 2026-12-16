package com.techwin.statushd.feature.status

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

private class InMemoryDigestLedger : SavedDigestLedger {
    private val entries = mutableListOf<DigestRecord>()

    override suspend fun getDigestRecord(sha256: String): DigestRecord? {
        return entries.firstOrNull { it.sha256 == sha256 }
    }

    override suspend fun saveDigestRecord(record: DigestRecord) {
        entries.removeAll { it.sha256 == record.sha256 }
        entries.add(record)
    }

    override suspend fun removeDigestRecord(sha256: String) {
        entries.removeAll { it.sha256 == sha256 }
    }

    fun countForSha(sha256: String): Int = entries.count { it.sha256 == sha256 }
    fun allRecords(): List<DigestRecord> = entries.toList()
}

private class FakeExportGateway : SavedExportGateway {
    data class StoredRow(
        val uriString: String,
        val target: ExportTargetSpec,
        val displayName: String,
        var isPending: Int = 1,
        var bytes: ByteArray = ByteArray(0),
        var outputClosed: Boolean = false
    )

    val sources = mutableMapOf<String, ByteArray>()
    val rows = linkedMapOf<String, StoredRow>()
    var nextId = 1
    var reopenReturnNull = false
    var insertReturnNull = false
    var openOutputReturnNull = false
    var publishReturnCount = 1
    var failSecondReadAfterBytes: Int? = null
    var truncateSecondReadToBytes: Int? = null
    var closedInputStreams = 0
    var deletedUris = mutableListOf<String>()
    var insertCount = 0

    override fun openInputStream(uriString: String): InputStream? {
        val data = sources[uriString] ?: return null
        val isCopyPass = rows.values.any { it.isPending == 1 }
        if (reopenReturnNull && isCopyPass) return null

        val slice = if (isCopyPass && truncateSecondReadToBytes != null) {
            data.copyOf(truncateSecondReadToBytes!!.coerceAtMost(data.size))
        } else {
            data
        }

        val failAfter = if (isCopyPass) failSecondReadAfterBytes else null
        return object : FilterInputStream(ByteArrayInputStream(slice)) {
            private var totalRead = 0

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (failAfter != null && totalRead >= failAfter) {
                    throw IOException("Simulated copy interruption")
                }
                val maxLen = if (failAfter != null) {
                    minOf(len, (failAfter - totalRead).coerceAtLeast(1))
                } else {
                    len
                }
                val count = super.read(b, off, maxLen)
                if (count > 0) totalRead += count
                return count
            }

            override fun close() {
                closedInputStreams++
                super.close()
            }
        }
    }

    override fun isExistingOutputReadable(uriString: String, expectedSize: Long): Boolean {
        val row = rows[uriString] ?: return false
        return row.isPending == 0 && row.bytes.size.toLong() == expectedSize
    }

    override fun insertPending(target: ExportTargetSpec, displayName: String): String? {
        insertCount++
        if (insertReturnNull) return null
        val uriString = "content://media/external/${if (target.mediaType == StatusMediaType.VIDEO) "video" else "images"}/media/${nextId++}"
        rows[uriString] = StoredRow(uriString = uriString, target = target, displayName = displayName, isPending = 1)
        return uriString
    }

    override fun openOutputStream(uriString: String): OutputStream? {
        if (openOutputReturnNull) return null
        val row = rows[uriString] ?: return null
        val buffer = ByteArrayOutputStream()
        return object : OutputStream() {
            override fun write(b: Int) {
                buffer.write(b)
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                buffer.write(b, off, len)
            }

            override fun close() {
                row.bytes = buffer.toByteArray()
                row.outputClosed = true
                super.close()
            }
        }
    }

    override fun publishPending(uriString: String): Int {
        if (publishReturnCount != 1) return publishReturnCount
        val row = rows[uriString] ?: return 0
        row.isPending = 0
        return 1
    }

    override fun deletePending(uriString: String) {
        deletedUris.add(uriString)
        rows.remove(uriString)
    }
}

class SavedStatusExportTest {

    @Test
    fun jpegExport_writesCompleteBytesToPicturesCollectionAndClearsPending() = runBlocking {
        val gateway = FakeExportGateway()
        val ledger = InMemoryDigestLedger()
        val sourceUri = "content://saf/status/photo.jpg"
        val payload = ByteArray(128 * 1024) { (it % 251).toByte() }
        gateway.sources[sourceUri] = payload.copyOf()

        val engine = SavedStatusExportEngine(gateway, ledger)
        val outUri = engine.exportStatus(sourceUri, "photo.jpg", "image/jpeg", StatusMediaType.PHOTO)

        val row = gateway.rows[outUri]
        assertNotNull(row)
        assertEquals(0, row!!.isPending)
        assertTrue(row.outputClosed)
        assertEquals(SavedStatusExportEngine.PICTURES_RELATIVE_PATH, row.target.relativePath)
        assertEquals("image/jpeg", row.target.mimeType)
        assertTrue(row.displayName.endsWith(".jpg"))
        assertArrayEquals(payload, row.bytes)
        assertArrayEquals(payload, gateway.sources[sourceUri])
        assertEquals(2, gateway.closedInputStreams)
    }

    @Test
    fun mp4Export_writesCompleteBytesToMoviesCollectionAndClearsPending() = runBlocking {
        val gateway = FakeExportGateway()
        val ledger = InMemoryDigestLedger()
        val sourceUri = "content://saf/status/video.mp4"
        val payload = ByteArray(200 * 1024) { ((it * 7) % 256).toByte() }
        gateway.sources[sourceUri] = payload.copyOf()

        val engine = SavedStatusExportEngine(gateway, ledger)
        val outUri = engine.exportStatus(sourceUri, "video.mp4", "video/mp4", StatusMediaType.VIDEO)

        val row = gateway.rows[outUri]
        assertNotNull(row)
        assertEquals(0, row!!.isPending)
        assertTrue(row.outputClosed)
        assertEquals(SavedStatusExportEngine.MOVIES_RELATIVE_PATH, row.target.relativePath)
        assertEquals("video/mp4", row.target.mimeType)
        assertTrue(row.displayName.endsWith(".mp4"))
        assertArrayEquals(payload, row.bytes)
        assertArrayEquals(payload, gateway.sources[sourceUri])
    }

    @Test
    fun heicAndGenericPhotoMimes_resolveToPicturesWithValidImageExtension() = runBlocking {
        val heicTarget = SavedStatusExportEngine.resolveExportTarget("status.heif", "image/heif", StatusMediaType.PHOTO)
        assertEquals(SavedStatusExportEngine.PICTURES_RELATIVE_PATH, heicTarget.relativePath)
        assertEquals("image/heic", heicTarget.mimeType)
        assertEquals("heic", heicTarget.extension)

        val genericPhotoTarget = SavedStatusExportEngine.resolveExportTarget("unknown_photo", "application/octet-stream", StatusMediaType.PHOTO)
        assertEquals(SavedStatusExportEngine.PICTURES_RELATIVE_PATH, genericPhotoTarget.relativePath)
        assertEquals("image/jpeg", genericPhotoTarget.mimeType)
        assertEquals("jpg", genericPhotoTarget.extension)

        val jpgAliasTarget = SavedStatusExportEngine.resolveExportTarget("img.JPG", "image/jpg", StatusMediaType.PHOTO)
        assertEquals("image/jpeg", jpgAliasTarget.mimeType)
        assertEquals("jpg", jpgAliasTarget.extension)
    }

    @Test
    fun missingInputStream_failsCleanlyAndCleansUpPendingWhenReopenFails() = runBlocking {
        val gateway = FakeExportGateway()
        val ledger = InMemoryDigestLedger()
        val engine = SavedStatusExportEngine(gateway, ledger)

        try {
            engine.exportStatus("content://saf/missing.mp4", "missing.mp4", "video/mp4", StatusMediaType.VIDEO)
            fail("Expected IOException for missing source stream")
        } catch (_: IOException) {
        }
        assertEquals(0, gateway.insertCount)
        assertTrue(gateway.rows.isEmpty())

        gateway.sources["content://saf/vanished.mp4"] = byteArrayOf(1, 2, 3, 4)
        gateway.reopenReturnNull = true
        try {
            engine.exportStatus("content://saf/vanished.mp4", "vanished.mp4", "video/mp4", StatusMediaType.VIDEO)
            fail("Expected IOException when reopening source stream returns null")
        } catch (_: IOException) {
        }
        assertEquals(1, gateway.deletedUris.size)
        assertTrue(gateway.rows.isEmpty())
        assertTrue(ledger.allRecords().isEmpty())
    }

    @Test
    fun emptyZeroByteInput_failsWithoutInsertingMediaStoreRecord() = runBlocking {
        val gateway = FakeExportGateway()
        val ledger = InMemoryDigestLedger()
        gateway.sources["content://saf/empty.jpg"] = ByteArray(0)
        val engine = SavedStatusExportEngine(gateway, ledger)

        try {
            engine.exportStatus("content://saf/empty.jpg", "empty.jpg", "image/jpeg", StatusMediaType.PHOTO)
            fail("Expected IOException for empty source file")
        } catch (_: IOException) {
        }
        assertEquals(0, gateway.insertCount)
        assertTrue(gateway.rows.isEmpty())
        assertTrue(ledger.allRecords().isEmpty())
    }

    @Test
    fun copyInterruptionAndByteMismatch_cleanUpPendingAndCloseStreams() = runBlocking {
        val gateway = FakeExportGateway()
        val ledger = InMemoryDigestLedger()
        gateway.sources["content://saf/vid.mp4"] = ByteArray(10_000) { 9 }
        gateway.failSecondReadAfterBytes = 1024
        val engine = SavedStatusExportEngine(gateway, ledger)

        try {
            engine.exportStatus("content://saf/vid.mp4", "vid.mp4", "video/mp4", StatusMediaType.VIDEO)
            fail("Expected IOException during copy interruption")
        } catch (_: IOException) {
        }
        assertEquals(1, gateway.deletedUris.size)
        assertTrue(gateway.rows.isEmpty())
        assertTrue(ledger.allRecords().isEmpty())

        gateway.failSecondReadAfterBytes = null
        gateway.truncateSecondReadToBytes = 500
        try {
            engine.exportStatus("content://saf/vid.mp4", "vid.mp4", "video/mp4", StatusMediaType.VIDEO)
            fail("Expected IOException on byte count mismatch")
        } catch (_: IOException) {
        }
        assertEquals(2, gateway.deletedUris.size)
        assertTrue(gateway.rows.isEmpty())
        assertTrue(ledger.allRecords().isEmpty())
    }

    @Test
    fun invalidDestinationAndMediaStoreInsertFailure_failSafelyAndCleanUpPending() = runBlocking {
        val gateway = FakeExportGateway()
        val ledger = InMemoryDigestLedger()
        gateway.sources["content://saf/img.png"] = byteArrayOf(10, 20, 30, 40)
        val engine = SavedStatusExportEngine(gateway, ledger)

        gateway.insertReturnNull = true
        try {
            engine.exportStatus("content://saf/img.png", "img.png", "image/png", StatusMediaType.PHOTO)
            fail("Expected IOException when insert returns null")
        } catch (_: IOException) {
        }
        assertTrue(gateway.rows.isEmpty())

        gateway.insertReturnNull = false
        gateway.openOutputReturnNull = true
        try {
            engine.exportStatus("content://saf/img.png", "img.png", "image/png", StatusMediaType.PHOTO)
            fail("Expected IOException when openOutputStream returns null")
        } catch (_: IOException) {
        }
        assertEquals(1, gateway.deletedUris.size)
        assertTrue(gateway.rows.isEmpty())
        assertTrue(ledger.allRecords().isEmpty())
    }

    @Test
    fun isPendingPublishFailure_cleansUpPendingRowAndLeavesNoOrphans() = runBlocking {
        val gateway = FakeExportGateway()
        val ledger = InMemoryDigestLedger()
        gateway.sources["content://saf/heic.heic"] = byteArrayOf(1, 2, 3, 4, 5)
        gateway.publishReturnCount = 0
        val engine = SavedStatusExportEngine(gateway, ledger)

        try {
            engine.exportStatus("content://saf/heic.heic", "heic.heic", "image/heic", StatusMediaType.PHOTO)
            fail("Expected IOException when publishPending updates 0 rows")
        } catch (_: IOException) {
        }
        assertEquals(1, gateway.deletedUris.size)
        assertTrue(gateway.rows.isEmpty())
        assertTrue(ledger.allRecords().isEmpty())
    }

    @Test
    fun repeatedSavesAndDeletedOutputReexport_preventDuplicatesAndUpsertLedger() = runBlocking {
        val gateway = FakeExportGateway()
        val ledger = InMemoryDigestLedger()
        val payload = ByteArray(4096) { (it % 127).toByte() }
        gateway.sources["content://saf/status.mp4"] = payload
        val engine = SavedStatusExportEngine(gateway, ledger)

        val firstUri = engine.exportStatus("content://saf/status.mp4", "status.mp4", "video/mp4", StatusMediaType.VIDEO)
        assertEquals(1, gateway.rows.size)

        try {
            engine.exportStatus("content://saf/status.mp4", "status.mp4", "video/mp4", StatusMediaType.VIDEO)
            fail("Expected AlreadySavedRecordException on repeated export")
        } catch (e: AlreadySavedRecordException) {
            assertEquals(firstUri, e.savedUriString)
        }
        assertEquals(1, gateway.rows.size)

        // Simulate user deleting the Gallery copy externally
        gateway.rows.remove(firstUri)
        val secondUri = engine.exportStatus("content://saf/status.mp4", "status.mp4", "video/mp4", StatusMediaType.VIDEO)
        assertFalse(firstUri == secondUri)
        assertEquals(1, gateway.rows.size)
        assertEquals(1, ledger.allRecords().size)

        // Subsequent tap must detect secondUri as already saved instead of shadowing with dead firstUri
        try {
            engine.exportStatus("content://saf/status.mp4", "status.mp4", "video/mp4", StatusMediaType.VIDEO)
            fail("Expected AlreadySavedRecordException referencing upserted secondUri")
        } catch (e: AlreadySavedRecordException) {
            assertEquals(secondUri, e.savedUriString)
        }
        assertEquals(1, gateway.rows.size)
    }
}
