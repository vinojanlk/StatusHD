package com.techwin.statushd

import android.content.Context
import androidx.core.net.toUri
import com.techwin.statushd.MediaStoreHelper
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class RetryResultCode {
    STARTED,
    NO_ELIGIBLE_FAILURES,
    INVALID_STATE
}

data class RetryResult(
    val code: RetryResultCode,
    val retriedCount: Int
)

enum class StopResult {
    ACCEPTED,
    ALREADY_STOPPING,
    NOT_RUNNING
}

data class BatchPhotoQueueSnapshot(
    val state: BatchState,
    val lockedMode: PhotoQualityMode?,
    val lockedVideoMode: QualityMode? = null,
    val mediaType: BatchMediaType = BatchMediaType.PHOTO,
    val items: List<BatchPhotoItem>
)

class BatchPhotoRunner(
    private val preparer: PhotoPreparer,
    private val context: Context? = null
) {
    private val mutex = Mutex()

    private var _batchState: BatchState = BatchState.Draft
    private var _lockedMode: PhotoQualityMode? = null
    private var _lockedVideoMode: QualityMode? = null
    private var _mediaType: BatchMediaType = BatchMediaType.PHOTO
    private val _items = mutableListOf<BatchPhotoItem>()

    var onSnapshotChanged: ((BatchPhotoQueueSnapshot) -> Unit)? = null

    private fun notifySnapshot(snapshot: BatchPhotoQueueSnapshot) {
        try {
            onSnapshotChanged?.invoke(snapshot)
        } catch (_: Throwable) {}
    }

    suspend fun getSnapshot(): BatchPhotoQueueSnapshot = mutex.withLock {
        BatchPhotoQueueSnapshot(
            state = _batchState,
            lockedMode = _lockedMode,
            lockedVideoMode = _lockedVideoMode,
            mediaType = _mediaType,
            items = _items.toList()
        )
    }

    suspend fun initializeQueue(
        identifiers: List<String>,
        mediaType: BatchMediaType = BatchMediaType.PHOTO,
        durationMap: Map<String, Long> = emptyMap()
    ): Boolean {
        var snapshotToNotify: BatchPhotoQueueSnapshot? = null
        val success = mutex.withLock {
            if (_batchState != BatchState.Draft && _batchState != BatchState.Finished) return@withLock false

            val policy = BatchPhotoSelectionPolicy.validateAndDeduplicate(identifiers)
            if (!policy.isValidForStart && identifiers.isNotEmpty()) return@withLock false

            _items.clear()
            _mediaType = mediaType
            policy.acceptedIdentifiers.forEachIndexed { index, id ->
                _items.add(
                    BatchPhotoItem(
                        id = "item_${index + 1}_$id",
                        sourceIdentifier = id,
                        originalOrderIndex = index,
                        mediaType = mediaType,
                        durationMs = durationMap[id]
                    )
                )
            }
            _batchState = BatchState.Draft
            _lockedMode = null
            _lockedVideoMode = null
            snapshotToNotify = BatchPhotoQueueSnapshot(
                state = _batchState,
                lockedMode = _lockedMode,
                lockedVideoMode = _lockedVideoMode,
                mediaType = _mediaType,
                items = _items.toList()
            )
            true
        }

        snapshotToNotify?.let { notifySnapshot(it) }
        return success
    }

    suspend fun start(photoMode: PhotoQualityMode? = null, videoMode: QualityMode? = null): Boolean {
        var snapshotToNotify: BatchPhotoQueueSnapshot? = null
        val canStart = mutex.withLock {
            if (_batchState != BatchState.Draft) false
            else if (_items.size < 2) false
            else {
                _batchState = BatchState.Running
                _lockedMode = photoMode
                _lockedVideoMode = videoMode
                snapshotToNotify = BatchPhotoQueueSnapshot(
                    state = _batchState,
                    lockedMode = _lockedMode,
                    lockedVideoMode = _lockedVideoMode,
                    mediaType = _mediaType,
                    items = _items.toList()
                )
                true
            }
        }

        snapshotToNotify?.let { notifySnapshot(it) }
        if (!canStart) return false

        runLoop()
        return true
    }

    suspend fun stopAfterCurrent(): StopResult {
        var snapshotToNotify: BatchPhotoQueueSnapshot? = null
        val result = mutex.withLock {
            when (_batchState) {
                BatchState.Running -> {
                    _batchState = BatchState.Stopping
                    _items.forEachIndexed { index, item ->
                        if (item.status is BatchItemStatus.Waiting) {
                            _items[index] = item.copy(
                                status = BatchItemStatus.Skipped(ItemSkipReason.UserStopped)
                            )
                        }
                    }
                    if (_items.none { it.status is BatchItemStatus.Processing }) {
                        _batchState = BatchState.Finished
                    }
                    snapshotToNotify = BatchPhotoQueueSnapshot(
                        state = _batchState,
                        lockedMode = _lockedMode,
                        lockedVideoMode = _lockedVideoMode,
                        mediaType = _mediaType,
                        items = _items.toList()
                    )
                    StopResult.ACCEPTED
                }
                BatchState.Stopping -> StopResult.ALREADY_STOPPING
                else -> StopResult.NOT_RUNNING
            }
        }

        snapshotToNotify?.let { notifySnapshot(it) }
        return result
    }

    suspend fun retryFailed(): RetryResult {
        var eligibleCount = 0
        var snapshotToNotify: BatchPhotoQueueSnapshot? = null

        val canStartRetry = mutex.withLock {
            if (_batchState != BatchState.Finished) return RetryResult(RetryResultCode.INVALID_STATE, 0)
            if (_lockedMode == null && _lockedVideoMode == null) return RetryResult(RetryResultCode.INVALID_STATE, 0)

            _items.forEachIndexed { index, item ->
                if (item.status is BatchItemStatus.Failed && isRetryEligible(item.failureCategory)) {
                    _items[index] = item.copy(status = BatchItemStatus.Waiting)
                    eligibleCount++
                }
            }

            if (eligibleCount == 0) {
                return RetryResult(RetryResultCode.NO_ELIGIBLE_FAILURES, 0)
            }

            _batchState = BatchState.Running
            snapshotToNotify = BatchPhotoQueueSnapshot(
                state = _batchState,
                lockedMode = _lockedMode,
                lockedVideoMode = _lockedVideoMode,
                mediaType = _mediaType,
                items = _items.toList()
            )
            true
        }

        snapshotToNotify?.let { notifySnapshot(it) }
        if (!canStartRetry) return RetryResult(RetryResultCode.INVALID_STATE, 0)

        runLoop()
        return RetryResult(RetryResultCode.STARTED, eligibleCount)
    }

    private suspend fun claimNextItem(): Pair<Int, BatchPhotoItem>? {
        var finishedSnapshotToNotify: BatchPhotoQueueSnapshot? = null
        var claimedPair: Pair<Int, BatchPhotoItem>? = null
        var claimedSnapshotToNotify: BatchPhotoQueueSnapshot? = null

        mutex.withLock {
            if (_batchState != BatchState.Running) return null
            val index = _items.indexOfFirst { it.status is BatchItemStatus.Waiting }
            if (index == -1) {
                _batchState = BatchState.Finished
                finishedSnapshotToNotify = BatchPhotoQueueSnapshot(
                    state = _batchState,
                    lockedMode = _lockedMode,
                    lockedVideoMode = _lockedVideoMode,
                    mediaType = _mediaType,
                    items = _items.toList()
                )
                return@withLock null
            }
            val claimed = _items[index].copy(status = BatchItemStatus.Processing)
            _items[index] = claimed
            claimedPair = Pair(index, claimed)
            claimedSnapshotToNotify = BatchPhotoQueueSnapshot(
                state = _batchState,
                lockedMode = _lockedMode,
                lockedVideoMode = _lockedVideoMode,
                mediaType = _mediaType,
                items = _items.toList()
            )
        }

        if (finishedSnapshotToNotify != null) {
            notifySnapshot(finishedSnapshotToNotify!!)
            return null
        }

        if (claimedSnapshotToNotify != null) {
            notifySnapshot(claimedSnapshotToNotify!!)
        }

        return claimedPair
    }

    private suspend fun recordResultAndCheckContinue(
        index: Int,
        result: BatchPhotoPreparationResult
    ): Boolean {
        var snapshotToNotify: BatchPhotoQueueSnapshot? = null
        var shouldContinue = true

        mutex.withLock {
            when (result) {
                is BatchPhotoPreparationResult.Success -> {
                    _items[index] = _items[index].copy(
                        status = BatchItemStatus.Done(result)
                    )
                }
                is BatchPhotoPreparationResult.Failure -> {
                    when (result.category) {
                        PhotoProcessingFailure.UnsupportedFormat -> {
                            _items[index] = _items[index].copy(
                                status = BatchItemStatus.Skipped(ItemSkipReason.UnsupportedFormat)
                            )
                        }
                        PhotoProcessingFailure.SourceTooLarge -> {
                            _items[index] = _items[index].copy(
                                status = BatchItemStatus.Skipped(ItemSkipReason.SourceTooLarge)
                            )
                        }
                        PhotoProcessingFailure.OutOfMemory -> {
                            _items[index] = _items[index].copy(
                                status = BatchItemStatus.Failed(result.category)
                            )
                            _items.forEachIndexed { idx, itm ->
                                if (itm.status is BatchItemStatus.Waiting) {
                                    _items[idx] = itm.copy(
                                        status = BatchItemStatus.Skipped(ItemSkipReason.FatalFailure)
                                    )
                                }
                            }
                            _batchState = BatchState.Finished
                            shouldContinue = false
                        }
                        else -> {
                            _items[index] = _items[index].copy(
                                status = BatchItemStatus.Failed(result.category)
                            )
                        }
                    }
                }
            }

            if (_batchState == BatchState.Stopping) {
                _items.forEachIndexed { idx, itm ->
                    if (itm.status is BatchItemStatus.Waiting) {
                        _items[idx] = itm.copy(
                            status = BatchItemStatus.Skipped(ItemSkipReason.UserStopped)
                        )
                    }
                }
                _batchState = BatchState.Finished
                shouldContinue = false
            }

            snapshotToNotify = BatchPhotoQueueSnapshot(
                state = _batchState,
                lockedMode = _lockedMode,
                lockedVideoMode = _lockedVideoMode,
                mediaType = _mediaType,
                items = _items.toList()
            )
        }

        snapshotToNotify?.let { notifySnapshot(it) }
        return shouldContinue
    }

    private suspend fun runLoop() {
        while (true) {
            val claim = claimNextItem() ?: break
            val index = claim.first
            val item = claim.second

            val prepResult = if (item.mediaType == BatchMediaType.VIDEO && context != null) {
                val videoMode = mutex.withLock { _lockedVideoMode } ?: QualityMode.FULL_HD
                val uri = item.sourceIdentifier.toUri()
                val durationMs = item.durationMs ?: run {
                    var d = 0L
                    val retriever = android.media.MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        d = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    } catch (_: Exception) {}
                    finally { try { retriever.release() } catch (_: Exception) {} }
                    d
                }

                val isPortrait = true
                val modeName = videoMode.name
                val bitrateKbps = videoMode.bitRateKbps
                val splitTimeSec = videoMode.splitTime

                val videoResult = VideoProcessor.processVideo(
                    context = context,
                    inputUri = uri,
                    durationMs = durationMs,
                    isPortrait = isPortrait,
                    modeName = modeName,
                    bitrateKbps = bitrateKbps,
                    splitTimeSec = splitTimeSec,
                    preserveOriginal = false,
                    progressCallback = {}
                )

                if (videoResult.success && videoResult.outputFiles.isNotEmpty()) {
                    val savedUris = mutableListOf<String>()
                    var totalOutputBytes = 0L
                    val isSplit = videoResult.outputFiles.size > 1
                    val baseName = "HD_Status_${System.currentTimeMillis()}"

                    videoResult.outputFiles.forEachIndexed { idx, file ->
                        val partName = if (isSplit) "${baseName}_part${idx + 1}.mp4" else "$baseName.mp4"
                        val fileBytes = if (file.exists()) file.length() else 0L
                        val savedUri = MediaStoreHelper.saveVideoToGallery(context, file, partName)
                        if (savedUri != null) {
                            savedUris.add(savedUri.toString())
                            totalOutputBytes += fileBytes
                        }
                        if (file.exists()) file.delete()
                    }

                    if (savedUris.isNotEmpty()) {
                        BatchPhotoPreparationResult.Success(
                            outputIdentifier = savedUris.first(),
                            outputWidth = if (isPortrait) videoMode.maxW else videoMode.maxH,
                            outputHeight = if (isPortrait) videoMode.maxH else videoMode.maxW,
                            outputSize = totalOutputBytes,
                            outputDurationMs = durationMs
                        )
                    } else {
                        BatchPhotoPreparationResult.Failure(PhotoProcessingFailure.SaveFailed)
                    }
                } else {
                    BatchPhotoPreparationResult.Failure(
                        PhotoProcessingFailure.ProcessingFailed(videoResult.errorMsg ?: "Video processing failed")
                    )
                }
            } else {
                val mode = mutex.withLock { _lockedMode } ?: PhotoQualityMode.STATUS_HD
                preparer.prepare(
                    sourceUri = item.sourceIdentifier,
                    mode = mode,
                    destination = PhotoDestination.Batch
                )
            }

            val shouldContinue = recordResultAndCheckContinue(index, prepResult)
            if (!shouldContinue) break
        }
    }

    private fun isRetryEligible(failure: PhotoProcessingFailure?): Boolean {
        return when (failure) {
            PhotoProcessingFailure.SaveFailed,
            is PhotoProcessingFailure.ProcessingFailed -> true
            else -> false
        }
    }
}
