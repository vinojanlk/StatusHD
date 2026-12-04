package com.techwin.statushd.feature.video

import java.util.Locale

object VideoDurationFormatter {

    fun format(durationMs: Long?): String? {
        if (durationMs == null || durationMs <= 0L) return null
        val totalSeconds = durationMs / 1000L
        if (totalSeconds <= 0L) return null

        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        return if (hours >= 1L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatSpoken(durationMs: Long?): String? {
        if (durationMs == null || durationMs <= 0L) return null
        val totalSeconds = durationMs / 1000L
        if (totalSeconds <= 0L) return null

        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        val segments = ArrayList<String>(3)
        if (hours > 0L) {
            segments.add(if (hours == 1L) "1 hour" else "$hours hours")
        }
        if (minutes > 0L) {
            segments.add(if (minutes == 1L) "1 minute" else "$minutes minutes")
        }
        if (seconds > 0L) {
            segments.add(if (seconds == 1L) "1 second" else "$seconds seconds")
        }
        return if (segments.isEmpty()) null else segments.joinToString(" ")
    }
}
