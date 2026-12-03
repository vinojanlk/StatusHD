package com.techwin.statushd

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchSharePolicyTest {

    private fun doneItem(
        index: Int,
        sourceUri: String = "content://media/external/images/media/src_$index",
        outputUri: String = "content://media/external/images/media/out_$index"
    ): BatchPhotoItem = BatchPhotoItem(
        id = "item_${index + 1}_$sourceUri",
        sourceIdentifier = sourceUri,
        originalOrderIndex = index,
        status = BatchItemStatus.Done(
            BatchPhotoPreparationResult.Success(
                outputIdentifier = outputUri,
                outputWidth = 1080,
                outputHeight = 1920,
                outputSize = 120_000L
            )
        )
    )

    @Test
    fun `1 all successful items preserve queue order`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = PhotoQualityMode.STATUS_HD,
            items = listOf(
                doneItem(0, outputUri = "content://media/external/images/media/301"),
                doneItem(1, outputUri = "content://media/external/images/media/102"),
                doneItem(2, outputUri = "content://media/external/images/media/203")
            )
        )

        val uris = BatchSharePolicy.extractShareableOutputUris(snapshot)

        assertEquals(
            listOf(
                "content://media/external/images/media/301",
                "content://media/external/images/media/102",
                "content://media/external/images/media/203"
            ),
            uris
        )
        assertTrue(BatchSharePolicy.canShareBatch(snapshot))
    }

    @Test
    fun `2 failed items excluded`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = PhotoQualityMode.STATUS_HD,
            items = listOf(
                doneItem(0, outputUri = "content://media/external/images/media/201"),
                BatchPhotoItem(
                    id = "item_2",
                    sourceIdentifier = "content://media/external/images/media/src_1",
                    originalOrderIndex = 1,
                    status = BatchItemStatus.Failed(PhotoProcessingFailure.SaveFailed)
                ),
                doneItem(2, outputUri = "content://media/external/images/media/203")
            )
        )

        val uris = BatchSharePolicy.extractShareableOutputUris(snapshot)

        assertEquals(
            listOf(
                "content://media/external/images/media/201",
                "content://media/external/images/media/203"
            ),
            uris
        )
    }

    @Test
    fun `3 skipped items excluded`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = PhotoQualityMode.STATUS_HD,
            items = listOf(
                doneItem(0, outputUri = "content://media/external/images/media/211"),
                BatchPhotoItem(
                    id = "item_2",
                    sourceIdentifier = "content://media/external/images/media/src_1",
                    originalOrderIndex = 1,
                    status = BatchItemStatus.Skipped(ItemSkipReason.UnsupportedFormat)
                ),
                BatchPhotoItem(
                    id = "item_3",
                    sourceIdentifier = "content://media/external/images/media/src_2",
                    originalOrderIndex = 2,
                    status = BatchItemStatus.Skipped(ItemSkipReason.UserStopped)
                )
            )
        )

        val uris = BatchSharePolicy.extractShareableOutputUris(snapshot)

        assertEquals(listOf("content://media/external/images/media/211"), uris)
    }

    @Test
    fun `4 incomplete items excluded and processing snapshot cannot share`() {
        val items = listOf(
            doneItem(0, outputUri = "content://media/external/images/media/301"),
            BatchPhotoItem(
                id = "item_2",
                sourceIdentifier = "content://media/external/images/media/src_1",
                originalOrderIndex = 1,
                status = BatchItemStatus.Processing
            ),
            BatchPhotoItem(
                id = "item_3",
                sourceIdentifier = "content://media/external/images/media/src_2",
                originalOrderIndex = 2,
                status = BatchItemStatus.Waiting
            )
        )
        val runningSnapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Running,
            lockedMode = PhotoQualityMode.STATUS_HD,
            items = items
        )
        val stoppingSnapshot = runningSnapshot.copy(state = BatchState.Stopping)

        assertEquals(
            listOf("content://media/external/images/media/301"),
            BatchSharePolicy.extractShareableOutputUris(items)
        )
        assertFalse(BatchSharePolicy.canShareBatch(runningSnapshot))
        assertFalse(BatchSharePolicy.canShareBatch(stoppingSnapshot))
    }

    @Test
    fun `5 null and blank outputs excluded`() {
        assertNull(BatchSharePolicy.sanitizeOutputUri(null))
        assertNull(BatchSharePolicy.sanitizeOutputUri(""))
        assertNull(BatchSharePolicy.sanitizeOutputUri("   \t\n  "))
        assertNull(BatchSharePolicy.sanitizeOutputUri("file:///storage/emulated/0/test.jpg"))
        assertNull(BatchSharePolicy.sanitizeOutputUri("/storage/emulated/0/test.jpg"))

        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = PhotoQualityMode.STATUS_HD,
            items = listOf(
                doneItem(0, outputUri = ""),
                doneItem(1, outputUri = "   "),
                doneItem(2, outputUri = "file:///storage/emulated/0/raw.jpg"),
                doneItem(3, outputUri = "content://media/external/images/media/402")
            )
        )

        val uris = BatchSharePolicy.extractShareableOutputUris(snapshot)

        assertEquals(listOf("content://media/external/images/media/402"), uris)
    }

    @Test
    fun `6 duplicate output URI deduplicated preserving queue order`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = PhotoQualityMode.STATUS_HD,
            items = listOf(
                doneItem(0, outputUri = "content://media/external/images/media/501"),
                doneItem(1, outputUri = "content://media/external/images/media/502"),
                doneItem(2, outputUri = "content://media/external/images/media/501"),
                doneItem(3, outputUri = "content://media/external/images/media/503"),
                doneItem(4, outputUri = "content://media/external/images/media/502")
            )
        )

        val uris = BatchSharePolicy.extractShareableOutputUris(snapshot)

        assertEquals(
            listOf(
                "content://media/external/images/media/501",
                "content://media/external/images/media/502",
                "content://media/external/images/media/503"
            ),
            uris
        )
    }

    @Test
    fun `7 empty result returns empty list and cannot share`() {
        assertTrue(BatchSharePolicy.extractShareableOutputUris(null as BatchPhotoQueueSnapshot?).isEmpty())
        assertTrue(BatchSharePolicy.extractShareableOutputUris(emptyList()).isEmpty())
        assertFalse(BatchSharePolicy.canShareBatch(null))

        val allFailedSnapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = PhotoQualityMode.STATUS_HD,
            items = listOf(
                BatchPhotoItem(
                    id = "item_1",
                    sourceIdentifier = "content://media/external/images/media/src_0",
                    originalOrderIndex = 0,
                    status = BatchItemStatus.Failed(PhotoProcessingFailure.SaveFailed)
                ),
                BatchPhotoItem(
                    id = "item_2",
                    sourceIdentifier = "content://media/external/images/media/src_1",
                    originalOrderIndex = 1,
                    status = BatchItemStatus.Skipped(ItemSkipReason.UnsupportedFormat)
                )
            )
        )

        assertTrue(BatchSharePolicy.extractShareableOutputUris(allFailedSnapshot).isEmpty())
        assertFalse(BatchSharePolicy.canShareBatch(allFailedSnapshot))
    }

    @Test
    fun `8 one successful output returns singleton list`() {
        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = PhotoQualityMode.SMALLER_FILE,
            items = listOf(
                doneItem(0, outputUri = "content://media/external/images/media/601"),
                BatchPhotoItem(
                    id = "item_2",
                    sourceIdentifier = "content://media/external/images/media/src_1",
                    originalOrderIndex = 1,
                    status = BatchItemStatus.Failed(PhotoProcessingFailure.SourceUnavailable)
                )
            )
        )

        val uris = BatchSharePolicy.extractShareableOutputUris(snapshot)

        assertEquals(listOf("content://media/external/images/media/601"), uris)
        assertTrue(BatchSharePolicy.canShareBatch(snapshot))
    }

    @Test
    fun `9 retry result does not duplicate prior output`() = runBlocking {
        var failSecondOnce = true
        val preparer = object : PhotoPreparer {
            override suspend fun prepare(
                sourceUri: String,
                mode: PhotoQualityMode,
                destination: PhotoDestination
            ): BatchPhotoPreparationResult {
                return if (sourceUri.endsWith("2") && failSecondOnce) {
                    failSecondOnce = false
                    BatchPhotoPreparationResult.Failure(PhotoProcessingFailure.SaveFailed)
                } else {
                    BatchPhotoPreparationResult.Success(
                        outputIdentifier = "content://media/external/images/media/out_${sourceUri.substringAfterLast('/')}",
                        outputWidth = 1080,
                        outputHeight = 1440,
                        outputSize = 95_000L
                    )
                }
            }
        }

        val runner = BatchPhotoRunner(preparer)
        assertTrue(
            runner.initializeQueue(
                listOf(
                    "content://media/external/images/media/src_1",
                    "content://media/external/images/media/src_2"
                )
            )
        )
        assertTrue(runner.start(PhotoQualityMode.STATUS_HD))

        val firstUris = BatchSharePolicy.extractShareableOutputUris(runner.getSnapshot())
        assertEquals(listOf("content://media/external/images/media/out_src_1"), firstUris)

        val retryResult = runner.retryFailed()
        assertEquals(RetryResultCode.STARTED, retryResult.code)

        val afterRetrySnapshot = runner.getSnapshot()
        val afterRetryUris = BatchSharePolicy.extractShareableOutputUris(afterRetrySnapshot)
        assertEquals(
            listOf(
                "content://media/external/images/media/out_src_1",
                "content://media/external/images/media/out_src_2"
            ),
            afterRetryUris
        )
    }

    @Test
    fun `10 source URIs never returned even if output echoes a source URI`() = runBlocking {
        val source1 = "content://media/external/images/media/source_111"
        val source2 = "content://media/external/images/media/source_222"
        val validOutput2 = "content://media/external/images/media/prepared_222"

        val snapshot = BatchPhotoQueueSnapshot(
            state = BatchState.Finished,
            lockedMode = PhotoQualityMode.STATUS_HD,
            items = listOf(
                doneItem(0, sourceUri = source1, outputUri = source1),
                doneItem(1, sourceUri = source2, outputUri = source1),
                doneItem(2, sourceUri = "content://media/external/images/media/source_333", outputUri = validOutput2)
            )
        )

        val uris = BatchSharePolicy.extractShareableOutputUris(snapshot)

        assertEquals(listOf(validOutput2), uris)
        assertFalse(uris.contains(source1))
        assertFalse(uris.contains(source2))

        // Also ensure running state gate cannot expose unfinished items
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val runner = BatchPhotoRunner(object : PhotoPreparer {
            override suspend fun prepare(
                sourceUri: String,
                mode: PhotoQualityMode,
                destination: PhotoDestination
            ): BatchPhotoPreparationResult {
                if (sourceUri == source2) {
                    started.complete(Unit)
                    gate.await()
                }
                return BatchPhotoPreparationResult.Success(
                    outputIdentifier = "content://media/external/images/media/out_${sourceUri.substringAfterLast('/')}",
                    outputWidth = 100,
                    outputHeight = 100,
                    outputSize = 1000L
                )
            }
        })
        runner.initializeQueue(listOf(source1, source2))
        val job = async(Dispatchers.Default) { runner.start(PhotoQualityMode.STATUS_HD) }
        started.await()
        assertFalse(BatchSharePolicy.canShareBatch(runner.getSnapshot()))
        gate.complete(Unit)
        job.await()
        assertTrue(BatchSharePolicy.canShareBatch(runner.getSnapshot()))
    }
}
