package com.techwin.statushd

import android.app.Application
import android.content.Context
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import com.techwin.statushd.feature.recent.RecentCreationsMetadataReader
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import com.techwin.statushd.storage.AndroidSourceSizeProvider
import com.techwin.statushd.storage.AvailableStorageProvider
import com.techwin.statushd.storage.PhotoEstimateInput
import com.techwin.statushd.storage.SourceSizeProvider
import com.techwin.statushd.storage.StorageEstimatePolicy
import com.techwin.statushd.storage.StorageLowWarning
import com.techwin.statushd.storage.StoragePreflightChecker
import com.techwin.statushd.storage.StoragePreflightGate
import com.techwin.statushd.storage.StoragePreflightPrompt
import com.techwin.statushd.storage.StoragePreflightTestHooks
import com.techwin.statushd.storage.VideoEstimateInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface BatchPhotoUiEvent {
    data class ShowMessage(val message: String) : BatchPhotoUiEvent
}

class BatchPhotoPreflightController(
    private val scope: CoroutineScope,
    private val runner: BatchPhotoRunner,
    private val sourceSizeProvider: SourceSizeProvider,
    storagePreflightChecker: StoragePreflightChecker,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val context: Context? = null,
    private val recentCreationsRepository: RecentCreationsRepository? = null
) {
    private val _snapshot = MutableStateFlow<BatchPhotoQueueSnapshot?>(null)
    val snapshot: StateFlow<BatchPhotoQueueSnapshot?> = _snapshot.asStateFlow()

    private val _uiEvents = MutableStateFlow<BatchPhotoUiEvent?>(null)
    val uiEvents: StateFlow<BatchPhotoUiEvent?> = _uiEvents.asStateFlow()

    private val _draftMode = MutableStateFlow(PhotoQualityMode.STATUS_HD)
    val draftMode: StateFlow<PhotoQualityMode> = _draftMode.asStateFlow()

    private val _draftVideoMode = MutableStateFlow(QualityMode.FULL_HD)
    val draftVideoMode: StateFlow<QualityMode> = _draftVideoMode.asStateFlow()

    private val preflightGate = StoragePreflightGate(
        scope = scope,
        storagePreflightChecker = storagePreflightChecker
    )

    val preflightPrompt: StateFlow<StoragePreflightPrompt?> = preflightGate.prompt
    val isCheckingStorage: StateFlow<Boolean> = preflightGate.isChecking
    val lowStorageWarning: StateFlow<StorageLowWarning?> = preflightGate.lowStorageWarning

    init {
        runner.onSnapshotChanged = { newSnapshot ->
            _snapshot.value = newSnapshot
            if (newSnapshot.state == BatchState.Finished) {
                preflightGate.clearWarning()
                recordFinishedBatch(newSnapshot)
            }
        }
    }

    private fun recordFinishedBatch(snapshot: BatchPhotoQueueSnapshot) {
        val repo = recentCreationsRepository ?: return
        val currentContext = context ?: return
        val doneItems = snapshot.items.filter { it.status is BatchItemStatus.Done }
        if (doneItems.isEmpty()) return

        val isVideo = snapshot.mediaType == BatchMediaType.VIDEO
        val now = System.currentTimeMillis()

        scope.launch(ioDispatcher) {
            try {
                val creations = doneItems.mapIndexed { index, item ->
                    val done = item.status as BatchItemStatus.Done
                    val uriStr = done.outputData.outputIdentifier
                    val parsedUri = uriStr.toUri()

                    if (isVideo) {
                        val metadata = RecentCreationsMetadataReader.readVideoMetadata(
                            context = currentContext,
                            uri = parsedUri,
                            knownDurationMs = done.outputData.outputDurationMs ?: item.durationMs ?: 0L,
                            knownWidth = done.outputData.outputWidth,
                            knownHeight = done.outputData.outputHeight
                        )
                        RecentCreation(
                            id = RecentCreation.generateId(uriStr),
                            outputUri = uriStr,
                            mediaType = RecentCreationMediaType.VIDEO,
                            origin = RecentCreationOrigin.BATCH_VIDEO,
                            outputMode = _draftVideoMode.value.name,
                            mimeType = metadata.mimeType ?: "video/mp4",
                            displayName = metadata.displayName,
                            sizeBytes = metadata.sizeBytes ?: done.outputData.outputSize,
                            width = metadata.width ?: done.outputData.outputWidth,
                            height = metadata.height ?: done.outputData.outputHeight,
                            durationMs = metadata.durationMs ?: done.outputData.outputDurationMs ?: item.durationMs,
                            videoPartIndex = null,
                            videoPartCount = null,
                            createdAtEpochMs = now + index,
                            availability = RecentCreationAvailability.AVAILABLE
                        )
                    } else {
                        val metadata = RecentCreationsMetadataReader.readPhotoMetadata(
                            context = currentContext,
                            uri = parsedUri,
                            knownWidth = done.outputData.outputWidth,
                            knownHeight = done.outputData.outputHeight,
                            knownSize = done.outputData.outputSize
                        )
                        RecentCreation(
                            id = RecentCreation.generateId(uriStr),
                            outputUri = uriStr,
                            mediaType = RecentCreationMediaType.PHOTO,
                            origin = RecentCreationOrigin.BATCH_PHOTO,
                            outputMode = _draftMode.value.name,
                            mimeType = metadata.mimeType ?: "image/jpeg",
                            displayName = metadata.displayName,
                            sizeBytes = metadata.sizeBytes ?: done.outputData.outputSize,
                            width = metadata.width ?: done.outputData.outputWidth,
                            height = metadata.height ?: done.outputData.outputHeight,
                            durationMs = null,
                            videoPartIndex = null,
                            videoPartCount = null,
                            createdAtEpochMs = now + index,
                            availability = RecentCreationAvailability.AVAILABLE
                        )
                    }
                }
                repo.recordAllIfAbsent(creations)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Secondary bookkeeping never alters UI state or batch outcome
            }
        }
    }

    fun initializeQueue(
        identifiers: List<String>,
        mediaType: BatchMediaType = BatchMediaType.PHOTO,
        durationMap: Map<String, Long> = emptyMap()
    ) {
        preflightGate.clearAll()
        _draftMode.value = PhotoQualityMode.STATUS_HD
        _draftVideoMode.value = QualityMode.FULL_HD
        scope.launch {
            val typeLabel = if (mediaType == BatchMediaType.VIDEO) "videos" else "photos"
            if (identifiers.size > 10) {
                _uiEvents.value = BatchPhotoUiEvent.ShowMessage("FrameForge can prepare up to 10 $typeLabel at once.")
                return@launch
            }

            val success = runner.initializeQueue(identifiers, mediaType, durationMap)
            if (!success && identifiers.isNotEmpty() && identifiers.size == 1) {
                _uiEvents.value = BatchPhotoUiEvent.ShowMessage("Select at least 2 $typeLabel for a batch.")
            }
        }
    }

    fun setDraftMode(mode: PhotoQualityMode) {
        if (_snapshot.value?.state != BatchState.Draft || preflightGate.isChecking.value) return
        preflightGate.dismissPrompt()
        _draftMode.value = mode
    }

    fun setDraftVideoMode(mode: QualityMode) {
        if (_snapshot.value?.state != BatchState.Draft || preflightGate.isChecking.value) return
        preflightGate.dismissPrompt()
        _draftVideoMode.value = mode
    }

    fun startBatch(photoMode: PhotoQualityMode? = null, videoMode: QualityMode? = null) {
        val current = _snapshot.value ?: return
        if (current.state != BatchState.Draft || current.items.size < 2) return

        if (photoMode != null) _draftMode.value = photoMode
        if (videoMode != null) _draftVideoMode.value = videoMode

        val isVideo = current.mediaType == BatchMediaType.VIDEO

        preflightGate.requestStart(
            canStart = {
                val snap = _snapshot.value
                snap != null && snap.state == BatchState.Draft && snap.items.size >= 2
            },
            estimateRequired = {
                val items = _snapshot.value?.items.orEmpty()
                    .take(StorageEstimatePolicy.MAX_BATCH_ITEMS)
                if (isVideo) {
                    val inputs = items.map { item ->
                        VideoEstimateInput(
                            sourceSizeBytes = sourceSizeProvider.querySizeBytes(item.sourceIdentifier),
                            durationMs = item.durationMs ?: 15000L,
                            width = 1080,
                            height = 1920,
                            sourceBitrateKbps = _draftVideoMode.value.bitRateKbps,
                            isPortrait = true,
                            mode = _draftVideoMode.value
                        )
                    }
                    StorageEstimatePolicy.estimateBatchVideos(inputs)
                } else {
                    val inputs = items.map { item ->
                        PhotoEstimateInput(
                            sourceSizeBytes = sourceSizeProvider.querySizeBytes(item.sourceIdentifier)
                        )
                    }
                    StorageEstimatePolicy.estimateBatchPhotos(inputs, _draftMode.value)
                }
            },
            onProceed = {
                val pMode = _draftMode.value
                val vMode = _draftVideoMode.value
                scope.launch(ioDispatcher) {
                    runner.start(pMode, vMode)
                }
            }
        )
    }

    fun continueAfterUnavailableStorage() {
        preflightGate.continueAfterUnavailable()
    }

    fun dismissStoragePrompt() {
        preflightGate.dismissPrompt()
    }

    fun stopAfterCurrent() {
        scope.launch {
            runner.stopAfterCurrent()
        }
    }

    fun retryFailed() {
        scope.launch(ioDispatcher) {
            runner.retryFailed()
        }
    }

    fun reset() {
        preflightGate.clearAll()
        _draftMode.value = PhotoQualityMode.STATUS_HD
        _draftVideoMode.value = QualityMode.FULL_HD
        scope.launch {
            runner.initializeQueue(emptyList())
            _snapshot.value = null
        }
    }

    fun clearEvent() {
        _uiEvents.value = null
    }
}

class BatchPhotoViewModel @JvmOverloads constructor(
    application: Application,
    availableStorageProvider: AvailableStorageProvider = StoragePreflightTestHooks.resolveStorageProvider(application),
    sourceSizeProvider: SourceSizeProvider = AndroidSourceSizeProvider(application),
    preparer: PhotoPreparer = AndroidPhotoPreparer(PhotoProcessor(application)),
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    recentCreationsRepository: RecentCreationsRepository = RecentCreationsRepository.getInstance(application)
) : AndroidViewModel(application) {

    private val controller = BatchPhotoPreflightController(
        scope = viewModelScope,
        runner = BatchPhotoRunner(preparer, application),
        sourceSizeProvider = sourceSizeProvider,
        storagePreflightChecker = StoragePreflightChecker(availableStorageProvider),
        ioDispatcher = ioDispatcher,
        context = application,
        recentCreationsRepository = recentCreationsRepository
    )

    val snapshot: StateFlow<BatchPhotoQueueSnapshot?> = controller.snapshot
    val uiEvents: StateFlow<BatchPhotoUiEvent?> = controller.uiEvents
    val draftMode: StateFlow<PhotoQualityMode> = controller.draftMode
    val draftVideoMode: StateFlow<QualityMode> = controller.draftVideoMode
    val preflightPrompt: StateFlow<StoragePreflightPrompt?> = controller.preflightPrompt
    val isCheckingStorage: StateFlow<Boolean> = controller.isCheckingStorage
    val lowStorageWarning: StateFlow<StorageLowWarning?> = controller.lowStorageWarning

    fun initializeQueue(
        identifiers: List<String>,
        mediaType: BatchMediaType = BatchMediaType.PHOTO,
        durationMap: Map<String, Long> = emptyMap()
    ) = controller.initializeQueue(identifiers, mediaType, durationMap)

    fun setDraftMode(mode: PhotoQualityMode) = controller.setDraftMode(mode)
    fun setDraftVideoMode(mode: QualityMode) = controller.setDraftVideoMode(mode)
    fun startBatch(photoMode: PhotoQualityMode? = null, videoMode: QualityMode? = null) = controller.startBatch(photoMode, videoMode)
    fun continueAfterUnavailableStorage() = controller.continueAfterUnavailableStorage()
    fun dismissStoragePrompt() = controller.dismissStoragePrompt()
    fun stopAfterCurrent() = controller.stopAfterCurrent()
    fun retryFailed() = controller.retryFailed()
    fun reset() = controller.reset()
    fun clearEvent() = controller.clearEvent()
}
