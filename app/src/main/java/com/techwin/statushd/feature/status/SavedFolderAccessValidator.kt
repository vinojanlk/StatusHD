package com.techwin.statushd.feature.status

import android.content.Context
import android.content.Intent
import android.net.Uri

interface SavedFolderAccessValidator {
    fun hasPersistedReadPermission(context: Context, treeUri: Uri): Boolean
    fun takePersistablePermission(context: Context, treeUri: Uri)
}

class AndroidSavedFolderAccessValidator : SavedFolderAccessValidator {
    override fun hasPersistedReadPermission(context: Context, treeUri: Uri): Boolean {
        return context.contentResolver.persistedUriPermissions.any { perm ->
            (perm.uri == treeUri) && perm.isReadPermission
        }
    }

    override fun takePersistablePermission(context: Context, treeUri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    }
}
