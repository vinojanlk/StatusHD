package com.techwin.statushd

import android.content.Context
import android.net.Uri
import android.util.Log
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

object VideoProcessor {
    private const val TAG = "VideoProcessor"
    private const val AUDIO_BITRATE_KBPS = 128

    data class ProcessingResult(val success: Boolean, val outputFiles: List<File>, val errorMsg: String?)

    suspend fun processVideo(
        context: Context,
        inputUri: Uri,
        durationMs: Long,
        isPortrait: Boolean,
        modeName: String,
        bitrateKbps: Int,
        splitTimeSec: Int,
        preserveOriginal: Boolean,
        trimEnabled: Boolean = false,
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L,
        selectedAudioUri: Uri? = null,
        isOriginalMuted: Boolean = false,
        volumeBalance: Float = 0.5f,
        speed: Float = 1.0f,
        audioStartOffsetMs: Long = 0L,
        audioTrimStartMs: Long = 0L,
        audioTrimEndMs: Long? = null,
        loopAudioToVideo: Boolean = false,
        audioFadeEnabled: Boolean = false,
        progressCallback: (Int) -> Unit
    ): ProcessingResult = withContext(Dispatchers.IO) {
        val cacheDir = context.cacheDir
        val inputFile = File(cacheDir, "input_video.mp4")
        var inputAudioFile: File? = null

        // Clean up old outputs
        cacheDir.listFiles { _, name -> name.startsWith("output_") && name.endsWith(".mp4") }?.forEach { it.delete() }

        try {
            if (inputFile.exists()) inputFile.delete()
            context.contentResolver.openInputStream(inputUri)?.use { input ->
                inputFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext ProcessingResult(false, emptyList(), "Failed to read input video.")

            if (selectedAudioUri != null) {
                val audioFile = File(cacheDir, "input_audio.aac")
                if (audioFile.exists()) audioFile.delete()
                try {
                    context.contentResolver.openInputStream(selectedAudioUri)?.use { input ->
                        audioFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    if (audioFile.exists() && audioFile.length() > 0) {
                        inputAudioFile = audioFile
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to copy selected audio URI", e)
                }
            }

            val isTrimActive = trimEnabled && VideoTrimPolicy.validate(trimStartMs, trimEndMs, durationMs) == VideoTrimValidation.VALID
            val effectiveDurationMs = if (isTrimActive) trimEndMs - trimStartMs else durationMs

            val durationSeconds = effectiveDurationMs / 1000.0
            if (durationSeconds <= 0) {
                return@withContext ProcessingResult(false, emptyList(), "Invalid video duration.")
            }

            val hasCustomAudio = inputAudioFile != null
            val isAudioModified = hasCustomAudio || isOriginalMuted || volumeBalance != 0.5f || speed != 1.0f || audioStartOffsetMs > 0L || audioFadeEnabled
            val shouldPreserveOriginal = preserveOriginal && !isAudioModified

            val outPattern = File(cacheDir, "output_%03d.mp4").absolutePath
            val hasOrigAudio = if (!shouldPreserveOriginal) hasAudioTrack(inputFile) else true
            val cpuCores = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
            val command = buildCommand(
                inputVideoPath = inputFile.absolutePath,
                inputAudioPath = inputAudioFile?.absolutePath,
                outPattern = outPattern,
                effectiveDurationMs = effectiveDurationMs,
                isPortrait = isPortrait,
                modeName = modeName,
                bitrateKbps = bitrateKbps,
                splitTimeSec = splitTimeSec,
                shouldPreserveOriginal = shouldPreserveOriginal,
                isTrimActive = isTrimActive,
                trimStartMs = trimStartMs,
                isOriginalMuted = isOriginalMuted,
                volumeBalance = volumeBalance,
                speed = speed,
                audioStartOffsetMs = audioStartOffsetMs,
                audioTrimStartMs = audioTrimStartMs,
                audioTrimEndMs = audioTrimEndMs,
                loopAudioToVideo = loopAudioToVideo,
                audioFadeEnabled = audioFadeEnabled,
                hasOriginalAudioTrack = hasOrigAudio,
                cpuCores = cpuCores
            )

            fun cleanupOutputFiles() {
                try {
                    cacheDir.listFiles { _, name -> name.startsWith("output_") && name.endsWith(".mp4") }
                        ?.forEach { it.delete() }
                } catch (_: Exception) {}
            }

            var lastProgress = 0
            return@withContext suspendCancellableCoroutine<ProcessingResult> { continuation ->
                val session = FFmpegKit.executeWithArgumentsAsync(command.toTypedArray(), { session ->
                    val returnCode = session.returnCode
                    if (ReturnCode.isSuccess(returnCode)) {
                        val outputs = cacheDir.listFiles { _, name -> name.startsWith("output_") && name.endsWith(".mp4") }?.sorted()?.toList() ?: emptyList()
                        continuation.resume(ProcessingResult(true, outputs, null))
                    } else if (ReturnCode.isCancel(returnCode)) {
                        cleanupOutputFiles()
                        continuation.resume(ProcessingResult(false, emptyList(), "Cancelled"))
                    } else {
                        cleanupOutputFiles()
                        continuation.resume(ProcessingResult(false, emptyList(), "FFmpeg Error: ${session.failStackTrace}"))
                    }
                }, { log ->
                    Log.d(TAG, "FFmpeg Log: ${log.message}")
                }, { statistics ->
                    val timeInMilliseconds = statistics.time.toLong()
                    if (timeInMilliseconds > 0 && effectiveDurationMs > 0L) {
                        val progress = ((timeInMilliseconds.toDouble() / effectiveDurationMs.toDouble()) * 100).toInt()
                        val clampedProgress = progress.coerceIn(0, 99)
                        if (clampedProgress > lastProgress) {
                            lastProgress = clampedProgress
                            progressCallback(clampedProgress)
                        }
                    }
                })

                continuation.invokeOnCancellation {
                    FFmpegKit.cancel(session.sessionId)
                    try {
                        if (inputFile.exists()) inputFile.delete()
                    } catch (_: Exception) {}
                    cleanupOutputFiles()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            try {
                cacheDir.listFiles { _, name -> name.startsWith("output_") && name.endsWith(".mp4") }
                    ?.forEach { it.delete() }
            } catch (_: Exception) {}
            return@withContext ProcessingResult(false, emptyList(), e.message ?: "Unknown error")
        } finally {
            if (inputFile.exists()) inputFile.delete()
            inputAudioFile?.let { if (it.exists()) it.delete() }
        }
    }

    internal fun buildCommand(
        inputVideoPath: String,
        inputAudioPath: String?,
        outPattern: String,
        effectiveDurationMs: Long,
        isPortrait: Boolean,
        modeName: String,
        bitrateKbps: Int,
        splitTimeSec: Int,
        shouldPreserveOriginal: Boolean,
        isTrimActive: Boolean = false,
        trimStartMs: Long = 0L,
        isOriginalMuted: Boolean = false,
        volumeBalance: Float = 0.5f,
        speed: Float = 1.0f,
        audioStartOffsetMs: Long = 0L,
        audioTrimStartMs: Long = 0L,
        audioTrimEndMs: Long? = null,
        loopAudioToVideo: Boolean = false,
        audioFadeEnabled: Boolean = false,
        hasOriginalAudioTrack: Boolean = true,
        cpuCores: Int = 4
    ): List<String> {
        val command = mutableListOf("-y")

        // Input 0: Video (preserve input-side -ss for accurate seeking; do NOT place -t here!)
        if (isTrimActive) {
            val startSec = String.format(java.util.Locale.US, "%.3f", trimStartMs.coerceAtLeast(0L) / 1000.0)
            command.addAll(listOf("-ss", startSec))
        }
        command.addAll(listOf("-i", inputVideoPath))

        // Input 1: External audio (unmodified raw input; trimming/looping/offset/fade happen in -filter_complex)
        if (inputAudioPath != null) {
            command.addAll(listOf("-i", inputAudioPath))
        }

        // Output codec & filter options
        if (shouldPreserveOriginal) {
            command.addAll(arrayOf("-c", "copy"))
        } else {
            val maxRate = (bitrateKbps * 1.1).toInt()
            val bufSize = bitrateKbps * 2
            val scaleFilter = if (modeName == "FULL_HD") {
                if (isPortrait) "1080:1920" else "1920:1080"
            } else {
                if (isPortrait) "720:1280" else "1280:720"
            }
            val ptsFilter = if (speed != 1.0f) ",setpts=PTS/${String.format(java.util.Locale.US, "%.3f", speed)}" else ""
            val filterChain = "scale=$scaleFilter:force_original_aspect_ratio=decrease,pad=$scaleFilter:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30${ptsFilter},format=yuv420p"

            command.addAll(arrayOf(
                "-map", "0:v:0",
                "-vf", filterChain
            ))

            val audioParams = AudioFilterParams(
                selectedAudioPath = inputAudioPath,
                isOriginalMuted = isOriginalMuted,
                volumeBalance = volumeBalance,
                speed = speed,
                audioStartOffsetMs = audioStartOffsetMs,
                audioTrimStartMs = audioTrimStartMs,
                audioTrimEndMs = audioTrimEndMs,
                loopAudioToVideo = loopAudioToVideo,
                audioFadeEnabled = audioFadeEnabled,
                outputDurationMs = effectiveDurationMs,
                hasOriginalAudioTrack = hasOriginalAudioTrack,
                sampleRate = 48000
            )
            val audioFilterGraph = FFmpegAudioFilterHelper.buildFilterGraph(audioParams)

            if (audioFilterGraph != null) {
                command.addAll(arrayOf(
                    "-filter_complex", audioFilterGraph,
                    "-map", "[aout]",
                    "-c:a", "aac",
                    "-profile:a", "aac_low",
                    "-b:a", "${AUDIO_BITRATE_KBPS}k",
                    "-ar", "48000",
                    "-ac", "2"
                ))
            } else {
                command.add("-an")
            }

            command.addAll(arrayOf(
                "-c:v", "libx264",
                "-preset", "veryfast",
                "-profile:v", "high",
                "-b:v", "${bitrateKbps}k",
                "-maxrate", "${maxRate}k",
                "-bufsize", "${bufSize}k",
                "-g", "60"
            ))
        }

        // Output duration bound (placed AFTER all -i inputs so it applies to the OUTPUT, never input 1!)
        if (isTrimActive) {
            val trimDurationSec = String.format(java.util.Locale.US, "%.3f", effectiveDurationMs.coerceAtLeast(1L) / 1000.0)
            command.addAll(listOf("-t", trimDurationSec))
        }

        // Segment muxer options
        command.addAll(arrayOf(
            "-f", "segment",
            "-segment_time", splitTimeSec.toString(),
            "-reset_timestamps", "1",
            "-map_metadata", "-1",
            "-map_chapters", "-1",
            "-movflags", "+faststart",
            "-avoid_negative_ts", "make_zero",
            "-threads", cpuCores.coerceIn(2, 8).toString(),
            outPattern
        ))
        return command
    }

    suspend fun extractAudioFromVideo(
        context: Context,
        videoUri: Uri,
        startMs: Long,
        endMs: Long
    ): Uri? = withContext(Dispatchers.IO) {
        val cacheDir = context.cacheDir
        val inputFile = File(cacheDir, "extract_input.mp4")
        val outputFile = File(cacheDir, "extracted_audio_${System.currentTimeMillis()}.m4a")

        try {
            if (inputFile.exists()) inputFile.delete()
            if (outputFile.exists()) outputFile.delete()

            context.contentResolver.openInputStream(videoUri)?.use { input ->
                inputFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null

            val startSec = String.format(java.util.Locale.US, "%.3f", startMs / 1000.0)
            val durationSec = String.format(java.util.Locale.US, "%.3f", (endMs - startMs).coerceAtLeast(100L) / 1000.0)

            val command = arrayOf(
                "-y",
                "-ss", startSec,
                "-i", inputFile.absolutePath,
                "-t", durationSec,
                "-vn",
                "-c:a", "aac",
                "-b:a", "${AUDIO_BITRATE_KBPS}k",
                outputFile.absolutePath
            )

            val session = FFmpegKit.executeWithArguments(command)
            if (ReturnCode.isSuccess(session.returnCode) && outputFile.exists() && outputFile.length() > 0) {
                Uri.fromFile(outputFile)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to extract audio from video", e)
            null
        } finally {
            if (inputFile.exists()) inputFile.delete()
        }
    }

    fun hasAudioTrack(file: File): Boolean {
        val extractor = android.media.MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(android.media.MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("audio/")) {
                    return true
                }
            }
            false
        } catch (_: Exception) {
            true
        } finally {
            try { extractor.release() } catch (_: Exception) {}
        }
    }
}
