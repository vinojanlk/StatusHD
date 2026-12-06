package com.techwin.statushd.feature.privacy

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

object PrivacySafeShareIntents {
    const val CHOOSER_TITLE = "Share privacy-safe copy"

    fun createShareChooser(
        temporaryUriString: String,
        mimeType: String,
        expectedAuthority: String? = null,
        chooserTitle: String = CHOOSER_TITLE
    ): Intent? {
        val uri = parseValidShareUri(temporaryUriString, expectedAuthority) ?: return null
        return createShareChooser(
            temporaryUri = uri,
            mimeType = mimeType,
            expectedAuthority = expectedAuthority,
            chooserTitle = chooserTitle
        )
    }

    fun createShareChooser(
        temporaryUri: Uri,
        mimeType: String,
        expectedAuthority: String? = null,
        chooserTitle: String = CHOOSER_TITLE
    ): Intent? {
        if (!isValidTemporaryContentUri(temporaryUri, expectedAuthority)) return null
        val normalizedMime = mimeType.trim()
        if (normalizedMime.isEmpty()) return null

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = normalizedMime
            putExtra(Intent.EXTRA_STREAM, temporaryUri)
            clipData = ClipData.newRawUri("Prepared media", temporaryUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun isValidTemporaryContentUri(uri: Uri, expectedAuthority: String? = null): Boolean {
        if (uri == Uri.EMPTY) return false
        if (!uri.scheme.equals("content", ignoreCase = true)) return false
        val authority = uri.authority?.trim().orEmpty()
        if (authority.isEmpty()) return false
        if (!expectedAuthority.isNullOrBlank() && authority != expectedAuthority.trim()) {
            return false
        }
        val path = uri.path?.trim().orEmpty()
        if (path.isEmpty() || path.contains("..")) return false
        return true
    }

    private fun parseValidShareUri(
        uriString: String,
        expectedAuthority: String?
    ): Uri? {
        val trimmed = uriString.trim()
        if (!trimmed.startsWith("content://", ignoreCase = true)) return null
        val uri = try {
            trimmed.toUri()
        } catch (_: Exception) {
            return null
        }
        return uri.takeIf { isValidTemporaryContentUri(it, expectedAuthority) }
    }
}
