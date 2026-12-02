package com.techwin.statushd.feature.recent

object RecentCreationsCodec {
    private const val HEADER_V1 = "V1"
    const val MAX_PAYLOAD_SIZE = 500_000
    const val MAX_RECORD_LENGTH = 32_768
    const val MAX_FIELD_LENGTH = 8_192

    fun encode(creations: List<RecentCreation>): String {
        val sb = StringBuilder()
        sb.append(HEADER_V1).append('\n')
        sb.append(creations.size).append('\n')

        for (creation in creations) {
            val recordBuilder = StringBuilder()
            writeField(recordBuilder, creation.id)
            writeField(recordBuilder, creation.outputUri)
            writeField(recordBuilder, creation.mediaType.name)
            writeField(recordBuilder, creation.origin.name)
            writeField(recordBuilder, creation.outputMode)
            writeField(recordBuilder, creation.mimeType)
            writeField(recordBuilder, creation.displayName)
            writeField(recordBuilder, creation.sizeBytes?.toString())
            writeField(recordBuilder, creation.width?.toString())
            writeField(recordBuilder, creation.height?.toString())
            writeField(recordBuilder, creation.durationMs?.toString())
            writeField(recordBuilder, creation.videoPartIndex?.toString())
            writeField(recordBuilder, creation.videoPartCount?.toString())
            writeField(recordBuilder, creation.createdAtEpochMs.toString())
            writeField(recordBuilder, creation.availability.name)

            val recordContent = recordBuilder.toString()
            sb.append(recordContent.length).append(':').append(recordContent)
        }

        return sb.toString()
    }

    fun decode(encoded: String): List<RecentCreation> {
        if (encoded.isBlank() || encoded.length > MAX_PAYLOAD_SIZE) return emptyList()

        val lines = encoded.split('\n', limit = 3)
        if (lines.size < 2 || lines[0] != HEADER_V1) return emptyList()

        val expectedCount = lines[1].toIntOrNull() ?: return emptyList()
        if (expectedCount <= 0 || lines.size < 3) return emptyList()

        val payload = lines[2]
        val result = mutableListOf<RecentCreation>()
        var cursor = 0

        while (cursor < payload.length && result.size < RecentCreationsPolicy.MAX_ENTRIES) {
            val colonIdx = payload.indexOf(':', cursor)
            if (colonIdx == -1) break

            val lenStr = payload.substring(cursor, colonIdx)
            val recordLen = lenStr.toIntOrNull()
            if (recordLen == null || recordLen < 0 || recordLen > MAX_RECORD_LENGTH) {
                cursor = colonIdx + 1
                continue
            }

            val recordStart = colonIdx + 1
            if (recordStart > payload.length - recordLen) {
                break
            }

            val recordEnd = recordStart + recordLen
            val recordContent = payload.substring(recordStart, recordEnd)
            cursor = recordEnd

            try {
                val creation = decodeSingleRecord(recordContent)
                if (creation != null && RecentCreationsPolicy.isValid(creation)) {
                    result.add(creation)
                }
            } catch (_: Exception) {
                // Discard corrupted record and continue to next
            }
        }

        return result
    }

    private fun writeField(sb: StringBuilder, value: String?) {
        if (value == null) {
            sb.append("-1:")
        } else {
            sb.append(value.length).append(':').append(value)
        }
    }

    private fun decodeSingleRecord(recordContent: String): RecentCreation? {
        var cursor = 0
        fun readField(): String? {
            if (cursor >= recordContent.length) return null
            val colon = recordContent.indexOf(':', cursor)
            if (colon == -1) throw IllegalArgumentException("Malformed field length")
            val lenStr = recordContent.substring(cursor, colon)
            val len = lenStr.toIntOrNull()
                ?: throw IllegalArgumentException("Invalid field length number")
            cursor = colon + 1
            if (len == -1) return null
            if (len < -1 || len > MAX_FIELD_LENGTH) throw IllegalArgumentException("Field length out of bounds")
            if (cursor > recordContent.length - len) throw IllegalArgumentException("Field length overflow")
            val str = recordContent.substring(cursor, cursor + len)
            cursor += len
            return str
        }

        val id = readField() ?: return null
        val outputUri = readField() ?: return null
        val mediaTypeStr = readField()
        val originStr = readField()
        val outputMode = readField() ?: ""
        val mimeType = readField() ?: ""
        val displayName = readField()
        val sizeBytes = readField()?.toLongOrNull()
        val width = readField()?.toIntOrNull()
        val height = readField()?.toIntOrNull()
        val durationMs = readField()?.toLongOrNull()
        val videoPartIndex = readField()?.toIntOrNull()
        val videoPartCount = readField()?.toIntOrNull()
        val createdAtEpochMs = readField()?.toLongOrNull() ?: 0L
        val availabilityStr = readField()

        return RecentCreation(
            id = id,
            outputUri = outputUri,
            mediaType = RecentCreationMediaType.fromStorage(mediaTypeStr),
            origin = RecentCreationOrigin.fromStorage(originStr),
            outputMode = outputMode,
            mimeType = mimeType,
            displayName = displayName,
            sizeBytes = sizeBytes,
            width = width,
            height = height,
            durationMs = durationMs,
            videoPartIndex = videoPartIndex,
            videoPartCount = videoPartCount,
            createdAtEpochMs = createdAtEpochMs,
            availability = RecentCreationAvailability.fromStorage(availabilityStr)
        )
    }
}
