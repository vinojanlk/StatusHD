package com.techwin.statushd.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

@Composable
fun FlowDeckArtwork(
    artworkType: FlowDeckArtworkType,
    itemCountHint: Int,
    reducedMotion: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val boxSize = if (compact) 88.dp else 104.dp
    val density = LocalDensity.current
    val driftPx = with(density) { FlowDeckMotion.ARTWORK_DRIFT_DP.roundToPx() }
    val duration = FlowDeckMotion.resolveDuration(FlowDeckMotion.STANDARD_MS, reducedMotion)

    Box(
        modifier = modifier
            .size(boxSize)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = artworkType,
            transitionSpec = {
                val enter = fadeIn(tween(duration)) + slideInVertically(
                    animationSpec = tween(duration, easing = FastOutSlowInEasing)
                ) { if (reducedMotion) 0 else driftPx }
                val exit = fadeOut(tween(FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion))) +
                    slideOutVertically(
                        animationSpec = tween(FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion))
                    ) { if (reducedMotion) 0 else -driftPx / 2 }
                (enter togetherWith exit).using(SizeTransform(clip = false))
            },
            label = "FlowDeckArtworkTransition"
        ) { type ->
            when (type) {
                FlowDeckArtworkType.VIDEO_FRAMES -> VideoFramesArtwork(compact = compact)
                FlowDeckArtworkType.PHOTO_FRAMES -> PhotoFramesArtwork(compact = compact)
                FlowDeckArtworkType.SAVED_DISCONNECTED -> SavedPortalArtwork(
                    connected = false,
                    expired = false,
                    itemCountHint = 0,
                    reducedMotion = reducedMotion,
                    compact = compact
                )
                FlowDeckArtworkType.SAVED_CONNECTED -> SavedPortalArtwork(
                    connected = true,
                    expired = false,
                    itemCountHint = itemCountHint,
                    reducedMotion = reducedMotion,
                    compact = compact
                )
                FlowDeckArtworkType.SAVED_EXPIRED -> SavedPortalArtwork(
                    connected = false,
                    expired = true,
                    itemCountHint = 0,
                    reducedMotion = reducedMotion,
                    compact = compact
                )
            }
        }
    }
}

@Composable
private fun VideoFramesArtwork(compact: Boolean) {
    val cardW = if (compact) 58.dp else 68.dp
    val cardH = if (compact) 74.dp else 88.dp

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Back part frames (stepped, <= 12dp offset, no full spin)
        Box(
            modifier = Modifier
                .offset(x = 12.dp, y = (-8).dp)
                .size(cardW, cardH)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.20f))
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
        )
        Box(
            modifier = Modifier
                .offset(x = (-8).dp, y = 6.dp)
                .size(cardW, cardH)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.34f))
                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
        )

        // Primary video frame
        Box(
            modifier = Modifier
                .size(cardW + 4.dp, cardH + 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White)
                .zIndex(1f),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(if (compact) 30.dp else 36.dp)
            )
        }

        // Resolution & part markers
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-4).dp, y = 4.dp)
                .zIndex(2f)
        ) {
            Text(
                text = "1080p",
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 4.dp, y = (-4).dp)
                .zIndex(2f)
        ) {
            Text(
                text = "30s",
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun PhotoFramesArtwork(compact: Boolean) {
    val frameSize = if (compact) 64.dp else 74.dp

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .offset(x = 12.dp, y = 8.dp)
                .size(frameSize)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.28f))
                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
        )

        Box(
            modifier = Modifier
                .size(frameSize + 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White)
                .border(2.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(14.dp))
                .zIndex(1f),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(7.dp)
                    .border(1.dp, Color(0xFFD5DCE6), RoundedCornerShape(8.dp))
            )
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(if (compact) 28.dp else 34.dp)
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = (-2).dp, y = (-2).dp)
                .zIndex(2f)
        ) {
            Text(
                text = "JPEG",
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 2.dp, y = 2.dp)
                .zIndex(2f)
        ) {
            Text(
                text = "90",
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun SavedPortalArtwork(
    connected: Boolean,
    expired: Boolean,
    itemCountHint: Int,
    reducedMotion: Boolean,
    compact: Boolean
) {
    // One-shot portal reveal when transitioning to connected (<= 850 ms)
    val revealProgress = remember(connected, expired) {
        Animatable(if (!connected || reducedMotion) 1f else 0f)
    }

    LaunchedEffect(connected, reducedMotion) {
        if (connected) {
            if (reducedMotion) {
                revealProgress.snapTo(1f)
            } else {
                revealProgress.snapTo(0f)
                revealProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = FlowDeckMotion.EMPHASIZED_MAX_MS,
                        easing = FastOutSlowInEasing
                    )
                )
            }
        }
    }

    val p = revealProgress.value
    val borderColor = when {
        expired -> Color(0xFFFFB4AB)
        connected -> Color.White.copy(alpha = 0.72f)
        else -> Color.White.copy(alpha = 0.55f)
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Dotted access boundary
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            val stroke = Stroke(
                width = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            )
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(2f, 2f),
                size = Size(size.width - 4f, size.height - 4f),
                cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                style = stroke
            )
        }

        // Small media tiles behind / emerging from boundary
        val tileDrift = if (connected) (1f - p) * 10f else 0f
        val tileAlpha = if (connected) 0.55f + 0.45f * p else if (expired) 0.4f else 0.75f

        Box(
            modifier = Modifier
                .offset(x = (-18).dp, y = 14.dp)
                .graphicsLayer {
                    translationY = tileDrift
                    alpha = tileAlpha
                }
                .size(if (compact) 24.dp else 28.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .border(1.5.dp, Color.White, RoundedCornerShape(7.dp))
                .zIndex(1f),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(14.dp)
            )
        }

        Box(
            modifier = Modifier
                .offset(x = 18.dp, y = 16.dp)
                .graphicsLayer {
                    translationY = tileDrift
                    alpha = tileAlpha
                }
                .size(if (compact) 24.dp else 28.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .border(1.5.dp, Color.White, RoundedCornerShape(7.dp))
                .zIndex(1f),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp)
            )
        }

        Icon(
            imageVector = if (connected) Icons.Default.FolderOpen else Icons.Default.Folder,
            contentDescription = null,
            tint = Color.White.copy(alpha = if (expired) 0.6f else 0.92f),
            modifier = Modifier
                .size(if (compact) 46.dp else 54.dp)
                .offset(y = (-6).dp)
        )

        // Lock / Open / Broken-link marker
        Surface(
            shape = CircleShape,
            color = when {
                expired -> MaterialTheme.colorScheme.errorContainer
                connected -> MaterialTheme.colorScheme.primaryContainer
                else -> Color.White
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-2).dp, y = 2.dp)
                .size(26.dp)
                .zIndex(2f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = when {
                        expired -> Icons.Default.LinkOff
                        connected -> Icons.Default.LockOpen
                        else -> Icons.Default.Lock
                    },
                    contentDescription = null,
                    tint = when {
                        expired -> MaterialTheme.colorScheme.onErrorContainer
                        connected -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> Color(0xFF121824)
                    },
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        if (connected && itemCountHint > 0) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = (-2).dp)
                    .zIndex(2f)
            ) {
                Text(
                    text = "$itemCountHint",
                    color = Color(0xFF121824),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun PhotoCompressionArtwork(
    isSaving: Boolean,
    isCanceling: Boolean,
    progressPercent: Int?,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 156.dp
) {
    val targetConvergence = when {
        isCanceling -> 0.1f
        isSaving -> 0.92f
        progressPercent != null -> (progressPercent.coerceIn(0, 100) / 100f)
        else -> 0.35f
    }

    val convergence by animateFloatAsState(
        targetValue = targetConvergence,
        animationSpec = tween(
            durationMillis = FlowDeckMotion.resolveDuration(FlowDeckMotion.STANDARD_MS, reducedMotion),
            easing = FastOutSlowInEasing
        ),
        label = "PhotoCompressionConvergence"
    )

    val subtlePulse = if (isSaving && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "PhotoSavingPulse")
        val alpha by transition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "PhotoSavingAlpha"
        )
        alpha
    } else {
        1f
    }

    val spreadOffset = (1f - convergence) * 26f
    val backAlpha = (1f - convergence * 0.72f).coerceIn(0.18f, 0.9f)

    Box(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        // Source layer card converging toward optimized output card
        Box(
            modifier = Modifier
                .offset(x = (-spreadOffset).dp, y = (-spreadOffset * 0.35f).dp)
                .graphicsLayer {
                    alpha = backAlpha
                    scaleX = 1f - convergence * 0.08f
                    scaleY = 1f - convergence * 0.08f
                }
                .size(84.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .border(1.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(30.dp)
            )
        }

        // Target JPEG output card
        Box(
            modifier = Modifier
                .offset(x = (spreadOffset * 0.65f).dp, y = (spreadOffset * 0.25f).dp)
                .graphicsLayer {
                    alpha = subtlePulse
                }
                .size(88.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(20.dp))
                .zIndex(1f),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isSaving) Icons.Default.Check else Icons.Default.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "JPEG",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}
