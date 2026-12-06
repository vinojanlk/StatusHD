package com.techwin.statushd.feature.privacy

import com.techwin.statushd.PhotoQualityMode
import java.util.UUID

object PrivacySafeSharePolicy {
    const val SUBDIR_NAME = "privacy_safe_share"
    const val WORK_SUBDIR_NAME = "privacy_safe_share_work"
    const val STALE_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    const val DEFAULT_PHOTO_QUALITY = 90

    private val OPAQUE_FILENAME_REGEX =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.(jpg|mp4)$")

    fun isValidPreparedOutputIdentifier(
        identifier: String?,
        sourceIdentifier: String? = null
    ): Boolean {
        val trimmed = identifier?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        if (!trimmed.startsWith("content://", ignoreCase = true)) return false
        if (trimmed.length <= "content://".length) return false
        if (trimmed.contains("..") || trimmed.contains("\\")) return false

        val normalizedSource = sourceIdentifier?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedSource != null && trimmed == normalizedSource) {
            return false
        }
        return true
    }

    fun createRequest(
        outputIdentifier: String?,
        mediaType: PrivacySafeMediaType,
        outputMode: String? = null,
        sourceIdentifier: String? = null
    ): PrivacySafeShareRequest? {
        if (!isValidPreparedOutputIdentifier(outputIdentifier, sourceIdentifier)) {
            return null
        }
        val normalizedId = outputIdentifier!!.trim()
        val quality = if (mediaType == PrivacySafeMediaType.PHOTO) {
            resolvePhotoQuality(outputMode)
        } else {
            null
        }
        return PrivacySafeShareRequest(
            outputIdentifier = normalizedId,
            mediaType = mediaType,
            mimeType = mimeTypeFor(mediaType),
            jpegQuality = quality
        )
    }

    fun resolvePhotoQuality(outputMode: String?): Int {
        val normalized = outputMode?.trim().orEmpty()
        return when {
            normalized.equals(PhotoQualityMode.SMALLER_FILE.name, ignoreCase = true) ||
                normalized.equals(PhotoQualityMode.SMALLER_FILE.title, ignoreCase = true) ->
                PhotoQualityMode.SMALLER_FILE.quality
            normalized.equals(PhotoQualityMode.STATUS_HD.name, ignoreCase = true) ||
                normalized.equals(PhotoQualityMode.STATUS_HD.title, ignoreCase = true) ->
                PhotoQualityMode.STATUS_HD.quality
            else -> PhotoQualityMode.STATUS_HD.quality
        }
    }

    fun mimeTypeFor(mediaType: PrivacySafeMediaType): String {
        return when (mediaType) {
            PrivacySafeMediaType.PHOTO -> "image/jpeg"
            PrivacySafeMediaType.VIDEO -> "video/mp4"
        }
    }

    fun extensionFor(mediaType: PrivacySafeMediaType): String {
        return when (mediaType) {
            PrivacySafeMediaType.PHOTO -> "jpg"
            PrivacySafeMediaType.VIDEO -> "mp4"
        }
    }

    fun generateOpaqueFileName(
        mediaType: PrivacySafeMediaType,
        uuid: UUID = UUID.randomUUID()
    ): String {
        return "${uuid}.${extensionFor(mediaType)}"
    }

    fun isOpaqueTemporaryFileName(fileName: String?): Boolean {
        if (fileName.isNullOrBlank()) return false
        if (fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
            return false
        }
        return OPAQUE_FILENAME_REGEX.matches(fileName)
    }

    fun isStale(
        lastModifiedEpochMs: Long,
        nowEpochMs: Long,
        maxAgeMs: Long = STALE_MAX_AGE_MS
    ): Boolean {
        if (maxAgeMs < 0L) return false
        return (nowEpochMs - lastModifiedEpochMs) >= maxAgeMs
    }

    fun containsForbiddenClaims(text: String): Boolean {
        val lower = text.lowercase()
        return PrivacySafeShareCopy.FORBIDDEN_TERMS.any { term -> lower.contains(term) }
    }
}
