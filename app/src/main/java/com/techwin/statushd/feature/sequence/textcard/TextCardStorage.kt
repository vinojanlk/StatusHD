package com.techwin.statushd.feature.sequence.textcard

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

sealed interface TextCardStorageResult {
    data class Success(val uri: Uri) : TextCardStorageResult
    data class Failure(val reason: String) : TextCardStorageResult
}

object TextCardStorage {

    private const val DIRECTORY_NAME = "sequence_text_cards"
    private const val MIN_REQUIRED_BYTES = 5 * 1024 * 1024L // 5 MB

    fun storeRenderedCard(context: Context, bitmap: Bitmap): TextCardStorageResult {
        val dir = File(context.cacheDir, DIRECTORY_NAME)
        if (!dir.exists() && !dir.mkdirs()) {
            return TextCardStorageResult.Failure("Cannot create directory")
        }

        if (dir.usableSpace > 0 && dir.usableSpace < MIN_REQUIRED_BYTES) {
            return TextCardStorageResult.Failure("NotEnoughTemporarySpace")
        }

        // Cleanup stale completed files (older than 24 hours)
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { file ->
            if (file.isFile && now - file.lastModified() > 24 * 60 * 60 * 1000L) {
                file.delete()
            }
        }

        val file = File(dir, "${UUID.randomUUID()}.jpg")

        // Strict canonical containment and symlink escape check
        val canonicalDir = dir.canonicalFile
        val canonicalFile = file.canonicalFile
        if (canonicalFile.parentFile != canonicalDir || !canonicalFile.path.startsWith(canonicalDir.path + File.separator)) {
            return TextCardStorageResult.Failure("Path traversal detected")
        }

        return try {
            val written = FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            if (!written) {
                file.delete()
                return TextCardStorageResult.Failure("RenderFailed")
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            TextCardStorageResult.Success(uri)
        } catch (e: Exception) {
            file.delete() // Partial file cleanup on failure
            TextCardStorageResult.Failure(e.message ?: "Unknown storage error")
        }
    }
}
