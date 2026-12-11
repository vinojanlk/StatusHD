package com.techwin.statushd.feature.sequence.textcard

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint
import com.techwin.statushd.feature.sequence.TextCardStyle

enum class FontFamily { SANS_SERIF, SERIF, MONOSPACE }

data class TextCardLayout(
    val canvasWidth: Int,
    val canvasHeight: Int,
    val safeBounds: Rect,
    val accentBounds: Rect,
    val titleBounds: Rect,
    val titleSizePx: Float,
    val lineCount: Int,
    val formattedTitle: String,
    val style: TextCardStyle,
    val backgroundColor: Int,
    val titleColor: Int,
    val accentColor: Int,
    val fontFamily: FontFamily,
    val promptMarkerBounds: Rect?,
    val promptMarkerText: String?
)

sealed interface LayoutResult {
    data class Success(val layout: TextCardLayout) : LayoutResult
    data object CannotFit : LayoutResult
}

object TextCardLayoutPolicy {
    const val CANVAS_WIDTH = 1080
    const val CANVAS_HEIGHT = 1920

    fun calculateLayout(title: String, style: TextCardStyle): LayoutResult {
        val safeMarginX = (CANVAS_WIDTH * 0.06f).toInt()
        val safeMarginY = (CANVAS_HEIGHT * 0.06f).toInt()
        val safeBounds = Rect(safeMarginX, safeMarginY, CANVAS_WIDTH - safeMarginX, CANVAS_HEIGHT - safeMarginY)

        val displayTitle = when (style) {
            TextCardStyle.SIGNAL -> title.uppercase()
            TextCardStyle.JOURNAL, TextCardStyle.TERMINAL -> title // Preserve user-entered casing
        }

        val typefaceType = when (style) {
            TextCardStyle.SIGNAL -> Typeface.SANS_SERIF
            TextCardStyle.JOURNAL -> Typeface.SERIF
            TextCardStyle.TERMINAL -> Typeface.MONOSPACE
        }

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(typefaceType, Typeface.BOLD)
        }

        val startSize = CANVAS_WIDTH * 0.11f
        val minSize = CANVAS_WIDTH * 0.05f

        var currentSize = startSize
        val gap = (CANVAS_WIDTH * 0.04f).toInt()

        // Horizontal budget calculation based on style geometry
        val accentWidth = when (style) {
            TextCardStyle.SIGNAL -> (CANVAS_WIDTH * 0.02f).toInt()
            TextCardStyle.JOURNAL -> 0 // Horizontal rule above, not side
            TextCardStyle.TERMINAL -> 0 // Border panel goes outside, but prompt is on side
        }

        // Terminal has a "> " prompt. We will measure it dynamically, but we need an estimate for max width.
        // We measure it inside the sizing loop accurately.

        var textHeight = 0f
        var textWidth = 0f
        var maxTotalHeight = 0f
        var promptWidth = 0f

        while (currentSize >= minSize) {
            paint.textSize = currentSize
            val fm = paint.fontMetrics
            val lineHeight = fm.descent - fm.ascent

            promptWidth = if (style == TextCardStyle.TERMINAL) paint.measureText("> ") else 0f

            val horizontalDecoration = when (style) {
                TextCardStyle.SIGNAL -> (accentWidth + gap).toFloat()
                TextCardStyle.TERMINAL -> promptWidth // gap not needed since "> " has space
                TextCardStyle.JOURNAL -> 0f
            }

            val textMaxWidth = safeBounds.width().toFloat() - horizontalDecoration

            var fits = true
            var currentTotalHeight = 0f
            var maxLineWidth = 0f

            val lines = displayTitle.split('\n')
            for (line in lines) {
                val w = paint.measureText(line)
                if (w > textMaxWidth) {
                    fits = false
                    break
                }
                if (w > maxLineWidth) maxLineWidth = w
                currentTotalHeight += lineHeight
            }

            // Vertical decoration height check
            val verticalDecoration = when (style) {
                TextCardStyle.JOURNAL -> (CANVAS_HEIGHT * 0.01f) + gap // Thin rule + gap above
                TextCardStyle.TERMINAL -> gap * 2f // Top/bottom padding for panel
                TextCardStyle.SIGNAL -> 0f
            }

            if (fits && (currentTotalHeight + verticalDecoration) <= safeBounds.height()) {
                textHeight = currentTotalHeight
                textWidth = maxLineWidth
                maxTotalHeight = currentTotalHeight + verticalDecoration
                break
            }
            currentSize -= 2f
        }

        if (currentSize < minSize) {
            return LayoutResult.CannotFit
        }

        val top = when (style) {
            TextCardStyle.SIGNAL -> safeBounds.top + (safeBounds.height() - maxTotalHeight) / 2f
            TextCardStyle.JOURNAL -> safeBounds.bottom - maxTotalHeight // Lower-left composition
            TextCardStyle.TERMINAL -> safeBounds.top.toFloat() // Upper-left composition
        }

        val accentBounds: Rect
        val titleBounds: Rect
        var promptMarkerBounds: Rect? = null
        var promptMarkerText: String? = null

        when (style) {
            TextCardStyle.SIGNAL -> {
                accentBounds = Rect(
                    safeBounds.left,
                    top.toInt(),
                    safeBounds.left + accentWidth,
                    (top + textHeight).toInt()
                )
                titleBounds = Rect(
                    accentBounds.right + gap,
                    top.toInt(),
                    (accentBounds.right + gap + textWidth).toInt(),
                    (top + textHeight).toInt()
                )
            }
            TextCardStyle.JOURNAL -> {
                val ruleHeight = (CANVAS_HEIGHT * 0.005f).toInt().coerceAtLeast(2)
                accentBounds = Rect(
                    safeBounds.left,
                    top.toInt(),
                    safeBounds.left + (CANVAS_WIDTH * 0.2f).toInt(), // Rule length is 20% of width
                    top.toInt() + ruleHeight
                )
                titleBounds = Rect(
                    safeBounds.left,
                    accentBounds.bottom + gap,
                    (safeBounds.left + textWidth).toInt(),
                    (accentBounds.bottom + gap + textHeight).toInt()
                )
            }
            TextCardStyle.TERMINAL -> {
                // Border panel encompassing prompt and title with padding
                accentBounds = Rect(
                    safeBounds.left,
                    top.toInt(),
                    (safeBounds.left + promptWidth + textWidth + gap).toInt(),
                    (top + gap * 2 + textHeight).toInt()
                )
                promptMarkerBounds = Rect(
                    safeBounds.left + (gap / 2),
                    (top + gap).toInt(),
                    (safeBounds.left + (gap / 2) + promptWidth).toInt(),
                    (top + gap + textHeight).toInt()
                )
                promptMarkerText = "> "
                titleBounds = Rect(
                    promptMarkerBounds.right,
                    (top + gap).toInt(),
                    (promptMarkerBounds.right + textWidth).toInt(),
                    (top + gap + textHeight).toInt()
                )
            }
        }

        val lines = displayTitle.split('\n')

        return LayoutResult.Success(TextCardLayout(
            canvasWidth = CANVAS_WIDTH,
            canvasHeight = CANVAS_HEIGHT,
            safeBounds = safeBounds,
            accentBounds = accentBounds,
            titleBounds = titleBounds,
            titleSizePx = currentSize,
            lineCount = lines.size,
            formattedTitle = displayTitle,
            style = style,
            backgroundColor = when(style) {
                TextCardStyle.SIGNAL -> 0xFF121212.toInt()
                TextCardStyle.JOURNAL -> 0xFFF3EBDD.toInt()
                TextCardStyle.TERMINAL -> 0xFF0B0F10.toInt()
            },
            titleColor = when(style) {
                TextCardStyle.SIGNAL -> 0xFFFFFFFF.toInt()
                TextCardStyle.JOURNAL -> 0xFF22201D.toInt()
                TextCardStyle.TERMINAL -> 0xFF70F5C4.toInt()
            },
            accentColor = when(style) {
                TextCardStyle.SIGNAL -> 0xFFFFC107.toInt()
                TextCardStyle.JOURNAL -> 0xFFA77A33.toInt()
                TextCardStyle.TERMINAL -> 0xFF42C7D9.toInt()
            },
            fontFamily = when(style) {
                TextCardStyle.SIGNAL -> FontFamily.SANS_SERIF
                TextCardStyle.JOURNAL -> FontFamily.SERIF
                TextCardStyle.TERMINAL -> FontFamily.MONOSPACE
            },
            promptMarkerBounds = promptMarkerBounds,
            promptMarkerText = promptMarkerText
        ))
    }

    // Keep original method for compatibility during refactoring
    fun calculateSignalLayout(title: String): LayoutResult = calculateLayout(title, TextCardStyle.SIGNAL)
}
