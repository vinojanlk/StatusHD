package com.techwin.statushd.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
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

    // 0–180 ms: plate fades in subtly
    val plateAlpha = if (isReducedMotion) {
        1f
    } else {
        0.35f + (0.65f * ((animTimeMs - 0f) / 180f).coerceIn(0f, 1f))
    }

    // 120–700 ms: signature letters reveal progressively from left to right
    val nameRevealProgress = if (isReducedMotion) {
        1f
    } else {
        ((animTimeMs - 120f) / 580f).coerceIn(0f, 1f)
    }

    // 250–750 ms: gradient underline grows from 0% to 100%
    val underlineProgress = if (isReducedMotion) {
        1f
    } else {
        ((animTimeMs - 250f) / 500f).coerceIn(0f, 1f)
    }

    // 650–1000 ms: technology chips fade and move upward by no more than 6 dp
    val chipsProgress = if (isReducedMotion) {
        1f
    } else {
        ((animTimeMs - 650f) / 350f).coerceIn(0f, 1f)
    }
    val chipsAlpha = chipsProgress
    val chipsOffsetY = (6.dp * (1f - chipsProgress))

    // 950–1250 ms: one small sparkle travels or appears near the final letter, fades out, stops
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = plateAlpha }
                .clip(RoundedCornerShape(18.dp))
                .background(
                    if (isDark) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                )
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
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
    Box(
        modifier = modifier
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
