package com.techwin.statushd

enum class CaptionIdeaCategory {
    MOMENTS,
    TRAVEL,
    CELEBRATION,
    MOTIVATION,
    TECH,
    MINIMAL
}

data class CaptionIdea(
    val id: String,
    val text: String,
    val category: CaptionIdeaCategory,
    val supportedStyles: Set<PhotoCaptionStyle>
)
