package com.techwin.statushd.feature.preview

enum class PrivateInboxCollectionState {
    ENABLED,
    DISABLED,
    PERMISSION_REQUIRED
}

object PrivateInboxCollectionPolicy {

    fun calculateState(
        isNotificationAccessGranted: Boolean,
        isUserCollectionEnabled: Boolean
    ): PrivateInboxCollectionState {
        if (!isNotificationAccessGranted) {
            return PrivateInboxCollectionState.PERMISSION_REQUIRED
        }
        return if (isUserCollectionEnabled) {
            PrivateInboxCollectionState.ENABLED
        } else {
            PrivateInboxCollectionState.DISABLED
        }
    }
}
