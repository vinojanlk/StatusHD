package com.techwin.statushd

import java.util.Locale

object VideoTrimPolicy {
    const val MIN_TRIM_DURATION_MS = 1000L

    fun validate(startMs: Long, endMs: Long, totalDurationMs: Long): VideoTrimValidation {
        if (totalDurationMs <= 0L) return VideoTrimValidation.INVALID_DURATION
        if (startMs < 0L) return VideoTrimValidation.INVALID_START
        if (endMs > totalDurationMs) return VideoTrimValidation.INVALID_END
        if (startMs >= endMs) return VideoTrimValidation.INVALID_START
        if (endMs - startMs < MIN_TRIM_DURATION_MS) return VideoTrimValidation.TOO_SHORT
        return VideoTrimValidation.VALID
    }

    fun createDefaultRange(totalDurationMs: Long): VideoTrimRange? {
        if (totalDurationMs <= 0L) return null
        val safeDuration = totalDurationMs.coerceAtLeast(MIN_TRIM_DURATION_MS)
        return VideoTrimRange(startMs = 0L, endMs = safeDuration, durationMs = safeDuration)
    }

    fun adjustStart(current: VideoTrimRange, newStartMs: Long): VideoTrimRange {
        if (current.durationMs <= 0L) return current
        val maxStart = (current.endMs - MIN_TRIM_DURATION_MS).coerceAtLeast(0L)
        val clampedStart = newStartMs.coerceIn(0L, maxStart)
        return current.copy(startMs = clampedStart)
    }

    fun adjustEnd(current: VideoTrimRange, newEndMs: Long): VideoTrimRange {
        if (current.durationMs <= 0L) return current
        val minEnd = (current.startMs + MIN_TRIM_DURATION_MS).coerceAtMost(current.durationMs)
        val clampedEnd = newEndMs.coerceIn(minEnd, current.durationMs)
        return current.copy(endMs = clampedEnd)
    }

    fun reset(totalDurationMs: Long): VideoTrimRange? {
        return createDefaultRange(totalDurationMs)
    }

    fun mapPositionToMs(
        xPx: Float,
        widthPx: Float,
        totalDurationMs: Long,
        isRtl: Boolean = false
    ): Long {
        if (!xPx.isFinite() || !widthPx.isFinite() || widthPx <= 0f || totalDurationMs <= 0L) {
            return 0L
        }
        val rawFraction = (xPx / widthPx).coerceIn(0f, 1f)
        val effectiveFraction = if (isRtl) 1f - rawFraction else rawFraction
        return (effectiveFraction * totalDurationMs.toDouble()).toLong().coerceIn(0L, totalDurationMs)
    }

    fun formatTimestamp(ms: Long?): String {
        if (ms == null || ms < 0L) return "00:00.0"

        val totalTenths = ms / 100L
        val tenths = (totalTenths % 10L).toInt()
        val totalSeconds = totalTenths / 10L

        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        return if (hours >= 1L) {
            String.format(Locale.US, "%d:%02d:%02d.%d", hours, minutes, seconds, tenths)
        } else {
            String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
        }
    }

    fun formatSpokenTimestamp(ms: Long?): String {
        if (ms == null || ms < 0L) return "0 seconds"
        val totalSeconds = ms / 1000L
        val tenths = ((ms % 1000L) / 100L).toInt()

        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        val parts = mutableListOf<String>()
        if (hours > 0L) parts.add(if (hours == 1L) "1 hour" else "$hours hours")
        if (minutes > 0L) parts.add(if (minutes == 1L) "1 minute" else "$minutes minutes")
        if (seconds > 0L || tenths > 0 || parts.isEmpty()) {
            val secStr = if (tenths > 0) "$seconds point $tenths" else "$seconds"
            parts.add(if (seconds == 1L && tenths == 0) "1 second" else "$secStr seconds")
        }
        return parts.joinToString(" ")
    }
}
