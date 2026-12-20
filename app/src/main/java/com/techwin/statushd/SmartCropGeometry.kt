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
        if (ratio == CropAspectRatio.ORIGINAL) {
            return CropRect(0.0, 0.0, 1.0, 1.0)
        }
        if (ratio == CropAspectRatio.CUSTOM) {
            return CropRect(0.05, 0.05, 0.95, 0.95)
        }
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
        if (ratio == CropAspectRatio.CUSTOM) {
            val newCrop = if (current.selectedRatio == CropAspectRatio.ORIGINAL) {
                calculateCenteredCrop(current.sourceWidth, current.sourceHeight, ratio)
            } else {
                current.normalizedCrop
            }
            return current.copy(
                selectedRatio = ratio,
                normalizedCrop = newCrop
            )
        }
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

        val minNormW = (20.0 / sourceWidth.toDouble()).coerceIn(0.01, 0.5)
        val minNormH = (20.0 / sourceHeight.toDouble()).coerceIn(0.01, 0.5)

        val centered = calculateCenteredCrop(sourceWidth, sourceHeight, ratio)

        val rawLeft = if (candidate.left.isFinite()) candidate.left else centered.left
        val rawTop = if (candidate.top.isFinite()) candidate.top else centered.top
        val rawRight = if (candidate.right.isFinite()) candidate.right else (rawLeft + centered.width)
        val rawBottom = if (candidate.bottom.isFinite()) candidate.bottom else (rawTop + centered.height)

        if (ratio == CropAspectRatio.CUSTOM) {
            val clampLeft = rawLeft.coerceIn(0.0, 1.0 - minNormW)
            val clampTop = rawTop.coerceIn(0.0, 1.0 - minNormH)
            val clampRight = rawRight.coerceIn(clampLeft + minNormW, 1.0)
            val clampBottom = rawBottom.coerceIn(clampTop + minNormH, 1.0)
            return CropRect(clampLeft, clampTop, clampRight, clampBottom)
        }

        val targetAspect = ratio.ratioValue ?: (sourceWidth.toDouble() / sourceHeight.toDouble())
        val sourceAspect = sourceWidth.toDouble() / sourceHeight.toDouble()
        val normAspect = targetAspect / sourceAspect

        val candW = rawRight - rawLeft
        val candH = rawBottom - rawTop

        val expectedW: Double
        val expectedH: Double
        if (candW <= EPSILON || candH <= EPSILON || abs(candW - centered.width) < 1e-3) {
            expectedW = centered.width
            expectedH = centered.height
        } else {
            expectedW = candW.coerceIn(minNormW, 1.0)
            expectedH = (expectedW / normAspect).coerceIn(minNormH, 1.0)
        }

        val maxLeft = (1.0 - expectedW).coerceAtLeast(0.0)
        val maxTop = (1.0 - expectedH).coerceAtLeast(0.0)

        val finalLeft = rawLeft.coerceIn(0.0, maxLeft)
        val finalTop = rawTop.coerceIn(0.0, maxTop)
        val finalRight = (finalLeft + expectedW).coerceIn(finalLeft, 1.0)
        val finalBottom = (finalTop + expectedH).coerceIn(finalTop, 1.0)

        return CropRect(finalLeft, finalTop, finalRight, finalBottom)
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

        val base = current.normalizedCrop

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

    fun resizeCropFrame(
        current: SmartCropState,
        handle: CropDragHandle,
        deltaNormalizedX: Double,
        deltaNormalizedY: Double
    ): SmartCropState {
        requireValidDimensions(current.sourceWidth, current.sourceHeight)
        if (handle == CropDragHandle.NONE || handle == CropDragHandle.BODY) {
            return current
        }

        val norm = current.normalizedCrop
        val minNormW = (20.0 / current.sourceWidth.toDouble()).coerceIn(0.01, 0.5)
        val minNormH = (20.0 / current.sourceHeight.toDouble()).coerceIn(0.01, 0.5)

        var newLeft = norm.left
        var newTop = norm.top
        var newRight = norm.right
        var newBottom = norm.bottom

        when (handle) {
            CropDragHandle.TOP_LEFT -> {
                newLeft = (norm.left + deltaNormalizedX).coerceIn(0.0, norm.right - minNormW)
                newTop = (norm.top + deltaNormalizedY).coerceIn(0.0, norm.bottom - minNormH)
            }
            CropDragHandle.TOP_RIGHT -> {
                newRight = (norm.right + deltaNormalizedX).coerceIn(norm.left + minNormW, 1.0)
                newTop = (norm.top + deltaNormalizedY).coerceIn(0.0, norm.bottom - minNormH)
            }
            CropDragHandle.BOTTOM_LEFT -> {
                newLeft = (norm.left + deltaNormalizedX).coerceIn(0.0, norm.right - minNormW)
                newBottom = (norm.bottom + deltaNormalizedY).coerceIn(norm.top + minNormH, 1.0)
            }
            CropDragHandle.BOTTOM_RIGHT -> {
                newRight = (norm.right + deltaNormalizedX).coerceIn(norm.left + minNormW, 1.0)
                newBottom = (norm.bottom + deltaNormalizedY).coerceIn(norm.top + minNormH, 1.0)
            }
            CropDragHandle.LEFT_EDGE -> {
                newLeft = (norm.left + deltaNormalizedX).coerceIn(0.0, norm.right - minNormW)
            }
            CropDragHandle.TOP_EDGE -> {
                newTop = (norm.top + deltaNormalizedY).coerceIn(0.0, norm.bottom - minNormH)
            }
            CropDragHandle.RIGHT_EDGE -> {
                newRight = (norm.right + deltaNormalizedX).coerceIn(norm.left + minNormW, 1.0)
            }
            CropDragHandle.BOTTOM_EDGE -> {
                newBottom = (norm.bottom + deltaNormalizedY).coerceIn(norm.top + minNormH, 1.0)
            }
            else -> {}
        }

        val candidate = CropRect(newLeft, newTop, newRight, newBottom)
        val clamped = clampCrop(
            sourceWidth = current.sourceWidth,
            sourceHeight = current.sourceHeight,
            ratio = CropAspectRatio.CUSTOM,
            candidate = candidate
        )
        return current.copy(
            selectedRatio = CropAspectRatio.CUSTOM,
            normalizedCrop = clamped
        )
    }

    fun zoomCropFrame(
        current: SmartCropState,
        zoomFactor: Double
    ): SmartCropState {
        requireValidDimensions(current.sourceWidth, current.sourceHeight)
        if (!zoomFactor.isFinite() || zoomFactor <= 0.0) return current

        val norm = current.normalizedCrop
        val centerX = (norm.left + norm.right) / 2.0
        val centerY = (norm.top + norm.bottom) / 2.0

        val newW = norm.width * zoomFactor
        val newH = norm.height * zoomFactor

        val candidate = CropRect(
            left = centerX - newW / 2.0,
            top = centerY - newH / 2.0,
            right = centerX + newW / 2.0,
            bottom = centerY + newH / 2.0
        )

        val clamped = clampCrop(
            sourceWidth = current.sourceWidth,
            sourceHeight = current.sourceHeight,
            ratio = CropAspectRatio.CUSTOM,
            candidate = candidate
        )
        return current.copy(
            selectedRatio = CropAspectRatio.CUSTOM,
            normalizedCrop = clamped
        )
    }

    fun updateCropRect(
        current: SmartCropState,
        newRect: CropRect
    ): SmartCropState {
        requireValidDimensions(current.sourceWidth, current.sourceHeight)
        return current.copy(
            normalizedCrop = clampCrop(
                sourceWidth = current.sourceWidth,
                sourceHeight = current.sourceHeight,
                ratio = current.selectedRatio,
                candidate = newRect
            )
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

        val crop = current.normalizedCrop
        val cropWidthPx: Int
        val cropHeightPx: Int

        if (current.selectedRatio != CropAspectRatio.CUSTOM) {
            val centered = calculateCenteredCrop(current.sourceWidth, current.sourceHeight, current.selectedRatio)
            val centeredW = (centered.width * current.sourceWidth.toDouble()).roundToInt().coerceIn(1, current.sourceWidth)
            val centeredH = (centered.height * current.sourceHeight.toDouble()).roundToInt().coerceIn(1, current.sourceHeight)
            if (abs(crop.width - centered.width) < 1e-3) {
                cropWidthPx = centeredW
                cropHeightPx = centeredH
            } else {
                cropWidthPx = (crop.width * current.sourceWidth.toDouble()).roundToInt().coerceIn(1, current.sourceWidth)
                cropHeightPx = (crop.height * current.sourceHeight.toDouble()).roundToInt().coerceIn(1, current.sourceHeight)
            }
        } else {
            cropWidthPx = (crop.width * current.sourceWidth.toDouble()).roundToInt().coerceIn(1, current.sourceWidth)
            cropHeightPx = (crop.height * current.sourceHeight.toDouble()).roundToInt().coerceIn(1, current.sourceHeight)
        }

        val leftPx = (crop.left * current.sourceWidth.toDouble()).roundToInt().coerceIn(0, (current.sourceWidth - cropWidthPx).coerceAtLeast(0))
        val topPx = (crop.top * current.sourceHeight.toDouble()).roundToInt().coerceIn(0, (current.sourceHeight - cropHeightPx).coerceAtLeast(0))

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
