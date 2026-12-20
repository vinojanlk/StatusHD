package com.techwin.statushd.ui.video

import android.content.res.Configuration
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
    onResetTrim: () -> Unit,
    onPrepareTrimmed: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current

    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableStateOf(0L) }
    var surfaceTextureRef by remember { mutableStateOf<SurfaceTexture?>(null) }

    val trimRange = trimStudioState.trimRange ?: VideoTrimPolicy.createDefaultRange(durationMs)
    val startMs = trimRange?.startMs ?: 0L
    val endMs = trimRange?.endMs ?: durationMs.coerceAtLeast(1000L)

    // MediaPlayer setup
    DisposableEffect(videoUri) {
        val player = MediaPlayer()
        try {
            player.setDataSource(context, videoUri)
            player.setOnPreparedListener { mp ->
                isPrepared = true
                mp.seekTo(startMs.toInt())
                currentPosMs = startMs
                surfaceTextureRef?.let { texture ->
                    mp.setSurface(Surface(texture))
                }
            }
            player.setOnCompletionListener {
                isPlaying = false
                player.seekTo(startMs.toInt())
                currentPosMs = startMs
            }
            player.prepareAsync()
            mediaPlayer = player
        } catch (_: Exception) {
            isPrepared = false
        }

        onDispose {
            try {
                player.stop()
                player.release()
            } catch (_: Exception) {}
            mediaPlayer = null
            isPrepared = false
            isPlaying = false
        }
    }

    // Lifecycle observer to pause when Activity is in background
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                if (isPlaying) {
                    mediaPlayer?.pause()
                    isPlaying = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Playback loop
    LaunchedEffect(isPlaying, isPrepared, startMs, endMs) {
        if (isPlaying && isPrepared) {
            while (isActive) {
                val player = mediaPlayer ?: break
                if (!player.isPlaying) {
                    isPlaying = false
                    break
                }
                val pos = player.currentPosition.toLong()
                currentPosMs = pos
                if (pos >= endMs) {
                    player.pause()
                    player.seekTo(startMs.toInt())
                    currentPosMs = startMs
                    isPlaying = false
                    break
                }
                if (pos < startMs) {
                    player.seekTo(startMs.toInt())
                    currentPosMs = startMs
                }
                delay(50L)
            }
        }
    }

    val togglePlayPause = {
        val player = mediaPlayer
        if (player != null && isPrepared) {
            if (isPlaying) {
                player.pause()
                isPlaying = false
            } else {
                val pos = player.currentPosition.toLong()
                if (pos >= endMs || pos < startMs) {
                    player.seekTo(startMs.toInt())
                    currentPosMs = startMs
                }
                player.start()
                isPlaying = true
            }
        }
    }

    val handleAdjustStart: (Long) -> Unit = { newStart ->
        if (isPlaying) {
            mediaPlayer?.pause()
            isPlaying = false
        }
        onAdjustStart(newStart)
        mediaPlayer?.seekTo(newStart.toInt())
        currentPosMs = newStart
    }

    val handleAdjustEnd: (Long) -> Unit = { newEnd ->
        if (isPlaying) {
            mediaPlayer?.pause()
            isPlaying = false
        }
        onAdjustEnd(newEnd)
        mediaPlayer?.seekTo(newEnd.toInt())
        currentPosMs = newEnd
    }

    val handleReset: () -> Unit = {
        if (isPlaying) {
            mediaPlayer?.pause()
            isPlaying = false
        }
        onResetTrim()
        mediaPlayer?.seekTo(0)
        currentPosMs = 0L
    }

    val isTrimActive = startMs > 0L || endMs < durationMs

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
                                surfaceTextureRef = texture
                                mediaPlayer?.setSurface(Surface(texture))
                            },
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
                            ActionControlsRow(
                                isPlaying = isPlaying,
                                isTrimActive = isTrimActive,
                                onTogglePlayPause = togglePlayPause,
                                onResetTrim = handleReset,
                                onPrepareTrimmed = {
                                    if (isPlaying) {
                                        mediaPlayer?.pause()
                                        isPlaying = false
                                    }
                                    onPrepareTrimmed()
                                },
                                onClose = onClose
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
                            surfaceTextureRef = texture
                            mediaPlayer?.setSurface(Surface(texture))
                        },
                        startMs = startMs,
                        endMs = endMs,
                        durationMs = durationMs,
                        onAdjustStart = handleAdjustStart,
                        onAdjustEnd = handleAdjustEnd,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 280.dp, max = 400.dp)
                    )

                    ActionControlsRow(
                        isPlaying = isPlaying,
                        isTrimActive = isTrimActive,
                        onTogglePlayPause = togglePlayPause,
                        onResetTrim = handleReset,
                        onPrepareTrimmed = {
                            if (isPlaying) {
                                mediaPlayer?.pause()
                                isPlaying = false
                            }
                            onPrepareTrimmed()
                        },
                        onClose = onClose
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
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
    startMs: Long,
    endMs: Long,
    durationMs: Long,
    onAdjustStart: (Long) -> Unit,
    onAdjustEnd: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black)
    ) {
        VideoPreviewSurface(
            onSurfaceAvailable = onSurfaceAvailable,
            modifier = Modifier.fillMaxSize()
        )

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
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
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
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.9f)
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Text(
                    text = selectedStr,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Text(
                text = "${stringResource(R.string.video_trim_label_end)}: $endStr",
                style = MaterialTheme.typography.bodySmall,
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
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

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

        // Active trim selection highlight
        val activeStartOffset = maxWidth * startFraction
        val activeWidth = maxWidth * (endFraction - startFraction)
        Box(
            modifier = Modifier
                .offset(x = activeStartOffset)
                .width(activeWidth.coerceAtLeast(0.dp))
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.primary)
        )

        // Start Handle
        var startDragPx by remember { mutableFloatStateOf(0f) }

        val startHandleOffset = (maxWidth * startFraction - 20.dp).coerceAtLeast(0.dp)
        Surface(
            modifier = Modifier
                .offset(x = startHandleOffset)
                .size(40.dp)
                .clip(CircleShape)
                .pointerInput(durationMs, trackWidthPx, isRtl) {
                    detectDragGestures(
                        onDragStart = {
                            startDragPx = trackWidthPx * startFraction
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            startDragPx += dragAmount.x
                            val newMs = VideoTrimPolicy.mapPositionToMs(startDragPx, trackWidthPx, durationMs, isRtl)
                            onAdjustStart(newMs)
                        }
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

        val endHandleOffset = (maxWidth * endFraction - 20.dp).coerceIn(0.dp, maxWidth - 40.dp)
        Surface(
            modifier = Modifier
                .offset(x = endHandleOffset)
                .size(40.dp)
                .clip(CircleShape)
                .pointerInput(durationMs, trackWidthPx, isRtl) {
                    detectDragGestures(
                        onDragStart = {
                            endDragPx = trackWidthPx * endFraction
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            endDragPx += dragAmount.x
                            val newMs = VideoTrimPolicy.mapPositionToMs(endDragPx, trackWidthPx, durationMs, isRtl)
                            onAdjustEnd(newMs)
                        }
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
private fun ActionControlsRow(
    isPlaying: Boolean,
    isTrimActive: Boolean,
    onTogglePlayPause: () -> Unit,
    onResetTrim: () -> Unit,
    onPrepareTrimmed: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isTrimActive) {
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
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isPlaying) stringResource(R.string.video_trim_pause) else stringResource(R.string.video_trim_play),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            OutlinedButton(
                onClick = onResetTrim,
                modifier = Modifier
                    .weight(1f)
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
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        OutlinedButton(
            onClick = onClose,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(
                text = stringResource(R.string.video_trim_close),
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}
