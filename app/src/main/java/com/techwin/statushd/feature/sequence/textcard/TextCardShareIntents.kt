package com.techwin.statushd.feature.sequence.textcard

import android.content.ClipData
import android.content.Intent
import android.net.Uri

object TextCardShareIntents {
    fun createShareChooser(uri: Uri): Intent {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData(
                "Text Card",
                arrayOf("image/jpeg"),
                ClipData.Item(uri)
            )
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        return Intent.createChooser(intent, null)
    }
}
