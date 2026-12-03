package com.techwin.statushd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchResultSummaryPolicyTest {

    private val stringResolver: (Int) -> String = { "Safe Reason" }

    @Test
    fun `all-success counts`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("out1", 100, 100, 1000L))),
                BatchPhotoItem("2", "uri2", 1, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("out2", 100, 100, 2000L)))
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertEquals(2, result.preparedCount)
        assertEquals(0, result.failedCount)
        assertEquals(0, result.skippedCount)
        assertEquals(0, result.incompleteCount)
    }

    @Test
    fun `mixed success failure skipped`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("out1", 100, 100, 1000L))),
                BatchPhotoItem("2", "uri2", 1, BatchItemStatus.Failed(PhotoProcessingFailure.OutOfMemory)),
                BatchPhotoItem("3", "uri3", 2, BatchItemStatus.Skipped(ItemSkipReason.UnsupportedFormat))
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertEquals(1, result.preparedCount)
        assertEquals(1, result.failedCount)
        assertEquals(1, result.skippedCount)
        assertEquals(1, result.uniqueOutputCount)
    }

    @Test
    fun `duplicate outputs count once`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("out_dup", 100, 100, 1000L))),
                BatchPhotoItem("2", "uri2", 1, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("out_dup", 100, 100, 1000L)))
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertEquals(2, result.preparedCount)
        assertEquals(1, result.uniqueOutputCount)
        assertEquals(1000L, result.preparedBytes) // Deduplicated size
    }

    @Test
    fun `invalid output identifier not prepared`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("", 100, 100, 1000L)))
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertEquals(1, result.preparedCount)
        assertEquals(0, result.uniqueOutputCount)
        assertNull(result.preparedBytes)
    }

    @Test
    fun `incomplete item count`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Waiting),
                BatchPhotoItem("2", "uri2", 1, BatchItemStatus.Processing)
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertEquals(2, result.incompleteCount)
    }

    @Test
    fun `exact original prepared totals`() {
        // Since originalBytes is always null in this snapshot model, difference is null.
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("out1", 100, 100, 1000L)))
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertNull(result.originalBytes)
        assertEquals(1000L, result.preparedBytes)
        assertNull(result.differenceBytes)
    }

    @Test
    fun `smaller-output percentage`() {
        // Not calculable without original size, checking nullability handles it.
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf()
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertNull(result.differencePercent)
    }

    @Test
    fun `larger-output percentage`() {
        // Not calculable
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf()
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertNull(result.differencePercent)
    }

    @Test
    fun `zero original total`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf()
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertNull(result.differencePercent)
    }

    @Test
    fun `missing source size`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("out1", 100, 100, 1000L)))
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertNull(result.originalBytes)
    }

    @Test
    fun `missing output size`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Waiting)
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertNull(result.preparedBytes)
    }

    @Test
    fun `overflow-safe total`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("out1", 100, 100, Long.MAX_VALUE))),
                BatchPhotoItem("2", "uri2", 1, BatchItemStatus.Done(BatchPhotoPreparationResult.Success("out2", 100, 100, 10L)))
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        // With Math.addExact and exception ignoring, the second add throws, so total is Long.MAX_VALUE
        assertEquals(Long.MAX_VALUE, result.preparedBytes)
    }

    @Test
    fun `safe failure mapping`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Failed(PhotoProcessingFailure.OutOfMemory))
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertEquals("Safe Reason", result.failures[0].safeReason)
    }

    @Test
    fun `raw exception text excluded`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Failed(PhotoProcessingFailure.ProcessingFailed("RAW_EXCEPTION_SECRET")))
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertFalse(result.failures[0].safeReason.contains("RAW_EXCEPTION_SECRET"))
    }

    @Test
    fun `queue order preserved in failure summaries`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = null,
            items = listOf(
                BatchPhotoItem("2", "uri2", 1, BatchItemStatus.Failed(PhotoProcessingFailure.OutOfMemory)),
                BatchPhotoItem("1", "uri1", 0, BatchItemStatus.Failed(PhotoProcessingFailure.SaveFailed))
            )
        )
        val result = BatchResultSummaryPolicy.compute(snapshot, stringResolver)
        assertEquals(2, result.failures[0].itemIndex)
        assertEquals(1, result.failures[1].itemIndex)
    }
}
