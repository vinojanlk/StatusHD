package com.techwin.statushd.feature.status

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SavedStatusViewModel @JvmOverloads constructor(
    application: Application,
    internal var accessValidator: SavedFolderAccessValidator = AndroidSavedFolderAccessValidator()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<SavedStatusUiState>(SavedStatusUiState.Loading)
    val uiState: StateFlow<SavedStatusUiState> = _uiState.asStateFlow()

    private val digestStore = SavedStatusDigestStore(application)
    private val folderRepository = StatusFolderRepository(application)
    internal var savedRepository: SavedStatusRepository = SavedStatusRepository(application, digestStore)

    private var currentSaveJob: Job? = null
    private var refreshJob: Job? = null
    private val saveTriggerLock = Any()

    init {
        checkAndLoadFolder()
    }

    fun checkAndLoadFolder() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = SavedStatusUiState.Loading
            val storedUriStr = digestStore.selectedTreeUri.firstOrNull()
            val consentGiven = digestStore.isConsentGiven.firstOrNull() ?: false

            if (storedUriStr.isNullOrEmpty()) {
                _uiState.value = SavedStatusUiState.NoFolderSelected
                return@launch
            }

            val treeUri = Uri.parse(storedUriStr)
            val context = getApplication<Application>()

            // Verify persisted URI permission still exists
            val hasPermission = accessValidator.hasPersistedReadPermission(context, treeUri)

            if (!hasPermission) {
                _uiState.value = SavedStatusUiState.PermissionLost
                return@launch
            }

            val safeFolderName = resolveSafeFolderDisplayName(context, treeUri)
            val items = folderRepository.queryStatusFolder(treeUri)
            _uiState.value = SavedStatusUiState.FolderLoaded(
                folderName = safeFolderName,
                treeUri = treeUri,
                items = items,
                isRefreshing = false,
                isConsentGiven = consentGiven,
            )
        }
    }

    fun selectFolder(treeUri: Uri, folderName: String? = null) {
        val context = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                accessValidator.takePersistablePermission(context, treeUri)
                val safeFolderName = if (isSafeFolderName(folderName)) {
                    folderName!!
                } else {
                    resolveSafeFolderDisplayName(context, treeUri)
                }

                digestStore.saveFolderInfo(treeUri.toString(), safeFolderName)
                val consentGiven = digestStore.isConsentGiven.firstOrNull() ?: false

                val items = folderRepository.queryStatusFolder(treeUri)
                _uiState.value = SavedStatusUiState.FolderLoaded(
                    folderName = safeFolderName,
                    treeUri = treeUri,
                    items = items,
                    isRefreshing = false,
                    isConsentGiven = consentGiven,
                )
            } catch (e: Exception) {
                Log.e("SavedStatusVM", "Failed to take persistable URI permission", e)
                _uiState.value = SavedStatusUiState.Error("Failed to access selected folder.")
            }
        }
    }

    fun refreshItems(isUserInitiated: Boolean = false) {
        if (isUserInitiated) {
            Log.d("SavedStatusVM", "User initiated refresh")
        }
        if (refreshJob?.isActive == true) return

        val state = _uiState.value
        if (state is SavedStatusUiState.FolderLoaded) {
            _uiState.update { current ->
                (current as? SavedStatusUiState.FolderLoaded)?.copy(isRefreshing = true) ?: current
            }
            refreshJob = viewModelScope.launch(Dispatchers.IO) {
                try {
                    val context = getApplication<Application>()
                    val hasPermission = accessValidator.hasPersistedReadPermission(context, state.treeUri)
                    if (!hasPermission) {
                        _uiState.value = SavedStatusUiState.PermissionLost
                        return@launch
                    }
                    val items = folderRepository.queryStatusFolder(state.treeUri)
                    _uiState.update { current ->
                        (current as? SavedStatusUiState.FolderLoaded)?.copy(
                            items = items,
                            isRefreshing = false
                        ) ?: current
                    }
                } catch (e: Exception) {
                    Log.e("SavedStatusVM", "Failed to refresh status folder", e)
                    _uiState.update { current ->
                        (current as? SavedStatusUiState.FolderLoaded)?.copy(isRefreshing = false) ?: current
                    }
                } finally {
                    refreshJob = null
                }
            }
        } else {
            checkAndLoadFolder()
        }
    }

    fun onDestinationActivated() {
        if (_uiState.value is SavedStatusUiState.FolderLoaded) {
            refreshItems()
        } else if (_uiState.value is SavedStatusUiState.PermissionLost) {
            checkAndLoadFolder()
        }
    }

    fun onForegroundReturned() {
        if (_uiState.value is SavedStatusUiState.FolderLoaded) {
            refreshItems()
        }
    }

    fun selectItem(item: StatusMediaItem?) {
        _uiState.update { current ->
            (current as? SavedStatusUiState.FolderLoaded)?.copy(
                selectedItem = item,
                savedUri = null,
                savedMessage = null,
                isSaveError = false
            ) ?: current
        }
    }

    fun saveSelectedItem() {
        synchronized(saveTriggerLock) {
            val state = _uiState.value as? SavedStatusUiState.FolderLoaded ?: return
            val item = state.selectedItem ?: return

            if (!state.isConsentGiven) {
                _uiState.update { current ->
                    (current as? SavedStatusUiState.FolderLoaded)?.copy(showConsentDialog = true) ?: current
                }
                return
            }

            if (currentSaveJob?.isActive == true || state.isSaving) return
            if (state.savedUri != null) return

            _uiState.update { current ->
                (current as? SavedStatusUiState.FolderLoaded)?.copy(
                    isSaving = true,
                    savedMessage = null,
                    isSaveError = false
                ) ?: current
            }

            currentSaveJob = viewModelScope.launch(Dispatchers.IO) {
                try {
                    val savedUri = savedRepository.saveStatusItem(item)
                    _uiState.update { current ->
                        val loaded = current as? SavedStatusUiState.FolderLoaded ?: return@update current
                        if (loaded.selectedItem == item) {
                            loaded.copy(
                                isSaving = false,
                                savedUri = savedUri,
                                savedMessage = "Saved to Gallery!",
                                isSaveError = false
                            )
                        } else {
                            loaded.copy(isSaving = false)
                        }
                    }
                } catch (e: AlreadySavedException) {
                    _uiState.update { current ->
                        val loaded = current as? SavedStatusUiState.FolderLoaded ?: return@update current
                        if (loaded.selectedItem == item) {
                            loaded.copy(
                                isSaving = false,
                                savedUri = e.savedUri,
                                savedMessage = "Already saved to Gallery",
                                isSaveError = false
                            )
                        } else {
                            loaded.copy(isSaving = false)
                        }
                    }
                } catch (e: Exception) {
                    Log.e("SavedStatusVM", "Failed to save status item", e)
                    val failureMessage = e.message?.takeIf { it.isNotBlank() }?.let {
                        "Failed to save media item: $it"
                    } ?: "Failed to save media item"
                    _uiState.update { current ->
                        val loaded = current as? SavedStatusUiState.FolderLoaded ?: return@update current
                        if (loaded.selectedItem == item) {
                            loaded.copy(
                                isSaving = false,
                                savedMessage = failureMessage,
                                isSaveError = true
                            )
                        } else {
                            loaded.copy(isSaving = false)
                        }
                    }
                } finally {
                    currentSaveJob = null
                }
            }
        }
    }

    fun confirmConsent() {
        val state = _uiState.value as? SavedStatusUiState.FolderLoaded ?: return
        viewModelScope.launch(Dispatchers.IO) {
            digestStore.setConsentGiven(true)
            _uiState.update { current ->
                (current as? SavedStatusUiState.FolderLoaded)?.copy(
                    isConsentGiven = true,
                    showConsentDialog = false
                ) ?: current
            }
            if (state.selectedItem != null) {
                saveSelectedItem()
            }
        }
    }

    fun dismissConsentDialog() {
        _uiState.update { current ->
            (current as? SavedStatusUiState.FolderLoaded)?.copy(showConsentDialog = false) ?: current
        }
    }

    fun disconnectFolder() {
        val state = _uiState.value as? SavedStatusUiState.FolderLoaded ?: return
        val context = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                context.contentResolver.releasePersistableUriPermission(
                    state.treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            digestStore.clearFolderInfo()
            _uiState.value = SavedStatusUiState.NoFolderSelected
        }
    }

    fun clearSavedMessage() {
        _uiState.update { current ->
            (current as? SavedStatusUiState.FolderLoaded)?.copy(
                savedMessage = null,
                isSaveError = false
            ) ?: current
        }
    }

    override fun onCleared() {
        super.onCleared()
        refreshJob?.cancel()
        currentSaveJob?.cancel()
    }

    companion object {
        private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

        /**
         * Builds an optional SAF navigation hint pointing to `Android/media` on Android 11+.
         * Treated as a hint only; returns null if the provider URI cannot be constructed.
         */
        fun buildInitialStatusFolderUri(sdkInt: Int = Build.VERSION.SDK_INT): Uri? {
            if (sdkInt < Build.VERSION_CODES.O) return null
            val docId = if (sdkInt >= Build.VERSION_CODES.R) {
                "primary:Android/media"
            } else {
                "primary:"
            }
            return try {
                DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId)
            } catch (_: Exception) {
                null
            }
        }

        fun isSafeFolderName(name: String?): Boolean {
            if (name.isNullOrBlank()) return false
            if (name.contains(":") || name.contains("/") || name.contains("\\")) return false
            if (name.startsWith("content:", ignoreCase = true)) return false
            if (name.contains("Android/data", ignoreCase = true) || name.contains("Android/media", ignoreCase = true)) return false
            if (name.startsWith("primary:", ignoreCase = true)) return false
            if (name.startsWith(".")) return false
            if (name.matches(Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$"))) return false
            return true
        }

        fun resolveSafeFolderDisplayName(context: Context, treeUri: Uri): String {
            return try {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                var resolvedName: String? = null
                context.contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        if (idx != -1) {
                            resolvedName = cursor.getString(idx)
                        }
                    }
                }
                val name = resolvedName
                if (isSafeFolderName(name)) {
                    name!!
                } else {
                    "Selected folder"
                }
            } catch (_: Exception) {
                "Selected folder"
            }
        }
    }
}
