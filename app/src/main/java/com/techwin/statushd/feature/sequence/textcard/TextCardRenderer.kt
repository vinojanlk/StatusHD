package com.techwin.statushd.feature.sequence.textcard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import com.techwin.statushd.feature.sequence.SequenceTextCardItem
import com.techwin.statushd.feature.sequence.TextCardStyle

sealed interface TextCardRenderResult {
    data class Success(val bitmap: Bitmap) : TextCardRenderResult
    data class Failure(val reason: String) : TextCardRenderResult
}

object TextCardRenderer {
    fun render(item: SequenceTextCardItem): TextCardRenderResult {
        val layoutResult = TextCardLayoutPolicy.calculateLayout(item.title, item.style)
        if (layoutResult is LayoutResult.CannotFit) {
            return TextCardRenderResult.Failure("CannotFit")
        }
        val layout = (layoutResult as LayoutResult.Success).layout

        try {
            val bitmap = Bitmap.createBitmap(layout.canvasWidth, layout.canvasHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(layout.backgroundColor)

            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layout.accentColor
            }

            // Draw accents (rule, border, or bar)
            if (layout.style == TextCardStyle.SIGNAL || layout.style == TextCardStyle.JOURNAL) {
                canvas.drawRect(layout.accentBounds, accentPaint)
            } else if (layout.style == TextCardStyle.TERMINAL) {
                accentPaint.style = Paint.Style.STROKE
                accentPaint.strokeWidth = 4f
                canvas.drawRect(layout.accentBounds, accentPaint)
            }

            val typefaceType = when (layout.fontFamily) {
                FontFamily.SANS_SERIF -> Typeface.SANS_SERIF
                FontFamily.SERIF -> Typeface.SERIF
                FontFamily.MONOSPACE -> Typeface.MONOSPACE
            }

            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layout.titleColor
                typeface = Typeface.create(typefaceType, Typeface.BOLD)
                textSize = layout.titleSizePx
            }

            val fm = textPaint.fontMetrics
            val lineHeight = fm.descent - fm.ascent
            var y = layout.titleBounds.top - fm.ascent

            // Draw Prompt Marker for Terminal
            if (layout.promptMarkerText != null && layout.promptMarkerBounds != null) {
                canvas.drawText(
                    layout.promptMarkerText,
                    layout.promptMarkerBounds.left.toFloat(),
                    layout.promptMarkerBounds.top - fm.ascent,
                    textPaint
                )
            }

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
