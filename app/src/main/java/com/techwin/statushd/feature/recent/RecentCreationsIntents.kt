package com.techwin.statushd.feature.recent

import android.content.ClipData
import android.content.Intent
import androidx.core.net.toUri

object RecentCreationsIntents {
    const val CHOOSER_TITLE_OPEN = "Open with"
    const val CHOOSER_TITLE_SHARE = "Share with"

    fun createOpenIntent(creation: RecentCreation): Intent {
        val uri = creation.outputUri.toUri()
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, creation.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createShareIntent(creation: RecentCreation): Intent {
        val uri = creation.outputUri.toUri()
        return Intent(Intent.ACTION_SEND).apply {
            type = creation.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(creation.displayName ?: "StatusHD creation", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createOpenChooser(creation: RecentCreation): Intent {
        return Intent.createChooser(createOpenIntent(creation), CHOOSER_TITLE_OPEN)
    }

    fun createShareChooser(creation: RecentCreation): Intent {
        return Intent.createChooser(createShareIntent(creation), CHOOSER_TITLE_SHARE)
    }
}
