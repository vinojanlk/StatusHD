package com.techwin.statushd

data class CaptionPoint(
    val x: Float,
    val y: Float
)

data class CaptionRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

data class PhotoCaptionLayoutInput(
    val imageWidth: Int,
    val imageHeight: Int,
    val anchor: PhotoCaptionAnchor,
    val requestedSizeFraction: Float,
    val measuredTextWidth: Float,
    val measuredTextHeight: Float,
    val backgroundPaddingPx: Float = 0f,
    val safeMarginFraction: Float = 0.05f
)

data class PhotoCaptionLayoutOutput(
    val fits: Boolean,
    val captionBounds: CaptionRect,
    val backgroundBounds: CaptionRect?,
    val textPlacement: CaptionPoint,
    val safeImageBounds: CaptionRect,
    val validatedSizeFraction: Float
)

object PhotoCaptionLayoutPolicy {

    fun calculateLayout(input: PhotoCaptionLayoutInput): PhotoCaptionLayoutOutput {
        if (input.imageWidth <= 0 || input.imageHeight <= 0 ||
            !input.measuredTextWidth.isFinite() || !input.measuredTextHeight.isFinite() ||
            input.measuredTextWidth < 0f || input.measuredTextHeight < 0f
        ) {
            val emptyRect = CaptionRect(0f, 0f, 0f, 0f)
            return PhotoCaptionLayoutOutput(
                fits = false,
                captionBounds = emptyRect,
                backgroundBounds = null,
                textPlacement = CaptionPoint(0f, 0f),
                safeImageBounds = emptyRect,
                validatedSizeFraction = PhotoCaptionPolicy.clampSizeFraction(input.requestedSizeFraction)
            )
        }

        val safeMarginX = input.imageWidth * input.safeMarginFraction.coerceIn(0f, 0.25f)
        val safeMarginY = input.imageHeight * input.safeMarginFraction.coerceIn(0f, 0.25f)

        val safeBounds = CaptionRect(
            left = safeMarginX,
            top = safeMarginY,
            right = input.imageWidth - safeMarginX,
            bottom = input.imageHeight - safeMarginY
        )

        val padding = input.backgroundPaddingPx.coerceAtLeast(0f)
        val boxWidth = input.measuredTextWidth + (padding * 2f)
        val boxHeight = input.measuredTextHeight + (padding * 2f)

        val fits = boxWidth <= safeBounds.width && boxHeight <= safeBounds.height

        val left = when (input.anchor) {
            PhotoCaptionAnchor.TOP_LEFT, PhotoCaptionAnchor.CENTER_LEFT, PhotoCaptionAnchor.BOTTOM_LEFT ->
                safeBounds.left
            PhotoCaptionAnchor.TOP_CENTER, PhotoCaptionAnchor.CENTER, PhotoCaptionAnchor.BOTTOM_CENTER ->
                safeBounds.left + (safeBounds.width - boxWidth) / 2f
            PhotoCaptionAnchor.TOP_RIGHT, PhotoCaptionAnchor.CENTER_RIGHT, PhotoCaptionAnchor.BOTTOM_RIGHT ->
                safeBounds.right - boxWidth
        }

        val top = when (input.anchor) {
            PhotoCaptionAnchor.TOP_LEFT, PhotoCaptionAnchor.TOP_CENTER, PhotoCaptionAnchor.TOP_RIGHT ->
                safeBounds.top
            PhotoCaptionAnchor.CENTER_LEFT, PhotoCaptionAnchor.CENTER, PhotoCaptionAnchor.CENTER_RIGHT ->
                safeBounds.top + (safeBounds.height - boxHeight) / 2f
            PhotoCaptionAnchor.BOTTOM_LEFT, PhotoCaptionAnchor.BOTTOM_CENTER, PhotoCaptionAnchor.BOTTOM_RIGHT ->
                safeBounds.bottom - boxHeight
        }

        val captionBounds = CaptionRect(
            left = left,
            top = top,
            right = left + boxWidth,
            bottom = top + boxHeight
        )

        val backgroundBounds = if (padding > 0f) {
            captionBounds
        } else null

        val textPlacement = CaptionPoint(
            x = left + padding,
            y = top + padding
        )

        val validatedFraction = PhotoCaptionPolicy.clampSizeFraction(input.requestedSizeFraction)

        return PhotoCaptionLayoutOutput(
            fits = fits,
            captionBounds = captionBounds,
            backgroundBounds = backgroundBounds,
            textPlacement = textPlacement,
            safeImageBounds = safeBounds,
            validatedSizeFraction = validatedFraction
        )
    }
}
