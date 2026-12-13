package com.techwin.statushd.feature.video

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Collections

object VideoPartSetPolicy {

    fun build(
        outputs: List<VideoPartInput>,
        modeLabel: String,
        sourceIdentifier: String? = null,
        requireContentScheme: Boolean = true
    ): VideoPartSet? {
        if (outputs.isEmpty()) return null

        val normalizedSource = sourceIdentifier?.trim()?.takeIf { it.isNotEmpty() }
        val seenIdentifiers = HashSet<String>()
        val acceptedInputs = ArrayList<VideoPartInput>(outputs.size)

        for (rawInput in outputs) {
            val trimmedId = rawInput.outputIdentifier.trim()
            if (trimmedId.isEmpty()) continue
            if (requireContentScheme && !trimmedId.startsWith("content://", ignoreCase = true)) continue
            if (normalizedSource != null && trimmedId == normalizedSource) continue
            if (!seenIdentifiers.add(trimmedId)) continue

            acceptedInputs.add(
                rawInput.copy(outputIdentifier = trimmedId)
            )
        }

        if (acceptedInputs.isEmpty()) return null

        val totalParts = acceptedInputs.size
        val partItems = ArrayList<VideoPartItem>(totalParts)
        var availableCount = 0
        var unavailableCount = 0

        acceptedInputs.forEachIndexed { index, input ->
            val ordinal = index + 1
            val availability = if (input.isAvailable) {
                availableCount++
                VideoPartAvailability.AVAILABLE
            } else {
                unavailableCount++
                VideoPartAvailability.UNAVAILABLE
            }

            val safeDurationMs = if (input.isAvailable) input.durationMs?.takeIf { it > 0L } else null
            val safeSizeBytes = if (input.isAvailable) input.sizeBytes?.takeIf { it > 0L } else null

            partItems.add(
                VideoPartItem(
                    stableId = generateStableId(input.outputIdentifier),
                    outputIdentifier = input.outputIdentifier,
                    ordinal = ordinal,
                    total = totalParts,
                    durationMs = safeDurationMs,
                    sizeBytes = safeSizeBytes,
                    availability = availability
                )
            )
        }

        val totalDurationMs = safeSumPositive(partItems.map { it.durationMs })
        val totalBytes = safeSumPositive(partItems.map { it.sizeBytes })

        return VideoPartSet(
            parts = Collections.unmodifiableList(partItems),
            totalParts = totalParts,
            availableParts = availableCount,
            unavailableParts = unavailableCount,
            modeLabel = modeLabel.trim(),
            totalDurationMs = totalDurationMs,
            totalBytes = totalBytes
        )
    }

    fun markUnavailable(
        partSet: VideoPartSet,
        unavailableIdentifiers: Set<String>
    ): VideoPartSet {
        if (unavailableIdentifiers.isEmpty()) return partSet

        val normalizedUnavailable = unavailableIdentifiers.map { it.trim() }.toSet()
        var availableCount = 0
        var unavailableCount = 0
        val updatedParts = ArrayList<VideoPartItem>(partSet.parts.size)

        for (part in partSet.parts) {
            val shouldMarkUnavailable = part.outputIdentifier in normalizedUnavailable ||
                part.availability == VideoPartAvailability.UNAVAILABLE
            val newAvailability = if (shouldMarkUnavailable) {
                unavailableCount++
                VideoPartAvailability.UNAVAILABLE
            } else {
                availableCount++
                VideoPartAvailability.AVAILABLE
            }
            updatedParts.add(
                if (newAvailability == part.availability) {
                    part
                } else {
                    part.copy(availability = newAvailability)
                }
            )
        }

        val totalDurationMs = safeSumPositive(updatedParts.map {
            if (it.availability == VideoPartAvailability.AVAILABLE) it.durationMs else null
        })
        val totalBytes = safeSumPositive(updatedParts.map {
            if (it.availability == VideoPartAvailability.AVAILABLE) it.sizeBytes else null
        })

        return partSet.copy(
            parts = Collections.unmodifiableList(updatedParts),
            availableParts = availableCount,
            unavailableParts = unavailableCount,
            totalDurationMs = totalDurationMs,
            totalBytes = totalBytes
        )
    }

    fun shareableOutputIdentifiers(partSet: VideoPartSet): List<String> {
        val identifiers = partSet.parts
            .filter { it.availability == VideoPartAvailability.AVAILABLE && it.outputIdentifier.isNotBlank() }
            .map { it.outputIdentifier }
        return Collections.unmodifiableList(identifiers)
    }

    fun uiActionPolicy(partSet: VideoPartSet): VideoPartSetUiActionPolicy {
        val availableCount = partSet.parts.count { it.availability == VideoPartAvailability.AVAILABLE }
        val showAggregate = availableCount >= 2
        return VideoPartSetUiActionPolicy(
            showAggregateShare = showAggregate,
            aggregateSharePartCount = if (showAggregate) availableCount else 0
        )
    }

    fun rowActionPolicy(part: VideoPartItem): VideoPartRowActionPolicy {
        val isAvailable = part.availability == VideoPartAvailability.AVAILABLE
        return VideoPartRowActionPolicy(
            showOpen = isAvailable,
            showShare = isAvailable,
            showPrivacySafeShare = isAvailable
        )
    }

    fun safeSumPositive(values: List<Long?>): Long? {
        if (values.isEmpty()) return null
        var sum = 0L
        for (value in values) {
            if (value == null || value <= 0L) return null
            if (value > Long.MAX_VALUE - sum) return null
            sum += value
        }
        return sum
    }

    private fun generateStableId(identifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(identifier.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (byte in digest) {
            sb.append(Character.forDigit((byte.toInt() shr 4) and 0xF, 16))
            sb.append(Character.forDigit(byte.toInt() and 0xF, 16))
        }
        return sb.toString()
    }
}
