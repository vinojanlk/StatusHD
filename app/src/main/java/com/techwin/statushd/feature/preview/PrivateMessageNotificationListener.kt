package com.techwin.statushd.feature.preview

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.flow.firstOrNull

class PrivateMessageNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "PrivateMessageNotificationListener connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.d(TAG, "PrivateMessageNotificationListener disconnected")
        PrivateMessagePreviewStore.onPermissionRevoked()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        try {
            val repo = PrivateInboxCollectionRepository.getInstance(applicationContext)
            val isUserEnabled = kotlinx.coroutines.runBlocking {
                repo.isCollectionEnabled.firstOrNull() ?: false
            }
            val isAccessGranted = PrivateMessageAccessPolicy.isNotificationAccessGranted(applicationContext)

            val state = PrivateInboxCollectionPolicy.calculateState(isAccessGranted, isUserEnabled)
            if (state != PrivateInboxCollectionState.ENABLED) {
                return
            }

            val previews = PrivateMessageNotificationParser.parse(sbn)
            previews.forEach { preview ->
                PrivateMessagePreviewStore.addOrUpdatePreview(preview)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling posted notification", e)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        // Keep memory previews active in FrameForge until user clears or process exits
    }

    companion object {
        private const val TAG = "MsgNotifListener"
    }
}
