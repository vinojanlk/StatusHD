package com.techwin.statushd.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.techwin.statushd.R

@Composable
fun FrameForgeBrandMark(
    modifier: Modifier = Modifier,
    frameColor: Color = MaterialTheme.colorScheme.primary,
    accentColor: Color = MaterialTheme.colorScheme.secondary,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val w = size.width
            val h = size.height
            val strokePx = w * 0.14f

            drawRoundRect(
                color = frameColor,
                topLeft = Offset(w * 0.1f, h * 0.1f),
                size = Size(w * 0.68f, h * 0.8f),
                cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                style = Stroke(width = strokePx)
            )

            val chevron = Path().apply {
                moveTo(w * 0.45f, h * 0.28f)
                lineTo(w * 0.62f, h * 0.28f)
                lineTo(w * 0.90f, h * 0.50f)
                lineTo(w * 0.62f, h * 0.72f)
                lineTo(w * 0.45f, h * 0.72f)
                lineTo(w * 0.72f, h * 0.50f)
                close()
            }
            drawPath(path = chevron, color = accentColor)
        }
    }
}

@Composable
fun FrameForgeBrandHeader(
    showTagline: Boolean,
    modifier: Modifier = Modifier,
    isHeading: Boolean = false
) {
    val appName = stringResource(R.string.app_name)
    val tagline = stringResource(R.string.brand_tagline)

    Column(modifier = modifier) {
        Text(
            text = appName,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (isHeading) Modifier.semantics { heading() } else Modifier
        )
        if (showTagline) {
            Text(
                text = tagline,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
