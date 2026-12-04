package com.techwin.statushd.feature.video

import android.content.ContentResolver
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object VideoPartMetadataReader {

    suspend fun inspectParts(
        context: Context,
        outputIdentifiers: List<String>
    ): List<VideoPartInput> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val resolver = appContext.contentResolver
        outputIdentifiers.map { identifier ->
            inspectSinglePart(appContext, resolver, identifier)
        }
    }

    suspend fun findUnavailableIdentifiers(
        context: Context,
        outputIdentifiers: List<String>
    ): Set<String> = withContext(Dispatchers.IO) {
        val resolver = context.applicationContext.contentResolver
        val unavailable = LinkedHashSet<String>()
        for (identifier in outputIdentifiers) {
            if (!isOutputAccessible(resolver, identifier)) {
                unavailable.add(identifier)
            }
        }
        unavailable
    }

    suspend fun isOutputAvailable(
        context: Context,
        outputIdentifier: String
    ): Boolean = withContext(Dispatchers.IO) {
        isOutputAccessible(context.applicationContext.contentResolver, outputIdentifier)
    }

    private fun inspectSinglePart(
        appContext: Context,
        resolver: ContentResolver,
        identifier: String
    ): VideoPartInput {
        val trimmed = identifier.trim()
        if (!trimmed.startsWith("content://", ignoreCase = true)) {
            return VideoPartInput(
                outputIdentifier = identifier,
                durationMs = null,
                sizeBytes = null,
                isAvailable = false
            )
        }

        val uri = try {
            trimmed.toUri()
        } catch (_: Exception) {
            return VideoPartInput(
                outputIdentifier = trimmed,
                durationMs = null,
                sizeBytes = null,
                isAvailable = false
            )
        }

        var existsInQuery = false
        var sizeBytes: Long? = null

        try {
            resolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns._ID, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    existsInQuery = true
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        val queriedSize = cursor.getLong(sizeIdx)
                        if (queriedSize > 0L) {
                            sizeBytes = queriedSize
                        }
                    }
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }

        var canOpenDescriptor = false
        try {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                canOpenDescriptor = true
                if (sizeBytes == null && pfd.statSize > 0L) {
                    sizeBytes = pfd.statSize
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            canOpenDescriptor = false
        }

        val isAvailable = existsInQuery && canOpenDescriptor
        if (!isAvailable) {
            return VideoPartInput(
                outputIdentifier = trimmed,
                durationMs = null,
                sizeBytes = null,
                isAvailable = false
            )
        }

        var durationMs: Long? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, uri)
            val extracted = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
            if (extracted != null && extracted > 0L) {
                durationMs = extracted
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        return VideoPartInput(
            outputIdentifier = trimmed,
            durationMs = durationMs,
            sizeBytes = sizeBytes,
            isAvailable = true
        )
    }

    private fun isOutputAccessible(resolver: ContentResolver, identifier: String): Boolean {
        val trimmed = identifier.trim()
        if (!trimmed.startsWith("content://", ignoreCase = true)) return false
        val uri: Uri = try {
            trimmed.toUri()
        } catch (_: Exception) {
            return false
        }

        val existsInQuery = try {
            resolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns._ID),
                null,
                null,
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }

        if (!existsInQuery) return false

        return try {
            resolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }
    }
}
