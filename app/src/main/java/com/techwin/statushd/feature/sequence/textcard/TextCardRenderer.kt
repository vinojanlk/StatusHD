package com.techwin.statushd.feature.sequence.textcard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import com.techwin.statushd.feature.sequence.SequenceTextCardItem

sealed interface TextCardRenderResult {
    data class Success(val bitmap: Bitmap) : TextCardRenderResult
    data class Failure(val reason: String) : TextCardRenderResult
}

object TextCardRenderer {
    // verified deep charcoal
    private const val BACKGROUND_COLOR = 0xFF121212.toInt()
    // narrow amber accent
    private const val ACCENT_COLOR = 0xFFFFC107.toInt()

    fun render(item: SequenceTextCardItem): TextCardRenderResult {
        val layoutResult = TextCardLayoutPolicy.calculateSignalLayout(item.title)
        if (layoutResult is LayoutResult.CannotFit) {
            return TextCardRenderResult.Failure("CannotFit")
        }
        val layout = (layoutResult as LayoutResult.Success).layout

        try {
            val bitmap = Bitmap.createBitmap(layout.canvasWidth, layout.canvasHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(BACKGROUND_COLOR)

            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ACCENT_COLOR
            }
            canvas.drawRect(layout.accentBounds, accentPaint)

            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = layout.titleSizePx
            }

            val fm = textPaint.fontMetrics
            val lineHeight = fm.descent - fm.ascent
            var y = layout.titleBounds.top - fm.ascent

            val lines = layout.formattedTitle.split('\n')
            for (line in lines) {
                canvas.drawText(line, layout.titleBounds.left.toFloat(), y, textPaint)
                y += lineHeight
            }

            return TextCardRenderResult.Success(bitmap)
        } catch (e: Exception) {
            return TextCardRenderResult.Failure(e.message ?: "Unknown render error")
        }
    }
}
