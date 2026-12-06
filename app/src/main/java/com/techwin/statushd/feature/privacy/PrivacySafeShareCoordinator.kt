package com.techwin.statushd.feature.privacy

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface PrivacySafeCopyResult {
    data class Success(
        val temporaryFile: File,
        val shareUriString: String
    ) : PrivacySafeCopyResult

    data object Unavailable : PrivacySafeCopyResult
    data class Failed(val message: String) : PrivacySafeCopyResult
}

interface PrivacySafeShareGateway {
    suspend fun createCopy(request: PrivacySafeShareRequest): PrivacySafeCopyResult
    suspend fun cleanupStaleCopies()
    fun deleteTemporaryCopy(file: File?)
}

class AndroidPrivacySafeShareGateway(
    context: Context
) : PrivacySafeShareGateway {
    private val appContext = context.applicationContext

    override suspend fun createCopy(request: PrivacySafeShareRequest): PrivacySafeCopyResult {
        return when (request.mediaType) {
            PrivacySafeMediaType.PHOTO -> PrivacySafePhotoCopier.createCopy(appContext, request)
            PrivacySafeMediaType.VIDEO -> PrivacySafeVideoCopier.createCopy(appContext, request)
        }
    }

    override suspend fun cleanupStaleCopies() {
        PrivacySafeShareStorage.cleanupStaleCopies(appContext.cacheDir)
    }

    override fun deleteTemporaryCopy(file: File?) {
        PrivacySafeShareStorage.deleteTemporaryCopyQuietly(appContext.cacheDir, file)
    }
}

class PrivacySafeShareCoordinator(
    private val scope: CoroutineScope,
    private val gateway: PrivacySafeShareGateway,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val _state = MutableStateFlow<PrivacySafeShareState>(PrivacySafeShareState.Idle)
    val state: StateFlow<PrivacySafeShareState> = _state.asStateFlow()

    private var activeJob: Job? = null
    private var pendingTemporaryFile: File? = null

    fun runStartupCleanup() {
        scope.launch(ioDispatcher) {
            try {
                gateway.cleanupStaleCopies()
            } catch (_: Exception) {
            }
        }
    }

    fun openPrompt(request: PrivacySafeShareRequest) {
        if (activeJob?.isActive == true) return
        if (!PrivacySafeSharePolicy.isValidPreparedOutputIdentifier(request.outputIdentifier)) return
        pendingTemporaryFile = null
        _state.value = PrivacySafeShareState.Prompt(request)
    }

    fun startPreparation() {
        if (activeJob?.isActive == true) return
        val request = when (val current = _state.value) {
            is PrivacySafeShareState.Prompt -> current.request
            is PrivacySafeShareState.Failed -> current.request
            else -> return
        }
        pendingTemporaryFile = null
        _state.value = PrivacySafeShareState.Preparing(request)

        lateinit var job: Job
        job = scope.launch(context = ioDispatcher, start = CoroutineStart.LAZY) {
            try {
                try {
                    gateway.cleanupStaleCopies()
                } catch (_: Exception) {
                }

                when (val result = gateway.createCopy(request)) {
                    is PrivacySafeCopyResult.Success -> {
                        pendingTemporaryFile = result.temporaryFile
                        _state.value = PrivacySafeShareState.Ready(
                            request = request,
                            temporaryUriString = result.shareUriString
                        )
                    }
                    is PrivacySafeCopyResult.Unavailable -> {
                        _state.value = PrivacySafeShareState.Failed(
                            request = request,
                            message = PrivacySafeShareCopy.ERROR_UNAVAILABLE
                        )
                    }
                    is PrivacySafeCopyResult.Failed -> {
                        _state.value = PrivacySafeShareState.Failed(
                            request = request,
                            message = result.message
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.value = PrivacySafeShareState.Failed(
                    request = request,
                    message = PrivacySafeShareCopy.ERROR_PREPARATION_FAILED
                )
            } finally {
                if (activeJob == job) {
                    activeJob = null
                }
            }
        }
        activeJob = job
        job.start()
    }

    fun cancel() {
        val jobToCancel = activeJob
        activeJob = null
        jobToCancel?.cancel()

        val unlaunchedFile = pendingTemporaryFile
        pendingTemporaryFile = null
        if (unlaunchedFile != null) {
            scope.launch(ioDispatcher) {
                gateway.deleteTemporaryCopy(unlaunchedFile)
            }
        }
        _state.value = PrivacySafeShareState.Canceled
    }

    fun markLaunched(): File? {
        val file = pendingTemporaryFile
        pendingTemporaryFile = null
        _state.value = PrivacySafeShareState.Idle
        return file
    }

    fun cleanupUnlaunchedFile(file: File?) {
        if (file == null) return
        scope.launch(ioDispatcher) {
            gateway.deleteTemporaryCopy(file)
        }
    }

    fun dismiss() {
        if (activeJob?.isActive == true) {
            cancel()
        } else {
            pendingTemporaryFile = null
            _state.value = PrivacySafeShareState.Idle
        }
    }
}
