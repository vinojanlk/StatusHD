package com.techwin.statushd

import android.app.Application
import android.net.Uri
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface PhotoUiState {
    object Idle : PhotoUiState
    data class Selected(
        val uri: Uri,
        val fileName: String,
        val inputWidth: Int,
        val inputHeight: Int,
        val inputSize: Long,
        val mode: PhotoQualityMode = PhotoQualityMode.STATUS_HD
    ) : PhotoUiState
    data class Processing(val progress: Int) : PhotoUiState
    object Saving : PhotoUiState
    object Canceling : PhotoUiState
    data class Saved(
        val outputUri: Uri,
        val outputWidth: Int,
        val outputHeight: Int,
        val outputSize: Long
    ) : PhotoUiState
    data class Error(val message: String) : PhotoUiState
}

enum class PhotoQualityMode(val title: String, val desc: String, val quality: Int) {
    STATUS_HD("Status HD", "Fit within 1080x1920 (Portrait/Square) or 1920x1080 (Landscape), Quality 90", 90),
    SMALLER_FILE("Smaller File", "Same dimensions, Quality 80", 80)
}

interface PhotoProcessorGateway {
    suspend fun inspectSource(uri: Uri): PhotoInspectionResult
    suspend fun preparePhoto(
        sourceUri: Uri,
        mode: PhotoQualityMode,
        destination: PhotoDestination,
        cropRect: CropRect? = null,
        onProgress: (Int) -> Unit
    ): PhotoProcessingResult
}

private class DefaultPhotoProcessorGateway(
    private val processor: PhotoProcessor
) : PhotoProcessorGateway {
    override suspend fun inspectSource(uri: Uri): PhotoInspectionResult =
        processor.inspectSource(uri)

    override suspend fun preparePhoto(
        sourceUri: Uri,
        mode: PhotoQualityMode,
        destination: PhotoDestination,
        cropRect: CropRect?,
        onProgress: (Int) -> Unit
    ): PhotoProcessingResult =
        processor.preparePhoto(
            sourceUri = sourceUri,
            mode = mode,
            destination = destination,
            cropRect = cropRect,
            onProgress = onProgress
        )
}

class PhotoViewModel @JvmOverloads constructor(
    application: Application,
    availableStorageProvider: AvailableStorageProvider = StoragePreflightTestHooks.resolveStorageProvider(application),
    private val sourceSizeProvider: SourceSizeProvider = AndroidSourceSizeProvider(application),
    private val processorGateway: PhotoProcessorGateway = DefaultPhotoProcessorGateway(PhotoProcessor(application)),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val recentCreationsRepository: RecentCreationsRepository = RecentCreationsRepository.getInstance(application),
    private val proofGateway: ProofGateway = DefaultProofGateway(application, ioDispatcher)
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<PhotoUiState>(PhotoUiState.Idle)
    val uiState: StateFlow<PhotoUiState> = _uiState.asStateFlow()

    private val _proofState = MutableStateFlow(PhotoProofUiState())
    val proofState: StateFlow<PhotoProofUiState> = _proofState.asStateFlow()

    private val _smartCropState = MutableStateFlow(SmartCropUiState())
    val smartCropState: StateFlow<SmartCropUiState> = _smartCropState.asStateFlow()

    private val _isCaptionStudioOpen = MutableStateFlow(false)
    val isCaptionStudioOpen: StateFlow<Boolean> = _isCaptionStudioOpen.asStateFlow()

    private val _captionDraft = MutableStateFlow(
        PhotoCaptionDraft(
            text = "",
            style = PhotoCaptionStyle.SIGNAL,
            anchor = PhotoCaptionAnchor.BOTTOM_CENTER,
            sizeFraction = 0.05f,
            background = PhotoCaptionBackground.TRANSLUCENT
        )
    )
    val captionDraft: StateFlow<PhotoCaptionDraft> = _captionDraft.asStateFlow()

    val impactPreview: StateFlow<ModeImpactPreview?> = kotlinx.coroutines.flow.combine(uiState, smartCropState) { state, crop ->
            if (state is PhotoUiState.Selected && state.inputWidth > 0 && state.inputHeight > 0) {
                try {
                    ModeImpactPreviewPolicy.calculate(state.inputWidth, state.inputHeight, crop.cropState?.normalizedCrop)
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    private val preflightGate = StoragePreflightGate(
        scope = viewModelScope,
        storagePreflightChecker = StoragePreflightChecker(availableStorageProvider)
    )

    val preflightPrompt: StateFlow<StoragePreflightPrompt?> = preflightGate.prompt
    val isCheckingStorage: StateFlow<Boolean> = preflightGate.isChecking
    val lowStorageWarning: StateFlow<StorageLowWarning?> = preflightGate.lowStorageWarning

    private var currentJob: Job? = null
    private var proofJob: Job? = null
    private var smartCropJob: Job? = null
    private var lastSelectedState: PhotoUiState.Selected? = null
    private var lastSavedMode: PhotoQualityMode? = null
    private var activeSessionSourceUri: Uri? = null

    val savedQualityMode: PhotoQualityMode
        get() = lastSavedMode ?: lastSelectedState?.mode ?: PhotoQualityMode.STATUS_HD

    fun selectPhoto(uri: Uri) {
        if (currentJob?.isActive == true || preflightGate.isChecking.value) return
        preflightGate.clearAll()
        clearProofStateInternal()

        viewModelScope.launch(ioDispatcher) {
            when (val result = processorGateway.inspectSource(uri)) {
                is PhotoInspectionResult.Success -> {
                    val selectedState = PhotoUiState.Selected(
                        uri = result.uri,
                        fileName = result.fileName,
                        inputWidth = result.width,
                        inputHeight = result.height,
                        inputSize = result.size
                    )
                    lastSelectedState = selectedState
                    activeSessionSourceUri = result.uri
                    _uiState.value = selectedState
                }
                is PhotoInspectionResult.Failure -> {
                    activeSessionSourceUri = null
                    _uiState.value = PhotoUiState.Error(PhotoProcessingUiMapper.mapFailureToUserMessage(result.failure))
                }
            }
        }
    }

    fun setMode(mode: PhotoQualityMode) {
        if (currentJob?.isActive == true || preflightGate.isChecking.value) return
        val currentState = _uiState.value
        if (currentState is PhotoUiState.Selected) {
            preflightGate.dismissPrompt()
            val updated = currentState.copy(mode = mode)
            lastSelectedState = updated
            _uiState.value = updated
        }
    }

    fun startProcessing() {
        val currentState = _uiState.value
        if (currentState !is PhotoUiState.Selected) return
        if (!PhotoStateReducer.canStartProcessing(currentState, currentJob?.isActive == true)) return

        preflightGate.requestStart(
            canStart = {
                val latest = _uiState.value
                latest is PhotoUiState.Selected &&
                    PhotoStateReducer.canStartProcessing(latest, currentJob?.isActive == true)
            },
            estimateRequired = {
                val latest = _uiState.value as? PhotoUiState.Selected ?: currentState
                val queriedSize = sourceSizeProvider.querySizeBytes(latest.uri.toString())
                val effectiveSourceSize = queriedSize ?: latest.inputSize.takeIf { it > 0L }
                StorageEstimatePolicy.estimateSinglePhoto(
                    input = PhotoEstimateInput(
                        sourceSizeBytes = effectiveSourceSize,
                        width = latest.inputWidth,
                        height = latest.inputHeight
                    ),
                    mode = latest.mode
                )
            },
            onProceed = {
                val latest = _uiState.value as? PhotoUiState.Selected ?: return@requestStart
                launchPhotoProcessing(latest, null)
            }
        )
    }

    fun prepareCroppedPhoto() {
        val currentState = _uiState.value
        if (currentState !is PhotoUiState.Saved) return
        val originalSelectedState = lastSelectedState ?: return
        val cropState = _smartCropState.value.cropState ?: return
        val cropRect = cropState.normalizedCrop

        if (!SmartCropGeometry.isEffectiveCrop(cropRect)) {
            closeSmartCrop()
            return
        }

        if (currentJob?.isActive == true || preflightGate.isChecking.value) return

        closeSmartCrop()

        // Return to Selected state temporarily to show progress
        _uiState.value = originalSelectedState

        preflightGate.requestStart(
            canStart = {
                val latest = _uiState.value
                latest is PhotoUiState.Selected && currentJob?.isActive != true
            },
            estimateRequired = {
                val queriedSize = sourceSizeProvider.querySizeBytes(originalSelectedState.uri.toString())
                val effectiveSourceSize = queriedSize ?: originalSelectedState.inputSize.takeIf { it > 0L }

                // For StorageEstimatePolicy, we need the cropped pixel dimensions
                val pixelCrop = SmartCropGeometry.toPixelCropRect(
                    originalSelectedState.inputWidth,
                    originalSelectedState.inputHeight,
                    cropRect
                )

                val croppedW = pixelCrop?.width ?: originalSelectedState.inputWidth
                val croppedH = pixelCrop?.height ?: originalSelectedState.inputHeight

                StorageEstimatePolicy.estimateSinglePhoto(
                    input = PhotoEstimateInput(
                        sourceSizeBytes = effectiveSourceSize,
                        width = croppedW,
                        height = croppedH
                    ),
                    mode = originalSelectedState.mode
                )
            },
            onProceed = {
                val latest = _uiState.value as? PhotoUiState.Selected ?: return@requestStart
                launchPhotoProcessing(latest, cropRect)
            }
        )
    }

    fun continueAfterUnavailableStorage() {
        preflightGate.continueAfterUnavailable()
    }

    fun dismissStoragePrompt() {
        preflightGate.dismissPrompt()
    }

    fun openCaptionStudio() {
        _isCaptionStudioOpen.value = true
    }

    fun closeCaptionStudio() {
        _isCaptionStudioOpen.value = false
    }

    fun updateCaptionText(text: String) {
        _captionDraft.value = _captionDraft.value.copy(text = text)
    }

    fun updateCaptionStyle(style: PhotoCaptionStyle) {
        _captionDraft.value = _captionDraft.value.copy(style = style)
    }

    fun updateCaptionAnchor(anchor: PhotoCaptionAnchor) {
        _captionDraft.value = _captionDraft.value.copy(anchor = anchor)
    }

    fun updateCaptionSizeFraction(sizeFraction: Float) {
        val clamped = PhotoCaptionPolicy.clampSizeFraction(sizeFraction)
        _captionDraft.value = _captionDraft.value.copy(sizeFraction = clamped)
    }

    fun updateCaptionBackground(background: PhotoCaptionBackground) {
        _captionDraft.value = _captionDraft.value.copy(background = background)
    }

    fun resetCaptionDraft() {
        _captionDraft.value = PhotoCaptionDraft(
            text = "",
            style = PhotoCaptionStyle.SIGNAL,
            anchor = PhotoCaptionAnchor.BOTTOM_CENTER,
            sizeFraction = 0.05f,
            background = PhotoCaptionBackground.TRANSLUCENT
        )
    }

    private fun launchPhotoProcessing(selectedState: PhotoUiState.Selected, cropRect: CropRect?) {
        if (!PhotoStateReducer.canStartProcessing(selectedState, currentJob?.isActive == true)) return
        _uiState.value = PhotoUiState.Processing(0)

        val uri = selectedState.uri
        val mode = selectedState.mode
        activeSessionSourceUri = uri

        val job = viewModelScope.launch(ioDispatcher) {
            try {
                val result = processorGateway.preparePhoto(
                    sourceUri = uri,
                    mode = mode,
                    destination = PhotoDestination.Single,
                    cropRect = cropRect,
                    onProgress = { progress ->
                        if (progress >= 70) {
                            _uiState.value = PhotoUiState.Saving
                        } else {
                            _uiState.value = PhotoUiState.Processing(progress)
                        }
                    }
                )

                when (result) {
                    is PhotoProcessingResult.Success -> {
                        preflightGate.clearWarning()
                        lastSavedMode = mode
                        _uiState.value = PhotoUiState.Saved(
                            outputUri = result.outputUri,
                            outputWidth = result.outputWidth,
                            outputHeight = result.outputHeight,
                            outputSize = result.outputSize
                        )
                        viewModelScope.launch(ioDispatcher) {
                            try {
                                val metadata = RecentCreationsMetadataReader.readPhotoMetadata(
                                    context = getApplication(),
                                    uri = result.outputUri,
                                    knownWidth = result.outputWidth,
                                    knownHeight = result.outputHeight,
                                    knownSize = result.outputSize
                                )
                                val entry = RecentCreation(
                                    id = RecentCreation.generateId(result.outputUri.toString()),
                                    outputUri = result.outputUri.toString(),
                                    mediaType = RecentCreationMediaType.PHOTO,
                                    origin = RecentCreationOrigin.SINGLE_PHOTO,
                                    outputMode = mode.name,
                                    mimeType = metadata.mimeType ?: "image/jpeg",
                                    displayName = metadata.displayName,
                                    sizeBytes = metadata.sizeBytes ?: result.outputSize,
                                    width = metadata.width ?: result.outputWidth,
                                    height = metadata.height ?: result.outputHeight,
                                    durationMs = null,
                                    videoPartIndex = null,
                                    videoPartCount = null,
                                    createdAtEpochMs = System.currentTimeMillis(),
                                    availability = RecentCreationAvailability.AVAILABLE
                                )
                                recentCreationsRepository.record(entry)
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (_: Exception) {}
                        }
                    }
                    is PhotoProcessingResult.Failure -> {
                        preflightGate.clearWarning()
                        if (result.failure != PhotoProcessingFailure.Canceled) {
                            _uiState.value = PhotoUiState.Error(PhotoProcessingUiMapper.mapFailureToUserMessage(result.failure))
                        }
                    }
                }
            } finally {
                if (currentJob == coroutineContext[Job]) {
                    currentJob = null
                }
            }
        }
        currentJob = job
    }

    fun cancelProcessing() {
        val jobToCancel = currentJob ?: return
        if (!jobToCancel.isActive) return

        val currentState = _uiState.value
        _uiState.value = PhotoStateReducer.onCancelRequested(currentState)

        val previousSelected = lastSelectedState

        viewModelScope.launch {
            try {
                jobToCancel.cancelAndJoin()
            } finally {
                if (currentJob == jobToCancel) {
                    currentJob = null
                }
                preflightGate.clearWarning()
                _uiState.value = PhotoStateReducer.onCancelCompleted(previousSelected)
            }
        }
    }

    fun openProof() {
        val saved = _uiState.value as? PhotoUiState.Saved ?: return
        proofJob?.cancel()

        val sourceUri = activeSessionSourceUri
        val selected = lastSelectedState
        val modeLabel = (lastSavedMode ?: selected?.mode ?: PhotoQualityMode.STATUS_HD).title

        val baselineFacts = ProofFactsCalculator.calculate(
            sourceWidth = selected?.inputWidth,
            sourceHeight = selected?.inputHeight,
            sourceBytes = selected?.inputSize,
            outputWidth = saved.outputWidth,
            outputHeight = saved.outputHeight,
            outputBytes = saved.outputSize,
            modeLabel = modeLabel
        )

        val initialSourceAvailable = sourceUri != null
        _proofState.value = ProofAvailabilityMapper.applyAvailability(
            current = PhotoProofUiState(
                isOpen = true,
                viewMode = if (initialSourceAvailable) ProofViewMode.SPLIT else ProofViewMode.PREPARED,
                facts = baselineFacts,
                sourceAvailable = initialSourceAvailable,
                outputAvailable = true,
                isLoading = true
            ),
            sourceAvailable = initialSourceAvailable,
            outputAvailable = true
        )

        proofJob = viewModelScope.launch(ioDispatcher) {
            val sourceMeta = try {
                proofGateway.inspectAvailabilityAndMetadata(
                    uri = sourceUri,
                    knownWidth = selected?.inputWidth,
                    knownHeight = selected?.inputHeight,
                    knownSize = selected?.inputSize
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                ImageProofMetadata(
                    available = false,
                    width = selected?.inputWidth,
                    height = selected?.inputHeight,
                    sizeBytes = selected?.inputSize
                )
            }

            val outputMeta = try {
                proofGateway.inspectAvailabilityAndMetadata(
                    uri = saved.outputUri,
                    knownWidth = saved.outputWidth,
                    knownHeight = saved.outputHeight,
                    knownSize = saved.outputSize
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                ImageProofMetadata(
                    available = false,
                    width = saved.outputWidth,
                    height = saved.outputHeight,
                    sizeBytes = saved.outputSize
                )
            }

            val updatedFacts = ProofFactsCalculator.calculate(
                sourceWidth = if (sourceMeta.available) sourceMeta.width else null,
                sourceHeight = if (sourceMeta.available) sourceMeta.height else null,
                sourceBytes = if (sourceMeta.available) sourceMeta.sizeBytes else null,
                outputWidth = if (outputMeta.available) outputMeta.width else null,
                outputHeight = if (outputMeta.available) outputMeta.height else null,
                outputBytes = if (outputMeta.available) outputMeta.sizeBytes else null,
                modeLabel = modeLabel
            )

            val current = _proofState.value
            if (current.isOpen) {
                _proofState.value = ProofAvailabilityMapper.applyAvailability(
                    current = current.copy(
                        facts = updatedFacts,
                        isLoading = false
                    ),
                    sourceAvailable = sourceMeta.available,
                    outputAvailable = outputMeta.available
                )
            }
        }
    }

    fun closeProof() {
        proofJob?.cancel()
        proofJob = null
        _proofState.value = _proofState.value.copy(
            isOpen = false,
            isLoading = false
        )
    }

    fun setProofViewMode(mode: ProofViewMode) {
        val current = _proofState.value
        if (!current.sourceAvailable && mode != ProofViewMode.PREPARED) {
            _proofState.value = current.copy(viewMode = ProofViewMode.PREPARED)
            return
        }
        _proofState.value = current.copy(viewMode = mode)
    }

    suspend fun loadProofPreviews(
        maxLongEdgePx: Int = proofGateway.recommendedMaxLongEdge()
    ): ProofPairPreviewResult {
        val outputUri = (_uiState.value as? PhotoUiState.Saved)?.outputUri
        val sourceUri = activeSessionSourceUri

        val sourceResult = try {
            proofGateway.loadPreview(sourceUri, maxLongEdgePx)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            ProofPreviewResult.DecodeFailed
        }

        val outputResult = try {
            proofGateway.loadPreview(outputUri, maxLongEdgePx)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            ProofPreviewResult.DecodeFailed
        }

        val current = _proofState.value
        if (current.isOpen) {
            val nextSourceAvailable = when (sourceResult) {
                is ProofPreviewResult.Unavailable -> false
                else -> current.sourceAvailable
            }
            val nextOutputAvailable = when (outputResult) {
                is ProofPreviewResult.Unavailable -> false
                else -> current.outputAvailable
            }
            if (nextSourceAvailable != current.sourceAvailable || nextOutputAvailable != current.outputAvailable) {
                _proofState.value = ProofAvailabilityMapper.applyAvailability(
                    current = current,
                    sourceAvailable = nextSourceAvailable,
                    outputAvailable = nextOutputAvailable
                )
            }
        }

        return ProofPairPreviewResult(
            source = sourceResult,
            output = outputResult
        )
    }

    fun openSmartCrop() {
        val saved = _uiState.value as? PhotoUiState.Saved ?: return
        if (saved.outputWidth <= 0 || saved.outputHeight <= 0) return

        smartCropJob?.cancel()
        val initialCrop = SmartCropGeometry.createInitialState(
            sourceWidth = saved.outputWidth,
            sourceHeight = saved.outputHeight,
            ratio = CropAspectRatio.ORIGINAL
        )
        _smartCropState.value = SmartCropUiState(
            isOpen = true,
            cropState = initialCrop,
            outputAvailable = true
        )

        smartCropJob = viewModelScope.launch(ioDispatcher) {
            val outputMeta = try {
                proofGateway.inspectAvailabilityAndMetadata(
                    uri = saved.outputUri,
                    knownWidth = saved.outputWidth,
                    knownHeight = saved.outputHeight,
                    knownSize = saved.outputSize
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                ImageProofMetadata(
                    available = false,
                    width = saved.outputWidth,
                    height = saved.outputHeight,
                    sizeBytes = saved.outputSize
                )
            }

            val current = _smartCropState.value
            if (current.isOpen) {
                _smartCropState.value = current.copy(outputAvailable = outputMeta.available)
            }
        }
    }

    fun closeSmartCrop() {
        smartCropJob?.cancel()
        smartCropJob = null
        _smartCropState.value = _smartCropState.value.copy(isOpen = false)
    }

    fun selectSmartCropRatio(ratio: CropAspectRatio) {
        val current = _smartCropState.value
        val cropState = current.cropState ?: return
        _smartCropState.value = current.copy(
            cropState = SmartCropGeometry.selectRatio(cropState, ratio)
        )
    }

    fun moveSmartCropByViewportDelta(
        deltaViewportXPx: Float,
        deltaViewportYPx: Float,
        fittedViewportWidthPx: Float,
        fittedViewportHeightPx: Float
    ) {
        val current = _smartCropState.value
        val cropState = current.cropState ?: return
        _smartCropState.value = current.copy(
            cropState = SmartCropGeometry.moveByViewportDelta(
                current = cropState,
                deltaViewportXPx = deltaViewportXPx,
                deltaViewportYPx = deltaViewportYPx,
                fittedViewportWidthPx = fittedViewportWidthPx,
                fittedViewportHeightPx = fittedViewportHeightPx
            )
        )
    }

    fun moveSmartCropByStep(direction: CropMoveDirection) {
        val current = _smartCropState.value
        val cropState = current.cropState ?: return
        _smartCropState.value = current.copy(
            cropState = SmartCropGeometry.moveByStep(cropState, direction)
        )
    }

    fun resizeSmartCropFrame(handle: CropDragHandle, deltaX: Double, deltaY: Double) {
        val current = _smartCropState.value
        val cropState = current.cropState ?: return
        _smartCropState.value = current.copy(
            cropState = SmartCropGeometry.resizeCropFrame(cropState, handle, deltaX, deltaY)
        )
    }

    fun zoomSmartCropFrame(zoomFactor: Double) {
        val current = _smartCropState.value
        val cropState = current.cropState ?: return
        _smartCropState.value = current.copy(
            cropState = SmartCropGeometry.zoomCropFrame(cropState, zoomFactor)
        )
    }

    fun updateSmartCropRect(newRect: CropRect) {
        val current = _smartCropState.value
        val cropState = current.cropState ?: return
        _smartCropState.value = current.copy(
            cropState = SmartCropGeometry.updateCropRect(cropState, newRect)
        )
    }

    fun resetSmartCrop() {
        val current = _smartCropState.value
        val cropState = current.cropState ?: return
        _smartCropState.value = current.copy(
            cropState = SmartCropGeometry.reset(cropState)
        )
    }

    suspend fun loadSmartCropPreview(
        maxLongEdgePx: Int = proofGateway.recommendedMaxLongEdge()
    ): ProofPreviewResult {
        val outputUri = (_uiState.value as? PhotoUiState.Saved)?.outputUri
        val result = try {
            proofGateway.loadPreview(outputUri, maxLongEdgePx)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            ProofPreviewResult.DecodeFailed
        }

        val current = _smartCropState.value
        if (current.isOpen && result is ProofPreviewResult.Unavailable && current.outputAvailable) {
            _smartCropState.value = current.copy(outputAvailable = false)
        }
        return result
    }

    fun reset() {
        if (currentJob?.isActive == true) return
        preflightGate.clearAll()
        clearProofStateInternal()
        _uiState.value = PhotoUiState.Idle
        lastSelectedState = null
    }

    fun clearError() {
        val currentState = _uiState.value
        if (currentState is PhotoUiState.Error) {
            clearProofStateInternal()
            _uiState.value = PhotoUiState.Idle
        }
    }

    override fun onCleared() {
        super.onCleared()
        clearProofStateInternal()
        lastSelectedState = null
    }

    private fun clearProofStateInternal() {
        proofJob?.cancel()
        proofJob = null
        smartCropJob?.cancel()
        smartCropJob = null
        activeSessionSourceUri = null
        lastSavedMode = null
        _proofState.value = PhotoProofUiState()
        _smartCropState.value = SmartCropUiState()
    }
}
