package com.techwin.statushd

data class PhotoCaptionDraft(
    val text: String,
    val style: PhotoCaptionStyle,
    val anchor: PhotoCaptionAnchor,
    val sizeFraction: Float,
    val background: PhotoCaptionBackground
)

enum class PhotoCaptionStyle {
    SIGNAL,
    JOURNAL,
    TERMINAL
}

enum class PhotoCaptionAnchor {
    TOP_LEFT,
    TOP_CENTER,
    TOP_RIGHT,
    CENTER_LEFT,
    CENTER,
    CENTER_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_CENTER,
    BOTTOM_RIGHT
}

enum class PhotoCaptionBackground {
    NONE,
    TRANSLUCENT,
    SOLID
}

enum class PhotoCaptionValidation {
    VALID,
    EMPTY_CAPTION,
    TOO_LONG,
    TOO_MANY_LINES,
    UNSUPPORTED_CHARACTER
}
