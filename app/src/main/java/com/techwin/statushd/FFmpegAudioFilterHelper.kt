package com.techwin.statushd

import java.util.Locale

data class AudioFilterParams(
    val selectedAudioPath: String? = null,
    val isOriginalMuted: Boolean = false,
    val volumeBalance: Float = 0.5f,
    val speed: Float = 1.0f,
    val audioStartOffsetMs: Long = 0L,
    val audioTrimStartMs: Long = 0L,
    val audioTrimEndMs: Long? = null,
    val loopAudioToVideo: Boolean = false,
    val audioFadeEnabled: Boolean = false,
    val outputDurationMs: Long = 0L,
    val hasOriginalAudioTrack: Boolean = true,
    val sampleRate: Int = 48000
)

object FFmpegAudioFilterHelper {

    fun calculateGains(volumeBalance: Float, isOriginalMuted: Boolean): Pair<Float, Float> {
        val clampedBalance = volumeBalance.coerceIn(0f, 1f)
        val origGain = if (isOriginalMuted) 0f else minOf(1f, (1f - clampedBalance) * 2f)
        val musicGain = minOf(1f, clampedBalance * 2f)
        return Pair(origGain, musicGain)
    }

    fun buildATempoFilter(speed: Float): String {
        val clampedSpeed = speed.coerceIn(0.25f, 4.0f)
        if (clampedSpeed == 1.0f) return ""

        val filters = mutableListOf<String>()
        var s = clampedSpeed
        while (s > 2.0f) {
            filters.add("atempo=2.0")
            s /= 2.0f
        }
        while (s < 0.5f) {
            filters.add("atempo=0.5")
            s /= 0.5f
        }
        filters.add(String.format(Locale.US, "atempo=%.3f", s))
        return filters.joinToString(",")
    }

    fun calculateLoopSampleSize(
        audioTrimStartMs: Long,
        audioTrimEndMs: Long?,
        outputDurationMs: Long,
        sampleRate: Int = 48000
    ): Long {
        val trimStart = audioTrimStartMs.coerceAtLeast(0L)
        val audioSpanMs = if (audioTrimEndMs != null && audioTrimEndMs > trimStart) {
            audioTrimEndMs - trimStart
        } else {
            outputDurationMs.coerceAtLeast(1000L)
        }
        val safeSpanMs = audioSpanMs.coerceIn(100L, 300000L)
        return (safeSpanMs * sampleRate) / 1000L
    }

    fun buildFilterGraph(params: AudioFilterParams): String? {
        val (origGain, musicGain) = calculateGains(params.volumeBalance, params.isOriginalMuted)
        val outDurSec = (params.outputDurationMs.coerceAtLeast(100L)) / 1000.0
        val hasExternalAudio = !params.selectedAudioPath.isNullOrEmpty()
        val hasOrigAudio = params.hasOriginalAudioTrack && !params.isOriginalMuted && origGain > 0.001f

        if (!hasExternalAudio && !hasOrigAudio) {
            return null
        }

        val filterParts = mutableListOf<String>()

        // 1. Process original audio stream [0:a]
        if (hasOrigAudio) {
            val origChain = mutableListOf<String>()
            val atempo = buildATempoFilter(params.speed)
            if (atempo.isNotEmpty()) origChain.add(atempo)
            if (kotlin.math.abs(origGain - 1.0f) > 0.001f) {
                origChain.add(String.format(Locale.US, "volume=%.3f", origGain))
            }
            origChain.add(String.format(Locale.US, "atrim=0:%.3f", outDurSec))
            origChain.add("asetpts=PTS-STARTPTS")
            filterParts.add("[0:a]" + origChain.joinToString(",") + "[aorig]")
        }

        // 2. Process external audio stream [1:a]
        if (hasExternalAudio) {
            val extChain = mutableListOf<String>()

            // A. Trim
            val trimStartSec = (params.audioTrimStartMs.coerceAtLeast(0L)) / 1000.0
            val trimEndMs = params.audioTrimEndMs
            if (trimEndMs != null && trimEndMs > params.audioTrimStartMs) {
                val trimEndSec = trimEndMs / 1000.0
                extChain.add(String.format(Locale.US, "atrim=start=%.3f:end=%.3f", trimStartSec, trimEndSec))
            } else if (trimStartSec > 0) {
                extChain.add(String.format(Locale.US, "atrim=start=%.3f", trimStartSec))
            }
            extChain.add("asetpts=PTS-STARTPTS")

            // B. Resample to target rate before aloop so loop sample count matches exact wall-clock duration
            if (params.loopAudioToVideo) {
                extChain.add("aresample=${params.sampleRate}")
                val loopSamples = calculateLoopSampleSize(
                    params.audioTrimStartMs,
                    params.audioTrimEndMs,
                    params.outputDurationMs,
                    params.sampleRate
                )
                extChain.add("aloop=loop=-1:size=$loopSamples")
                extChain.add("asetpts=PTS-STARTPTS")
            }

            // C. Volume adjustment
            if (kotlin.math.abs(musicGain - 1.0f) > 0.001f) {
                extChain.add(String.format(Locale.US, "volume=%.3f", musicGain))
            }

            // D. Start offset delay
            val offsetMs = params.audioStartOffsetMs.coerceAtLeast(0L)
            if (offsetMs > 0) {
                extChain.add("adelay=${offsetMs}|${offsetMs}")
            }

            // E. Fade in/out
            if (params.audioFadeEnabled && outDurSec >= 1.0) {
                val offsetSec = offsetMs / 1000.0
                val fadeDurSec = minOf(1.0, outDurSec / 3.0)
                val fadeInStartSec = offsetSec.coerceAtMost(outDurSec - fadeDurSec)
                val fadeOutStartSec = maxOf(fadeInStartSec, outDurSec - fadeDurSec)
                extChain.add(String.format(Locale.US, "afade=t=in:st=%.3f:d=%.3f", fadeInStartSec, fadeDurSec))
                extChain.add(String.format(Locale.US, "afade=t=out:st=%.3f:d=%.3f", fadeOutStartSec, fadeDurSec))
            }

            // F. Clamp to video duration
            extChain.add(String.format(Locale.US, "atrim=0:%.3f", outDurSec))
            extChain.add("asetpts=PTS-STARTPTS")

            filterParts.add("[1:a]" + extChain.joinToString(",") + "[aext]")
        }

        // 3. Combine/Mix
        if (hasOrigAudio && hasExternalAudio) {
            filterParts.add("[aorig][aext]amix=inputs=2:duration=first:dropout_transition=2:normalize=0[aout]")
        } else if (hasExternalAudio) {
            filterParts.add("[aext]anull[aout]")
        } else {
            filterParts.add("[aorig]anull[aout]")
        }

        return filterParts.joinToString(";")
    }
}
