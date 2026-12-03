package com.techwin.statushd

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

object BatchShareIntents {
    const val MIME_TYPE_JPEG = "image/jpeg"
    const val DEFAULT_SINGLE_CHOOSER_TITLE = "Share prepared photo"
    const val DEFAULT_MULTIPLE_CHOOSER_TITLE = "Share prepared photos"

    fun createShareIntentFromStrings(
        outputUriStrings: List<String>,
        chooserTitle: String? = null
    ): Intent? {
        val parsedUris = outputUriStrings
            .mapNotNull { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) null else trimmed.toUri()
            }
            .distinct()
        return createShareIntent(parsedUris, chooserTitle)
    }

    fun createShareIntent(
        outputUris: List<Uri>,
        chooserTitle: String? = null
    ): Intent? {
        val uniqueUris = LinkedHashSet<Uri>()
        for (uri in outputUris) {
            if (
                uri != Uri.EMPTY &&
                uri.toString().isNotBlank() &&
                uri.scheme.equals("content", ignoreCase = true)
            ) {
                uniqueUris.add(uri)
            }
        }
        val uris = uniqueUris.toList()
        if (uris.isEmpty()) return null

        val targetIntent = if (uris.size == 1) {
            val singleUri = uris.first()
            Intent(Intent.ACTION_SEND).apply {
                type = MIME_TYPE_JPEG
                putExtra(Intent.EXTRA_STREAM, singleUri)
                clipData = ClipData.newRawUri(null, singleUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uriList = ArrayList(uris)
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = MIME_TYPE_JPEG
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uriList)
                val clip = ClipData.newRawUri(null, uriList.first())
                for (i in 1 until uriList.size) {
                    clip.addItem(ClipData.Item(uriList[i]))
                }
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        val resolvedTitle = chooserTitle ?: if (uris.size == 1) {
            DEFAULT_SINGLE_CHOOSER_TITLE
        } else {
            DEFAULT_MULTIPLE_CHOOSER_TITLE
        }

        return Intent.createChooser(targetIntent, resolvedTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
