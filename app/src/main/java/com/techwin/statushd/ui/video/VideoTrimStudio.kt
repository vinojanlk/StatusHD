package com.techwin.statushd.ui.video

import android.content.Context
import android.content.res.Configuration
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.techwin.statushd.R
import com.techwin.statushd.VideoTrimPolicy
import com.techwin.statushd.VideoTrimStudioState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun VideoTrimStudio(
    trimStudioState: VideoTrimStudioState,
    videoUri: Uri,
    durationMs: Long,
    onClose: () -> Unit,
    onAdjustStart: (Long) -> Unit,
    onAdjustEnd: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onSelectAudioTrack: (Uri, String?, Long, Long, Long?) -> Unit = { _, _, _, _, _ -> },
    onRemoveAudioTrack: () -> Unit = {},
    onToggleMuteOriginal: (Boolean) -> Unit = {},
    onSetVolumeBalance: (Float) -> Unit = {},
    onSetPlaybackSpeed: (Float) -> Unit = {},
    onSetAudioStartOffset: (Long) -> Unit = {},
    onSetAudioTrimRange: (Long, Long?) -> Unit = { _, _ -> },
    onToggleLoopAudio: (Boolean) -> Unit = {},
    onToggleAudioFade: (Boolean) -> Unit = {},
    onFitAudioToVideo: () -> Unit = {},
    onResetTrim: () -> Unit,
    onPrepareTrimmed: () -> Unit,
    reducedMotion: Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current

    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var audioPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isAudioPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableStateOf(0L) }
    var activeSurface by remember { mutableStateOf<Surface?>(null) }
    var showMusicPicker by remember { mutableStateOf(false) }
    var showExtractMusic by remember { mutableStateOf(false) }

    val trimRange = trimStudioState.trimRange ?: VideoTrimPolicy.createDefaultRange(durationMs)
    val startMs = trimRange?.startMs ?: 0L
    val endMs = trimRange?.endMs ?: durationMs.coerceAtLeast(1000L)

    fun safeSeekTo(player: MediaPlayer?, targetMs: Long) {
        if (player == null || !isPrepared) return
        try {
            player.seekTo(targetMs.coerceAtLeast(0L).toInt())
        } catch (_: IllegalStateException) {
        } catch (_: Exception) {}
    }

    fun safePause(player: MediaPlayer?) {
        if (player == null) return
        try {
            if (player.isPlaying) {
                player.pause()
            }
        } catch (_: IllegalStateException) {
        } catch (_: Exception) {}
    }

    fun safeStart(player: MediaPlayer?): Boolean {
        if (player == null || !isPrepared) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    val params = player.playbackParams
                    params.speed = trimStudioState.speed
                    player.playbackParams = params
                } catch (_: Exception) {}
            }
            player.start()
            true
        } catch (_: IllegalStateException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    // Apply speed changes to live player
    LaunchedEffect(trimStudioState.speed, isPrepared) {
        val player = mediaPlayer ?: return@LaunchedEffect
        if (isPrepared && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val params = player.playbackParams
                params.speed = trimStudioState.speed
                player.playbackParams = params
            } catch (_: Exception) {}
        }
    }

    // Apply original audio muting & volume balance to live video player
    LaunchedEffect(
        trimStudioState.isOriginalMuted,
        trimStudioState.volumeBalance,
        trimStudioState.selectedAudioUri,
        isPrepared
    ) {
        val player = mediaPlayer ?: return@LaunchedEffect
        if (isPrepared) {
            val origVol = when {
                trimStudioState.isOriginalMuted -> 0f
                trimStudioState.selectedAudioUri != null -> (1f - trimStudioState.volumeBalance).coerceIn(0f, 1f)
                else -> 1f
            }
            try {
                player.setVolume(origVol, origVol)
            } catch (_: Exception) {}
        }
    }

    // Apply volume balance & speed to live custom audio player
    LaunchedEffect(trimStudioState.volumeBalance, isAudioPrepared) {
        val aPlayer = audioPlayer ?: return@LaunchedEffect
        if (isAudioPrepared) {
            val musicVol = trimStudioState.volumeBalance.coerceIn(0f, 1f)
            try {
                aPlayer.setVolume(musicVol, musicVol)
            } catch (_: Exception) {}
        }
    }

    LaunchedEffect(trimStudioState.speed, isAudioPrepared) {
        val aPlayer = audioPlayer ?: return@LaunchedEffect
        if (isAudioPrepared && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val params = aPlayer.playbackParams
                params.speed = trimStudioState.speed
                aPlayer.playbackParams = params
            } catch (_: Exception) {}
        }
    }

    // Setup custom audio MediaPlayer for synchronized preview
    DisposableEffect(trimStudioState.selectedAudioUri) {
        val audioUri = trimStudioState.selectedAudioUri
        if (audioUri == null) {
            audioPlayer = null
            isAudioPrepared = false
            onDispose { }
        } else {
            val aPlayer = MediaPlayer()
            try {
                aPlayer.setDataSource(context, audioUri)
                aPlayer.setOnPreparedListener { mp ->
                    isAudioPrepared = true
                    val musicVol = trimStudioState.volumeBalance.coerceIn(0f, 1f)
                    try {
                        mp.setVolume(musicVol, musicVol)
                    } catch (_: Exception) {}
                }
                aPlayer.setOnErrorListener { _, _, _ ->
                    isAudioPrepared = false
                    true
                }
                aPlayer.prepareAsync()
                audioPlayer = aPlayer
            } catch (_: Exception) {
                isAudioPrepared = false
                try { aPlayer.release() } catch (_: Exception) {}
            }
            onDispose {
                try { aPlayer.stop() } catch (_: Exception) {}
                try { aPlayer.release() } catch (_: Exception) {}
                audioPlayer = null
                isAudioPrepared = false
            }
        }
    }

    // MediaPlayer setup
    DisposableEffect(videoUri) {
        val player = MediaPlayer()
        try {
            player.setDataSource(context, videoUri)
            player.setOnPreparedListener { mp ->
                isPrepared = true
                activeSurface?.let { surface ->
                    try {
                        mp.setSurface(surface)
                    } catch (_: Exception) {}
                }
                try {
                    mp.seekTo(startMs.coerceAtLeast(0L).toInt())
                } catch (_: Exception) {}
                currentPosMs = startMs
            }
            player.setOnCompletionListener {
                isPlaying = false
                try {
                    player.seekTo(startMs.coerceAtLeast(0L).toInt())
                } catch (_: Exception) {}
                currentPosMs = startMs
            }
            player.setOnErrorListener { _, what, extra ->
                android.util.Log.e("VideoTrimStudio", "MediaPlayer error: what=$what extra=$extra")
                isPlaying = false
                isPrepared = false
                true
            }
            player.prepareAsync()
            mediaPlayer = player
        } catch (e: Exception) {
            android.util.Log.e("VideoTrimStudio", "MediaPlayer setup failed", e)
            isPrepared = false
            isPlaying = false
            try { player.release() } catch (_: Exception) {}
        }

        onDispose {
            try {
                player.setSurface(null)
                player.stop()
            } catch (_: Exception) {}
            try {
                player.release()
            } catch (_: Exception) {}
            activeSurface?.release()
            activeSurface = null
            mediaPlayer = null
            isPrepared = false
            isPlaying = false
        }
    }

    // Lifecycle observer
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                if (isPlaying) {
                    safePause(mediaPlayer)
                    safePause(audioPlayer)
                    isPlaying = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Playback polling loop (syncs both video and custom audio preview)
    LaunchedEffect(
        isPlaying,
        isPrepared,
        isAudioPrepared,
        startMs,
        endMs,
        trimStudioState.audioStartOffsetMs,
        trimStudioState.audioTrimStartMs,
        trimStudioState.audioTrimEndMs,
        trimStudioState.loopAudioToVideo
    ) {
        if (isPlaying && isPrepared) {
            val audioTrimStart = trimStudioState.audioTrimStartMs.coerceAtLeast(0L)
            val audioTrimEnd = trimStudioState.audioTrimEndMs
            val audioOffset = trimStudioState.audioStartOffsetMs.coerceAtLeast(0L)
            val audioTrimSpan = if (audioTrimEnd != null && audioTrimEnd > audioTrimStart) {
                audioTrimEnd - audioTrimStart
            } else {
                Long.MAX_VALUE
            }

            while (isActive) {
                val player = mediaPlayer ?: break
                val actuallyPlaying = try {
                    player.isPlaying
                } catch (_: Exception) {
                    false
                }
                if (!actuallyPlaying) {
                    safePause(audioPlayer)
                    isPlaying = false
                    break
                }
                val pos = try {
                    player.currentPosition.toLong()
                } catch (_: Exception) {
                    currentPosMs
                }
                currentPosMs = pos

                // Sync custom audio player relative to trimmed video playback
                val aPlayer = audioPlayer
                if (aPlayer != null && isAudioPrepared) {
                    val elapsedInVideo = (pos - startMs).coerceAtLeast(0L)
                    if (elapsedInVideo < audioOffset) {
                        safePause(aPlayer)
                    } else {
                        val elapsedInMusic = elapsedInVideo - audioOffset
                        if (audioTrimSpan != Long.MAX_VALUE && elapsedInMusic >= audioTrimSpan) {
                            if (trimStudioState.loopAudioToVideo && audioTrimSpan > 0L) {
                                val targetAudioPos = audioTrimStart + (elapsedInMusic % audioTrimSpan)
                                val aPlaying = try { aPlayer.isPlaying } catch (_: Exception) { false }
                                if (!aPlaying) {
                                    safeSeekTo(aPlayer, targetAudioPos)
                                    try { aPlayer.start() } catch (_: Exception) {}
                                }
                            } else {
                                safePause(aPlayer)
                            }
                        } else {
                            val aPlaying = try { aPlayer.isPlaying } catch (_: Exception) { false }
                            if (!aPlaying) {
                                safeSeekTo(aPlayer, audioTrimStart + elapsedInMusic)
                                try { aPlayer.start() } catch (_: Exception) {}
                            }
                        }
                    }
                }

                if (pos >= endMs) {
                    safePause(player)
                    safePause(audioPlayer)
                    safeSeekTo(player, startMs)
                    currentPosMs = startMs
                    isPlaying = false
                    break
                }
                delay(50L)
            }
        } else {
            safePause(audioPlayer)
        }
    }

    val togglePlayPause = {
        val player = mediaPlayer
        if (player != null && isPrepared) {
            if (isPlaying) {
                safePause(player)
                safePause(audioPlayer)
                isPlaying = false
            } else {
                val pos = try {
                    player.currentPosition.toLong()
                } catch (_: Exception) {
                    startMs
                }
                if (pos >= endMs || pos < startMs) {
                    safeSeekTo(player, startMs)
                    currentPosMs = startMs
                }
                isPlaying = safeStart(player)
            }
        }
    }

    val handleAdjustStart: (Long) -> Unit = { newStart ->
        if (isPlaying) {
            safePause(mediaPlayer)
            safePause(audioPlayer)
            isPlaying = false
        }
        onAdjustStart(newStart)
        safeSeekTo(mediaPlayer, newStart)
        currentPosMs = newStart
    }

    val handleAdjustEnd: (Long) -> Unit = { newEnd ->
        if (isPlaying) {
            safePause(mediaPlayer)
            safePause(audioPlayer)
            isPlaying = false
        }
        onAdjustEnd(newEnd)
        safeSeekTo(mediaPlayer, newEnd)
        currentPosMs = newEnd
    }

    val handleReset: () -> Unit = {
        if (isPlaying) {
            safePause(mediaPlayer)
            safePause(audioPlayer)
            isPlaying = false
        }
        onResetTrim()
        safeSeekTo(mediaPlayer, 0L)
        currentPosMs = 0L
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
                (maxWidth > maxHeight && maxWidth >= 560.dp)

            if (isLandscape) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioHeader(onClose = onClose)

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        InVideoPreviewFrame(
                            onSurfaceAvailable = { texture ->
                                activeSurface?.release()
                                val surface = Surface(texture)
                                activeSurface = surface
                                try {
                                    mediaPlayer?.setSurface(surface)
                                } catch (_: Exception) {}
                            },
                            onSurfaceDestroyed = {
                                try {
                                    mediaPlayer?.setSurface(null)
                                } catch (_: Exception) {}
                                activeSurface?.release()
                                activeSurface = null
                            },
                            isPlaying = isPlaying,
                            onTogglePlayPause = togglePlayPause,
                            reducedMotion = reducedMotion,
                            startMs = startMs,
                            endMs = endMs,
                            durationMs = durationMs,
                            onAdjustStart = handleAdjustStart,
                            onAdjustEnd = handleAdjustEnd,
                            modifier = Modifier
                                .weight(1.2f)
                                .fillMaxHeight()
                        )

                        Column(
                            modifier = Modifier
                                .weight(0.8f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            VideoMakerToolStrip(
                                selectedAudioUri = trimStudioState.selectedAudioUri,
                                selectedAudioTrackName = trimStudioState.selectedAudioTrackName,
                                isOriginalMuted = trimStudioState.isOriginalMuted,
                                volumeBalance = trimStudioState.volumeBalance,
                                speed = trimStudioState.speed,
                                videoDurationMs = (endMs - startMs).coerceAtLeast(1000L),
                                audioDurationMs = trimStudioState.audioDurationMs,
                                audioStartOffsetMs = trimStudioState.audioStartOffsetMs,
                                audioTrimStartMs = trimStudioState.audioTrimStartMs,
                                audioTrimEndMs = trimStudioState.audioTrimEndMs,
                                loopAudioToVideo = trimStudioState.loopAudioToVideo,
                                audioFadeEnabled = trimStudioState.audioFadeEnabled,
                                onOpenMusicPicker = {
                                    if (isPlaying) {
                                        safePause(mediaPlayer)
                                        safePause(audioPlayer)
                                        isPlaying = false
                                    }
                                    showMusicPicker = true
                                },
                                onRemoveAudioTrack = onRemoveAudioTrack,
                                onToggleMuteOriginal = onToggleMuteOriginal,
                                onSetVolumeBalance = onSetVolumeBalance,
                                onSetPlaybackSpeed = onSetPlaybackSpeed,
                                onSetAudioStartOffset = onSetAudioStartOffset,
                                onSetAudioTrimRange = onSetAudioTrimRange,
                                onToggleLoopAudio = onToggleLoopAudio,
                                onToggleAudioFade = onToggleAudioFade,
                                onFitAudioToVideo = onFitAudioToVideo
                            )
                            ActionControlsRow(
                                onResetTrim = handleReset,
                                onPrepareTrimmed = {
                                    if (isPlaying) {
                                        safePause(mediaPlayer)
                                        safePause(audioPlayer)
                                        isPlaying = false
                                    }
                                    onPrepareTrimmed()
                                }
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    StudioHeader(onClose = onClose)

                    InVideoPreviewFrame(
                        onSurfaceAvailable = { texture ->
                            activeSurface?.release()
                            val surface = Surface(texture)
                            activeSurface = surface
                            try {
                                mediaPlayer?.setSurface(surface)
                            } catch (_: Exception) {}
                        },
                        onSurfaceDestroyed = {
                            try {
                                mediaPlayer?.setSurface(null)
                            } catch (_: Exception) {}
                            activeSurface?.release()
                            activeSurface = null
                        },
                        isPlaying = isPlaying,
                        onTogglePlayPause = togglePlayPause,
                        reducedMotion = reducedMotion,
                        startMs = startMs,
                        endMs = endMs,
                        durationMs = durationMs,
                        onAdjustStart = handleAdjustStart,
                        onAdjustEnd = handleAdjustEnd,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 260.dp, max = 380.dp)
                    )

                    VideoMakerToolStrip(
                        selectedAudioUri = trimStudioState.selectedAudioUri,
                        selectedAudioTrackName = trimStudioState.selectedAudioTrackName,
                        isOriginalMuted = trimStudioState.isOriginalMuted,
                        volumeBalance = trimStudioState.volumeBalance,
                        speed = trimStudioState.speed,
                        videoDurationMs = (endMs - startMs).coerceAtLeast(1000L),
                        audioDurationMs = trimStudioState.audioDurationMs,
                        audioStartOffsetMs = trimStudioState.audioStartOffsetMs,
                        audioTrimStartMs = trimStudioState.audioTrimStartMs,
                        audioTrimEndMs = trimStudioState.audioTrimEndMs,
                        loopAudioToVideo = trimStudioState.loopAudioToVideo,
                        audioFadeEnabled = trimStudioState.audioFadeEnabled,
                        onOpenMusicPicker = {
                            if (isPlaying) {
                                safePause(mediaPlayer)
                                safePause(audioPlayer)
                                isPlaying = false
                            }
                            showMusicPicker = true
                        },
                        onRemoveAudioTrack = onRemoveAudioTrack,
                        onToggleMuteOriginal = onToggleMuteOriginal,
                        onSetVolumeBalance = onSetVolumeBalance,
                        onSetPlaybackSpeed = onSetPlaybackSpeed,
                        onSetAudioStartOffset = onSetAudioStartOffset,
                        onSetAudioTrimRange = onSetAudioTrimRange,
                        onToggleLoopAudio = onToggleLoopAudio,
                        onToggleAudioFade = onToggleAudioFade,
                        onFitAudioToVideo = onFitAudioToVideo
                    )

                    ActionControlsRow(
                        onResetTrim = handleReset,
                        onPrepareTrimmed = {
                            if (isPlaying) {
                                safePause(mediaPlayer)
                                safePause(audioPlayer)
                                isPlaying = false
                            }
                            onPrepareTrimmed()
                        }
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }

        if (showMusicPicker) {
            MusicPickerSheet(
                initialAudioUri = trimStudioState.selectedAudioUri,
                initialTrackName = trimStudioState.selectedAudioTrackName,
                initialAudioDurationMs = trimStudioState.audioDurationMs,
                initialTrimStartMs = trimStudioState.audioTrimStartMs,
                initialTrimEndMs = trimStudioState.audioTrimEndMs,
                onDismiss = { showMusicPicker = false },
                onOpenExtractMusic = {
                    showMusicPicker = false
                    showExtractMusic = true
                },
                onCommitAudio = { uri, trackName, audioDurMs, aTrimStart, aTrimEnd ->
                    showMusicPicker = false
                    onSelectAudioTrack(uri, trackName, audioDurMs, aTrimStart, aTrimEnd)
                }
            )
        }

        if (showExtractMusic) {
            ExtractMusicDialog(
                videoUri = videoUri,
                videoDurationMs = durationMs,
                onDismiss = { showExtractMusic = false },
                onExtracted = { extractedUri, trackName, extractedDurMs ->
                    showExtractMusic = false
                    onSelectAudioTrack(extractedUri, trackName, extractedDurMs, 0L, extractedDurMs)
                }
            )
        }
    }
}

@Composable
private fun StudioHeader(
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(R.string.video_trim_studio_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )

        IconButton(
            onClick = onClose,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.video_trim_close)
            )
        }
    }
}

@Composable
private fun InVideoPreviewFrame(
    onSurfaceAvailable: (SurfaceTexture) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    reducedMotion: Boolean,
    startMs: Long,
    endMs: Long,
    durationMs: Long,
    onAdjustStart: (Long) -> Unit,
    onAdjustEnd: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var showOverlayWhilePlaying by remember { mutableStateOf(false) }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            showOverlayWhilePlaying = true
            delay(900L)
            showOverlayWhilePlaying = false
        } else {
            showOverlayWhilePlaying = false
        }
    }

    val showCenterOverlay = !isPlaying || showOverlayWhilePlaying
    val tapLabel = if (isPlaying) "Pause preview" else "Play preview"

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black)
    ) {
        VideoPreviewSurface(
            onSurfaceAvailable = onSurfaceAvailable,
            onSurfaceDestroyed = onSurfaceDestroyed,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onTogglePlayPause)
                .semantics {
                    contentDescription = tapLabel
                },
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = showCenterOverlay,
                enter = fadeIn(animationSpec = tween(if (reducedMotion) 0 else 150)),
                exit = fadeOut(animationSpec = tween(if (reducedMotion) 0 else 250))
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    contentColor = Color.White,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }
        }
        InVideoTrimHeaderOverlay(
            startMs = startMs,
            endMs = endMs,
            durationMs = durationMs,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        InVideoTrimBottomOverlay(
            startMs = startMs,
            endMs = endMs,
            durationMs = durationMs,
            onAdjustStart = onAdjustStart,
            onAdjustEnd = onAdjustEnd,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun VideoPreviewSurface(
    onSurfaceAvailable: (SurfaceTexture) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { context ->
                TextureView(context).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            onSurfaceAvailable(surface)
                        }

                        override fun onSurfaceTextureSizeChanged(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {}

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            onSurfaceDestroyed()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun InVideoTrimHeaderOverlay(
    startMs: Long,
    endMs: Long,
    durationMs: Long,
    modifier: Modifier = Modifier
) {
    val selectedMs = (endMs - startMs).coerceAtLeast(0L)
    val startStr = VideoTrimPolicy.formatTimestamp(startMs)
    val endStr = VideoTrimPolicy.formatTimestamp(endMs)
    val selectedStr = VideoTrimPolicy.formatTimestamp(selectedMs)
    val selectedSpoken = VideoTrimPolicy.formatSpokenTimestamp(selectedMs)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.60f),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = "Selected duration: $selectedSpoken"
                    liveRegion = LiveRegionMode.Polite
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${stringResource(R.string.video_trim_label_start)}: $startStr",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.9f)
            )

            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Text(
                    text = selectedStr,
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Text(
                text = "${stringResource(R.string.video_trim_label_end)}: $endStr",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.9f)
            )
        }
    }
}

@Composable
private fun InVideoTrimBottomOverlay(
    startMs: Long,
    endMs: Long,
    durationMs: Long,
    onAdjustStart: (Long) -> Unit,
    onAdjustEnd: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.65f),
        contentColor = Color.White,
        shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)
    ) {
        InVideoTrimBar(
            startMs = startMs,
            endMs = endMs,
            durationMs = durationMs,
            onAdjustStart = onAdjustStart,
            onAdjustEnd = onAdjustEnd,
            modifier = Modifier.padding(vertical = 8.dp)
        )
    }
}

@Composable
private fun InVideoTrimBar(
    startMs: Long,
    endMs: Long,
    durationMs: Long,
    onAdjustStart: (Long) -> Unit,
    onAdjustEnd: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    var isStartDragging by remember { mutableStateOf(false) }
    var isEndDragging by remember { mutableStateOf(false) }
    val isAnyDragging = isStartDragging || isEndDragging

    val startScale by animateFloatAsState(
        targetValue = if (isStartDragging) 1.35f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "startScale"
    )
    val startHaloScale by animateFloatAsState(
        targetValue = if (isStartDragging) 1.0f else 0.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "startHaloScale"
    )
    val startHaloAlpha by animateFloatAsState(
        targetValue = if (isStartDragging) 0.85f else 0.0f,
        animationSpec = tween(150),
        label = "startHaloAlpha"
    )

    val endScale by animateFloatAsState(
        targetValue = if (isEndDragging) 1.35f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "endScale"
    )
    val endHaloScale by animateFloatAsState(
        targetValue = if (isEndDragging) 1.0f else 0.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "endHaloScale"
    )
    val endHaloAlpha by animateFloatAsState(
        targetValue = if (isEndDragging) 0.85f else 0.0f,
        animationSpec = tween(150),
        label = "endHaloAlpha"
    )

    val activeTrackProgress by animateFloatAsState(
        targetValue = if (isAnyDragging) 1.0f else 0.0f,
        animationSpec = tween(200),
        label = "activeTrackProgress"
    )

    val startFraction = if (durationMs > 0) (startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val endFraction = if (durationMs > 0) (endMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 1f

    val startStr = VideoTrimPolicy.formatTimestamp(startMs)
    val endStr = VideoTrimPolicy.formatTimestamp(endMs)
    val startSpoken = VideoTrimPolicy.formatSpokenTimestamp(startMs)
    val endSpoken = VideoTrimPolicy.formatSpokenTimestamp(endMs)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val trackWidthPx = with(LocalDensity.current) { maxWidth.toPx() }

        // Track background
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.30f))
        )

        // Active trim selection highlight track (shifts to vibrant gradient when dragging)
        val activeStartOffset = maxWidth * startFraction
        val activeWidth = maxWidth * (endFraction - startFraction)
        Box(
            modifier = Modifier
                .offset(x = activeStartOffset)
                .width(activeWidth.coerceAtLeast(0.dp))
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(
                    if (activeTrackProgress > 0.01f) {
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF00897B),
                                Color(0xFF26C6DA),
                                Color(0xFFFFB300),
                                Color(0xFF7C4DFF),
                                Color(0xFF00897B)
                            )
                        )
                    } else {
                        SolidColor(MaterialTheme.colorScheme.primary)
                    }
                )
        )

        val startHandleOffset = (maxWidth * startFraction - 20.dp).coerceAtLeast(0.dp)
        val endHandleOffset = (maxWidth * endFraction - 20.dp).coerceIn(0.dp, maxWidth - 40.dp)

        val density = LocalDensity.current

        // Start Handle Touch Halo / Aura
        if (startHaloAlpha > 0.01f) {
            val auraRadius = with(density) { 36.dp.toPx() } * startHaloScale
            Box(
                modifier = Modifier
                    .offset(x = startHandleOffset - 16.dp, y = (-16).dp)
                    .size(72.dp)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF26C6DA).copy(alpha = 0.9f * startHaloAlpha),
                                Color(0xFF00897B).copy(alpha = 0.6f * startHaloAlpha),
                                Color(0xFF7C4DFF).copy(alpha = 0.3f * startHaloAlpha),
                                Color.Transparent
                            ),
                            radius = auraRadius
                        ),
                        shape = CircleShape
                    )
            )
        }

        // End Handle Touch Halo / Aura
        if (endHaloAlpha > 0.01f) {
            val auraRadius = with(density) { 36.dp.toPx() } * endHaloScale
            Box(
                modifier = Modifier
                    .offset(x = endHandleOffset - 16.dp, y = (-16).dp)
                    .size(72.dp)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF26C6DA).copy(alpha = 0.9f * endHaloAlpha),
                                Color(0xFF00897B).copy(alpha = 0.6f * endHaloAlpha),
                                Color(0xFF7C4DFF).copy(alpha = 0.3f * endHaloAlpha),
                                Color.Transparent
                            ),
                            radius = auraRadius
                        ),
                        shape = CircleShape
                    )
            )
        }

        // Start Handle
        var startDragPx by remember { mutableFloatStateOf(0f) }
        Surface(
            modifier = Modifier
                .offset(x = startHandleOffset)
                .size(40.dp)
                .graphicsLayer(scaleX = startScale, scaleY = startScale)
                .clip(CircleShape)
                .pointerInput(durationMs, trackWidthPx, isRtl) {
                    detectDragGestures(
                        onDragStart = {
                            isStartDragging = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            startDragPx = trackWidthPx * startFraction
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            startDragPx += dragAmount.x
                            val newMs = VideoTrimPolicy.mapPositionToMs(startDragPx, trackWidthPx, durationMs, isRtl)
                            onAdjustStart(newMs)
                        },
                        onDragEnd = { isStartDragging = false },
                        onDragCancel = { isStartDragging = false }
                    )
                }
                .semantics {
                    contentDescription = "Trim start time: $startSpoken"
                    stateDescription = startStr
                    customActions = listOf(
                        CustomAccessibilityAction("Increase start by 1 second") {
                            onAdjustStart(startMs + 1000L)
                            true
                        },
                        CustomAccessibilityAction("Decrease start by 1 second") {
                            onAdjustStart(startMs - 1000L)
                            true
                        },
                        CustomAccessibilityAction("Increase start by 0.1 second") {
                            onAdjustStart(startMs + 100L)
                            true
                        },
                        CustomAccessibilityAction("Decrease start by 0.1 second") {
                            onAdjustStart(startMs - 100L)
                            true
                        }
                    )
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            shadowElevation = 6.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onPrimary)
                )
            }
        }

        // End Handle
        var endDragPx by remember { mutableFloatStateOf(0f) }

        Surface(
            modifier = Modifier
                .offset(x = endHandleOffset)
                .size(40.dp)
                .graphicsLayer(scaleX = endScale, scaleY = endScale)
                .clip(CircleShape)
                .pointerInput(durationMs, trackWidthPx, isRtl) {
                    detectDragGestures(
                        onDragStart = {
                            isEndDragging = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            endDragPx = trackWidthPx * endFraction
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            endDragPx += dragAmount.x
                            val newMs = VideoTrimPolicy.mapPositionToMs(endDragPx, trackWidthPx, durationMs, isRtl)
                            onAdjustEnd(newMs)
                        },
                        onDragEnd = { isEndDragging = false },
                        onDragCancel = { isEndDragging = false }
                    )
                }
                .semantics {
                    contentDescription = "Trim end time: $endSpoken"
                    stateDescription = endStr
                    customActions = listOf(
                        CustomAccessibilityAction("Increase end by 1 second") {
                            onAdjustEnd(endMs + 1000L)
                            true
                        },
                        CustomAccessibilityAction("Decrease end by 1 second") {
                            onAdjustEnd(endMs - 1000L)
                            true
                        },
                        CustomAccessibilityAction("Increase end by 0.1 second") {
                            onAdjustEnd(endMs + 100L)
                            true
                        },
                        CustomAccessibilityAction("Decrease end by 0.1 second") {
                            onAdjustEnd(endMs - 100L)
                            true
                        }
                    )
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            shadowElevation = 6.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onPrimary)
                )
            }
        }
    }
}

@Composable
private fun VideoMakerToolStrip(
    selectedAudioUri: Uri?,
    selectedAudioTrackName: String?,
    isOriginalMuted: Boolean,
    volumeBalance: Float,
    speed: Float,
    videoDurationMs: Long,
    audioDurationMs: Long,
    audioStartOffsetMs: Long,
    audioTrimStartMs: Long,
    audioTrimEndMs: Long?,
    loopAudioToVideo: Boolean,
    audioFadeEnabled: Boolean,
    onOpenMusicPicker: () -> Unit,
    onRemoveAudioTrack: () -> Unit,
    onToggleMuteOriginal: (Boolean) -> Unit,
    onSetVolumeBalance: (Float) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSetAudioStartOffset: (Long) -> Unit,
    onSetAudioTrimRange: (Long, Long?) -> Unit,
    onToggleLoopAudio: (Boolean) -> Unit,
    onToggleAudioFade: (Boolean) -> Unit,
    onFitAudioToVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Add Audio Section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Audio",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (selectedAudioUri == null) {
                    OutlinedButton(
                        onClick = onOpenMusicPicker,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Audiotrack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Add Audio",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    Surface(
                        onClick = onOpenMusicPicker,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = selectedAudioTrackName ?: "Audio Track",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = onRemoveAudioTrack,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove audio track",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. Audio Mix Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isOriginalMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = if (isOriginalMuted) "Original audio muted" else "Original audio unmuted",
                        modifier = Modifier.size(18.dp),
                        tint = if (isOriginalMuted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Mute original",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Switch(
                    checked = isOriginalMuted,
                    onCheckedChange = onToggleMuteOriginal
                )
            }

            if (selectedAudioUri != null) {
                val balanceIcon = when {
                    volumeBalance <= 0.01f -> Icons.AutoMirrored.Rounded.VolumeOff
                    volumeBalance < 0.65f -> Icons.AutoMirrored.Rounded.VolumeDown
                    else -> Icons.AutoMirrored.Rounded.VolumeUp
                }
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Volume balance",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${(volumeBalance * 100).toInt()}% music",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = balanceIcon,
                            contentDescription = "Music volume level",
                            modifier = Modifier.size(18.dp),
                            tint = if (volumeBalance <= 0.01f) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                        Slider(
                            value = volumeBalance,
                            onValueChange = onSetVolumeBalance,
                            valueRange = 0f..1f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Audio Start Offset in Video
                val maxOffsetMs = (videoDurationMs - 500L).coerceAtLeast(1000L)
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Audio start offset",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = VideoTrimPolicy.formatTimestamp(audioStartOffsetMs.coerceIn(0L, maxOffsetMs)),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = audioStartOffsetMs.coerceIn(0L, maxOffsetMs).toFloat(),
                        onValueChange = { onSetAudioStartOffset(it.toLong()) },
                        valueRange = 0f..maxOffsetMs.toFloat(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Audio Trim Range (when audio duration is known)
                if (audioDurationMs > 500L) {
                    val effectiveEnd = (audioTrimEndMs ?: audioDurationMs).coerceIn(500L, audioDurationMs)
                    val effectiveStart = audioTrimStartMs.coerceIn(0L, (effectiveEnd - 500L).coerceAtLeast(0L))
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCut,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Audio trim",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${VideoTrimPolicy.formatTimestamp(effectiveStart)} – ${VideoTrimPolicy.formatTimestamp(effectiveEnd)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        RangeSlider(
                            value = effectiveStart.toFloat()..effectiveEnd.toFloat(),
                            onValueChange = { range ->
                                val newStart = range.start.toLong()
                                val newEnd = range.endInclusive.toLong().coerceAtLeast(newStart + 500L)
                                onSetAudioTrimRange(newStart, newEnd)
                            },
                            valueRange = 0f..audioDurationMs.toFloat(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Loop audio to video
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Repeat,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Loop audio to video",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Switch(
                        checked = loopAudioToVideo,
                        onCheckedChange = onToggleLoopAudio
                    )
                }

                // Fade in / out
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Audio fade in / out",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Switch(
                        checked = audioFadeEnabled,
                        onCheckedChange = onToggleAudioFade
                    )
                }

                // Fit to video
                OutlinedButton(
                    onClick = onFitAudioToVideo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Fit to video",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // 3. Playback / Export Speed Chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Speed",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val speedOptions = listOf(0.5f to "0.5x", 1.0f to "1x", 1.5f to "1.5x", 2.0f to "2x")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    speedOptions.forEach { (speedValue, label) ->
                        val isSelected = speed == speedValue
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSetPlaybackSpeed(speedValue) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            border = if (!isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionControlsRow(
    onResetTrim: () -> Unit,
    onPrepareTrimmed: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            onClick = onPrepareTrimmed,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                text = stringResource(R.string.video_trim_prepare_button),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        OutlinedButton(
            onClick = onResetTrim,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(
                imageVector = Icons.Default.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.video_trim_reset),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
