package com.techwin.statushd.feature.privacy

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import java.io.File

class PrivacySafeShareViewModel @JvmOverloads constructor(
    application: Application,
    gateway: PrivacySafeShareGateway = AndroidPrivacySafeShareGateway(application)
) : AndroidViewModel(application) {

    private val coordinator = PrivacySafeShareCoordinator(
        scope = viewModelScope,
        gateway = gateway
    )

    val state: StateFlow<PrivacySafeShareState> = coordinator.state

    init {
        coordinator.runStartupCleanup()
    }

    fun openPrompt(request: PrivacySafeShareRequest) {
        coordinator.openPrompt(request)
    }

    fun startPreparation() {
        coordinator.startPreparation()
    }

    fun cancel() {
        coordinator.cancel()
    }

    fun markLaunched(): File? {
        return coordinator.markLaunched()
    }

    fun cleanupUnlaunchedFile(file: File?) {
        coordinator.cleanupUnlaunchedFile(file)
    }

    fun dismiss() {
        coordinator.dismiss()
    }

    override fun onCleared() {
        super.onCleared()
        coordinator.dismiss()
    }
}
