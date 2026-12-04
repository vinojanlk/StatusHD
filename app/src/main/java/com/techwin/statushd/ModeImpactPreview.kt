package com.techwin.statushd

import androidx.compose.runtime.Immutable

@Immutable
data class ModeImpactPreview(
    val sourceWidth: Int,
    val sourceHeight: Int,
    val sourceOrientation: PhotoOrientation,
    val options: List<ModeImpactOption>
)

enum class PhotoOrientation {
    PORTRAIT, LANDSCAPE, SQUARE
}

@Immutable
data class ModeImpactOption(
    val mode: PhotoQualityMode,
    val title: String,
    val outputWidth: Int,
    val outputHeight: Int,
    val jpegQuality: Int,
    val changesDimensions: Boolean,
    val noUpscaleApplied: Boolean
)
