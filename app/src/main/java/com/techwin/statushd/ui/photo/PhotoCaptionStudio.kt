package com.techwin.statushd.ui.photo

import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techwin.statushd.PhotoCaptionAnchor
import com.techwin.statushd.PhotoCaptionBackground
import com.techwin.statushd.PhotoCaptionDraft
import com.techwin.statushd.PhotoCaptionLayoutInput
import com.techwin.statushd.PhotoCaptionLayoutPolicy
import com.techwin.statushd.PhotoCaptionPolicy
import com.techwin.statushd.PhotoCaptionStyle
import com.techwin.statushd.ProofPreviewLoader
import com.techwin.statushd.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhotoCaptionStudio(
    captionDraft: PhotoCaptionDraft,
    preparedOutputUri: Uri,
    outputWidth: Int,
    outputHeight: Int,
    onClose: () -> Unit,
    onUpdateText: (String) -> Unit,
    onUpdateStyle: (PhotoCaptionStyle) -> Unit,
    onUpdateAnchor: (PhotoCaptionAnchor) -> Unit,
    onUpdateSizeFraction: (Float) -> Unit,
    onUpdateBackground: (PhotoCaptionBackground) -> Unit,
    onResetDraft: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoadingPreview by remember { mutableStateOf(true) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    // Load preview bitmap safely off main thread
    LaunchedEffect(preparedOutputUri) {
        isLoadingPreview = true
        previewBitmap = withContext(Dispatchers.IO) {
            val loader = ProofPreviewLoader(context)
            when (val res = loader.load(preparedOutputUri, loader.recommendedMaxLongEdge())) {
                is com.techwin.statushd.ProofPreviewResult.Success -> res.bitmap
                else -> null
            }
        }
        isLoadingPreview = false
    }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmap = null
        }
    }

    val isDraftModified = captionDraft.text.isNotBlank()

    val handleClose = {
        if (isDraftModified) {
            showDiscardDialog = true
        } else {
            onClose()
        }
    }

    BackHandler {
        handleClose()
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
                (maxWidth > maxHeight && maxWidth >= 560.dp)

            if (isLandscape) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioHeader(onClose = handleClose)

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            PhotoPreviewBox(
                                bitmap = previewBitmap,
                                isLoading = isLoadingPreview,
                                captionDraft = captionDraft,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color.Black)
                            )
                            PreviewNoteBanner()
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            ControlsSection(
                                captionDraft = captionDraft,
                                onUpdateText = onUpdateText,
                                onUpdateStyle = onUpdateStyle,
                                onUpdateAnchor = onUpdateAnchor,
                                onUpdateSizeFraction = onUpdateSizeFraction,
                                onUpdateBackground = onUpdateBackground,
                                onResetDraft = onResetDraft,
                                onClose = handleClose
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    StudioHeader(onClose = handleClose)

                    PhotoPreviewBox(
                        bitmap = previewBitmap,
                        isLoading = isLoadingPreview,
                        captionDraft = captionDraft,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp, max = 340.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black)
                    )

                    PreviewNoteBanner()

                    ControlsSection(
                        captionDraft = captionDraft,
                        onUpdateText = onUpdateText,
                        onUpdateStyle = onUpdateStyle,
                        onUpdateAnchor = onUpdateAnchor,
                        onUpdateSizeFraction = onUpdateSizeFraction,
                        onUpdateBackground = onUpdateBackground,
                        onResetDraft = onResetDraft,
                        onClose = handleClose
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.photo_caption_discard_title)) },
            text = { Text(stringResource(R.string.photo_caption_discard_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        onResetDraft()
                        onClose()
                    }
                ) {
                    Text(stringResource(R.string.photo_caption_discard_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.photo_caption_keep_editing))
                }
            }
        )
    }
}

@Composable
private fun StudioHeader(
    onClose: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(R.string.photo_caption_studio_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )

        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClose()
            },
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close Caption Studio"
            )
        }
    }
}

@Composable
private fun PreviewNoteBanner() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Text(
                text = stringResource(R.string.photo_caption_preview_note),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun PhotoPreviewBox(
    bitmap: Bitmap?,
    isLoading: Boolean,
    captionDraft: PhotoCaptionDraft,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        if (isLoading || bitmap == null) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        } else {
            val containerWidthPx = constraints.maxWidth.toFloat()
            val containerHeightPx = constraints.maxHeight.toFloat()
            val imgWidthPx = bitmap.width.toFloat()
            val imgHeightPx = bitmap.height.toFloat()

            if (containerWidthPx > 0f && containerHeightPx > 0f && imgWidthPx > 0f && imgHeightPx > 0f) {
                val scale = minOf(containerWidthPx / imgWidthPx, containerHeightPx / imgHeightPx)
                val fittedW = imgWidthPx * scale
                val fittedH = imgHeightPx * scale
                val fittedLeft = (containerWidthPx - fittedW) / 2f
                val fittedTop = (containerHeightPx - fittedH) / 2f

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Prepared Photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Bounded Caption Overlay
                    if (captionDraft.text.isNotBlank()) {
                        CaptionOverlayView(
                            draft = captionDraft,
                            fittedWidthPx = fittedW,
                            fittedHeightPx = fittedH,
                            fittedLeftPx = fittedLeft,
                            fittedTopPx = fittedTop
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptionOverlayView(
    draft: PhotoCaptionDraft,
    fittedWidthPx: Float,
    fittedHeightPx: Float,
    fittedLeftPx: Float,
    fittedTopPx: Float
) {
    val density = LocalDensity.current

    val displayText = PhotoCaptionPolicy.applyCasing(draft.text, draft.style)
    val textToShow = if (draft.style == PhotoCaptionStyle.TERMINAL) "> $displayText" else displayText

    val (fontFamily, fontWeight, fontStyle, textColor, accentColor) = when (draft.style) {
        PhotoCaptionStyle.SIGNAL -> Tuple5(FontFamily.SansSerif, FontWeight.Bold, FontStyle.Normal, Color.White, Color(0xFFFFB300))
        PhotoCaptionStyle.JOURNAL -> Tuple5(FontFamily.Serif, FontWeight.Bold, FontStyle.Normal, Color(0xFFF5F0E6), Color(0xFFD4AF37))
        PhotoCaptionStyle.TERMINAL -> Tuple5(FontFamily.Monospace, FontWeight.Bold, FontStyle.Normal, Color(0xFF00FF66), Color(0xFF00FF66))
    }

    val fontSizeSp = with(density) {
        val rawPx = fittedWidthPx * PhotoCaptionPolicy.clampSizeFraction(draft.sizeFraction)
        val heightCapPx = fittedHeightPx * 0.15f
        val clampedPx = if (rawPx > heightCapPx) heightCapPx else rawPx
        (clampedPx / density.density).sp
    }

    val panelBackground = when (draft.background) {
        PhotoCaptionBackground.NONE -> Color.Transparent
        PhotoCaptionBackground.TRANSLUCENT -> Color.Black.copy(alpha = 0.65f)
        PhotoCaptionBackground.SOLID -> Color.Black
    }

    val (alignment, horizontalAlign) = when (draft.anchor) {
        PhotoCaptionAnchor.TOP_LEFT -> Pair(Alignment.TopStart, Alignment.Start)
        PhotoCaptionAnchor.TOP_CENTER -> Pair(Alignment.TopCenter, Alignment.CenterHorizontally)
        PhotoCaptionAnchor.TOP_RIGHT -> Pair(Alignment.TopEnd, Alignment.End)
        PhotoCaptionAnchor.CENTER_LEFT -> Pair(Alignment.CenterStart, Alignment.Start)
        PhotoCaptionAnchor.CENTER -> Pair(Alignment.Center, Alignment.CenterHorizontally)
        PhotoCaptionAnchor.CENTER_RIGHT -> Pair(Alignment.CenterEnd, Alignment.End)
        PhotoCaptionAnchor.BOTTOM_LEFT -> Pair(Alignment.BottomStart, Alignment.Start)
        PhotoCaptionAnchor.BOTTOM_CENTER -> Pair(Alignment.BottomCenter, Alignment.CenterHorizontally)
        PhotoCaptionAnchor.BOTTOM_RIGHT -> Pair(Alignment.BottomEnd, Alignment.End)
    }

    val paddingDp = with(density) { (fittedWidthPx * 0.05f / density.density).dp }

    val fittedWidthDp = with(density) { (fittedWidthPx / density.density).dp }
    val fittedHeightDp = with(density) { (fittedHeightPx / density.density).dp }
    val fittedLeftDp = with(density) { (fittedLeftPx / density.density).dp }
    val fittedTopDp = with(density) { (fittedTopPx / density.density).dp }

    Box(
        modifier = Modifier
            .offset(x = fittedLeftDp, y = fittedTopDp)
            .size(fittedWidthDp, fittedHeightDp)
            .padding(paddingDp),
        contentAlignment = alignment
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = panelBackground,
            contentColor = textColor,
            border = if (draft.style == PhotoCaptionStyle.TERMINAL && draft.background != PhotoCaptionBackground.NONE) {
                BorderStroke(1.dp, accentColor)
            } else null
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = horizontalAlign
            ) {
                Text(
                    text = textToShow,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontStyle = fontStyle,
                        fontSize = fontSizeSp,
                        color = textColor
                    ),
                    textAlign = when (alignment) {
                        Alignment.TopStart, Alignment.CenterStart, Alignment.BottomStart -> TextAlign.Start
                        Alignment.TopEnd, Alignment.CenterEnd, Alignment.BottomEnd -> TextAlign.End
                        else -> TextAlign.Center
                    }
                )
            }
        }
    }
}

private data class Tuple5<A, B, C, D, E>(
    val a: A, val b: B, val c: C, val d: D, val e: E
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlsSection(
    captionDraft: PhotoCaptionDraft,
    onUpdateText: (String) -> Unit,
    onUpdateStyle: (PhotoCaptionStyle) -> Unit,
    onUpdateAnchor: (PhotoCaptionAnchor) -> Unit,
    onUpdateSizeFraction: (Float) -> Unit,
    onUpdateBackground: (PhotoCaptionBackground) -> Unit,
    onResetDraft: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Caption TextField
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = captionDraft.text,
                onValueChange = { newText ->
                    val validation = PhotoCaptionPolicy.validateText(newText)
                    if (newText.isEmpty() || validation == com.techwin.statushd.PhotoCaptionValidation.VALID || newText.length <= 200) {
                        onUpdateText(newText)
                    }
                },
                label = { Text(stringResource(R.string.photo_caption_text_label)) },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 4,
                shape = RoundedCornerShape(16.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                val charCount = captionDraft.text.codePointCount(0, captionDraft.text.length)
                val lineCount = if (captionDraft.text.isEmpty()) 0 else captionDraft.text.split('\n', '\r').size
                Text(
                    text = "$charCount/200 code points • $lineCount/4 lines",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (charCount > 200 || lineCount > 4) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Caption Ideas Panel Integration
        CaptionIdeasPanel(
            currentCaption = captionDraft.text,
            currentStyle = captionDraft.style,
            onInsert = { insertedIdea -> onUpdateText(insertedIdea) }
        )

        // Style Selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.photo_caption_style_label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PhotoCaptionStyle.entries.forEach { style ->
                    val isSelected = captionDraft.style == style
                    FilterChip(
                        selected = isSelected,
                        onClick = { onUpdateStyle(style) },
                        label = { Text(style.name) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Position 3x3 Anchor Selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.photo_caption_position_label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            AnchorGridSelector(
                selectedAnchor = captionDraft.anchor,
                onSelectAnchor = onUpdateAnchor
            )
        }

        // Text Size Slider
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.photo_caption_size_label),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${(captionDraft.sizeFraction * 100).toInt()}%",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = captionDraft.sizeFraction,
                onValueChange = { onUpdateSizeFraction(it) },
                valueRange = 0.03f..0.10f,
                steps = 7,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Background Selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.photo_caption_background_label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PhotoCaptionBackground.entries.forEach { bg ->
                    val isSelected = captionDraft.background == bg
                    FilterChip(
                        selected = isSelected,
                        onClick = { onUpdateBackground(bg) },
                        label = { Text(bg.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Reset Formatting & Close Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onResetDraft,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.photo_caption_reset))
            }

            OutlinedButton(
                onClick = onClose,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(stringResource(R.string.video_trim_close))
            }
        }
    }
}

@Composable
private fun AnchorGridSelector(
    selectedAnchor: PhotoCaptionAnchor,
    onSelectAnchor: (PhotoCaptionAnchor) -> Unit
) {
    val rows = listOf(
        listOf(PhotoCaptionAnchor.TOP_LEFT, PhotoCaptionAnchor.TOP_CENTER, PhotoCaptionAnchor.TOP_RIGHT),
        listOf(PhotoCaptionAnchor.CENTER_LEFT, PhotoCaptionAnchor.CENTER, PhotoCaptionAnchor.CENTER_RIGHT),
        listOf(PhotoCaptionAnchor.BOTTOM_LEFT, PhotoCaptionAnchor.BOTTOM_CENTER, PhotoCaptionAnchor.BOTTOM_RIGHT)
    )

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { anchor ->
                        val isSelected = selectedAnchor == anchor
                        val spokenName = anchor.name.lowercase().replace('_', ' ')
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { onSelectAnchor(anchor) }
                                .semantics {
                                    contentDescription = "$spokenName position"
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}
