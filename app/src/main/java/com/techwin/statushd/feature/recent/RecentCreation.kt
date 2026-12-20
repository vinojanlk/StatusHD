package com.techwin.statushd.feature.recent

import java.security.MessageDigest

enum class RecentCreationMediaType {
    PHOTO,
    VIDEO;

    companion object {
        fun fromStorage(value: String?, fallback: RecentCreationMediaType = PHOTO): RecentCreationMediaType {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: fallback
        }
    }
}

enum class RecentCreationOrigin {
    SINGLE_PHOTO,
    BATCH_PHOTO,
    VIDEO,
    BATCH_VIDEO;

    companion object {
        fun fromStorage(value: String?, fallback: RecentCreationOrigin = SINGLE_PHOTO): RecentCreationOrigin {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: fallback
        }
    }
}

enum class RecentCreationAvailability {
    AVAILABLE,
    MISSING;

    companion object {
        fun fromStorage(value: String?, fallback: RecentCreationAvailability = AVAILABLE): RecentCreationAvailability {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: fallback
        }
    }
}

data class RecentCreation(
    val id: String,
    val outputUri: String,
    val mediaType: RecentCreationMediaType,
    val origin: RecentCreationOrigin,
    val outputMode: String,
    val mimeType: String,
    val displayName: String?,
    val sizeBytes: Long?,
    val width: Int?,
    val height: Int?,
    val durationMs: Long?,
    val videoPartIndex: Int?,
    val videoPartCount: Int?,
    val createdAtEpochMs: Long,
    val availability: RecentCreationAvailability
) {
    companion object {
        fun generateId(outputUri: String): String {
            val trimmed = outputUri.trim()
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest(trimmed.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
