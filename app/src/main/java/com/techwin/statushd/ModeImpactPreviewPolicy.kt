package com.techwin.statushd

object ModeImpactPreviewPolicy {
    fun calculate(
        sourceWidth: Int,
        sourceHeight: Int,
        cropRect: CropRect? = null
    ): ModeImpactPreview {
        require(sourceWidth > 0 && sourceHeight > 0) { "Dimensions must be positive" }

        val pixelCrop = SmartCropGeometry.toPixelCropRect(sourceWidth, sourceHeight, cropRect)
        val w = pixelCrop?.width ?: sourceWidth
        val h = pixelCrop?.height ?: sourceHeight

        val targetSize = TargetSizeCalculator.calculate(w, h)

        val orientation = when {
            w > h -> PhotoOrientation.LANDSCAPE
            w < h -> PhotoOrientation.PORTRAIT
            else -> PhotoOrientation.SQUARE
        }

        val options = PhotoQualityMode.entries.map { mode ->
            val changesDimensions = (w != targetSize.width) || (h != targetSize.height) || pixelCrop != null
            val noUpscaleApplied = (targetSize.width == w) && (targetSize.height == h)

            ModeImpactOption(
                mode = mode,
                title = mode.title,
                outputWidth = targetSize.width,
                outputHeight = targetSize.height,
                jpegQuality = mode.quality,
                changesDimensions = changesDimensions,
                noUpscaleApplied = noUpscaleApplied
            )
        }

        return ModeImpactPreview(
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            sourceOrientation = orientation,
            options = options
        )
    }
}
