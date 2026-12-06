package com.techwin.statushd.feature.privacy

import android.content.Context
import androidx.core.net.toUri
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import kotlin.coroutines.resume

object PrivacySafeVideoCopier {

    suspend fun createCopy(
        context: Context,
        request: PrivacySafeShareRequest
    ): PrivacySafeCopyResult = withContext(Dispatchers.IO) {
        if (request.mediaType != PrivacySafeMediaType.VIDEO ||
            !PrivacySafeSharePolicy.isValidPreparedOutputIdentifier(request.outputIdentifier)
        ) {
            return@withContext PrivacySafeCopyResult.Failed(PrivacySafeShareCopy.ERROR_PREPARATION_FAILED)
        }

        val appContext = context.applicationContext
        val contentResolver = appContext.contentResolver
        val cacheDir = appContext.cacheDir
        val outputUri = request.outputIdentifier.toUri()
        val requestUuid = UUID.randomUUID()
        var workDir: File? = null
        var promotedFile: File? = null

        try {
            currentCoroutineContext().ensureActive()

            workDir = PrivacySafeShareStorage.resolveWorkDirectory(cacheDir, requestUuid)
            val stagedInput = File(workDir, "input.mp4")
            val stagedOutput = File(workDir, "output.mp4")

            val inputCopied = try {
                contentResolver.openInputStream(outputUri)?.use { input ->
                    stagedInput.outputStream().use { out ->
                        input.copyTo(out)
                        out.flush()
                    }
                    true
                } ?: false
            } catch (_: FileNotFoundException) {
                return@withContext PrivacySafeCopyResult.Unavailable
            } catch (_: SecurityException) {
                return@withContext PrivacySafeCopyResult.Unavailable
            }

            if (!inputCopied || !stagedInput.exists() || stagedInput.length() <= 0L) {
                return@withContext PrivacySafeCopyResult.Unavailable
            }

            currentCoroutineContext().ensureActive()

            val command = buildRemuxCommand(
                inputPath = stagedInput.absolutePath,
                outputPath = stagedOutput.absolutePath
            )

            val remuxOutcome = suspendCancellableCoroutine<RemuxOutcome> { continuation ->
                val session = FFmpegKit.executeWithArgumentsAsync(
                    command,
                    { finishedSession ->
                        if (!continuation.isActive) return@executeWithArgumentsAsync
                        val returnCode = finishedSession.returnCode
                        when {
                            ReturnCode.isSuccess(returnCode) ->
                                continuation.resume(RemuxOutcome.Success)
                            ReturnCode.isCancel(returnCode) ->
                                continuation.resume(RemuxOutcome.Canceled)
                            else ->
                                continuation.resume(RemuxOutcome.Failed)
                        }
                    },
                    { _ -> },
                    { _ -> }
                )

                continuation.invokeOnCancellation {
                    FFmpegKit.cancel(session.sessionId)
                }
            }

            when (remuxOutcome) {
                RemuxOutcome.Canceled -> throw CancellationException("Video copy canceled")
                RemuxOutcome.Failed -> {
                    return@withContext PrivacySafeCopyResult.Failed(PrivacySafeShareCopy.ERROR_PREPARATION_FAILED)
                }
                RemuxOutcome.Success -> Unit
            }

            currentCoroutineContext().ensureActive()

            if (!stagedOutput.exists() || stagedOutput.length() <= 0L) {
                return@withContext PrivacySafeCopyResult.Failed(PrivacySafeShareCopy.ERROR_PREPARATION_FAILED)
            }

            promotedFile = PrivacySafeShareStorage.promoteStagedFile(
                cacheDir = cacheDir,
                stagedFile = stagedOutput,
                mediaType = PrivacySafeMediaType.VIDEO,
                uuid = requestUuid
            )

            currentCoroutineContext().ensureActive()

            val shareUri = PrivacySafeShareStorage.getShareableFileProviderUri(appContext, promotedFile)
            PrivacySafeCopyResult.Success(
                temporaryFile = promotedFile,
                shareUriString = shareUri.toString()
            )
        } catch (cancellation: CancellationException) {
            PrivacySafeShareStorage.deleteTemporaryCopyQuietly(cacheDir, promotedFile)
            throw cancellation
        } catch (_: Exception) {
            PrivacySafeShareStorage.deleteTemporaryCopyQuietly(cacheDir, promotedFile)
            PrivacySafeCopyResult.Failed(PrivacySafeShareCopy.ERROR_PREPARATION_FAILED)
        } finally {
            PrivacySafeShareStorage.cleanupWorkDirectory(workDir)
        }
    }

    internal fun buildRemuxCommand(inputPath: String, outputPath: String): Array<String> {
        return arrayOf(
            "-y",
            "-i", inputPath,
            "-map", "0:V",
            "-map", "0:a?",
            "-c", "copy",
            "-map_metadata", "-1",
            "-map_chapters", "-1",
            "-fflags", "+bitexact",
            "-movflags", "+faststart",
            outputPath
        )
    }

    private sealed interface RemuxOutcome {
        data object Success : RemuxOutcome
        data object Canceled : RemuxOutcome
        data object Failed : RemuxOutcome
    }
}
