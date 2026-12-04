package com.techwin.statushd.feature.video

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

object VideoPartSetIntents {
    const val MIME_TYPE_VIDEO = "video/mp4"
    const val CHOOSER_TITLE_OPEN = "Open prepared video"
    const val CHOOSER_TITLE_SHARE_SINGLE = "Share prepared video"
    const val CHOOSER_TITLE_SHARE_ALL = "Share all video parts"

    fun createOpenChooser(part: VideoPartItem, chooserTitle: String = CHOOSER_TITLE_OPEN): Intent? {
        if (part.availability != VideoPartAvailability.AVAILABLE) return null
        val uri = parseContentUri(part.outputIdentifier) ?: return null
        val target = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, MIME_TYPE_VIDEO)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(target, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createSingleShareChooser(
        part: VideoPartItem,
        chooserTitle: String = CHOOSER_TITLE_SHARE_SINGLE
    ): Intent? {
        if (part.availability != VideoPartAvailability.AVAILABLE) return null
        val uri = parseContentUri(part.outputIdentifier) ?: return null
        return createSingleSendChooser(uri, "Video Part ${part.ordinal}", chooserTitle)
    }

    fun createShareAllChooser(
        partSet: VideoPartSet,
        sourceIdentifier: String? = null,
        chooserTitle: String? = null
    ): Intent? {
        val normalizedSource = sourceIdentifier?.trim()?.takeIf { it.isNotEmpty() }
        val shareableIds = VideoPartSetPolicy.shareableOutputIdentifiers(partSet)
            .filter { normalizedSource == null || it != normalizedSource }

        val uris = shareableIds.mapNotNull(::parseContentUri)
        if (uris.isEmpty()) return null

        return if (uris.size == 1) {
            createSingleSendChooser(
                uri = uris.first(),
                label = "Prepared video",
                chooserTitle = chooserTitle ?: CHOOSER_TITLE_SHARE_SINGLE
            )
        } else {
            val uriList = ArrayList(uris)
            val target = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = MIME_TYPE_VIDEO
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uriList)
                val clip = ClipData.newRawUri("Video parts", uriList.first())
                for (i in 1 until uriList.size) {
                    clip.addItem(ClipData.Item(uriList[i]))
                }
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(target, chooserTitle ?: CHOOSER_TITLE_SHARE_ALL).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    private fun createSingleSendChooser(
        uri: Uri,
        label: String,
        chooserTitle: String
    ): Intent {
        val target = Intent(Intent.ACTION_SEND).apply {
            type = MIME_TYPE_VIDEO
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(label, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(target, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun parseContentUri(identifier: String): Uri? {
        val trimmed = identifier.trim()
        if (!trimmed.startsWith("content://", ignoreCase = true)) return null
        val uri = try {
            trimmed.toUri()
        } catch (_: Exception) {
            return null
        }
        if (uri == Uri.EMPTY || !uri.scheme.equals("content", ignoreCase = true)) return null
        return uri
    }
}
