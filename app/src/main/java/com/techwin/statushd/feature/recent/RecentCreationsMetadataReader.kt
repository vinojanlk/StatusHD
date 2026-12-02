package com.techwin.statushd.feature.recent

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CreationMetadata(
    val displayName: String? = null,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null
)

object RecentCreationsMetadataReader {

    suspend fun readPhotoMetadata(
        context: Context,
        uri: Uri,
        knownWidth: Int? = null,
        knownHeight: Int? = null,
        knownSize: Long? = null
    ): CreationMetadata = withContext(Dispatchers.IO) {
        var displayName: String? = null
        var mimeType: String? = "image/jpeg"
        var sizeBytes: Long? = knownSize?.takeIf { it > 0L }
        var width: Int? = knownWidth?.takeIf { it > 0 }
        var height: Int? = knownHeight?.takeIf { it > 0 }

        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    if (sizeBytes == null) {
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        try {
            val resolvedMime = context.contentResolver.getType(uri)
            if (!resolvedMime.isNullOrBlank()) {
                mimeType = resolvedMime
            }
        } catch (_: Exception) {}

        if (sizeBytes == null || sizeBytes == 0L) {
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    if (pfd.statSize > 0) sizeBytes = pfd.statSize
                }
            } catch (_: Exception) {}
        }

        if (width == null || height == null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeStream(stream, null, options)
                    if (options.outWidth > 0 && options.outHeight > 0) {
                        width = options.outWidth
                        height = options.outHeight
                    }
                }
            } catch (_: Exception) {}
        }

        CreationMetadata(
            displayName = displayName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            width = width,
            height = height,
            durationMs = null
        )
    }

    suspend fun readVideoMetadata(
        context: Context,
        uri: Uri,
        knownDurationMs: Long? = null,
        knownWidth: Int? = null,
        knownHeight: Int? = null
    ): CreationMetadata = withContext(Dispatchers.IO) {
        var displayName: String? = null
        var mimeType: String? = "video/mp4"
        var sizeBytes: Long? = null
        var width: Int? = knownWidth?.takeIf { it > 0 }
        var height: Int? = knownHeight?.takeIf { it > 0 }
        var durationMs: Long? = knownDurationMs?.takeIf { it > 0L }

        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        } catch (_: Exception) {}

        try {
            val resolvedMime = context.contentResolver.getType(uri)
            if (!resolvedMime.isNullOrBlank()) {
                mimeType = resolvedMime
            }
        } catch (_: Exception) {}

        if (sizeBytes == null || sizeBytes == 0L) {
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    if (pfd.statSize > 0) sizeBytes = pfd.statSize
                }
            } catch (_: Exception) {}
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            if (durationMs == null) {
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            }
            if (width == null || height == null) {
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (w != null && h != null && w > 0 && h > 0) {
                    if (rot == 90 || rot == 270) {
                        width = h
                        height = w
                    } else {
                        width = w
                        height = h
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }

        CreationMetadata(
            displayName = displayName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            width = width,
            height = height,
            durationMs = durationMs
        )
    }
}
