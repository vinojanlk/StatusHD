package com.techwin.statushd

import kotlin.math.max
import kotlin.math.roundToInt

data class ProofPreviewSize(
    val width: Int,
    val height: Int
)

object ProofPreviewBounds {
    const val DEFAULT_MAX_LONG_EDGE_PX = 1080
    const val LOW_RAM_MAX_LONG_EDGE_PX = 720
    const val MIN_DIMENSION_PX = 1

    fun maxLongEdge(isLowRamDevice: Boolean): Int {
        return if (isLowRamDevice) LOW_RAM_MAX_LONG_EDGE_PX else DEFAULT_MAX_LONG_EDGE_PX
    }

    fun calculate(
        sourceWidth: Int,
        sourceHeight: Int,
        maxLongEdgePx: Int = DEFAULT_MAX_LONG_EDGE_PX
    ): ProofPreviewSize? {
        if (sourceWidth <= 0 || sourceHeight <= 0 || maxLongEdgePx <= 0) {
            return null
        }

        val longEdge = max(sourceWidth.toLong(), sourceHeight.toLong())
        if (longEdge <= maxLongEdgePx.toLong()) {
            return ProofPreviewSize(
                width = sourceWidth.coerceAtLeast(MIN_DIMENSION_PX),
                height = sourceHeight.coerceAtLeast(MIN_DIMENSION_PX)
            )
        }

        return if (sourceWidth >= sourceHeight) {
            val scaledHeight = ((sourceHeight.toDouble() * maxLongEdgePx.toDouble()) / sourceWidth.toDouble())
                .roundToInt()
                .coerceIn(MIN_DIMENSION_PX, maxLongEdgePx)
            ProofPreviewSize(
                width = maxLongEdgePx.coerceAtLeast(MIN_DIMENSION_PX),
                height = scaledHeight
            )
        } else {
            val scaledWidth = ((sourceWidth.toDouble() * maxLongEdgePx.toDouble()) / sourceHeight.toDouble())
                .roundToInt()
                .coerceIn(MIN_DIMENSION_PX, maxLongEdgePx)
            ProofPreviewSize(
                width = scaledWidth,
                height = maxLongEdgePx.coerceAtLeast(MIN_DIMENSION_PX)
            )
        }
    }
}

object ProofRevealPolicy {
    const val DEFAULT_DIVIDER_FRACTION = 0.50f
    const val MIN_DIVIDER_FRACTION = 0.05f
    const val MAX_DIVIDER_FRACTION = 0.95f
    const val ACCESSIBILITY_STEP_FRACTION = 0.10f

    fun clampFraction(fraction: Float): Float {
        if (!fraction.isFinite()) return DEFAULT_DIVIDER_FRACTION
        return fraction.coerceIn(MIN_DIVIDER_FRACTION, MAX_DIVIDER_FRACTION)
    }

    fun stepByAccessibilityIncrement(currentFraction: Float, direction: Int): Float {
        val base = clampFraction(currentFraction)
        val delta = when {
            direction > 0 -> ACCESSIBILITY_STEP_FRACTION
            direction < 0 -> -ACCESSIBILITY_STEP_FRACTION
            else -> 0f
        }
        return clampFraction(base + delta)
    }

    fun percentageInt(fraction: Float): Int {
        return (clampFraction(fraction) * 100f).roundToInt()
    }
}
