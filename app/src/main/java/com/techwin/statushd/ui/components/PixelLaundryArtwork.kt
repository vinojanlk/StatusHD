package com.techwin.statushd.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class PixelLaundryPhase {
    APPROACHING,
    TUMBLING,
    EXITING,
    SETTLED
}

data class PixelLaundrySceneState(
    val clampedProgressPercent: Int,
    val progressFraction: Float,
    val progressSweepDegrees: Float,
    val phase: PixelLaundryPhase,
    val indicatorWakeFraction: Float,
    val sourceCardAlpha: Float,
    val sourceCardScale: Float,
    val sourceCardTiltDegrees: Float,
    val sourceCardCenterXRatio: Float,
    val sourceCardCenterYRatio: Float,
    val sourceCardOutsideMachine: Boolean,
    val sourceCardInsideDrum: Boolean,
    val trailingSockAlpha: Float,
    val trailingSockCenterXRatio: Float,
    val trailingSockTiltDegrees: Float,
    val tumbleIntensity: Float,
    val drumBaseAngleDegrees: Float,
    val drumPixelsAlpha: Float,
    val scanIntensity: Float,
    val slotOpenFraction: Float,
    val outputCardsVisible: Boolean,
    val outputCardCount: Int,
    val outputCardsProgress: Float,
    val outputCardTiltDegrees: Float,
    val outputCardsSettled: Boolean,
    val machineBounceOffsetRatio: Float,
    val sparkleScale: Float
)

private enum class PixelColorRole {
    PRIMARY,
    SECONDARY,
    TERTIARY,
    PRIMARY_CONTAINER,
    SECONDARY_CONTAINER
}

private data class StaticPixelSpec(
    val baseAngleDegrees: Float,
    val radiusRatio: Float,
    val sizeRatio: Float,
    val colorRole: PixelColorRole,
    val phaseOffsetRadians: Float
)

private val STATIC_PIXEL_SPECS = listOf(
    StaticPixelSpec(20f, 0.48f, 0.17f, PixelColorRole.PRIMARY, 0.0f),
    StaticPixelSpec(85f, 0.56f, 0.14f, PixelColorRole.SECONDARY, 1.1f),
    StaticPixelSpec(145f, 0.42f, 0.16f, PixelColorRole.TERTIARY, 2.2f),
    StaticPixelSpec(210f, 0.58f, 0.13f, PixelColorRole.PRIMARY_CONTAINER, 3.3f),
    StaticPixelSpec(275f, 0.46f, 0.15f, PixelColorRole.SECONDARY, 4.4f),
    StaticPixelSpec(330f, 0.52f, 0.12f, PixelColorRole.PRIMARY, 5.5f)
)

private const val MACHINE_CENTER_X_RATIO = 0.45f
private const val MACHINE_LEFT_RATIO = 0.19f
private const val MACHINE_TOP_RATIO = 0.22f
private const val MACHINE_WIDTH_RATIO = 0.52f
private const val MACHINE_HEIGHT_RATIO = 0.58f
private const val DRUM_CENTER_X_RATIO = MACHINE_CENTER_X_RATIO
private const val DRUM_CENTER_Y_RATIO = MACHINE_TOP_RATIO + MACHINE_HEIGHT_RATIO * 0.56f
private const val DRUM_RADIUS_RATIO = 0.155f
private const val ORBIT_RADIUS_RATIO = 0.212f
private const val SOURCE_START_X_RATIO = 0.10f
private const val SOURCE_START_Y_RATIO = 0.49f

object PixelLaundryPolicy {

    fun clampProgressPercent(progress: Int): Int = progress.coerceIn(0, 100)

    fun normalizeOutputCardCount(expectedPartCount: Int): Int {
        return if (expectedPartCount > 0) {
            expectedPartCount.coerceAtMost(3)
        } else {
            1
        }
    }

    fun calculateSceneState(
        progressPercent: Int,
        expectedPartCount: Int = 1
    ): PixelLaundrySceneState {
        val clamped = clampProgressPercent(progressPercent)
        return calculateSceneStateForFraction(
            fraction = clamped / 100f,
            clampedPercent = clamped,
            expectedPartCount = expectedPartCount
        )
    }

    internal fun calculateSceneStateForFraction(
        fraction: Float,
        clampedPercent: Int = (fraction.coerceIn(0f, 1f) * 100f).toInt(),
        expectedPartCount: Int = 1
    ): PixelLaundrySceneState {
        val f = fraction.coerceIn(0f, 1f)
        val sweep = f * 360f
        val outputCount = normalizeOutputCardCount(expectedPartCount)

        val phase = when {
            f < 0.20f -> PixelLaundryPhase.APPROACHING
            f < 0.75f -> PixelLaundryPhase.TUMBLING
            f < 0.95f -> PixelLaundryPhase.EXITING
            else -> PixelLaundryPhase.SETTLED
        }

        // Indicator light wakes up across 0.00..0.20
        val indicatorWake = 0.25f + 0.75f * (f / 0.20f).coerceIn(0f, 1f)

        // Source card approaches across 0.00..0.20, then dissolves inside drum by 0.28
        val approachT = easeInOut((f / 0.20f).coerceIn(0f, 1f))
        val dissolveT = ((f - 0.20f) / 0.08f).coerceIn(0f, 1f)
        val sourceAlpha = (1f - dissolveT).coerceIn(0f, 1f)
        val sourceScale = if (f <= 0.20f) {
            1f - 0.22f * approachT
        } else {
            0.78f - 0.30f * dissolveT
        }
        val sourceX = SOURCE_START_X_RATIO + (DRUM_CENTER_X_RATIO - SOURCE_START_X_RATIO) * approachT
        val sourceY = SOURCE_START_Y_RATIO + (DRUM_CENTER_Y_RATIO - SOURCE_START_Y_RATIO) * approachT
        val sourceTilt = -14f * (1f - approachT)

        // Pixel sock enters late, trailing behind the source card in 0.00..0.22
        val sockApproachT = easeInOut(((f - 0.04f) / 0.18f).coerceIn(0f, 1f))
        val trailingSockX = 0.055f + (DRUM_CENTER_X_RATIO - 0.055f) * sockApproachT
        val trailingSockTilt = -22f * (1f - sockApproachT)
        val trailingSockAlpha = if (f < 0.22f) 0.95f else 0f

        // Drum activity: mostly still (0..0.20), active (0.20..0.75), slowing (0.75..0.95), stopped (0.95..1.00)
        val tumbleIntensity = when {
            f < 0.20f -> (f / 0.20f).coerceIn(0f, 1f) * 0.12f
            f < 0.75f -> 1f
            f < 0.95f -> 1f - ((f - 0.75f) / 0.20f).coerceIn(0f, 1f)
            else -> 0f
        }
        val drumBaseAngle = if (f <= 0.20f) {
            0f
        } else {
            val activeT = ((f - 0.20f) / 0.75f).coerceIn(0f, 1f)
            activeT * 540f
        }
        val drumPixelsAlpha = when {
            f < 0.14f -> 0.45f
            f < 0.24f -> 0.45f + 0.55f * ((f - 0.14f) / 0.10f).coerceIn(0f, 1f)
            f < 0.95f -> 1f
            else -> 0.85f
        }

        // Scan highlight sweeps over drum in 0.20..0.75, fades out by 0.85
        val scanIntensity = when {
            f < 0.20f -> 0f
            f < 0.75f -> 1f
            f < 0.85f -> 1f - ((f - 0.75f) / 0.10f).coerceIn(0f, 1f)
            else -> 0f
        }

        // Output slot opens at 0.75..0.82, stays open, eases to rest at 0.96..1.00
        val slotOpenFraction = when {
            f < 0.75f -> 0f
            f < 0.82f -> easeInOut((f - 0.75f) / 0.07f)
            f < 0.96f -> 1f
            else -> 1f - 0.65f * ((f - 0.96f) / 0.04f).coerceIn(0f, 1f)
        }

        // Output cards emerge from 0.75..0.95 and settle in 0.95..1.00
        val outputVisible = f >= 0.75f
        val outputProgress = ((f - 0.75f) / 0.20f).coerceIn(0f, 1f)
        val outputTilt = if (f < 0.75f || f >= 0.95f) {
            0f
        } else {
            // Exits at a slight angle, then straightens cleanly
            val exitCurve = sin(outputProgress * PI).toFloat()
            11f * exitCurve
        }
        val outputSettled = f >= 0.95f

        // Machine satisfied bounce near completion (0.95..1.00)
        val machineBounce = if (f in 0.95f..0.995f) {
            val bounceT = ((f - 0.95f) / 0.045f).coerceIn(0f, 1f)
            -0.022f * sin(bounceT * PI).toFloat()
        } else {
            0f
        }

        // Restrained sparkle appears after cards settle (0.96..1.00)
        val sparkleScale = ((f - 0.96f) / 0.04f).coerceIn(0f, 1f)

        return PixelLaundrySceneState(
            clampedProgressPercent = clampedPercent,
            progressFraction = f,
            progressSweepDegrees = sweep,
            phase = phase,
            indicatorWakeFraction = indicatorWake,
            sourceCardAlpha = sourceAlpha,
            sourceCardScale = sourceScale,
            sourceCardTiltDegrees = sourceTilt,
            sourceCardCenterXRatio = sourceX,
            sourceCardCenterYRatio = sourceY,
            sourceCardOutsideMachine = sourceX < MACHINE_LEFT_RATIO,
            sourceCardInsideDrum = f >= 0.20f && sourceAlpha > 0f,
            trailingSockAlpha = trailingSockAlpha,
            trailingSockCenterXRatio = trailingSockX,
            trailingSockTiltDegrees = trailingSockTilt,
            tumbleIntensity = tumbleIntensity,
            drumBaseAngleDegrees = drumBaseAngle,
            drumPixelsAlpha = drumPixelsAlpha,
            scanIntensity = scanIntensity,
            slotOpenFraction = slotOpenFraction,
            outputCardsVisible = outputVisible,
            outputCardCount = outputCount,
            outputCardsProgress = outputProgress,
            outputCardTiltDegrees = outputTilt,
            outputCardsSettled = outputSettled,
            machineBounceOffsetRatio = machineBounce,
            sparkleScale = sparkleScale
        )
    }

    private fun easeInOut(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }
}

@Composable
fun PixelLaundryArtwork(
    progressPercent: Int,
    expectedPartCount: Int,
    modifier: Modifier = Modifier,
    artworkSize: Dp = 248.dp
) {
    val clampedPercent = PixelLaundryPolicy.clampProgressPercent(progressPercent)
    val clampedFraction = clampedPercent / 100f

    val animatedFraction by animateFloatAsState(
        targetValue = clampedFraction,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "PixelLaundryProgressFraction"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "PixelLaundryAmbientMotion")
    val ambientLoop by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "PixelLaundryAmbientLoop"
    )

    // Colors derived purely from semantic Material 3 ColorScheme (single Light/Dark tree)
    val colorScheme = MaterialTheme.colorScheme
    val machineBodyColor = colorScheme.surfaceContainerHigh
    val machineHeaderColor = colorScheme.primaryContainer.copy(alpha = 0.72f)
    val drumInteriorColor = colorScheme.surfaceContainerLow
    val drumSheenColor = colorScheme.primaryContainer.copy(alpha = 0.28f)
    val edgeColor = colorScheme.outlineVariant
    val trackColor = colorScheme.outlineVariant.copy(alpha = 0.75f)
    val primaryColor = colorScheme.primary
    val secondaryColor = colorScheme.secondary
    val tertiaryColor = colorScheme.tertiary
    val primaryContainerColor = colorScheme.primaryContainer
    val secondaryContainerColor = colorScheme.secondaryContainer
    val cardSurfaceColor = colorScheme.surfaceContainerLow
    val onPrimaryColor = colorScheme.onPrimary

    // Pre-allocated reusable Paths (zero allocations inside DrawScope)
    val drumClipPath = remember { Path() }
    val playTrianglePath = remember { Path() }
    val sparklePath = remember { Path() }

    Box(
        modifier = modifier
            .size(artworkSize)
            .semantics(mergeDescendants = true) {
                contentDescription = "Video preparation"
                stateDescription = "$clampedPercent percent complete"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = clampedFraction,
                    range = 0f..1f
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = size.minDimension
            if (s <= 0f) return@Canvas

            val scene = PixelLaundryPolicy.calculateSceneStateForFraction(
                fraction = animatedFraction,
                clampedPercent = clampedPercent,
                expectedPartCount = expectedPartCount
            )

            val bounceY = scene.machineBounceOffsetRatio * s
            val machineLeft = MACHINE_LEFT_RATIO * s
            val machineTop = MACHINE_TOP_RATIO * s + bounceY
            val machineW = MACHINE_WIDTH_RATIO * s
            val machineH = MACHINE_HEIGHT_RATIO * s
            val machineRight = machineLeft + machineW
            val drumCx = DRUM_CENTER_X_RATIO * s
            val drumCy = DRUM_CENTER_Y_RATIO * s + bounceY
            val drumR = DRUM_RADIUS_RATIO * s
            val orbitR = ORBIT_RADIUS_RATIO * s
            val strokePx = 1.5.dp.toPx()

            // 1. Machine Body
            val machineCorner = CornerRadius(s * 0.08f, s * 0.08f)
            drawRoundRect(
                color = machineBodyColor,
                topLeft = Offset(machineLeft, machineTop),
                size = Size(machineW, machineH),
                cornerRadius = machineCorner
            )
            drawRoundRect(
                color = edgeColor,
                topLeft = Offset(machineLeft, machineTop),
                size = Size(machineW, machineH),
                cornerRadius = machineCorner,
                style = Stroke(width = strokePx)
            )

            // Subtle upper chassis band (no dials, numbers, or brands)
            val headerMargin = s * 0.042f
            drawRoundRect(
                color = machineHeaderColor,
                topLeft = Offset(machineLeft + headerMargin, machineTop + s * 0.032f),
                size = Size(machineW - headerMargin * 2f, s * 0.056f),
                cornerRadius = CornerRadius(s * 0.025f, s * 0.025f)
            )

            // 2. Indicator Light (wakes up during 0.00..0.20)
            val indicatorColor = lerp(edgeColor, primaryColor, scene.indicatorWakeFraction)
            val indicatorCenter = Offset(machineLeft + s * 0.082f, machineTop + s * 0.06f)
            drawCircle(
                color = indicatorColor,
                radius = s * 0.015f,
                center = indicatorCenter
            )

            // 3. Real Progress Orbit around Drum
            val orbitStrokeWidth = s * 0.024f
            val orbitTopLeft = Offset(drumCx - orbitR, drumCy - orbitR)
            val orbitSize = Size(orbitR * 2f, orbitR * 2f)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = orbitTopLeft,
                size = orbitSize,
                style = Stroke(width = orbitStrokeWidth)
            )
            if (scene.progressSweepDegrees > 0f) {
                drawArc(
                    color = primaryColor,
                    startAngle = -90f,
                    sweepAngle = scene.progressSweepDegrees,
                    useCenter = false,
                    topLeft = orbitTopLeft,
                    size = orbitSize,
                    style = Stroke(width = orbitStrokeWidth, cap = StrokeCap.Round)
                )
            }

            // 4. Drum Window Bezel & Interior
            drawCircle(
                color = drumInteriorColor,
                radius = drumR,
                center = Offset(drumCx, drumCy)
            )
            drawCircle(
                color = drumSheenColor,
                radius = drumR * 0.92f,
                center = Offset(drumCx, drumCy)
            )
            drawCircle(
                color = edgeColor,
                radius = drumR,
                center = Offset(drumCx, drumCy),
                style = Stroke(width = strokePx)
            )

            // 5. Clipped Drum Contents (Pixels, Pixel Sock, Scan Highlight, Entering Source Card)
            drumClipPath.reset()
            drumClipPath.addOval(
                Rect(
                    left = drumCx - drumR,
                    top = drumCy - drumR,
                    right = drumCx + drumR,
                    bottom = drumCy + drumR
                )
            )

            val ambientAngle = ambientLoop * 360f * scene.tumbleIntensity
            val totalDrumAngle = scene.drumBaseAngleDegrees + ambientAngle

            clipPath(drumClipPath) {
                // Entering source card inside drum (>= 0.16)
                if (scene.sourceCardAlpha > 0f && scene.progressFraction >= 0.14f) {
                    drawVideoCard(
                        center = Offset(
                            scene.sourceCardCenterXRatio * s,
                            scene.sourceCardCenterYRatio * s + bounceY
                        ),
                        width = s * 0.14f * scene.sourceCardScale,
                        height = s * 0.18f * scene.sourceCardScale,
                        tiltDegrees = scene.sourceCardTiltDegrees,
                        fillColor = cardSurfaceColor.copy(alpha = scene.sourceCardAlpha),
                        borderColor = primaryColor.copy(alpha = scene.sourceCardAlpha),
                        symbolColor = primaryColor.copy(alpha = scene.sourceCardAlpha),
                        strokePx = strokePx,
                        playPath = playTrianglePath
                    )
                }

                // Pixel Laundry Squares
                for (i in STATIC_PIXEL_SPECS.indices) {
                    val spec = STATIC_PIXEL_SPECS[i]
                    val angleRad = Math.toRadians((spec.baseAngleDegrees + totalDrumAngle).toDouble())
                    val wobble = sin(ambientLoop * 2.0 * PI + spec.phaseOffsetRadians).toFloat() *
                        0.10f * scene.tumbleIntensity
                    val radius = drumR * (spec.radiusRatio + wobble)
                    val px = drumCx + cos(angleRad).toFloat() * radius
                    val py = drumCy + sin(angleRad).toFloat() * radius
                    val pixelSize = drumR * spec.sizeRatio
                    val pixelColor = when (spec.colorRole) {
                        PixelColorRole.PRIMARY -> primaryColor
                        PixelColorRole.SECONDARY -> secondaryColor
                        PixelColorRole.TERTIARY -> tertiaryColor
                        PixelColorRole.PRIMARY_CONTAINER -> primaryContainerColor
                        PixelColorRole.SECONDARY_CONTAINER -> secondaryContainerColor
                    }.copy(alpha = scene.drumPixelsAlpha)

                    rotate(
                        degrees = (spec.baseAngleDegrees + totalDrumAngle * 0.7f),
                        pivot = Offset(px, py)
                    ) {
                        drawRoundRect(
                            color = pixelColor,
                            topLeft = Offset(px - pixelSize / 2f, py - pixelSize / 2f),
                            size = Size(pixelSize, pixelSize),
                            cornerRadius = CornerRadius(pixelSize * 0.28f, pixelSize * 0.28f)
                        )
                    }
                }

                // Pixel Sock inside drum (joins from 0.18 onward, briefly sticks to drum edge)
                if (scene.progressFraction >= 0.18f) {
                    val rawSockAngle = (totalDrumAngle + 120f) % 360f
                    // Stick dwell around upper-right rim (295°..355°)
                    val distToRimZone = ((rawSockAngle - 325f + 540f) % 360f) - 180f
                    val stickFactor = if (scene.tumbleIntensity > 0.2f) {
                        val normalized = (1f - (kotlin.math.abs(distToRimZone) / 42f)).coerceIn(0f, 1f)
                        normalized * normalized * scene.tumbleIntensity
                    } else {
                        0f
                    }
                    val effectiveSockAngle = rawSockAngle - distToRimZone * 0.42f * stickFactor
                    val sockRad = Math.toRadians(effectiveSockAngle.toDouble())
                    val sockRadius = drumR * (0.48f + 0.27f * stickFactor)
                    val sx = drumCx + cos(sockRad).toFloat() * sockRadius
                    val sy = drumCy + sin(sockRad).toFloat() * sockRadius
                    val sockScale = drumR * 0.28f

                    drawPixelSock(
                        center = Offset(sx, sy),
                        unitSize = sockScale,
                        tiltDegrees = effectiveSockAngle + 35f,
                        bodyColor = tertiaryColor.copy(alpha = scene.drumPixelsAlpha),
                        cuffColor = secondaryColor.copy(alpha = scene.drumPixelsAlpha)
                    )
                }

                // Scan Highlight passing across drum (0.20..0.75)
                if (scene.scanIntensity > 0f) {
                    val scanProgress = if (scene.tumbleIntensity > 0f) ambientLoop else 0.45f
                    val scanX = (drumCx - drumR * 1.4f) + (drumR * 2.8f) * scanProgress
                    val bandW = drumR * 0.34f
                    rotate(degrees = 18f, pivot = Offset(drumCx, drumCy)) {
                        drawRect(
                            color = primaryColor.copy(alpha = 0.14f * scene.scanIntensity),
                            topLeft = Offset(scanX - bandW / 2f, drumCy - drumR * 1.3f),
                            size = Size(bandW, drumR * 2.6f)
                        )
                    }
                }
            }

            // 6. Approaching Source Card & Late Trailing Sock outside drum (0.00..0.22)
            if (scene.trailingSockAlpha > 0f && scene.progressFraction < 0.22f) {
                drawPixelSock(
                    center = Offset(
                        scene.trailingSockCenterXRatio * s,
                        (SOURCE_START_Y_RATIO + 0.045f) * s + bounceY
                    ),
                    unitSize = s * 0.036f,
                    tiltDegrees = scene.trailingSockTiltDegrees,
                    bodyColor = tertiaryColor.copy(alpha = scene.trailingSockAlpha),
                    cuffColor = secondaryColor.copy(alpha = scene.trailingSockAlpha)
                )
            }

            if (scene.sourceCardAlpha > 0f && scene.progressFraction < 0.20f) {
                drawVideoCard(
                    center = Offset(
                        scene.sourceCardCenterXRatio * s,
                        scene.sourceCardCenterYRatio * s + bounceY
                    ),
                    width = s * 0.14f * scene.sourceCardScale,
                    height = s * 0.18f * scene.sourceCardScale,
                    tiltDegrees = scene.sourceCardTiltDegrees,
                    fillColor = cardSurfaceColor.copy(alpha = scene.sourceCardAlpha),
                    borderColor = primaryColor.copy(alpha = scene.sourceCardAlpha),
                    symbolColor = primaryColor.copy(alpha = scene.sourceCardAlpha),
                    strokePx = strokePx,
                    playPath = playTrianglePath
                )
            }

            // 7. Side Output Slot (right wall of machine)
            val slotW = s * 0.028f
            val slotH = s * (0.09f + 0.14f * scene.slotOpenFraction)
            val slotCenterY = drumCy + s * 0.01f
            val slotTopLeft = Offset(machineRight - slotW / 2f, slotCenterY - slotH / 2f)
            val slotFill = lerp(edgeColor, primaryContainerColor, scene.slotOpenFraction)
            val slotBorder = lerp(edgeColor, primaryColor, scene.slotOpenFraction * 0.75f)
            drawRoundRect(
                color = slotFill,
                topLeft = slotTopLeft,
                size = Size(slotW, slotH),
                cornerRadius = CornerRadius(slotW / 2f, slotW / 2f)
            )
            drawRoundRect(
                color = slotBorder,
                topLeft = slotTopLeft,
                size = Size(slotW, slotH),
                cornerRadius = CornerRadius(slotW / 2f, slotW / 2f),
                style = Stroke(width = strokePx)
            )

            // 8. Output Split-Part Cards (0.75..1.00)
            if (scene.outputCardsVisible) {
                val cardW = s * 0.115f
                val cardH = s * 0.155f
                val exitStartX = machineRight + s * 0.01f
                val stackTargetX = s * 0.835f
                val stackTargetY = slotCenterY
                val count = scene.outputCardCount

                // Draw back-to-front so front card sits cleanly on top
                for (i in 0 until count) {
                    val staggerStart = i * 0.08f
                    val cardT = ((scene.outputCardsProgress - staggerStart) / (1f - (count - 1) * 0.08f))
                        .coerceIn(0f, 1f)
                    val cardAlpha = (cardT / 0.20f).coerceIn(0f, 1f)
                    if (cardAlpha <= 0f) continue

                    val settleBump = if (cardT > 0.72f && cardT < 1f) {
                        val b = (cardT - 0.72f) / 0.28f
                        sin(b * PI).toFloat() * s * 0.012f
                    } else {
                        0f
                    }

                    val stackDepthIndex = count - 1 - i
                    val targetOffsetX = stackDepthIndex * s * 0.022f
                    val targetOffsetY = -stackDepthIndex * s * 0.020f
                    val cx = exitStartX + (stackTargetX + targetOffsetX - exitStartX) * cardT + settleBump
                    val cy = stackTargetY + targetOffsetY * cardT

                    val isFrontCard = i == count - 1
                    val cardTilt = if (isFrontCard) {
                        scene.outputCardTiltDegrees
                    } else {
                        scene.outputCardTiltDegrees * 0.45f
                    }

                    val fill = if (isFrontCard) {
                        cardSurfaceColor
                    } else if (stackDepthIndex == 1) {
                        secondaryContainerColor
                    } else {
                        primaryContainerColor
                    }
                    val border = if (isFrontCard) primaryColor else edgeColor
                    val symbol = if (isFrontCard) primaryColor else onPrimaryColor.copy(alpha = 0.0f)

                    drawVideoCard(
                        center = Offset(cx, cy),
                        width = cardW,
                        height = cardH,
                        tiltDegrees = cardTilt,
                        fillColor = fill.copy(alpha = cardAlpha),
                        borderColor = border.copy(alpha = cardAlpha),
                        symbolColor = symbol.copy(alpha = cardAlpha),
                        strokePx = strokePx,
                        playPath = playTrianglePath,
                        showPlaySymbol = isFrontCard
                    )
                }
            }

            // 9. One Restrained Sparkle after cards settle (0.96..1.00)
            if (scene.sparkleScale > 0f) {
                val sparkleCenter = Offset(s * 0.905f, slotCenterY - s * 0.125f)
                val sparkleRadius = s * 0.034f * scene.sparkleScale
                drawFourPointSparkle(
                    center = sparkleCenter,
                    radius = sparkleRadius,
                    color = primaryColor.copy(alpha = scene.sparkleScale),
                    path = sparklePath
                )
            }
        }
    }
}

private fun DrawScope.drawVideoCard(
    center: Offset,
    width: Float,
    height: Float,
    tiltDegrees: Float,
    fillColor: Color,
    borderColor: Color,
    symbolColor: Color,
    strokePx: Float,
    playPath: Path,
    showPlaySymbol: Boolean = true
) {
    val corner = CornerRadius(width * 0.18f, width * 0.18f)
    val topLeft = Offset(center.x - width / 2f, center.y - height / 2f)
    val cardSize = Size(width, height)

    rotate(degrees = tiltDegrees, pivot = center) {
        drawRoundRect(
            color = fillColor,
            topLeft = topLeft,
            size = cardSize,
            cornerRadius = corner
        )
        drawRoundRect(
            color = borderColor,
            topLeft = topLeft,
            size = cardSize,
            cornerRadius = corner,
            style = Stroke(width = strokePx)
        )
        if (showPlaySymbol && symbolColor.alpha > 0f) {
            val triR = width * 0.24f
            playPath.reset()
            playPath.moveTo(center.x - triR * 0.55f, center.y - triR * 0.85f)
            playPath.lineTo(center.x + triR * 0.95f, center.y)
            playPath.lineTo(center.x - triR * 0.55f, center.y + triR * 0.85f)
            playPath.close()
            drawPath(path = playPath, color = symbolColor)
        }
    }
}

private fun DrawScope.drawPixelSock(
    center: Offset,
    unitSize: Float,
    tiltDegrees: Float,
    bodyColor: Color,
    cuffColor: Color
) {
    // Two connected rounded rectangles forming an amusing L-shaped pixel sock
    val legW = unitSize * 0.58f
    val legH = unitSize * 1.10f
    val footW = unitSize * 1.05f
    val footH = unitSize * 0.52f
    val corner = CornerRadius(unitSize * 0.20f, unitSize * 0.20f)

    val legLeft = center.x - footW * 0.45f
    val legTop = center.y - legH * 0.55f
    val footTop = legTop + legH - footH

    rotate(degrees = tiltDegrees, pivot = center) {
        // Leg vertical segment
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(legLeft, legTop),
            size = Size(legW, legH),
            cornerRadius = corner
        )
        // Foot horizontal segment
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(legLeft, footTop),
            size = Size(footW, footH),
            cornerRadius = corner
        )
        // Top cuff stripe
        drawRoundRect(
            color = cuffColor,
            topLeft = Offset(legLeft, legTop),
            size = Size(legW, unitSize * 0.24f),
            cornerRadius = CornerRadius(unitSize * 0.14f, unitSize * 0.14f)
        )
    }
}

private fun DrawScope.drawFourPointSparkle(
    center: Offset,
    radius: Float,
    color: Color,
    path: Path
) {
    val inner = radius * 0.28f
    path.reset()
    path.moveTo(center.x, center.y - radius)
    path.quadraticTo(center.x + inner * 0.35f, center.y - inner * 0.35f, center.x + radius, center.y)
    path.quadraticTo(center.x + inner * 0.35f, center.y + inner * 0.35f, center.x, center.y + radius)
    path.quadraticTo(center.x - inner * 0.35f, center.y + inner * 0.35f, center.x - radius, center.y)
    path.quadraticTo(center.x - inner * 0.35f, center.y - inner * 0.35f, center.x, center.y - radius)
    path.close()
    drawPath(path = path, color = color)
}
