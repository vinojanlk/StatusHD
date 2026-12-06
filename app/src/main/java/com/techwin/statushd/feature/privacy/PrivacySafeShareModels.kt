package com.techwin.statushd.feature.privacy

enum class PrivacySafeMediaType {
    PHOTO,
    VIDEO
}

data class PrivacySafeShareRequest(
    val outputIdentifier: String,
    val mediaType: PrivacySafeMediaType,
    val mimeType: String,
    val jpegQuality: Int? = null
)

sealed interface PrivacySafeShareState {
    data object Idle : PrivacySafeShareState
    data class Prompt(val request: PrivacySafeShareRequest) : PrivacySafeShareState
    data class Preparing(val request: PrivacySafeShareRequest) : PrivacySafeShareState
    data class Ready(
        val request: PrivacySafeShareRequest,
        val temporaryUriString: String
    ) : PrivacySafeShareState
    data class Failed(
        val request: PrivacySafeShareRequest,
        val message: String
    ) : PrivacySafeShareState
    data object Canceled : PrivacySafeShareState
}

object PrivacySafeShareCopy {
    const val TITLE = "Share privacy-safe copy"
    const val DESCRIPTION =
        "Removes optional photo or video metadata before sharing. Technical media information required for viewing or playback may remain."
    const val ACTION_PREPARE_AND_SHARE = "Prepare and share"
    const val ACTION_CANCEL = "Cancel"
    const val ACTION_RETRY = "Try again"
    const val STATUS_PREPARING = "Preparing privacy-safe copy…"
    const val ERROR_UNAVAILABLE = "The prepared file is no longer available."
    const val ERROR_PREPARATION_FAILED = "Could not prepare a privacy-safe copy."
    const val ERROR_NO_SHARE_APP = "No sharing app found"

    val FORBIDDEN_TERMS: List<String> = listOf(
        "anonymous",
        "guaranteed private",
        "all metadata removed",
        "secure deletion"
    )
}
