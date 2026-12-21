package com.techwin.statushd

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import com.techwin.statushd.feature.recent.RecentCreationsMetadataReader
import com.techwin.statushd.feature.recent.RecentCreationsRepository
import com.techwin.statushd.feature.video.VideoPartAvailability
import com.techwin.statushd.feature.video.VideoPartInput
import com.techwin.statushd.feature.video.VideoPartItem
import com.techwin.statushd.feature.video.VideoPartMetadataReader
import com.techwin.statushd.feature.video.VideoPartSet
import com.techwin.statushd.feature.video.VideoPartSetIntents
import com.techwin.statushd.feature.video.VideoPartSetPolicy
import com.techwin.statushd.storage.AndroidSourceSizeProvider
import com.techwin.statushd.storage.AvailableStorageProvider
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class QualityMode(val title: String, val bitRateKbps: Int, val splitTime: Int, val maxW: Int, val maxH: Int, val desc: String) {
    FULL_HD("Full HD Detail", 3600, 30, 1080, 1920, "1080p • 30s split • High Quality"),
    HD_LONG("HD Longer", 1800, 60, 720, 1280, "720p • 60s split • Standard")
}

data class UiState(
    val selectedVideoUri: Uri? = null,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val bitrateKbps: Int = 0,
    val isPortrait: Boolean = true,
    val selectedMode: QualityMode = QualityMode.FULL_HD,
    val isProcessing: Boolean = false,
    val progress: Int = 0,
    val completedUris: List<Uri> = emptyList(),
    val error: String? = null
)

sealed interface VideoPartSetUiState {
    data object Idle : VideoPartSetUiState
    data object Loading : VideoPartSetUiState
    data class Ready(val partSet: VideoPartSet) : VideoPartSetUiState
}

interface VideoWorkScheduler {
    val workInfosFlow: Flow<List<WorkInfo>>
    fun enqueueUniqueWork(
        inputUri: Uri,
        durationMs: Long,
        isPortrait: Boolean,
        mode: QualityMode,
        preserveOriginal: Boolean
    ) {
        enqueueUniqueWork(inputUri, durationMs, isPortrait, mode, preserveOriginal, false, 0L, 0L, null, false, 0.5f, 1.0f, 0L, 0L, null, false, false)
    }
    fun enqueueUniqueWork(
        inputUri: Uri,
        durationMs: Long,
        isPortrait: Boolean,
        mode: QualityMode,
        preserveOriginal: Boolean,
        trimEnabled: Boolean,
        trimStartMs: Long,
        trimEndMs: Long,
        selectedAudioUri: Uri? = null,
        isOriginalMuted: Boolean = false,
        volumeBalance: Float = 0.5f,
        speed: Float = 1.0f,
        audioStartOffsetMs: Long = 0L,
        audioTrimStartMs: Long = 0L,
        audioTrimEndMs: Long? = null,
        loopAudioToVideo: Boolean = false,
        audioFadeEnabled: Boolean = false
    ) {
        enqueueUniqueWork(inputUri, durationMs, isPortrait, mode, preserveOriginal)
    }
    fun cancelUniqueWork()
}

private class WorkManagerVideoWorkScheduler(
    private val workManager: WorkManager
) : VideoWorkScheduler {
    override val workInfosFlow: Flow<List<WorkInfo>>
        get() = workManager.getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME)

    override fun enqueueUniqueWork(
        inputUri: Uri,
        durationMs: Long,
        isPortrait: Boolean,
        mode: QualityMode,
        preserveOriginal: Boolean,
        trimEnabled: Boolean,
        trimStartMs: Long,
        trimEndMs: Long,
        selectedAudioUri: Uri?,
        isOriginalMuted: Boolean,
        volumeBalance: Float,
        speed: Float,
        audioStartOffsetMs: Long,
        audioTrimStartMs: Long,
        audioTrimEndMs: Long?,
        loopAudioToVideo: Boolean,
        audioFadeEnabled: Boolean
    ) {
        val data = Data.Builder()
            .putString("inputUri", inputUri.toString())
            .putLong("durationMs", durationMs)
            .putBoolean("isPortrait", isPortrait)
            .putString("modeName", mode.name)
            .putInt("bitrateKbps", mode.bitRateKbps)
            .putInt("splitTimeSec", mode.splitTime)
            .putBoolean("preserveOriginal", preserveOriginal)
            .putBoolean("trimEnabled", trimEnabled)
            .putLong("trimStartMs", trimStartMs)
            .putLong("trimEndMs", trimEndMs)
            .putString("selectedAudioUri", selectedAudioUri?.toString())
            .putBoolean("isOriginalMuted", isOriginalMuted)
            .putFloat("volumeBalance", volumeBalance)
            .putFloat("speed", speed)
            .putLong("audioStartOffsetMs", audioStartOffsetMs)
            .putLong("audioTrimStartMs", audioTrimStartMs)
            .putLong("audioTrimEndMs", audioTrimEndMs ?: -1L)
            .putBoolean("loopAudioToVideo", loopAudioToVideo)
            .putBoolean("audioFadeEnabled", audioFadeEnabled)
            .build()

        val request = OneTimeWorkRequestBuilder<VideoWorker>()
            .setInputData(data)
            .build()

        workManager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    override fun cancelUniqueWork() {
        workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "status_video_transcode"
    }
}

class VideoPreflightCoordinator(
    scope: CoroutineScope,
    private val sourceSizeProvider: SourceSizeProvider,
    storagePreflightChecker: StoragePreflightChecker
) {
    private val gate = StoragePreflightGate(scope, storagePreflightChecker)

    val preflightPrompt: StateFlow<StoragePreflightPrompt?> = gate.prompt
    val isCheckingStorage: StateFlow<Boolean> = gate.isChecking
    val lowStorageWarning: StateFlow<StorageLowWarning?> = gate.lowStorageWarning

    fun requestStart(
        uriString: String?,
        durationMs: Long,
        width: Int,
        height: Int,
        sourceBitrateKbps: Int,
        isPortrait: Boolean,
        mode: QualityMode,
        isProcessingProvider: () -> Boolean,
        onProceed: () -> Unit
    ): Boolean {
        if (uriString.isNullOrBlank()) return false
        return gate.requestStart(
            canStart = { !isProcessingProvider() },
            estimateRequired = {
                val sourceSizeBytes = sourceSizeProvider.querySizeBytes(uriString)
                StorageEstimatePolicy.estimateVideo(
                    VideoEstimateInput(
                        sourceSizeBytes = sourceSizeBytes,
                        durationMs = durationMs,
                        width = width,
                        height = height,
                        sourceBitrateKbps = sourceBitrateKbps,
                        isPortrait = isPortrait,
                        mode = mode
                    )
                )
            },
            onProceed = { onProceed() }
        )
    }

    fun continueAfterUnavailableStorage() = gate.continueAfterUnavailable()
    fun dismissStoragePrompt() = gate.dismissPrompt()
    fun clearAll() = gate.clearAll()
    fun clearWarning() = gate.clearWarning()
}

class VideoViewModel @JvmOverloads constructor(
    application: Application,
    availableStorageProvider: AvailableStorageProvider = StoragePreflightTestHooks.resolveStorageProvider(application),
    sourceSizeProvider: SourceSizeProvider = AndroidSourceSizeProvider(application),
    private val workScheduler: VideoWorkScheduler = WorkManagerVideoWorkScheduler(WorkManager.getInstance(application)),
    private val recentCreationsRepository: RecentCreationsRepository = RecentCreationsRepository.getInstance(application),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _videoPartSetState = MutableStateFlow<VideoPartSetUiState>(VideoPartSetUiState.Idle)
    val videoPartSetState: StateFlow<VideoPartSetUiState> = _videoPartSetState.asStateFlow()

    private val _isShareActionPending = MutableStateFlow(false)
    val isShareActionPending: StateFlow<Boolean> = _isShareActionPending.asStateFlow()

    private val _trimStudioState = MutableStateFlow(VideoTrimStudioState())
    val trimStudioState: StateFlow<VideoTrimStudioState> = _trimStudioState.asStateFlow()

    private var lastSucceededWorkId: UUID? = null
    private var lastSucceededUris: List<String> = emptyList()
    private var dismissedSuccessWorkId: UUID? = null
    private var loadPartsJob: Job? = null

    private val preflightCoordinator = VideoPreflightCoordinator(
        scope = viewModelScope,
        sourceSizeProvider = sourceSizeProvider,
        storagePreflightChecker = StoragePreflightChecker(availableStorageProvider)
    )

    val preflightPrompt: StateFlow<StoragePreflightPrompt?> = preflightCoordinator.preflightPrompt
    val isCheckingStorage: StateFlow<Boolean> = preflightCoordinator.isCheckingStorage
    val lowStorageWarning: StateFlow<StorageLowWarning?> = preflightCoordinator.lowStorageWarning

    init {
        viewModelScope.launch {
            workScheduler.workInfosFlow.collect { workInfos ->
                val workInfo = workInfos.firstOrNull() ?: return@collect
                when (workInfo.state) {
                    WorkInfo.State.RUNNING -> {
                        dismissedSuccessWorkId = null
                        lastSucceededWorkId = null
                        lastSucceededUris = emptyList()
                        loadPartsJob?.cancel()
                        _videoPartSetState.value = VideoPartSetUiState.Idle
                        val progress = workInfo.progress.getInt("progress", 0)
                        _uiState.update { it.copy(isProcessing = true, progress = progress, error = null) }
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        preflightCoordinator.clearWarning()
                        if (dismissedSuccessWorkId != null && dismissedSuccessWorkId == workInfo.id) {
                            return@collect
                        }

                        val urisStrArray = workInfo.outputData.getStringArray("savedUris")
                        val rawList = urisStrArray?.toList().orEmpty()
                        val sourceUriStr = _uiState.value.selectedVideoUri?.toString()
                        val mode = _uiState.value.selectedMode

                        val sanitizedSet = VideoPartSetPolicy.build(
                            outputs = rawList.map { VideoPartInput(outputIdentifier = it) },
                            modeLabel = mode.title,
                            sourceIdentifier = sourceUriStr
                        )
                        val validUriStrings = sanitizedSet?.parts?.map { it.outputIdentifier }.orEmpty()
                        val urisList = validUriStrings.map { it.toUri() }

                        if (lastSucceededWorkId == workInfo.id && lastSucceededUris == rawList) {
                            _uiState.update {
                                it.copy(
                                    isProcessing = false,
                                    progress = 100,
                                    completedUris = urisList
                                )
                            }
                            return@collect
                        }

                        lastSucceededWorkId = workInfo.id
                        lastSucceededUris = rawList

                        _uiState.update {
                            it.copy(
                                isProcessing = false,
                                progress = 100,
                                completedUris = urisList
                            )
                        }

                        if (validUriStrings.isEmpty()) {
                            loadPartsJob?.cancel()
                            _videoPartSetState.value = VideoPartSetUiState.Idle
                            return@collect
                        }

                        loadVideoPartSet(validUriStrings, mode.title, sourceUriStr)

                        val partCount = validUriStrings.size
                        val baseTime = System.currentTimeMillis()
                        viewModelScope.launch(ioDispatcher) {
                            try {
                                val creations = validUriStrings.mapIndexed { index, uriStr ->
                                    val uri = uriStr.toUri()
                                    val metadata = RecentCreationsMetadataReader.readVideoMetadata(
                                        context = getApplication(),
                                        uri = uri
                                    )
                                    RecentCreation(
                                        id = RecentCreation.generateId(uriStr),
                                        outputUri = uriStr,
                                        mediaType = RecentCreationMediaType.VIDEO,
                                        origin = RecentCreationOrigin.VIDEO,
                                        outputMode = mode.name,
                                        mimeType = metadata.mimeType ?: "video/mp4",
                                        displayName = metadata.displayName,
                                        sizeBytes = metadata.sizeBytes,
                                        width = metadata.width,
                                        height = metadata.height,
                                        durationMs = metadata.durationMs,
                                        videoPartIndex = index + 1,
                                        videoPartCount = partCount,
                                        createdAtEpochMs = baseTime,
                                        availability = RecentCreationAvailability.AVAILABLE
                                    )
                                }
                                recentCreationsRepository.recordAll(creations)
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (_: Exception) {
                                // Secondary bookkeeping never alters UI state
                            }
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        preflightCoordinator.clearWarning()
                        loadPartsJob?.cancel()
                        _videoPartSetState.value = VideoPartSetUiState.Idle
                        val error = workInfo.outputData.getString("error") ?: "Processing failed"
                        _uiState.update { it.copy(isProcessing = false, error = error) }
                    }
                    WorkInfo.State.CANCELLED -> {
                        preflightCoordinator.clearWarning()
                        loadPartsJob?.cancel()
                        _videoPartSetState.value = VideoPartSetUiState.Idle
                        _uiState.update { it.copy(isProcessing = false, error = "Cancelled by user") }
                    }
                    else -> {}
                }
            }
        }
    }

    private fun loadVideoPartSet(
        outputIdentifiers: List<String>,
        modeLabel: String,
        sourceIdentifier: String?
    ) {
        loadPartsJob?.cancel()
        _videoPartSetState.value = VideoPartSetUiState.Loading
        loadPartsJob = viewModelScope.launch {
            val inspected = withContext(ioDispatcher) {
                VideoPartMetadataReader.inspectParts(getApplication(), outputIdentifiers)
            }
            val partSet = VideoPartSetPolicy.build(
                outputs = inspected,
                modeLabel = modeLabel,
                sourceIdentifier = sourceIdentifier
            )
            _videoPartSetState.value = if (partSet != null) {
                VideoPartSetUiState.Ready(partSet)
            } else {
                VideoPartSetUiState.Idle
            }
        }
    }

    fun selectVideo(uri: Uri, duration: Long, width: Int, height: Int, bitrateKbps: Int) {
        preflightCoordinator.clearAll()
        loadPartsJob?.cancel()
        if (lastSucceededWorkId != null) {
            dismissedSuccessWorkId = lastSucceededWorkId
        }
        _videoPartSetState.value = VideoPartSetUiState.Idle
        val isPortrait = height >= width
        val defaultTrim = VideoTrimPolicy.createDefaultRange(duration)
        _trimStudioState.value = VideoTrimStudioState(
            isOpen = false,
            trimRange = defaultTrim
        )
        _uiState.update {
            it.copy(
                selectedVideoUri = uri,
                durationMs = duration,
                width = width,
                height = height,
                bitrateKbps = bitrateKbps,
                isPortrait = isPortrait,
                completedUris = emptyList(),
                error = null,
                progress = 0
            )
        }
    }

    fun openTrimStudio() {
        val duration = _uiState.value.durationMs
        if (duration <= 0L) return
        val currentRange = _trimStudioState.value.trimRange ?: VideoTrimPolicy.createDefaultRange(duration)
        _trimStudioState.value = _trimStudioState.value.copy(
            isOpen = true,
            trimRange = currentRange
        )
    }

    fun closeTrimStudio() {
        _trimStudioState.value = _trimStudioState.value.copy(isOpen = false)
    }

    fun adjustTrimStart(newStartMs: Long) {
        val currentRange = _trimStudioState.value.trimRange ?: return
        val updated = VideoTrimPolicy.adjustStart(currentRange, newStartMs)
        _trimStudioState.value = _trimStudioState.value.copy(trimRange = updated)
    }

    fun adjustTrimEnd(newEndMs: Long) {
        val currentRange = _trimStudioState.value.trimRange ?: return
        val updated = VideoTrimPolicy.adjustEnd(currentRange, newEndMs)
        _trimStudioState.value = _trimStudioState.value.copy(trimRange = updated)
    }

    fun resetTrimRange() {
        val duration = _uiState.value.durationMs
        if (duration <= 0L) return
        val defaultRange = VideoTrimPolicy.reset(duration)
        _trimStudioState.update {
            it.copy(
                trimRange = defaultRange,
                selectedAudioUri = null,
                selectedAudioTrackName = null,
                isOriginalMuted = false,
                volumeBalance = 0.5f,
                speed = 1.0f
            )
        }
    }

    fun selectAudioTrack(uri: android.net.Uri, trackName: String?, audioDurationMs: Long = 0L, audioTrimStartMs: Long = 0L, audioTrimEndMs: Long? = null) {
        _trimStudioState.update {
            it.copy(
                selectedAudioUri = uri,
                selectedAudioTrackName = trackName ?: "Audio Track",
                audioDurationMs = audioDurationMs,
                audioTrimStartMs = audioTrimStartMs,
                audioTrimEndMs = audioTrimEndMs
            )
        }
    }

    fun removeAudioTrack() {
        _trimStudioState.update {
            it.copy(
                selectedAudioUri = null,
                selectedAudioTrackName = null,
                audioDurationMs = 0L,
                audioStartOffsetMs = 0L,
                audioTrimStartMs = 0L,
                audioTrimEndMs = null,
                loopAudioToVideo = false,
                audioFadeEnabled = false
            )
        }
    }

    fun toggleMuteOriginal(muted: Boolean) {
        _trimStudioState.update {
            it.copy(isOriginalMuted = muted)
        }
    }

    fun setVolumeBalance(balance: Float) {
        _trimStudioState.update {
            it.copy(volumeBalance = balance.coerceIn(0f, 1f))
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _trimStudioState.update {
            it.copy(speed = speed)
        }
    }

    fun setAudioStartOffset(offsetMs: Long) {
        _trimStudioState.update {
            it.copy(audioStartOffsetMs = offsetMs.coerceAtLeast(0L))
        }
    }

    fun setAudioTrimRange(startMs: Long, endMs: Long?) {
        _trimStudioState.update {
            it.copy(audioTrimStartMs = startMs.coerceAtLeast(0L), audioTrimEndMs = endMs)
        }
    }

    fun toggleLoopAudio(loop: Boolean) {
        _trimStudioState.update {
            it.copy(loopAudioToVideo = loop)
        }
    }

    fun toggleAudioFade(fade: Boolean) {
        _trimStudioState.update {
            it.copy(audioFadeEnabled = fade)
        }
    }

    fun fitAudioToVideo() {
        val currentRange = _trimStudioState.value.trimRange
        val videoDurationMs = if (currentRange != null) {
            (currentRange.endMs - currentRange.startMs).coerceAtLeast(1000L)
        } else {
            _uiState.value.durationMs.coerceAtLeast(1000L)
        }
        val audioDur = _trimStudioState.value.audioDurationMs
        val targetEnd = if (audioDur > 0L) minOf(audioDur, videoDurationMs) else videoDurationMs
        _trimStudioState.update {
            it.copy(
                audioStartOffsetMs = 0L,
                audioTrimStartMs = 0L,
                audioTrimEndMs = targetEnd
            )
        }
    }

    fun setMode(mode: QualityMode) {
        if (preflightCoordinator.isCheckingStorage.value) return
        preflightCoordinator.dismissStoragePrompt()
        _uiState.update { it.copy(selectedMode = mode) }
    }

    fun startProcessing() {
        val currentState = _uiState.value
        if (!VideoSharingHelper.canStartVideoProcessing(currentState)) return
        val uri = currentState.selectedVideoUri ?: return

        val trimRange = _trimStudioState.value.trimRange
        val isTrimActive = trimRange != null &&
            VideoTrimPolicy.validate(trimRange.startMs, trimRange.endMs, currentState.durationMs) == VideoTrimValidation.VALID &&
            (trimRange.startMs > 0L || trimRange.endMs < currentState.durationMs)

        val effectiveDurationMs = if (isTrimActive) trimRange!!.selectedDurationMs else currentState.durationMs

        preflightCoordinator.requestStart(
            uriString = uri.toString(),
            durationMs = effectiveDurationMs,
            width = currentState.width,
            height = currentState.height,
            sourceBitrateKbps = currentState.bitrateKbps,
            isPortrait = currentState.isPortrait,
            mode = currentState.selectedMode,
            isProcessingProvider = { !VideoSharingHelper.canStartVideoProcessing(_uiState.value) },
            onProceed = {
                val latest = _uiState.value
                if (VideoSharingHelper.canStartVideoProcessing(latest)) {
                    enqueueVideoWork(
                        currentState = latest,
                        trimEnabled = isTrimActive,
                        trimStartMs = trimRange?.startMs ?: 0L,
                        trimEndMs = trimRange?.endMs ?: 0L
                    )
                }
            }
        )
    }

    fun continueAfterUnavailableStorage() {
        preflightCoordinator.continueAfterUnavailableStorage()
    }

    fun dismissStoragePrompt() {
        preflightCoordinator.dismissStoragePrompt()
    }

    private fun enqueueVideoWork(
        currentState: UiState,
        trimEnabled: Boolean = false,
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L
    ) {
        val uri = currentState.selectedVideoUri ?: return

        dismissedSuccessWorkId = null
        lastSucceededWorkId = null
        lastSucceededUris = emptyList()
        loadPartsJob?.cancel()
        _videoPartSetState.value = VideoPartSetUiState.Idle
        _uiState.update { it.copy(isProcessing = true, progress = 0, error = null, completedUris = emptyList()) }

        val effectiveDuration = if (trimEnabled && trimEndMs > trimStartMs) (trimEndMs - trimStartMs) else currentState.durationMs

        val preserveOriginal = StorageEstimatePolicy.isPreserveOriginal(
            VideoEstimateInput(
                sourceSizeBytes = null,
                durationMs = effectiveDuration,
                width = currentState.width,
                height = currentState.height,
                sourceBitrateKbps = currentState.bitrateKbps,
                isPortrait = currentState.isPortrait,
                mode = currentState.selectedMode
            )
        )

        workScheduler.enqueueUniqueWork(
            inputUri = uri,
            durationMs = effectiveDuration,
            isPortrait = currentState.isPortrait,
            mode = currentState.selectedMode,
            preserveOriginal = preserveOriginal,
            trimEnabled = trimEnabled,
            trimStartMs = trimStartMs,
            trimEndMs = trimEndMs,
            selectedAudioUri = _trimStudioState.value.selectedAudioUri,
            isOriginalMuted = _trimStudioState.value.isOriginalMuted,
            volumeBalance = _trimStudioState.value.volumeBalance,
            speed = _trimStudioState.value.speed,
            audioStartOffsetMs = _trimStudioState.value.audioStartOffsetMs,
            audioTrimStartMs = _trimStudioState.value.audioTrimStartMs,
            audioTrimEndMs = _trimStudioState.value.audioTrimEndMs,
            loopAudioToVideo = _trimStudioState.value.loopAudioToVideo,
            audioFadeEnabled = _trimStudioState.value.audioFadeEnabled
        )
    }

    fun prepareOpenPart(
        part: VideoPartItem,
        onLaunch: (Intent) -> Unit,
        onNotice: (String) -> Unit
    ) {
        if (_isShareActionPending.value) return
        _isShareActionPending.value = true
        viewModelScope.launch {
            try {
                val available = withContext(ioDispatcher) {
                    VideoPartMetadataReader.isOutputAvailable(getApplication(), part.outputIdentifier)
                }
                if (!available) {
                    val ready = _videoPartSetState.value as? VideoPartSetUiState.Ready
                    if (ready != null) {
                        val updated = VideoPartSetPolicy.markUnavailable(
                            ready.partSet,
                            setOf(part.outputIdentifier)
                        )
                        _videoPartSetState.value = VideoPartSetUiState.Ready(updated)
                    }
                    onNotice("Part ${part.ordinal} is no longer available")
                } else {
                    val intent = VideoPartSetIntents.createOpenChooser(part)
                    if (intent != null) {
                        onLaunch(intent)
                    } else {
                        onNotice("Part ${part.ordinal} is no longer available")
                    }
                }
            } finally {
                _isShareActionPending.value = false
            }
        }
    }

    fun prepareSharePart(
        part: VideoPartItem,
        onLaunch: (Intent) -> Unit,
        onNotice: (String) -> Unit
    ) {
        if (_isShareActionPending.value) return
        _isShareActionPending.value = true
        viewModelScope.launch {
            try {
                val available = withContext(ioDispatcher) {
                    VideoPartMetadataReader.isOutputAvailable(getApplication(), part.outputIdentifier)
                }
                if (!available) {
                    val ready = _videoPartSetState.value as? VideoPartSetUiState.Ready
                    val updated = if (ready != null) {
                        VideoPartSetPolicy.markUnavailable(
                            ready.partSet,
                            setOf(part.outputIdentifier)
                        ).also {
                            _videoPartSetState.value = VideoPartSetUiState.Ready(it)
                        }
                    } else {
                        null
                    }
                    if (updated == null || updated.availableParts == 0) {
                        onNotice("No prepared video parts are available to share.")
                    } else {
                        onNotice("Some prepared parts are no longer available.")
                    }
                } else {
                    val intent = VideoPartSetIntents.createSingleShareChooser(part)
                    if (intent != null) {
                        onLaunch(intent)
                    } else {
                        onNotice("No prepared video parts are available to share.")
                    }
                }
            } finally {
                _isShareActionPending.value = false
            }
        }
    }

    fun prepareShareAll(
        onLaunch: (Intent) -> Unit,
        onNotice: (String) -> Unit
    ) {
        if (_isShareActionPending.value) return
        val ready = _videoPartSetState.value as? VideoPartSetUiState.Ready ?: return
        _isShareActionPending.value = true
        viewModelScope.launch {
            try {
                val candidateIds = ready.partSet.parts
                    .filter { it.availability == VideoPartAvailability.AVAILABLE }
                    .map { it.outputIdentifier }

                if (candidateIds.isEmpty()) {
                    onNotice("No prepared video parts are available to share.")
                    return@launch
                }

                val newlyUnavailable = withContext(ioDispatcher) {
                    VideoPartMetadataReader.findUnavailableIdentifiers(getApplication(), candidateIds)
                }

                val updatedSet = if (newlyUnavailable.isNotEmpty()) {
                    VideoPartSetPolicy.markUnavailable(ready.partSet, newlyUnavailable).also {
                        _videoPartSetState.value = VideoPartSetUiState.Ready(it)
                    }
                } else {
                    ready.partSet
                }

                if (updatedSet.availableParts == 0) {
                    onNotice("No prepared video parts are available to share.")
                    return@launch
                }

                if (newlyUnavailable.isNotEmpty()) {
                    onNotice("Some prepared parts are no longer available.")
                }

                val sourceId = _uiState.value.selectedVideoUri?.toString()
                val intent = VideoPartSetIntents.createShareAllChooser(
                    partSet = updatedSet,
                    sourceIdentifier = sourceId
                )
                if (intent != null) {
                    onLaunch(intent)
                } else {
                    onNotice("No prepared video parts are available to share.")
                }
            } finally {
                _isShareActionPending.value = false
            }
        }
    }

    fun returnToVideoEditor() {
        _videoPartSetState.value = VideoPartSetUiState.Idle
    }

    fun prepareAnotherVideo() {
        preflightCoordinator.clearAll()
        loadPartsJob?.cancel()
        if (lastSucceededWorkId != null) {
            dismissedSuccessWorkId = lastSucceededWorkId
        }
        _videoPartSetState.value = VideoPartSetUiState.Idle
        _uiState.update {
            UiState(selectedMode = it.selectedMode)
        }
    }

    fun cancelProcessing() {
        preflightCoordinator.clearWarning()
        workScheduler.cancelUniqueWork()
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}
