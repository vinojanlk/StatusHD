package com.techwin.statushd

data class CropRect(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double
) {
    val width: Double
        get() = right - left

    val height: Double
        get() = bottom - top
}

enum class CropAspectRatio(val ratioValue: Double?) {
    ORIGINAL(null),
    PORTRAIT_9_16(9.0 / 16.0),
    PORTRAIT_4_5(4.0 / 5.0),
    SQUARE_1_1(1.0),
    CUSTOM(null)
}

enum class CropDragHandle {
    NONE,
    BODY,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    LEFT_EDGE,
    TOP_EDGE,
    RIGHT_EDGE,
    BOTTOM_EDGE
}

data class SmartCropState(
    val sourceWidth: Int,
    val sourceHeight: Int,
    val selectedRatio: CropAspectRatio,
    val normalizedCrop: CropRect
)

data class CropPixelDimensions(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

data class PixelCropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

data class CropMovementAvailability(
    val canMoveLeft: Boolean,
    val canMoveRight: Boolean,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
    val canCenter: Boolean
)

data class SmartCropUiState(
    val isOpen: Boolean = false,
    val cropState: SmartCropState? = null,
    val outputAvailable: Boolean = true
)
