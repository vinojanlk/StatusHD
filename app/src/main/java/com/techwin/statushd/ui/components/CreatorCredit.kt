package com.techwin.statushd.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.techwin.statushd.ui.theme.AccentBlue
import com.techwin.statushd.ui.theme.AccentBlueLight
import com.techwin.statushd.ui.theme.PrimaryGreen
import com.techwin.statushd.ui.theme.PrimaryGreenLight

@Composable
fun isSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f,
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }
}

@Composable
fun VinojanSignaturePlate(
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean = isSystemReducedMotion(),
    onAnimationStart: (() -> Unit)? = null,
) {
    val isDark = isSystemInDarkTheme()
    val gradientBrush = remember(isDark) {
        Brush.linearGradient(
            colors = if (isDark) {
                listOf(PrimaryGreen, AccentBlue)
            } else {
                listOf(PrimaryGreenLight, AccentBlueLight)
            },
        )
    }

    val infiniteTransition = rememberInfiniteTransition(label = "creatorSweep")
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepAngle"
    )

    val activeBorderBrush = remember(sweepAngle) {
        Brush.sweepGradient(
            colors = listOf(
                Color(0xFF00897B),
                Color(0xFF26C6DA),
                Color(0xFFFFB300),
                Color(0xFF7C4DFF),
                Color(0xFF00897B)
            )
        )
    }

    val animTime = remember { Animatable(if (isReducedMotion) 1250f else 0f) }

    LaunchedEffect(Unit) {
        onAnimationStart?.invoke()
        if (isReducedMotion) {
            animTime.snapTo(1250f)
        } else {
            animTime.snapTo(0f)
            animTime.animateTo(
                targetValue = 1250f,
                animationSpec = tween(durationMillis = 1250, easing = LinearEasing),
            )
        }
    }

    val animTimeMs = animTime.value

    val plateAlpha = if (isReducedMotion) {
        1f
    } else {
        0.35f + (0.65f * ((animTimeMs - 0f) / 180f).coerceIn(0f, 1f))
    }

    val nameRevealProgress = if (isReducedMotion) {
        1f
    } else {
        ((animTimeMs - 120f) / 580f).coerceIn(0f, 1f)
    }

    val underlineProgress = if (isReducedMotion) {
        1f
    } else {
        ((animTimeMs - 250f) / 500f).coerceIn(0f, 1f)
    }

    val chipsProgress = if (isReducedMotion) {
        1f
    } else {
        ((animTimeMs - 650f) / 350f).coerceIn(0f, 1f)
    }
    val chipsAlpha = chipsProgress
    val chipsOffsetY = (6.dp * (1f - chipsProgress))

    val isSparkleActive = !isReducedMotion && (animTimeMs >= 950f) && (animTimeMs <= 1250f)
    val sparkleProgress = if (isSparkleActive) {
        ((animTimeMs - 950f) / 300f).coerceIn(0f, 1f)
    } else {
        0f
    }
    val sparkleAlpha = if (isSparkleActive) {
        if (sparkleProgress < 0.4f) {
            sparkleProgress / 0.4f
        } else {
            (1f - sparkleProgress) / 0.6f
        }
    } else {
        0f
    }
    val sparkleScale = if (isSparkleActive) {
        0.5f + (0.5f * (1f - kotlin.math.abs(sparkleProgress - 0.4f) / 0.6f).coerceIn(0f, 1f))
    } else {
        0f
    }

    // Interactive 3D Tilt state
    var tiltRotX by remember { mutableFloatStateOf(0f) }
    var tiltRotY by remember { mutableFloatStateOf(0f) }
    var touchPos by remember { mutableStateOf<Offset?>(null) }

    val rotXAnim by animateFloatAsState(
        targetValue = if (isReducedMotion) 0f else tiltRotX,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "rotXAnim"
    )
    val rotYAnim by animateFloatAsState(
        targetValue = if (isReducedMotion) 0f else tiltRotY,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "rotYAnim"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )

        val tiltModifier = if (isReducedMotion) {
            Modifier
        } else {
            Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val cardSize = this.size
                    if (cardSize.width > 0 && cardSize.height > 0) {
                        val normX = ((down.position.x / cardSize.width.toFloat()) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                        val normY = ((down.position.y / cardSize.height.toFloat()) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                        tiltRotX = -normY * 4.5f
                        tiltRotY = normX * 4.5f
                        touchPos = down.position
                    }
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.firstOrNull { it.pressed }
                        if (pressed != null && cardSize.width > 0 && cardSize.height > 0) {
                            val normX = ((pressed.position.x / cardSize.width.toFloat()) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                            val normY = ((pressed.position.y / cardSize.height.toFloat()) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                            tiltRotX = -normY * 4.5f
                            tiltRotY = normX * 4.5f
                            touchPos = pressed.position
                        }
                    } while (event.changes.any { it.pressed })
                    tiltRotX = 0f
                    tiltRotY = 0f
                    touchPos = null
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = plateAlpha
                    rotationX = rotXAnim
                    rotationY = rotYAnim
                    cameraDistance = 16f * density
                }
                .then(tiltModifier)
                .clip(RoundedCornerShape(18.dp))
                .drawBehind {
                    // Ambient under-glow behind creator card
                    val glowBrush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF00897B).copy(alpha = if (isDark) 0.18f else 0.12f),
                            Color(0xFF26C6DA).copy(alpha = if (isDark) 0.12f else 0.08f),
                            Color(0xFF7C4DFF).copy(alpha = if (isDark) 0.08f else 0.04f),
                            Color.Transparent
                        ),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = size.width * 0.7f
                    )
                    drawRoundRect(
                        brush = glowBrush,
                        topLeft = Offset(-12.dp.toPx(), -12.dp.toPx()),
                        size = Size(size.width + 24.dp.toPx(), size.height + 24.dp.toPx()),
                        cornerRadius = CornerRadius(22.dp.toPx())
                    )

                    // Moving specular light highlight on touch
                    touchPos?.let { pos ->
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.22f),
                                    Color.White.copy(alpha = 0.05f),
                                    Color.Transparent
                                ),
                                center = pos,
                                radius = 120.dp.toPx()
                            ),
                            radius = 120.dp.toPx(),
                            center = pos
                        )
                    }
                }
                .background(
                    if (isDark) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                )
                .border(
                    width = 1.dp,
                    brush = activeBorderBrush,
                    shape = RoundedCornerShape(18.dp),
                )
                .semantics(mergeDescendants = true) {
                    contentDescription =
                        "Designed and built by Vinojan. Android, Kotlin, and Jetpack Compose. Independent student project."
                }
                .padding(horizontal = 20.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Overline
                Text(
                    text = "DESIGNED & BUILT BY",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 0.1.em,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Signature & Underline
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "VINOJAN",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.18.em,
                                brush = gradientBrush,
                            ),
                            modifier = Modifier.drawWithContent {
                                if (nameRevealProgress >= 1f) {
                                    drawContent()
                                } else if (nameRevealProgress > 0f) {
                                    clipRect(right = size.width * nameRevealProgress) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                            },
                        )

                        if (sparkleAlpha > 0f) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(
                                        x = 12.dp + (3.dp * sparkleProgress),
                                        y = (-4).dp - (2.dp * sparkleProgress),
                                    )
                                    .size(14.dp)
                                    .graphicsLayer {
                                        alpha = sparkleAlpha.coerceIn(0f, 1f)
                                        scaleX = sparkleScale.coerceIn(0f, 1.2f)
                                        scaleY = sparkleScale.coerceIn(0f, 1.2f)
                                    },
                                tint = if (isDark) AccentBlue else AccentBlueLight,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Canvas(
                        modifier = Modifier
                            .width(110.dp)
                            .height(2.dp),
                    ) {
                        if (underlineProgress > 0f) {
                            drawLine(
                                brush = gradientBrush,
                                start = Offset(0f, size.height / 2f),
                                end = Offset(size.width * underlineProgress.coerceIn(0f, 1f), size.height / 2f),
                                strokeWidth = size.height,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Technology chips
                Row(
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = chipsAlpha
                            translationY = chipsOffsetY.toPx()
                        },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TechnologyChip(text = "Android", isDark = isDark)
                    TechnologyChip(text = "Kotlin", isDark = isDark)
                    TechnologyChip(text = "Jetpack Compose", isDark = isDark)
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Supporting text
                Text(
                    text = "Independent student project",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDark) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun TechnologyChip(
    text: String,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "chipScale"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    do {
                        val event = awaitPointerEvent()
                    } while (event.changes.any { it.pressed })
                    isPressed = false
                }
            }
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (isDark) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                },
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
fun CreatorCredit(
    modifier: Modifier = Modifier,
) {
    VinojanSignaturePlate(modifier = modifier)
}
