package com.techwin.statushd.feature.privacy

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID

object PrivacySafeShareStorage {

    fun authorityFor(context: Context): String = "${context.packageName}.fileprovider"

    fun resolveDedicatedDirectory(cacheDir: File): File {
        val dir = File(cacheDir, PrivacySafeSharePolicy.SUBDIR_NAME)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Could not create temporary share directory")
        }
        if (!dir.isDirectory || isSymbolicLink(dir)) {
            throw IOException("Invalid temporary share directory")
        }
        val canonicalCache = cacheDir.canonicalFile
        val canonicalDir = dir.canonicalFile
        if (canonicalDir.parentFile != canonicalCache || canonicalDir.name != PrivacySafeSharePolicy.SUBDIR_NAME) {
            throw IOException("Temporary share directory escaped cache directory")
        }
        return canonicalDir
    }

    fun resolveWorkDirectory(cacheDir: File, requestUuid: UUID = UUID.randomUUID()): File {
        val workRoot = File(cacheDir, PrivacySafeSharePolicy.WORK_SUBDIR_NAME)
        if (!workRoot.exists() && !workRoot.mkdirs()) {
            throw IOException("Could not create temporary work directory")
        }
        val workDir = File(workRoot, requestUuid.toString())
        if (!workDir.exists() && !workDir.mkdirs()) {
            throw IOException("Could not create temporary request work directory")
        }
        return workDir.canonicalFile
    }

    fun createTargetFile(
        cacheDir: File,
        mediaType: PrivacySafeMediaType,
        uuid: UUID = UUID.randomUUID()
    ): File {
        val dedicatedDir = resolveDedicatedDirectory(cacheDir)
        val fileName = PrivacySafeSharePolicy.generateOpaqueFileName(mediaType, uuid)
        val candidate = File(dedicatedDir, fileName)
        require(isDirectDescendantInDedicatedDir(cacheDir, candidate)) {
            "Temporary target file must be a direct descendant of privacy_safe_share"
        }
        return candidate
    }

    fun promoteStagedFile(
        cacheDir: File,
        stagedFile: File,
        mediaType: PrivacySafeMediaType,
        uuid: UUID = UUID.randomUUID()
    ): File {
        if (!stagedFile.exists() || !stagedFile.isFile || stagedFile.length() <= 0L) {
            throw IOException("Staged temporary media is empty or missing")
        }
        val targetFile = createTargetFile(cacheDir, mediaType, uuid)
        if (!stagedFile.renameTo(targetFile)) {
            stagedFile.inputStream().use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            stagedFile.delete()
        }
        if (!isDirectDescendantInDedicatedDir(cacheDir, targetFile) ||
            !targetFile.exists() ||
            targetFile.length() <= 0L
        ) {
            deleteTemporaryCopyQuietly(cacheDir, targetFile)
            throw IOException("Promoted temporary file failed validation")
        }
        return targetFile
    }

    fun isDirectDescendantInDedicatedDir(cacheDir: File, candidateFile: File): Boolean {
        return try {
            if (isSymbolicLink(candidateFile)) return false
            val dedicatedDir = File(cacheDir, PrivacySafeSharePolicy.SUBDIR_NAME)
            if (!dedicatedDir.exists() || !dedicatedDir.isDirectory || isSymbolicLink(dedicatedDir)) {
                return false
            }
            val canonicalDedicated = dedicatedDir.canonicalFile
            if (canonicalDedicated.parentFile != cacheDir.canonicalFile) return false
            val canonicalCandidate = candidateFile.canonicalFile
            if (canonicalCandidate.parentFile != canonicalDedicated) return false
            if (candidateFile.name != canonicalCandidate.name) return false
            PrivacySafeSharePolicy.isOpaqueTemporaryFileName(canonicalCandidate.name)
        } catch (_: Exception) {
            false
        }
    }

    fun getShareableFileProviderUri(context: Context, temporaryFile: File): Uri {
        val cacheDir = context.cacheDir
        require(isDirectDescendantInDedicatedDir(cacheDir, temporaryFile)) {
            "Refusing to expose file outside privacy_safe_share"
        }
        require(temporaryFile.exists() && temporaryFile.isFile && temporaryFile.length() > 0L) {
            "Refusing to expose missing or empty temporary file"
        }
        return FileProvider.getUriForFile(context, authorityFor(context), temporaryFile)
    }

    fun cleanupStaleCopies(
        cacheDir: File,
        nowEpochMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = PrivacySafeSharePolicy.STALE_MAX_AGE_MS
    ): Int {
        val dedicatedDir = File(cacheDir, PrivacySafeSharePolicy.SUBDIR_NAME)
        if (!dedicatedDir.exists() || !dedicatedDir.isDirectory || isSymbolicLink(dedicatedDir)) {
            return 0
        }
        val canonicalCache = try {
            cacheDir.canonicalFile
        } catch (_: Exception) {
            return 0
        }
        val canonicalDedicated = try {
            dedicatedDir.canonicalFile
        } catch (_: Exception) {
            return 0
        }
        if (canonicalDedicated.parentFile != canonicalCache) {
            return 0
        }

        val children = canonicalDedicated.listFiles() ?: return 0
        var deletedCount = 0
        for (child in children) {
            if (isSymbolicLink(child)) continue
            val canonicalChild = try {
                child.canonicalFile
            } catch (_: Exception) {
                continue
            }
            if (canonicalChild.parentFile != canonicalDedicated) continue

            if (canonicalChild.isFile &&
                PrivacySafeSharePolicy.isOpaqueTemporaryFileName(canonicalChild.name) &&
                PrivacySafeSharePolicy.isStale(canonicalChild.lastModified(), nowEpochMs, maxAgeMs)
            ) {
                if (canonicalChild.delete()) {
                    deletedCount++
                }
            }
        }
        return deletedCount
    }

    fun deleteTemporaryCopyQuietly(cacheDir: File, candidateFile: File?) {
        if (candidateFile == null) return
        if (!isDirectDescendantInDedicatedDir(cacheDir, candidateFile)) return
        try {
            candidateFile.delete()
        } catch (_: Exception) {
        }
    }

    fun cleanupWorkDirectory(workDir: File?) {
        if (workDir == null || !workDir.exists()) return
        try {
            workDir.deleteRecursively()
        } catch (_: Exception) {
        }
    }

    private fun isSymbolicLink(file: File): Boolean {
        return try {
            Files.isSymbolicLink(file.toPath())
        } catch (_: Exception) {
            false
        }
    }
}
