package com.techwin.statushd.feature.status

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AlreadySavedException(val savedUri: Uri) : Exception("Already saved to Gallery")

internal data class ExportTargetSpec(
    val mediaType: StatusMediaType,
    val relativePath: String,
    val mimeType: String,
    val extension: String
)

internal interface SavedExportGateway {
    fun openInputStream(uriString: String): InputStream?
    fun isExistingOutputReadable(uriString: String, expectedSize: Long): Boolean
    fun insertPending(target: ExportTargetSpec, displayName: String): String?
    fun openOutputStream(uriString: String): OutputStream?
    fun publishPending(uriString: String): Int
    fun deletePending(uriString: String)
    fun logError(message: String, throwable: Throwable? = null) {}
}

internal class AndroidSavedExportGateway(private val context: Context) : SavedExportGateway {
    private val contentResolver = context.contentResolver

    override fun openInputStream(uriString: String): InputStream? {
        return contentResolver.openInputStream(Uri.parse(uriString))
    }

    override fun isExistingOutputReadable(uriString: String, expectedSize: Long): Boolean {
        if (expectedSize <= 0L) return false
        return try {
            val existingUri = Uri.parse(uriString)
            contentResolver.openAssetFileDescriptor(existingUri, "r")?.use { afd ->
                val actualSize = if (afd.length >= 0L) {
                    afd.length
                } else {
                    afd.parcelFileDescriptor.statSize
                }
                actualSize == expectedSize
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    override fun insertPending(target: ExportTargetSpec, displayName: String): String? {
        val tableUri = if (target.mediaType == StatusMediaType.VIDEO) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, target.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, target.relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return contentResolver.insert(tableUri, contentValues)?.toString()
    }

    override fun openOutputStream(uriString: String): OutputStream? {
        return contentResolver.openOutputStream(Uri.parse(uriString))
    }

    override fun publishPending(uriString: String): Int {
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_PENDING, 0)
        }
        return contentResolver.update(Uri.parse(uriString), contentValues, null, null)
    }

    override fun deletePending(uriString: String) {
        try {
            contentResolver.delete(Uri.parse(uriString), null, null)
        } catch (e: Exception) {
            Log.w("SavedStatusRepo", "Failed to clean up pending MediaStore entry", e)
        }
    }

    override fun logError(message: String, throwable: Throwable?) {
        if (throwable != null) {
            Log.e("SavedStatusRepo", message, throwable)
        } else {
            Log.e("SavedStatusRepo", message)
        }
    }
}

internal class AlreadySavedRecordException(val savedUriString: String) : Exception("Already saved to Gallery")

internal class SavedStatusExportEngine(
    private val gateway: SavedExportGateway,
    private val digestStore: SavedDigestLedger
) {
    private val saveMutex = Mutex()

    suspend fun exportStatus(
        sourceUriString: String,
        displayName: String,
        mimeType: String,
        mediaType: StatusMediaType
    ): String = saveMutex.withLock {
        val digest = MessageDigest.getInstance("SHA-256")
        var sourceByteCount = 0L

        val firstStream = gateway.openInputStream(sourceUriString)
            ?: throw IOException("Cannot open input stream for source status file")

        firstStream.use { stream ->
            val buffer = ByteArray(64 * 1024)
            var bytesRead: Int
            while (stream.read(buffer).also { bytesRead = it } != -1) {
                digest.update(buffer, 0, bytesRead)
                sourceByteCount += bytesRead
            }
        }

        if (sourceByteCount <= 0L) {
            throw IOException("Source status file is empty")
        }

        val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }

        val existingRecord = digestStore.getDigestRecord(sha256Hex)
        if (existingRecord != null) {
            if (gateway.isExistingOutputReadable(existingRecord.outputUriString, existingRecord.size)) {
                throw AlreadySavedRecordException(existingRecord.outputUriString)
            } else {
                digestStore.removeDigestRecord(sha256Hex)
            }
        }

        val target = resolveExportTarget(displayName = displayName, mimeType = mimeType, mediaType = mediaType)
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val outputDisplayName = "StatusHD_Saved_${timeStamp}.${target.extension}"

        var pendingUriString: String? = null
        try {
            pendingUriString = gateway.insertPending(target, outputDisplayName)
                ?: throw IOException("MediaStore insert returned null")

            var copiedBytes = 0L
            val outputStream = gateway.openOutputStream(pendingUriString)
                ?: throw IOException("Failed to open MediaStore output stream")

            outputStream.use { out ->
                val inStream = gateway.openInputStream(sourceUriString)
                    ?: throw IOException("Failed to reopen source input stream")
                inStream.use { source ->
                    val buffer = ByteArray(64 * 1024)
                    var bytesRead: Int
                    while (source.read(buffer).also { bytesRead = it } != -1) {
                        out.write(buffer, 0, bytesRead)
                        copiedBytes += bytesRead
                    }
                    out.flush()
                }
            }

            if (copiedBytes <= 0L || copiedBytes != sourceByteCount) {
                throw IOException("Copied bytes ($copiedBytes) does not match source byte count ($sourceByteCount)")
            }

            val updated = gateway.publishPending(pendingUriString)
            if (updated != 1) {
                gateway.logError("MediaStore publication returned unexpected row count: $updated")
                throw IOException("Failed to publish MediaStore entry (updated=$updated)")
            }

            digestStore.saveDigestRecord(
                DigestRecord(
                    sha256 = sha256Hex,
                    outputUriString = pendingUriString,
                    mimeType = target.mimeType,
                    size = copiedBytes
                )
            )

            val finalUriString = pendingUriString
            pendingUriString = null
            finalUriString
        } catch (e: CancellationException) {
            pendingUriString?.let { orphanUri ->
                withContext(NonCancellable) {
                    gateway.deletePending(orphanUri)
                }
            }
            throw e
        } catch (e: Exception) {
            gateway.logError("Status export failed; cleaning up partial output", e)
            pendingUriString?.let { orphanUri ->
                withContext(NonCancellable) {
                    gateway.deletePending(orphanUri)
                }
            }
            throw e
        }
    }

    companion object {
        internal val PICTURES_RELATIVE_PATH = "${Environment.DIRECTORY_PICTURES}/StatusHD/Saved Status"
        internal val MOVIES_RELATIVE_PATH = "${Environment.DIRECTORY_MOVIES}/StatusHD/Saved Status"

        internal fun resolveExportTarget(
            displayName: String,
            mimeType: String,
            mediaType: StatusMediaType
        ): ExportTargetSpec {
            val normalizedMime = mimeType.trim().lowercase(Locale.ROOT)
            val extFromName = displayName.substringAfterLast('.', "").trim().lowercase(Locale.ROOT)

            return if (mediaType == StatusMediaType.VIDEO) {
                val (resolvedMime, resolvedExt) = when {
                    normalizedMime == "video/mp4" -> "video/mp4" to "mp4"
                    normalizedMime == "video/3gpp" -> "video/3gpp" to "3gp"
                    normalizedMime == "video/webm" -> "video/webm" to "webm"
                    normalizedMime == "video/x-matroska" -> "video/x-matroska" to "mkv"
                    normalizedMime == "video/quicktime" -> "video/quicktime" to "mov"
                    extFromName == "3gp" -> "video/3gpp" to "3gp"
                    extFromName == "webm" -> "video/webm" to "webm"
                    extFromName == "mkv" -> "video/x-matroska" to "mkv"
                    extFromName == "mov" -> "video/quicktime" to "mov"
                    else -> "video/mp4" to "mp4"
                }
                ExportTargetSpec(
                    mediaType = StatusMediaType.VIDEO,
                    relativePath = MOVIES_RELATIVE_PATH,
                    mimeType = resolvedMime,
                    extension = resolvedExt
                )
            } else {
                val (resolvedMime, resolvedExt) = when {
                    normalizedMime == "image/jpeg" || normalizedMime == "image/jpg" -> "image/jpeg" to "jpg"
                    normalizedMime == "image/png" -> "image/png" to "png"
                    normalizedMime == "image/webp" -> "image/webp" to "webp"
                    normalizedMime == "image/heic" || normalizedMime == "image/heif" -> "image/heic" to "heic"
                    normalizedMime == "image/gif" -> "image/gif" to "gif"
                    extFromName == "png" -> "image/png" to "png"
                    extFromName == "webp" -> "image/webp" to "webp"
                    extFromName == "heic" || extFromName == "heif" -> "image/heic" to "heic"
                    extFromName == "gif" -> "image/gif" to "gif"
                    else -> "image/jpeg" to "jpg"
                }
                ExportTargetSpec(
                    mediaType = StatusMediaType.PHOTO,
                    relativePath = PICTURES_RELATIVE_PATH,
                    mimeType = resolvedMime,
                    extension = resolvedExt
                )
            }
        }
    }
}

open class SavedStatusRepository(
    context: Context,
    digestStore: SavedStatusDigestStore
) {
    private val engine = SavedStatusExportEngine(
        gateway = AndroidSavedExportGateway(context),
        digestStore = digestStore
    )

    open suspend fun saveStatusItem(item: StatusMediaItem): Uri = withContext(Dispatchers.IO) {
        try {
            val savedUriString = engine.exportStatus(
                sourceUriString = item.uri.toString(),
                displayName = item.displayName,
                mimeType = item.mimeType,
                mediaType = item.mediaType
            )
            Uri.parse(savedUriString)
        } catch (e: AlreadySavedRecordException) {
            throw AlreadySavedException(Uri.parse(e.savedUriString))
        }
    }
}
