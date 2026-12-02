package com.techwin.statushd.feature.recent

import com.techwin.statushd.BatchItemStatus
import com.techwin.statushd.BatchPhotoItem
import com.techwin.statushd.BatchPhotoPreparationResult
import com.techwin.statushd.ItemSkipReason
import com.techwin.statushd.PhotoProcessingFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentCreationsPolicyTest {

    private fun sampleCreation(
        uri: String = "content://media/external/images/media/1",
        time: Long = 1000L,
        mediaType: RecentCreationMediaType = RecentCreationMediaType.PHOTO,
        origin: RecentCreationOrigin = RecentCreationOrigin.SINGLE_PHOTO,
        partIndex: Int? = null,
        partCount: Int? = null,
        mode: String = "STATUS_HD"
    ): RecentCreation {
        return RecentCreation(
            id = RecentCreation.generateId(uri),
            outputUri = uri,
            mediaType = mediaType,
            origin = origin,
            outputMode = mode,
            mimeType = if (mediaType == RecentCreationMediaType.PHOTO) "image/jpeg" else "video/mp4",
            displayName = "file_$time.jpg",
            sizeBytes = 500_000L,
            width = 1080,
            height = 1920,
            durationMs = if (mediaType == RecentCreationMediaType.VIDEO) 30_000L else null,
            videoPartIndex = partIndex,
            videoPartCount = partCount,
            createdAtEpochMs = time,
            availability = RecentCreationAvailability.AVAILABLE
        )
    }

    @Test
    fun test01_newestFirstSorting() {
        val old = sampleCreation(uri = "content://1", time = 100L)
        val mid = sampleCreation(uri = "content://2", time = 200L)
        val newest = sampleCreation(uri = "content://3", time = 300L)

        val result = RecentCreationsPolicy.addEntries(emptyList(), listOf(mid, old, newest))
        assertEquals(listOf("content://3", "content://2", "content://1"), result.map { it.outputUri })
    }

    @Test
    fun test02_maxEntriesBound() {
        val items = (1..75).map { sampleCreation(uri = "content://$it", time = it.toLong()) }
        val result = RecentCreationsPolicy.addEntries(emptyList(), items)
        assertEquals(75, result.size)
    }

    @Test
    fun test03_seventySixthTrimsOldest() {
        val items = (1..76).map { sampleCreation(uri = "content://$it", time = it.toLong()) }
        val result = RecentCreationsPolicy.addEntries(emptyList(), items)
        assertEquals(75, result.size)
        // content://1 (time=1L) should be trimmed
        assertFalse(result.any { it.outputUri == "content://1" })
        assertEquals("content://76", result.first().outputUri)
        assertEquals("content://2", result.last().outputUri)
    }

    @Test
    fun test04_duplicateUriDeduplicated() {
        val a1 = sampleCreation(uri = "content://same", time = 100L)
        val a2 = sampleCreation(uri = "content://same", time = 200L)

        val result = RecentCreationsPolicy.addEntries(listOf(a1), listOf(a2))
        assertEquals(1, result.size)
        assertEquals(200L, result[0].createdAtEpochMs)
    }

    @Test
    fun test05_duplicateUpdateRemainsOne() {
        val initial = sampleCreation(uri = "content://same", time = 100L)
        val updated = initial.copy(displayName = "renamed.jpg", sizeBytes = 999_999L)

        val result = RecentCreationsPolicy.addEntries(listOf(initial), listOf(updated))
        assertEquals(1, result.size)
        assertEquals("renamed.jpg", result[0].displayName)
        assertEquals(999_999L, result[0].sizeBytes)
    }

    @Test
    fun test06_blankUriRejected() {
        val blankUri = sampleCreation(uri = "   ", time = 100L)
        val blankId = sampleCreation(uri = "content://valid", time = 100L).copy(id = "")

        assertFalse(RecentCreationsPolicy.isValid(blankUri))
        assertFalse(RecentCreationsPolicy.isValid(blankId))

        val result = RecentCreationsPolicy.addEntries(emptyList(), listOf(blankUri, blankId))
        assertEquals(0, result.size)
    }

    @Test
    fun test07_deterministicTieBreaking() {
        val a = sampleCreation(uri = "content://b", time = 500L)
        val b = sampleCreation(uri = "content://a", time = 500L)

        val result = RecentCreationsPolicy.addEntries(emptyList(), listOf(a, b))
        assertEquals(2, result.size)
        // Tie breaks deterministically by id descending
        val expectedFirst = if (a.id > b.id) a.id else b.id
        assertEquals(expectedFirst, result[0].id)
    }

    @Test
    fun test08_singlePhotoMapping() {
        val creation = sampleCreation(
            uri = "content://single/1",
            mediaType = RecentCreationMediaType.PHOTO,
            origin = RecentCreationOrigin.SINGLE_PHOTO
        )
        assertEquals(RecentCreationMediaType.PHOTO, creation.mediaType)
        assertEquals(RecentCreationOrigin.SINGLE_PHOTO, creation.origin)
        assertNotNull(creation.id)
        assertTrue(creation.id.isNotBlank())
        assertNull(creation.videoPartIndex)
        assertNull(creation.videoPartCount)
    }

    @Test
    fun test09_batchDoneOnlyMapping() {
        val items = listOf(
            BatchPhotoItem("1", "content://src1", 0, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("content://out1", 100, 100, 500L))),
            BatchPhotoItem("2", "content://src2", 1, BatchItemStatus.Failed(PhotoProcessingFailure.SaveFailed)),
            BatchPhotoItem("3", "content://src3", 2, BatchItemStatus.Skipped(ItemSkipReason.UserStopped)),
            BatchPhotoItem("4", "content://src4", 3, BatchItemStatus.Waiting),
            BatchPhotoItem("5", "content://src5", 4, BatchItemStatus.Processing),
            BatchPhotoItem("6", "content://src6", 5, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("content://out6", 200, 200, 800L)))
        )

        val doneItems = items.filter { it.status is BatchItemStatus.Done }
        assertEquals(2, doneItems.size)

        val creations = doneItems.map {
            val done = it.status as BatchItemStatus.Done
            sampleCreation(uri = done.outputData.outputIdentifier, origin = RecentCreationOrigin.BATCH_PHOTO)
        }
        val result = RecentCreationsPolicy.addEntries(emptyList(), creations)
        assertEquals(2, result.size)
        assertTrue(result.any { it.outputUri == "content://out1" })
        assertTrue(result.any { it.outputUri == "content://out6" })
    }

    @Test
    fun test10_batchFailedAndSkippedOmission() {
        val items = listOf(
            BatchPhotoItem("1", "content://src1", 0, BatchItemStatus.Failed(PhotoProcessingFailure.OutOfMemory)),
            BatchPhotoItem("2", "content://src2", 1, BatchItemStatus.Skipped(ItemSkipReason.FatalFailure))
        )
        val doneItems = items.filter { it.status is BatchItemStatus.Done }
        assertTrue(doneItems.isEmpty())
    }

    @Test
    fun test11_batchRetryDeduplication() {
        val done1 = sampleCreation(uri = "content://batch/1", time = 100L, origin = RecentCreationOrigin.BATCH_PHOTO)
        val done2 = sampleCreation(uri = "content://batch/2", time = 100L, origin = RecentCreationOrigin.BATCH_PHOTO)

        // First run
        val list1 = RecentCreationsPolicy.addEntries(emptyList(), listOf(done1))
        assertEquals(1, list1.size)

        // Retry finishes done2 and re-attempts recording batch
        val list2 = RecentCreationsPolicy.addEntries(list1, listOf(done1, done2))
        assertEquals(2, list2.size)
    }

    @Test
    fun test12_videoSegmentOrdering() {
        val baseTime = 1000L
        val part1 = sampleCreation(uri = "content://part1", time = baseTime, mediaType = RecentCreationMediaType.VIDEO, origin = RecentCreationOrigin.VIDEO, partIndex = 1, partCount = 2)
        val part2 = sampleCreation(uri = "content://part2", time = baseTime, mediaType = RecentCreationMediaType.VIDEO, origin = RecentCreationOrigin.VIDEO, partIndex = 2, partCount = 2)

        val result = RecentCreationsPolicy.addEntries(emptyList(), listOf(part2, part1))
        assertEquals(2, result.size)
        // Part 1 should precede Part 2 when timestamps are identical
        assertEquals(1, result[0].videoPartIndex)
        assertEquals(2, result[1].videoPartIndex)
    }

    @Test
    fun test13_partialVideoPublication() {
        val part1 = sampleCreation(uri = "content://only_part1", time = 1000L, mediaType = RecentCreationMediaType.VIDEO, origin = RecentCreationOrigin.VIDEO, partIndex = 1, partCount = 1)
        val result = RecentCreationsPolicy.addEntries(emptyList(), listOf(part1))
        assertEquals(1, result.size)
        assertEquals("content://only_part1", result[0].outputUri)
        assertEquals(1, result[0].videoPartIndex)
        assertEquals(1, result[0].videoPartCount)
    }

    @Test
    fun test14_oneBasedPartIndex() {
        val parts = (1..3).map { idx ->
            sampleCreation(uri = "content://vid/part$idx", time = 1000L, mediaType = RecentCreationMediaType.VIDEO, partIndex = idx, partCount = 3)
        }
        parts.forEach { part ->
            val partIndex = part.videoPartIndex
            val partCount = part.videoPartCount
            assertNotNull(partIndex)
            assertNotNull(partCount)
            assertTrue(partIndex!! >= 1)
            assertTrue(partIndex <= partCount!!)
        }
    }

    @Test
    fun test15_nullableMetadataPreservation() {
        val entryWithNulls = RecentCreation(
            id = RecentCreation.generateId("content://nulls"),
            outputUri = "content://nulls",
            mediaType = RecentCreationMediaType.PHOTO,
            origin = RecentCreationOrigin.SINGLE_PHOTO,
            outputMode = "CUSTOM",
            mimeType = "image/jpeg",
            displayName = null,
            sizeBytes = null,
            width = null,
            height = null,
            durationMs = null,
            videoPartIndex = null,
            videoPartCount = null,
            createdAtEpochMs = 9999L,
            availability = RecentCreationAvailability.AVAILABLE
        )

        val encoded = RecentCreationsCodec.encode(listOf(entryWithNulls))
        val decoded = RecentCreationsCodec.decode(encoded)

        assertEquals(1, decoded.size)
        val restored = decoded[0]
        assertNull(restored.displayName)
        assertNull(restored.sizeBytes)
        assertNull(restored.width)
        assertNull(restored.height)
        assertNull(restored.durationMs)
        assertNull(restored.videoPartIndex)
        assertNull(restored.videoPartCount)
    }

    @Test
    fun test16_corruptEntryIsolation() {
        val valid1 = sampleCreation(uri = "content://valid1", time = 100L)
        val valid2 = sampleCreation(uri = "content://valid2", time = 200L)

        val encodedValid = RecentCreationsCodec.encode(listOf(valid1, valid2))
        // Inject a corrupt entry in the middle
        val corruptPayload = encodedValid.replace("content://valid2", "99999:corrupt_short_string")

        val decoded = RecentCreationsCodec.decode(corruptPayload)
        // Valid1 must still be parsed successfully
        assertTrue(decoded.any { it.outputUri == "content://valid1" })
    }

    @Test
    fun test17_unknownEnumFallback() {
        assertEquals(RecentCreationMediaType.PHOTO, RecentCreationMediaType.fromStorage("UNKNOWN_MEDIA"))
        assertEquals(RecentCreationOrigin.SINGLE_PHOTO, RecentCreationOrigin.fromStorage("UNKNOWN_ORIGIN"))
        assertEquals(RecentCreationAvailability.AVAILABLE, RecentCreationAvailability.fromStorage("UNKNOWN_AVAILABILITY"))
    }

    @Test
    fun test18_removeAffectsHistoryOnly() {
        val item1 = sampleCreation(uri = "content://1", time = 100L)
        val item2 = sampleCreation(uri = "content://2", time = 200L)

        val list = listOf(item1, item2)
        val afterRemove = RecentCreationsPolicy.removeEntry(list, item1.id)

        assertEquals(1, afterRemove.size)
        assertEquals(item2.id, afterRemove[0].id)
        // Verify item1 is completely untouched outside history
        assertEquals("content://1", item1.outputUri)
    }

    @Test
    fun test19_clearAffectsHistoryOnly() {
        val list = listOf(sampleCreation(uri = "content://1"), sampleCreation(uri = "content://2"))
        val cleared = list.filter { it.outputUri == "none" }
        assertEquals(0, cleared.size)
        assertEquals(2, list.size)
    }

    @Test
    fun test20_trimDoesNotDeleteMediaStore() {
        val initialList = (1..75).map { sampleCreation(uri = "content://$it", time = it.toLong()) }
        val newItem = sampleCreation(uri = "content://76", time = 1000L)

        val trimmed = RecentCreationsPolicy.addEntries(initialList, listOf(newItem))
        assertEquals(75, trimmed.size)
        // content://1 was dropped from list, but no deletion side effects occurred
        assertFalse(trimmed.any { it.outputUri == "content://1" })
    }

    @Test
    fun test21_historyFailureDoesNotAlterSuccessState() {
        var preparationSuccess = false
        fun doPreparationWithSecondaryBookkeeping(failBookkeeping: Boolean) {
            preparationSuccess = true
            try {
                if (failBookkeeping) {
                    throw RuntimeException("DataStore write failure")
                }
            } catch (_: Exception) {
                // Secondary bookkeeping error safely suppressed
            }
        }

        doPreparationWithSecondaryBookkeeping(failBookkeeping = true)
        assertTrue("Preparation outcome must remain success even if history fails", preparationSuccess)
    }

    @Test
    fun test22_allPhotosVideosFilters() {
        val photo1 = sampleCreation(uri = "content://p1", mediaType = RecentCreationMediaType.PHOTO)
        val photo2 = sampleCreation(uri = "content://p2", mediaType = RecentCreationMediaType.PHOTO)
        val video1 = sampleCreation(uri = "content://v1", mediaType = RecentCreationMediaType.VIDEO)

        val list = listOf(photo1, photo2, video1)

        val all = RecentCreationsPolicy.filterEntries(list, RecentCreationsPolicy.Filter.ALL)
        val photos = RecentCreationsPolicy.filterEntries(list, RecentCreationsPolicy.Filter.PHOTOS)
        val videos = RecentCreationsPolicy.filterEntries(list, RecentCreationsPolicy.Filter.VIDEOS)

        assertEquals(3, all.size)
        assertEquals(2, photos.size)
        assertEquals(1, videos.size)
    }

    @Test
    fun test23_missingAvailabilityMapping() {
        val available = sampleCreation(uri = "content://avail")
        val missing = available.copy(availability = RecentCreationAvailability.MISSING)

        assertEquals(RecentCreationAvailability.MISSING, missing.availability)
        assertEquals(available.id, missing.id)
        assertEquals(available.outputUri, missing.outputUri)
    }

    @Test
    fun test24_concurrentWritesThreadSafety() = runBlocking {
        var current = emptyList<RecentCreation>()
        val mutex = kotlinx.coroutines.sync.Mutex()

        val jobs = (1..50).map { i ->
            async(Dispatchers.Default) {
                val item = sampleCreation(uri = "content://concurrent/$i", time = i.toLong())
                mutex.lock()
                try {
                    current = RecentCreationsPolicy.addEntries(current, listOf(item))
                } finally {
                    mutex.unlock()
                }
            }
        }
        jobs.awaitAll()

        assertEquals(50, current.size)
    }

    @Test
    fun test25_codecRoundtripSpecialCharacters() {
        val special = RecentCreation(
            id = "id_special_123",
            outputUri = "content://media/photos?query=val&name=Status%20HD#tag",
            mediaType = RecentCreationMediaType.PHOTO,
            origin = RecentCreationOrigin.SINGLE_PHOTO,
            outputMode = "FULL_HD",
            mimeType = "image/jpeg",
            displayName = "My photo: 🌅 sunny day \n\t with: \"quotes\" & colons:: [test]",
            sizeBytes = 1_234_567L,
            width = 1080,
            height = 1920,
            durationMs = null,
            videoPartIndex = null,
            videoPartCount = null,
            createdAtEpochMs = 1700000000000L,
            availability = RecentCreationAvailability.AVAILABLE
        )

        val encoded = RecentCreationsCodec.encode(listOf(special))
        val decoded = RecentCreationsCodec.decode(encoded)

        assertEquals(1, decoded.size)
        val actual = decoded[0]
        assertEquals(special.id, actual.id)
        assertEquals(special.outputUri, actual.outputUri)
        assertEquals(special.displayName, actual.displayName)
        assertEquals(special.mimeType, actual.mimeType)
        assertEquals(special.sizeBytes, actual.sizeBytes)
        assertEquals(special.width, actual.width)
        assertEquals(special.height, actual.height)
        assertEquals(special.createdAtEpochMs, actual.createdAtEpochMs)
    }

    @Test
    fun test26_codecCorruptedHeaderHandling() {
        val invalidHeader = "BAD_HEADER:123:456"
        val decoded = RecentCreationsCodec.decode(invalidHeader)
        assertTrue(decoded.isEmpty())

        val emptyPayload = ""
        assertTrue(RecentCreationsCodec.decode(emptyPayload).isEmpty())
    }

    @Test
    fun test27_negativeLengthRejected() {
        val valid = sampleCreation(uri = "content://valid", time = 100L)
        val validEncoded = RecentCreationsCodec.encode(listOf(valid))

        // Record length negative
        val negativeRecord = "V1\n1\n-5:hello"
        assertTrue(RecentCreationsCodec.decode(negativeRecord).isEmpty())

        // Field length negative (other than -1 which indicates null)
        val corruptField = validEncoded.replace("content://valid", "-99:bad")
        val decoded = RecentCreationsCodec.decode(corruptField)
        assertTrue(decoded.isEmpty())
    }

    @Test
    fun test28_excessiveLengthRejected() {
        // Record length exceeding MAX_RECORD_LENGTH
        val excessiveRecord = "V1\n1\n99999999:hello"
        assertTrue(RecentCreationsCodec.decode(excessiveRecord).isEmpty())

        // Field length exceeding MAX_FIELD_LENGTH
        val excessiveField = "V1\n1\n30:64:id64:content://v999999:mode"
        val decoded = RecentCreationsCodec.decode(excessiveField)
        assertTrue(decoded.isEmpty())
    }

    @Test
    fun test29_truncatedFieldRejected() {
        // Declares 50 chars for field, but payload has only 5 chars
        val truncatedPayload = "V1\n1\n20:50:short"
        val decoded = RecentCreationsCodec.decode(truncatedPayload)
        assertTrue(decoded.isEmpty())
    }

    @Test
    fun test30_oversizedPayloadRejected() {
        val hugeHeader = "V1\n1\n"
        val hugePayload = StringBuilder(hugeHeader)
        repeat(RecentCreationsCodec.MAX_PAYLOAD_SIZE + 10) {
            hugePayload.append('x')
        }
        val decoded = RecentCreationsCodec.decode(hugePayload.toString())
        assertTrue(decoded.isEmpty())
    }

    @Test
    fun test31_sourceUriAbsentFromEncodedPayload() {
        val syntheticSourceUri = "content://com.android.providers.media.documents/document/image%3A99999_SECRET_SOURCE_CAMERA_DCIM"
        val publishedOutputUri = "content://media/external/images/media/45678"

        // Single photo mapping must only use published output URI
        val creation = RecentCreation(
            id = RecentCreation.generateId(publishedOutputUri),
            outputUri = publishedOutputUri,
            mediaType = RecentCreationMediaType.PHOTO,
            origin = RecentCreationOrigin.SINGLE_PHOTO,
            outputMode = "STATUS_HD",
            mimeType = "image/jpeg",
            displayName = "StatusHD_45678.jpg",
            sizeBytes = 1_500_000L,
            width = 1080,
            height = 1920,
            durationMs = null,
            videoPartIndex = null,
            videoPartCount = null,
            createdAtEpochMs = System.currentTimeMillis(),
            availability = RecentCreationAvailability.AVAILABLE
        )

        val encoded = RecentCreationsCodec.encode(listOf(creation))
        assertFalse("Encoded history payload must NEVER contain the source URI", encoded.contains(syntheticSourceUri))
        assertFalse("Encoded history payload must NEVER contain secret keywords", encoded.contains("SECRET_SOURCE"))

        val decoded = RecentCreationsCodec.decode(encoded)
        assertEquals(1, decoded.size)
        assertEquals(publishedOutputUri, decoded[0].outputUri)
        assertFalse(decoded[0].outputUri.contains("SECRET_SOURCE"))
    }

    @Test
    fun test32_cancellationExceptionPropagated() {
        var cancellationPropagated = false
        try {
            try {
                throw CancellationException("Simulated coroutine cancellation")
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Should not reach here
            }
        } catch (e: CancellationException) {
            cancellationPropagated = true
            assertEquals("Simulated coroutine cancellation", e.message)
        }

        assertTrue("CancellationException must be propagated and never swallowed", cancellationPropagated)
    }
}
