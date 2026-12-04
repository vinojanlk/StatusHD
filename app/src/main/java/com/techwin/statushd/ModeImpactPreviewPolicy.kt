package com.techwin.statushd

object ModeImpactPreviewPolicy {
    fun calculate(
        sourceWidth: Int,
        sourceHeight: Int
    ): ModeImpactPreview {
        require(sourceWidth > 0 && sourceHeight > 0) { "Dimensions must be positive" }

        val targetSize = TargetSizeCalculator.calculate(sourceWidth, sourceHeight)

        val orientation = when {
            sourceWidth > sourceHeight -> PhotoOrientation.LANDSCAPE
            sourceWidth < sourceHeight -> PhotoOrientation.PORTRAIT
            else -> PhotoOrientation.SQUARE
        }

        val options = PhotoQualityMode.entries.map { mode ->
            val changesDimensions = (sourceWidth != targetSize.width) || (sourceHeight != targetSize.height)
            val noUpscaleApplied = !changesDimensions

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
