package com.techwin.statushd.feature.sequence.textcard

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint

data class TextCardLayout(
    val canvasWidth: Int,
    val canvasHeight: Int,
    val safeBounds: Rect,
    val accentBounds: Rect,
    val titleBounds: Rect,
    val titleSizePx: Float,
    val lineCount: Int,
    val formattedTitle: String
)

sealed interface LayoutResult {
    data class Success(val layout: TextCardLayout) : LayoutResult
    data object CannotFit : LayoutResult
}

object TextCardLayoutPolicy {
    const val CANVAS_WIDTH = 1080
    const val CANVAS_HEIGHT = 1920

    fun calculateSignalLayout(title: String): LayoutResult {
        val safeMarginX = (CANVAS_WIDTH * 0.06f).toInt()
        val safeMarginY = (CANVAS_HEIGHT * 0.06f).toInt()

        val safeBounds = Rect(safeMarginX, safeMarginY, CANVAS_WIDTH - safeMarginX, CANVAS_HEIGHT - safeMarginY)

        val displayTitle = title.uppercase()
        val lines = displayTitle.split('\n')
        val lineCount = lines.size

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val startSize = CANVAS_WIDTH * 0.11f
        val minSize = CANVAS_WIDTH * 0.05f

        var currentSize = startSize
        val accentWidth = (CANVAS_WIDTH * 0.02f).toInt()
        val gap = (CANVAS_WIDTH * 0.04f).toInt()
        val textMaxWidth = safeBounds.width() - accentWidth - gap

        var textHeight = 0f
        var textWidth = 0f

        while (currentSize >= minSize) {
            paint.textSize = currentSize
            var fits = true
            var currentTotalHeight = 0f
            var maxLineWidth = 0f
            val fm = paint.fontMetrics
            val lineHeight = fm.descent - fm.ascent

            for (line in lines) {
                val w = paint.measureText(line)
                if (w > textMaxWidth) {
                    fits = false
                    break
                }
                if (w > maxLineWidth) maxLineWidth = w
                currentTotalHeight += lineHeight
            }

            if (fits && currentTotalHeight <= safeBounds.height()) {
                textHeight = currentTotalHeight
                textWidth = maxLineWidth
                break
            }

            currentSize -= 2f
        }

        if (currentSize < minSize) {
            return LayoutResult.CannotFit
        }

        val totalHeight = textHeight
        val top = safeBounds.top + (safeBounds.height() - totalHeight) / 2f

        val accentBounds = Rect(
            safeBounds.left,
            top.toInt(),
            safeBounds.left + accentWidth,
            (top + totalHeight).toInt()
        )

        val titleBounds = Rect(
            accentBounds.right + gap,
            top.toInt(),
            (accentBounds.right + gap + textWidth).toInt(),
            (top + totalHeight).toInt()
        )

        return LayoutResult.Success(TextCardLayout(
            canvasWidth = CANVAS_WIDTH,
            canvasHeight = CANVAS_HEIGHT,
            safeBounds = safeBounds,
            accentBounds = accentBounds,
            titleBounds = titleBounds,
            titleSizePx = currentSize,
            lineCount = lineCount,
            formattedTitle = displayTitle
        ))
    }
}
