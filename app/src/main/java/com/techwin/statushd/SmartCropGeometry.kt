package com.techwin.statushd

import kotlin.math.abs
import kotlin.math.roundToInt

enum class CropMoveDirection {
    LEFT,
    RIGHT,
    UP,
    DOWN
}

object SmartCropGeometry {
    private const val EPSILON = 1e-6
    const val ACCESSIBILITY_TRAVEL_STEP_FRACTION = 0.25

    fun createInitialState(
        sourceWidth: Int,
        sourceHeight: Int,
        ratio: CropAspectRatio = CropAspectRatio.ORIGINAL
    ): SmartCropState {
        requireValidDimensions(sourceWidth, sourceHeight)
        val crop = calculateCenteredCrop(sourceWidth, sourceHeight, ratio)
        return SmartCropState(
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            selectedRatio = ratio,
            normalizedCrop = crop
        )
    }

    fun calculateCenteredCrop(
        sourceWidth: Int,
        sourceHeight: Int,
        ratio: CropAspectRatio
    ): CropRect {
        requireValidDimensions(sourceWidth, sourceHeight)
        val targetAspect = ratio.ratioValue ?: return CropRect(0.0, 0.0, 1.0, 1.0)

        val w = sourceWidth.toDouble()
        val h = sourceHeight.toDouble()
        val sourceAspect = w / h

        val cropWidthNorm: Double
        val cropHeightNorm: Double
        if (sourceAspect > targetAspect) {
            val cropWidthPx = h * targetAspect
            cropWidthNorm = (cropWidthPx / w).coerceIn(Double.MIN_VALUE, 1.0)
            cropHeightNorm = 1.0
        } else {
            val cropHeightPx = w / targetAspect
            cropWidthNorm = 1.0
            cropHeightNorm = (cropHeightPx / h).coerceIn(Double.MIN_VALUE, 1.0)
        }

        val left = ((1.0 - cropWidthNorm) / 2.0).coerceIn(0.0, 1.0 - cropWidthNorm)
        val top = ((1.0 - cropHeightNorm) / 2.0).coerceIn(0.0, 1.0 - cropHeightNorm)
        val right = (left + cropWidthNorm).coerceIn(left, 1.0)
        val bottom = (top + cropHeightNorm).coerceIn(top, 1.0)

        return CropRect(
            left = left,
            top = top,
            right = right,
            bottom = bottom
        )
    }

    fun selectRatio(
        current: SmartCropState,
        ratio: CropAspectRatio
    ): SmartCropState {
        requireValidDimensions(current.sourceWidth, current.sourceHeight)
        return current.copy(
            selectedRatio = ratio,
            normalizedCrop = calculateCenteredCrop(current.sourceWidth, current.sourceHeight, ratio)
        )
    }

    fun reset(current: SmartCropState): SmartCropState {
        return selectRatio(current, current.selectedRatio)
    }

    fun clampCrop(
        sourceWidth: Int,
        sourceHeight: Int,
        ratio: CropAspectRatio,
        candidate: CropRect
    ): CropRect {
        requireValidDimensions(sourceWidth, sourceHeight)
        if (ratio == CropAspectRatio.ORIGINAL) {
            return CropRect(0.0, 0.0, 1.0, 1.0)
        }

        val centered = calculateCenteredCrop(sourceWidth, sourceHeight, ratio)
        val expectedWidth = centered.width
        val expectedHeight = centered.height

        val rawLeft = if (candidate.left.isFinite()) candidate.left else centered.left
        val rawTop = if (candidate.top.isFinite()) candidate.top else centered.top

        val maxLeft = (1.0 - expectedWidth).coerceAtLeast(0.0)
        val maxTop = (1.0 - expectedHeight).coerceAtLeast(0.0)

        val finalLeft: Double
        val clampedRight: Double
        if (maxLeft <= EPSILON) {
            finalLeft = maxLeft / 2.0
            clampedRight = (finalLeft + expectedWidth).coerceIn(finalLeft, 1.0)
        } else {
            val clampedLeft = rawLeft.coerceIn(0.0, maxLeft)
            if (clampedLeft >= maxLeft - 1e-12) {
                clampedRight = 1.0
                finalLeft = (1.0 - expectedWidth).coerceAtLeast(0.0)
            } else {
                clampedRight = (clampedLeft + expectedWidth).coerceIn(clampedLeft, 1.0)
                finalLeft = if (clampedRight == 1.0 && expectedWidth < 1.0) {
                    (1.0 - expectedWidth).coerceAtLeast(0.0)
                } else {
                    clampedLeft
                }
            }
        }

        val finalTop: Double
        val clampedBottom: Double
        if (maxTop <= EPSILON) {
            finalTop = maxTop / 2.0
            clampedBottom = (finalTop + expectedHeight).coerceIn(finalTop, 1.0)
        } else {
            val clampedTop = rawTop.coerceIn(0.0, maxTop)
            if (clampedTop >= maxTop - 1e-12) {
                clampedBottom = 1.0
                finalTop = (1.0 - expectedHeight).coerceAtLeast(0.0)
            } else {
                clampedBottom = (clampedTop + expectedHeight).coerceIn(clampedTop, 1.0)
                finalTop = if (clampedBottom == 1.0 && expectedHeight < 1.0) {
                    (1.0 - expectedHeight).coerceAtLeast(0.0)
                } else {
                    clampedTop
                }
            }
        }

        return CropRect(
            left = finalLeft,
            top = finalTop,
            right = clampedRight,
            bottom = clampedBottom
        )
    }

    fun moveByNormalizedDelta(
        current: SmartCropState,
        deltaNormalizedX: Double,
        deltaNormalizedY: Double
    ): SmartCropState {
        requireValidDimensions(current.sourceWidth, current.sourceHeight)
        if (current.selectedRatio == CropAspectRatio.ORIGINAL) {
            return current.copy(normalizedCrop = CropRect(0.0, 0.0, 1.0, 1.0))
        }

        val safeDx = if (deltaNormalizedX.isFinite()) deltaNormalizedX else 0.0
        val safeDy = if (deltaNormalizedY.isFinite()) deltaNormalizedY else 0.0

        val base = clampCrop(
            sourceWidth = current.sourceWidth,
            sourceHeight = current.sourceHeight,
            ratio = current.selectedRatio,
            candidate = current.normalizedCrop
        )

        val moved = CropRect(
            left = base.left + safeDx,
            top = base.top + safeDy,
            right = base.right + safeDx,
            bottom = base.bottom + safeDy
        )

        return current.copy(
            normalizedCrop = clampCrop(
                sourceWidth = current.sourceWidth,
                sourceHeight = current.sourceHeight,
                ratio = current.selectedRatio,
                candidate = moved
            )
        )
    }

    fun moveByViewportDelta(
        current: SmartCropState,
        deltaViewportXPx: Float,
        deltaViewportYPx: Float,
        fittedViewportWidthPx: Float,
        fittedViewportHeightPx: Float
    ): SmartCropState {
        requireValidDimensions(current.sourceWidth, current.sourceHeight)
        if (current.selectedRatio == CropAspectRatio.ORIGINAL) {
            return current.copy(normalizedCrop = CropRect(0.0, 0.0, 1.0, 1.0))
        }
        if (!fittedViewportWidthPx.isFinite() ||
            !fittedViewportHeightPx.isFinite() ||
            fittedViewportWidthPx <= 0f ||
            fittedViewportHeightPx <= 0f
        ) {
            return current
        }

        val safeDx = if (deltaViewportXPx.isFinite()) deltaViewportXPx.toDouble() else 0.0
        val safeDy = if (deltaViewportYPx.isFinite()) deltaViewportYPx.toDouble() else 0.0

        return moveByNormalizedDelta(
            current = current,
            deltaNormalizedX = safeDx / fittedViewportWidthPx.toDouble(),
            deltaNormalizedY = safeDy / fittedViewportHeightPx.toDouble()
        )
    }

    fun moveByStep(
        current: SmartCropState,
        direction: CropMoveDirection,
        travelFraction: Double = ACCESSIBILITY_TRAVEL_STEP_FRACTION
    ): SmartCropState {
        requireValidDimensions(current.sourceWidth, current.sourceHeight)
        if (current.selectedRatio == CropAspectRatio.ORIGINAL) {
            return current.copy(normalizedCrop = CropRect(0.0, 0.0, 1.0, 1.0))
        }
        val safeFraction = if (travelFraction.isFinite()) travelFraction.coerceIn(0.0, 1.0) else 0.0
        val clamped = clampCrop(
            sourceWidth = current.sourceWidth,
            sourceHeight = current.sourceHeight,
            ratio = current.selectedRatio,
            candidate = current.normalizedCrop
        )
        val maxLeft = (1.0 - clamped.width).coerceAtLeast(0.0)
        val maxTop = (1.0 - clamped.height).coerceAtLeast(0.0)

        val dx = when (direction) {
            CropMoveDirection.LEFT -> -maxLeft * safeFraction
            CropMoveDirection.RIGHT -> maxLeft * safeFraction
            CropMoveDirection.UP, CropMoveDirection.DOWN -> 0.0
        }
        val dy = when (direction) {
            CropMoveDirection.UP -> -maxTop * safeFraction
            CropMoveDirection.DOWN -> maxTop * safeFraction
            CropMoveDirection.LEFT, CropMoveDirection.RIGHT -> 0.0
        }

        return moveByNormalizedDelta(current.copy(normalizedCrop = clamped), dx, dy)
    }

    fun movementAvailability(current: SmartCropState): CropMovementAvailability {
        requireValidDimensions(current.sourceWidth, current.sourceHeight)
        if (current.selectedRatio == CropAspectRatio.ORIGINAL) {
            return CropMovementAvailability(
                canMoveLeft = false,
                canMoveRight = false,
                canMoveUp = false,
                canMoveDown = false,
                canCenter = false
            )
        }

        val clamped = clampCrop(
            sourceWidth = current.sourceWidth,
            sourceHeight = current.sourceHeight,
            ratio = current.selectedRatio,
            candidate = current.normalizedCrop
        )
        val maxLeft = (1.0 - clamped.width).coerceAtLeast(0.0)
        val maxTop = (1.0 - clamped.height).coerceAtLeast(0.0)
        val centeredLeft = maxLeft / 2.0
        val centeredTop = maxTop / 2.0

        val canMoveLeft = maxLeft > EPSILON && clamped.left > EPSILON
        val canMoveRight = maxLeft > EPSILON && clamped.left < (maxLeft - EPSILON)
        val canMoveUp = maxTop > EPSILON && clamped.top > EPSILON
        val canMoveDown = maxTop > EPSILON && clamped.top < (maxTop - EPSILON)
        val isOffCenter = abs(clamped.left - centeredLeft) > EPSILON ||
            abs(clamped.top - centeredTop) > EPSILON

        return CropMovementAvailability(
            canMoveLeft = canMoveLeft,
            canMoveRight = canMoveRight,
            canMoveUp = canMoveUp,
            canMoveDown = canMoveDown,
            canCenter = isOffCenter
        )
    }

    fun calculatePixelDimensions(current: SmartCropState): CropPixelDimensions {
        requireValidDimensions(current.sourceWidth, current.sourceHeight)
        if (current.selectedRatio == CropAspectRatio.ORIGINAL) {
            return CropPixelDimensions(
                left = 0,
                top = 0,
                width = current.sourceWidth,
                height = current.sourceHeight
            )
        }

        val centered = calculateCenteredCrop(
            sourceWidth = current.sourceWidth,
            sourceHeight = current.sourceHeight,
            ratio = current.selectedRatio
        )
        val clamped = clampCrop(
            sourceWidth = current.sourceWidth,
            sourceHeight = current.sourceHeight,
            ratio = current.selectedRatio,
            candidate = current.normalizedCrop
        )

        val cropWidthPx = (centered.width * current.sourceWidth.toDouble())
            .roundToInt()
            .coerceIn(1, current.sourceWidth)
        val cropHeightPx = (centered.height * current.sourceHeight.toDouble())
            .roundToInt()
            .coerceIn(1, current.sourceHeight)

        val leftPx = (clamped.left * current.sourceWidth.toDouble())
            .roundToInt()
            .coerceIn(0, current.sourceWidth - cropWidthPx)
        val topPx = (clamped.top * current.sourceHeight.toDouble())
            .roundToInt()
            .coerceIn(0, current.sourceHeight - cropHeightPx)

        return CropPixelDimensions(
            left = leftPx,
            top = topPx,
            width = cropWidthPx,
            height = cropHeightPx
        )
    }

    fun calculateFittedImageRect(
        containerWidthPx: Float,
        containerHeightPx: Float,
        imageWidth: Int,
        imageHeight: Int
    ): CropRect {
        if (!containerWidthPx.isFinite() ||
            !containerHeightPx.isFinite() ||
            containerWidthPx <= 0f ||
            containerHeightPx <= 0f ||
            imageWidth <= 0 ||
            imageHeight <= 0
        ) {
            return CropRect(0.0, 0.0, 0.0, 0.0)
        }

        val cw = containerWidthPx.toDouble()
        val ch = containerHeightPx.toDouble()
        val containerAspect = cw / ch
        val imageAspect = imageWidth.toDouble() / imageHeight.toDouble()

        val fittedWidth: Double
        val fittedHeight: Double
        if (imageAspect > containerAspect) {
            fittedWidth = cw
            fittedHeight = cw / imageAspect
        } else {
            fittedHeight = ch
            fittedWidth = ch * imageAspect
        }

        val left = (cw - fittedWidth) / 2.0
        val top = (ch - fittedHeight) / 2.0
        return CropRect(
            left = left,
            top = top,
            right = left + fittedWidth,
            bottom = top + fittedHeight
        )
    }

    fun isWithinValidBounds(crop: CropRect): Boolean {
        return crop.left.isFinite() &&
            crop.top.isFinite() &&
            crop.right.isFinite() &&
            crop.bottom.isFinite() &&
            crop.left >= 0.0 &&
            crop.top >= 0.0 &&
            crop.right <= 1.0 &&
            crop.bottom <= 1.0 &&
            crop.left < crop.right &&
            crop.top < crop.bottom
    }

    fun isEffectiveCrop(cropRect: CropRect?): Boolean {
        if (cropRect == null) return false
        if (!isWithinValidBounds(cropRect)) return false
        val isOriginal = abs(cropRect.left - 0.0) <= EPSILON &&
                         abs(cropRect.top - 0.0) <= EPSILON &&
                         abs(cropRect.right - 1.0) <= EPSILON &&
                         abs(cropRect.bottom - 1.0) <= EPSILON
        return !isOriginal
    }

    fun toPixelCropRect(sourceWidth: Int, sourceHeight: Int, cropRect: CropRect?): PixelCropRect? {
        if (sourceWidth <= 0 || sourceHeight <= 0) return null
        if (!isEffectiveCrop(cropRect)) return null

        val clampedLeft = cropRect!!.left.coerceIn(0.0, 1.0)
        val clampedTop = cropRect.top.coerceIn(0.0, 1.0)
        val clampedRight = cropRect.right.coerceIn(0.0, 1.0)
        val clampedBottom = cropRect.bottom.coerceIn(0.0, 1.0)

        val widthNorm = clampedRight - clampedLeft
        val heightNorm = clampedBottom - clampedTop

        if (widthNorm <= EPSILON || heightNorm <= EPSILON) return null

        val leftPx = (clampedLeft * sourceWidth).roundToInt().coerceIn(0, sourceWidth - 1)
        val topPx = (clampedTop * sourceHeight).roundToInt().coerceIn(0, sourceHeight - 1)
        val widthPx = (widthNorm * sourceWidth).roundToInt().coerceIn(1, sourceWidth - leftPx)
        val heightPx = (heightNorm * sourceHeight).roundToInt().coerceIn(1, sourceHeight - topPx)

        return PixelCropRect(leftPx, topPx, widthPx, heightPx)
    }

    private fun requireValidDimensions(width: Int, height: Int) {
        require(width > 0 && height > 0) {
            "Source dimensions must be positive: ${width}x${height}"
        }
    }
}
