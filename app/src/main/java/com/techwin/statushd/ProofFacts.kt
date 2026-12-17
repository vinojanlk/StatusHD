package com.techwin.statushd

enum class ProofViewMode {
    ORIGINAL,
    SPLIT,
    PREPARED
}

data class ProofFacts(
    val sourceWidth: Int?,
    val sourceHeight: Int?,
    val sourceBytes: Long?,
    val outputWidth: Int?,
    val outputHeight: Int?,
    val outputBytes: Long?,
    val modeLabel: String,
    val differenceBytes: Long?,
    val differencePercent: Int?,
    val outputLarger: Boolean,
    val isCropped: Boolean = false
)

data class PhotoProofUiState(
    val isOpen: Boolean = false,
    val viewMode: ProofViewMode = ProofViewMode.SPLIT,
    val facts: ProofFacts? = null,
    val sourceAvailable: Boolean = true,
    val outputAvailable: Boolean = true,
    val isLoading: Boolean = false
)

object ProofAvailabilityMapper {
    fun applyAvailability(
        current: PhotoProofUiState,
        sourceAvailable: Boolean,
        outputAvailable: Boolean
    ): PhotoProofUiState {
        val adjustedMode = when {
            !outputAvailable -> current.viewMode
            !sourceAvailable -> ProofViewMode.PREPARED
            else -> current.viewMode
        }
        return current.copy(
            sourceAvailable = sourceAvailable,
            outputAvailable = outputAvailable,
            viewMode = adjustedMode
        )
    }
}
