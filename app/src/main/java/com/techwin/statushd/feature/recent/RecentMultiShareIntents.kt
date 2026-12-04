package com.techwin.statushd.feature.recent

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

object RecentMultiShareIntents {
    fun createShareIntent(
        items: List<RecentCreation>
    ): Intent? {
        if (items.isEmpty()) return null

        val hasPhoto = items.any { it.mediaType == RecentCreationMediaType.PHOTO }
        val hasVideo = items.any { it.mediaType == RecentCreationMediaType.VIDEO }

        val mimeType = when {
            hasPhoto && hasVideo -> "*/*"
            hasVideo -> "video/mp4"
            else -> "image/jpeg"
        }

        val uris = items.mapNotNull {
            try {
                it.outputUri.toUri()
            } catch (_: Exception) {
                null
            }
        }.filter {
            it != Uri.EMPTY && it.toString().isNotBlank() && it.scheme.equals("content", ignoreCase = true)
        }.distinct()

        if (uris.isEmpty()) return null

        val targetIntent = if (uris.size == 1) {
            val singleUri = uris.first()
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, singleUri)
                clipData = ClipData.newRawUri(null, singleUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uriList = ArrayList(uris)
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uriList)
                val clip = ClipData.newRawUri(null, uriList.first())
                for (i in 1 until uriList.size) {
                    clip.addItem(ClipData.Item(uriList[i]))
                }
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        val chooserTitle = if (uris.size == 1) "Share selected item" else "Share ${uris.size} selected items"
        return Intent.createChooser(targetIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
