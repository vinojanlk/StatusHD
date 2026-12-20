package com.techwin.statushd.ui.photo

import android.content.res.Configuration
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.techwin.statushd.PhotoProofUiState
import com.techwin.statushd.ProofFacts
import com.techwin.statushd.ProofFactsCalculator
import com.techwin.statushd.ProofPairPreviewResult
import com.techwin.statushd.ProofPreviewBounds
import com.techwin.statushd.ProofPreviewResult
import com.techwin.statushd.ProofRevealPolicy
import com.techwin.statushd.ProofViewMode
import com.techwin.statushd.R
import com.techwin.statushd.ui.components.FlowDeckMotion

private enum class PreviewLoadStatus {
    LOADING,
    READY,
    UNAVAILABLE,
    DECODE_FAILED
}

@Composable
fun PhotoProofDeck(
    proofState: PhotoProofUiState,
    outputUri: Uri,
    outputWidth: Int,
    outputHeight: Int,
    outputSize: Long,
    loadPreviews: suspend (maxLongEdgePx: Int) -> ProofPairPreviewResult,
    onClose: () -> Unit,
    onSelectViewMode: (ProofViewMode) -> Unit,
    onOpenOutput: () -> Unit,
    onShareOutput: () -> Unit,
    onPrepareAnother: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = onClose,
    onSharePrivacySafeCopy: () -> Unit = {},
    onPreviewCrop: (() -> Unit)? = null,
    onAddCaption: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current

    var dividerFraction by rememberSaveable {
        mutableFloatStateOf(ProofRevealPolicy.DEFAULT_DIVIDER_FRACTION)
    }
    var sourceBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var outputBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var sourceStatus by remember { mutableStateOf(PreviewLoadStatus.LOADING) }
    var outputStatus by remember { mutableStateOf(PreviewLoadStatus.LOADING) }
    var hasAnnouncedReady by remember { mutableStateOf(false) }

    DisposableEffect(outputUri) {
        onDispose {
            sourceBitmap = null
            outputBitmap = null
        }
    }

    LaunchedEffect(outputUri, proofState.isOpen) {
        if (!proofState.isOpen) {
            sourceBitmap = null
            outputBitmap = null
            return@LaunchedEffect
        }
        sourceStatus = PreviewLoadStatus.LOADING
        outputStatus = PreviewLoadStatus.LOADING

        val result = loadPreviews(ProofPreviewBounds.DEFAULT_MAX_LONG_EDGE_PX)
        when (val src = result.source) {
            is ProofPreviewResult.Success -> {
                sourceBitmap = src.bitmap.asImageBitmap()
                sourceStatus = PreviewLoadStatus.READY
            }
            is ProofPreviewResult.Unavailable -> {
                sourceBitmap = null
                sourceStatus = PreviewLoadStatus.UNAVAILABLE
            }
            is ProofPreviewResult.DecodeFailed -> {
                sourceBitmap = null
                sourceStatus = PreviewLoadStatus.DECODE_FAILED
            }
        }

        when (val out = result.output) {
            is ProofPreviewResult.Success -> {
                outputBitmap = out.bitmap.asImageBitmap()
                outputStatus = PreviewLoadStatus.READY
            }
            is ProofPreviewResult.Unavailable -> {
                outputBitmap = null
                outputStatus = PreviewLoadStatus.UNAVAILABLE
            }
            is ProofPreviewResult.DecodeFailed -> {
                outputBitmap = null
                outputStatus = PreviewLoadStatus.DECODE_FAILED
            }
        }

        if (!hasAnnouncedReady && outputStatus == PreviewLoadStatus.READY) {
            hasAnnouncedReady = true
        }
    }

    val effectiveFacts = proofState.facts ?: ProofFactsCalculator.calculate(
        sourceWidth = null,
        sourceHeight = null,
        sourceBytes = null,
        outputWidth = outputWidth,
        outputHeight = outputHeight,
        outputBytes = outputSize,
        modeLabel = stringResource(R.string.proof_unknown_metric)
    )

    val effectiveSourceAvailable = proofState.sourceAvailable && sourceStatus != PreviewLoadStatus.UNAVAILABLE
    val effectiveOutputAvailable = proofState.outputAvailable && outputStatus != PreviewLoadStatus.UNAVAILABLE
    val effectiveMode = if (!effectiveSourceAvailable && effectiveOutputAvailable) {
        ProofViewMode.PREPARED
    } else {
        proofState.viewMode
    }

    val segmentTransitionMs = FlowDeckMotion.resolveDuration(180, reducedMotion)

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
                    ProofDeckHeader(onBack = onBack, onClose = onClose)

                    if (hasAnnouncedReady) {
                        ProofComparisonReadyAnnouncement()
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ProofComparisonViewport(
                            viewMode = effectiveMode,
                            dividerFraction = dividerFraction,
                            onDividerFractionChange = {
                                dividerFraction = ProofRevealPolicy.clampFraction(it)
                            },
                            sourceBitmap = sourceBitmap,
                            outputBitmap = outputBitmap,
                            sourceStatus = sourceStatus,
                            outputStatus = outputStatus,
                            sourceAvailable = effectiveSourceAvailable,
                            outputAvailable = effectiveOutputAvailable,
                            segmentTransitionMs = segmentTransitionMs,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ProofModeSegmentedControls(
                                selectedMode = effectiveMode,
                                sourceAvailable = effectiveSourceAvailable,
                                outputAvailable = effectiveOutputAvailable,
                                onSelectMode = onSelectViewMode
                            )

                            ProofFallbackBanner(
                                sourceAvailable = effectiveSourceAvailable,
                                outputAvailable = effectiveOutputAvailable,
                                sourceStatus = sourceStatus,
                                outputStatus = outputStatus
                            )

                            ProofFactsPanel(
                                facts = effectiveFacts,
                                sourceAvailable = effectiveSourceAvailable,
                                outputAvailable = effectiveOutputAvailable,
                                formatBytes = { bytes -> Formatter.formatShortFileSize(context, bytes) }
                            )

                            ProofActionsPanel(
                                outputAvailable = effectiveOutputAvailable,
                                onPreviewCrop = onPreviewCrop,
                                onAddCaption = onAddCaption,
                                onOpenOutput = onOpenOutput,
                                onShareOutput = onShareOutput,
                                onSharePrivacySafeCopy = onSharePrivacySafeCopy,
                                onPrepareAnother = onPrepareAnother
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
                    ProofDeckHeader(onBack = onBack, onClose = onClose)

                    if (hasAnnouncedReady) {
                        ProofComparisonReadyAnnouncement()
                    }

                    ProofComparisonViewport(
                        viewMode = effectiveMode,
                        dividerFraction = dividerFraction,
                        onDividerFractionChange = {
                            dividerFraction = ProofRevealPolicy.clampFraction(it)
                        },
                        sourceBitmap = sourceBitmap,
                        outputBitmap = outputBitmap,
                        sourceStatus = sourceStatus,
                        outputStatus = outputStatus,
                        sourceAvailable = effectiveSourceAvailable,
                        outputAvailable = effectiveOutputAvailable,
                        segmentTransitionMs = segmentTransitionMs,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp, max = 360.dp)
                    )

                    ProofModeSegmentedControls(
                        selectedMode = effectiveMode,
                        sourceAvailable = effectiveSourceAvailable,
                        outputAvailable = effectiveOutputAvailable,
                        isCropped = effectiveFacts?.isCropped == true,
                        onSelectMode = onSelectViewMode
                    )

                    ProofFallbackBanner(
                        sourceAvailable = effectiveSourceAvailable,
                        outputAvailable = effectiveOutputAvailable,
                        sourceStatus = sourceStatus,
                        outputStatus = outputStatus,
                        isCropped = effectiveFacts?.isCropped == true
                    )

                    ProofFactsPanel(
                        facts = effectiveFacts,
                        sourceAvailable = effectiveSourceAvailable,
                        outputAvailable = effectiveOutputAvailable,
                        formatBytes = { bytes -> Formatter.formatShortFileSize(context, bytes) }
                    )

                    ProofActionsPanel(
                        outputAvailable = effectiveOutputAvailable,
                        onPreviewCrop = onPreviewCrop,
                        onAddCaption = onAddCaption,
                        onOpenOutput = onOpenOutput,
                        onShareOutput = onShareOutput,
                        onSharePrivacySafeCopy = onSharePrivacySafeCopy,
                        onPrepareAnother = onPrepareAnother
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun ProofDeckHeader(
    onBack: () -> Unit,
    onClose: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onBack()
            },
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back to photo editor"
            )
        }

        Text(
            text = stringResource(R.string.proof_deck_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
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
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.proof_close_cd)
            )
        }
    }
}

@Composable
private fun ProofComparisonReadyAnnouncement() {
    val announcement = stringResource(R.string.proof_comparison_ready_announcement)
    Box(
        modifier = Modifier
            .size(1.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = announcement
            }
    )
}

@Composable
private fun ProofComparisonViewport(
    viewMode: ProofViewMode,
    dividerFraction: Float,
    onDividerFractionChange: (Float) -> Unit,
    sourceBitmap: ImageBitmap?,
    outputBitmap: ImageBitmap?,
    sourceStatus: PreviewLoadStatus,
    outputStatus: PreviewLoadStatus,
    sourceAvailable: Boolean,
    outputAvailable: Boolean,
    segmentTransitionMs: Int,
    modifier: Modifier = Modifier
) {
    val comparisonCd = stringResource(R.string.proof_comparison_cd)
    val originalLabel = stringResource(R.string.proof_label_original)
    val preparedLabel = stringResource(R.string.proof_label_prepared)

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .semantics { contentDescription = comparisonCd },
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                !outputAvailable -> {
                    PreviewStatusPlaceholder(
                        message = stringResource(R.string.proof_output_unavailable),
                        isLoading = false
                    )
                }
                outputStatus == PreviewLoadStatus.LOADING -> {
                    PreviewStatusPlaceholder(
                        message = null,
                        isLoading = true
                    )
                }
                outputStatus == PreviewLoadStatus.DECODE_FAILED || outputBitmap == null -> {
                    PreviewStatusPlaceholder(
                        message = stringResource(R.string.proof_preview_failure),
                        isLoading = false
                    )
                }
                else -> {
                    AnimatedContent(
                        targetState = viewMode,
                        transitionSpec = {
                            fadeIn(tween(segmentTransitionMs)) togetherWith fadeOut(tween(segmentTransitionMs))
                        },
                        label = "ProofViewModeTransition",
                        modifier = Modifier.fillMaxSize()
                    ) { mode ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            when (mode) {
                                ProofViewMode.PREPARED -> {
                                    Image(
                                        bitmap = outputBitmap,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        alignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clearAndSetSemantics {}
                                    )
                                    ViewportCornerTag(
                                        text = preparedLabel,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(12.dp)
                                    )
                                }
                                ProofViewMode.ORIGINAL -> {
                                    val src = sourceBitmap
                                    if (src != null && sourceAvailable) {
                                        Image(
                                            bitmap = src,
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            alignment = Alignment.Center,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clearAndSetSemantics {}
                                        )
                                        ViewportCornerTag(
                                            text = originalLabel,
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(12.dp)
                                        )
                                    } else if (sourceStatus == PreviewLoadStatus.DECODE_FAILED) {
                                        PreviewStatusPlaceholder(
                                            message = stringResource(R.string.proof_preview_failure),
                                            isLoading = false
                                        )
                                    } else {
                                        Image(
                                            bitmap = outputBitmap,
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            alignment = Alignment.Center,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clearAndSetSemantics {}
                                        )
                                        ViewportCornerTag(
                                            text = preparedLabel,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(12.dp)
                                        )
                                    }
                                }
                                ProofViewMode.SPLIT -> {
                                    // Prepared layer (full)
                                    Image(
                                        bitmap = outputBitmap,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        alignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clearAndSetSemantics {}
                                    )

                                    val src = sourceBitmap
                                    if (src != null && sourceAvailable) {
                                        // Original layer (identical bounds, clipped by divider fraction)
                                        Image(
                                            bitmap = src,
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            alignment = Alignment.Center,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clearAndSetSemantics {}
                                                .drawWithContent {
                                                    val clipRight = size.width * ProofRevealPolicy.clampFraction(dividerFraction)
                                                    clipRect(right = clipRight) {
                                                        this@drawWithContent.drawContent()
                                                    }
                                                }
                                        )

                                        ViewportCornerTag(
                                            text = originalLabel,
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(12.dp)
                                        )

                                        ViewportCornerTag(
                                            text = preparedLabel,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(12.dp)
                                        )

                                        ProofRevealDivider(
                                            dividerFraction = dividerFraction,
                                            onFractionChange = onDividerFractionChange,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        ViewportCornerTag(
                                            text = preparedLabel,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewStatusPlaceholder(
    message: String?,
    isLoading: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator()
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.BrokenImage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                )
                if (!message.isNullOrBlank()) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewportCornerTag(
    text: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = Color.Black.copy(alpha = 0.65f),
        contentColor = Color.White
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ProofModeSegmentedControls(
    selectedMode: ProofViewMode,
    sourceAvailable: Boolean,
    outputAvailable: Boolean,
    isCropped: Boolean = false,
    onSelectMode: (ProofViewMode) -> Unit
) {
    val options = listOf(
        ProofViewMode.ORIGINAL to stringResource(R.string.proof_label_original),
        ProofViewMode.SPLIT to stringResource(R.string.proof_label_split),
        ProofViewMode.PREPARED to stringResource(R.string.proof_label_prepared)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (mode, label) ->
            val isSelected = selectedMode == mode
            val isEnabled = when (mode) {
                ProofViewMode.ORIGINAL, ProofViewMode.SPLIT -> sourceAvailable && outputAvailable && !isCropped
                ProofViewMode.PREPARED -> outputAvailable
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .selectable(
                        selected = isSelected,
                        enabled = isEnabled,
                        role = Role.Tab,
                        onClick = { onSelectMode(mode) }
                    ),
                shape = RoundedCornerShape(10.dp),
                color = when {
                    isSelected -> MaterialTheme.colorScheme.primary
                    else -> Color.Transparent
                },
                contentColor = when {
                    isSelected -> MaterialTheme.colorScheme.onPrimary
                    isEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }
            }
        }
    }
}

@Composable
private fun ProofFallbackBanner(
    sourceAvailable: Boolean,
    outputAvailable: Boolean,
    sourceStatus: PreviewLoadStatus,
    outputStatus: PreviewLoadStatus,
    isCropped: Boolean = false
) {
    val message = when {
        !outputAvailable -> stringResource(R.string.proof_output_unavailable)
        outputStatus == PreviewLoadStatus.DECODE_FAILED -> stringResource(R.string.proof_preview_failure)
        !sourceAvailable -> stringResource(R.string.proof_source_unavailable)
        sourceStatus == PreviewLoadStatus.DECODE_FAILED -> stringResource(R.string.proof_preview_failure)
        isCropped -> stringResource(R.string.proof_cropped_notice)
        else -> null
    } ?: return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun ProofFactsPanel(
    facts: ProofFacts,
    sourceAvailable: Boolean,
    outputAvailable: Boolean,
    formatBytes: (Long) -> String
) {
    val unknownText = stringResource(R.string.proof_unknown_metric)
    val originalSummary = if (!sourceAvailable) {
        unknownText
    } else {
        formatMetricSummary(
            width = facts.sourceWidth,
            height = facts.sourceHeight,
            bytes = facts.sourceBytes,
            formatBytes = formatBytes,
            unknownText = unknownText
        )
    }

    val preparedSummary = if (!outputAvailable) {
        unknownText
    } else {
        formatMetricSummary(
            width = facts.outputWidth,
            height = facts.outputHeight,
            bytes = facts.outputBytes,
            formatBytes = formatBytes,
            unknownText = unknownText
        )
    }

    val sizeChangeText = when {
        !sourceAvailable || !outputAvailable || facts.differencePercent == null -> unknownText
        facts.outputLarger -> stringResource(R.string.proof_output_larger, facts.differencePercent)
        facts.differenceBytes == 0L -> stringResource(R.string.proof_output_same_size)
        else -> stringResource(R.string.proof_output_smaller, facts.differencePercent)
    }

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.proof_facts_heading),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }
            )

            ProofFactRow(
                label = stringResource(R.string.proof_fact_original_label),
                value = originalSummary
            )
            ProofFactRow(
                label = stringResource(R.string.proof_fact_prepared_label),
                value = preparedSummary
            )
            ProofFactRow(
                label = stringResource(R.string.proof_fact_mode_label),
                value = facts.modeLabel
            )
            ProofFactRow(
                label = stringResource(R.string.proof_fact_size_change_label),
                value = sizeChangeText
            )
        }
    }
}

private fun formatMetricSummary(
    width: Int?,
    height: Int?,
    bytes: Long?,
    formatBytes: (Long) -> String,
    unknownText: String
): String {
    val dims = if (width != null && height != null && width > 0 && height > 0) {
        "$width × $height"
    } else {
        null
    }
    val sizeStr = if (bytes != null && bytes > 0L) {
        formatBytes(bytes)
    } else {
        null
    }
    return when {
        dims != null && sizeStr != null -> "$dims • $sizeStr"
        dims != null -> dims
        sizeStr != null -> sizeStr
        else -> unknownText
    }
}

@Composable
private fun ProofFactRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(0.42f)
                .padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
private fun ProofActionsPanel(
    outputAvailable: Boolean,
    onPreviewCrop: (() -> Unit)?,
    onAddCaption: (() -> Unit)?,
    onOpenOutput: () -> Unit,
    onShareOutput: () -> Unit,
    onSharePrivacySafeCopy: () -> Unit,
    onPrepareAnother: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (onPreviewCrop != null) {
            FilledTonalButton(
                onClick = onPreviewCrop,
                enabled = outputAvailable,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Crop,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.smart_crop_open_button),
                    maxLines = 2
                )
            }
        }

        if (onAddCaption != null) {
            FilledTonalButton(
                onClick = onAddCaption,
                enabled = outputAvailable,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.photo_caption_open_button),
                    maxLines = 2
                )
            }
        }

        FilledTonalButton(
            onClick = onOpenOutput,
            enabled = outputAvailable,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.proof_action_open),
                maxLines = 2
            )
        }

        Button(
            onClick = onShareOutput,
            enabled = outputAvailable,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.proof_action_share),
                maxLines = 2
            )
        }

        FilledTonalButton(
            onClick = onSharePrivacySafeCopy,
            enabled = outputAvailable,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Security,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.privacy_safe_share_button),
                maxLines = 2
            )
        }

        OutlinedButton(
            onClick = onPrepareAnother,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.proof_action_prepare_another),
                maxLines = 2
            )
        }
    }
}
