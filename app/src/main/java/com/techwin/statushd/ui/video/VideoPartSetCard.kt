package com.techwin.statushd.ui.video

import android.content.Context
import android.content.res.Configuration
import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.techwin.statushd.R
import com.techwin.statushd.feature.video.VideoDurationFormatter
import com.techwin.statushd.feature.video.VideoPartAvailability
import com.techwin.statushd.feature.video.VideoPartItem
import com.techwin.statushd.feature.video.VideoPartSet
import com.techwin.statushd.feature.video.VideoPartSetPolicy
import com.techwin.statushd.ui.components.StatusPrimaryButton
import com.techwin.statushd.ui.components.TonalBadge
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion

@Composable
fun VideoPartSetCard(
    partSet: VideoPartSet,
    isShareActionPending: Boolean,
    onOpenPart: (VideoPartItem) -> Unit,
    onSharePart: (VideoPartItem) -> Unit,
    onShareAll: () -> Unit,
    onPrepareAnother: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onClose: () -> Unit = onPrepareAnother,
    onSharePrivacySafeCopy: (VideoPartItem) -> Unit = {}
) {
    val context = LocalContext.current
    val reducedMotion = rememberFlowDeckReducedMotion()
    val entryKey = remember(partSet.parts) { partSet.parts.map { it.stableId } }
    var entryVisible by remember(entryKey) { mutableStateOf(reducedMotion) }

    LaunchedEffect(entryKey, reducedMotion) {
        entryVisible = true
    }

    val summaryDurationMs = if (reducedMotion) 0 else 200
    val summaryAlpha by animateFloatAsState(
        targetValue = if (entryVisible) 1f else 0f,
        animationSpec = tween(durationMillis = summaryDurationMs),
        label = "VideoPartSetSummaryAlpha"
    )

    val isOrientationLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        val useLandscapeSplit = isOrientationLandscape || (maxWidth > maxHeight && maxWidth >= 520.dp)

        if (useLandscapeSplit) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OrderedPartsList(
                        parts = partSet.parts,
                        entryVisible = entryVisible,
                        reducedMotion = reducedMotion,
                        isShareActionPending = isShareActionPending,
                        onOpenPart = onOpenPart,
                        onSharePart = onSharePart,
                        onSharePrivacySafeCopy = onSharePrivacySafeCopy
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                Column(
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .graphicsLayer { alpha = summaryAlpha },
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    VideoResultHeader(onBack = onBack, onClose = onClose)
                    VideoPartSetSummaryHeader(partSet = partSet, context = context)
                    VideoPartSetActions(
                        partSet = partSet,
                        isShareActionPending = isShareActionPending,
                        onShareAll = onShareAll,
                        onPrepareAnother = onPrepareAnother
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                VideoResultHeader(onBack = onBack, onClose = onClose)

                Column(
                    modifier = Modifier.graphicsLayer { alpha = summaryAlpha },
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VideoPartSetSummaryHeader(partSet = partSet, context = context)
                }

                OrderedPartsList(
                    parts = partSet.parts,
                    entryVisible = entryVisible,
                    reducedMotion = reducedMotion,
                    isShareActionPending = isShareActionPending,
                    onOpenPart = onOpenPart,
                    onSharePart = onSharePart,
                    onSharePrivacySafeCopy = onSharePrivacySafeCopy
                )

                VideoPartSetActions(
                    partSet = partSet,
                    isShareActionPending = isShareActionPending,
                    onShareAll = onShareAll,
                    onPrepareAnother = onPrepareAnother
                )

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun VideoResultHeader(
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
                contentDescription = "Back to video editor"
            )
        }

        Text(
            text = "Video Ready",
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
                contentDescription = "Close and return to home"
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoPartSetSummaryHeader(
    partSet: VideoPartSet,
    context: Context
) {
    val countText = if (partSet.totalParts == 1) {
        stringResource(R.string.video_part_set_single_summary)
    } else {
        stringResource(R.string.video_part_set_multi_summary, partSet.totalParts)
    }

    val headingCd = buildString {
        append("Video ready. ")
        append(countText)
        append(".")
        if (partSet.unavailableParts > 0) {
            append(" ${partSet.availableParts} available.")
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        heading()
                        contentDescription = headingCd
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (partSet.availableParts > 0) {
                            Icons.Default.CheckCircle
                        } else {
                            Icons.Default.WarningAmber
                        },
                        contentDescription = null,
                        tint = if (partSet.availableParts > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = stringResource(R.string.video_ready_heading),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = countText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (partSet.unavailableParts > 0) {
                val statusText = if (partSet.availableParts == 0) {
                    stringResource(R.string.video_part_set_none_available)
                } else {
                    stringResource(
                        R.string.video_part_set_partial_availability,
                        partSet.availableParts,
                        partSet.unavailableParts
                    )
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium
                )
            }

            val totalDurationText = VideoDurationFormatter.format(partSet.totalDurationMs)
            val totalSizeText = partSet.totalBytes?.takeIf { it > 0L }?.let {
                Formatter.formatShortFileSize(context, it)
            }

            if (partSet.modeLabel.isNotBlank() || totalDurationText != null || totalSizeText != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (partSet.modeLabel.isNotBlank()) {
                        TonalBadge(text = partSet.modeLabel)
                    }
                    if (totalDurationText != null) {
                        TonalBadge(
                            text = totalDurationText,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (totalSizeText != null) {
                        TonalBadge(
                            text = totalSizeText,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderedPartsList(
    parts: List<VideoPartItem>,
    entryVisible: Boolean,
    reducedMotion: Boolean,
    isShareActionPending: Boolean,
    onOpenPart: (VideoPartItem) -> Unit,
    onSharePart: (VideoPartItem) -> Unit,
    onSharePrivacySafeCopy: (VideoPartItem) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        parts.forEachIndexed { index, part ->
            key(part.stableId) {
                val rowDelayMs = if (reducedMotion) 0 else (index * 25).coerceAtMost(100)
                val rowDurationMs = if (reducedMotion) 0 else 180
                val rowAlpha by animateFloatAsState(
                    targetValue = if (entryVisible) 1f else 0f,
                    animationSpec = tween(durationMillis = rowDurationMs, delayMillis = rowDelayMs),
                    label = "VideoPartRowAlpha_${part.ordinal}"
                )

                VideoPartRow(
                    part = part,
                    isShareActionPending = isShareActionPending,
                    onOpen = { onOpenPart(part) },
                    onShare = { onSharePart(part) },
                    onSharePrivacySafeCopy = { onSharePrivacySafeCopy(part) },
                    modifier = Modifier.graphicsLayer { alpha = rowAlpha }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoPartRow(
    part: VideoPartItem,
    isShareActionPending: Boolean,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSharePrivacySafeCopy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isAvailable = part.availability == VideoPartAvailability.AVAILABLE
    val durationText = if (isAvailable) VideoDurationFormatter.format(part.durationMs) else null
    val sizeText = if (isAvailable) {
        part.sizeBytes?.takeIf { it > 0L }?.let { Formatter.formatShortFileSize(context, it) }
    } else {
        null
    }
    val metricsText = listOfNotNull(durationText, sizeText).joinToString(" · ")

    val rowAccessibilityText = if (isAvailable) {
        buildString {
            append("Part ${part.ordinal} of ${part.total}.")
            val spokenDuration = VideoDurationFormatter.formatSpoken(part.durationMs)
            if (spokenDuration != null) {
                append(" Duration $spokenDuration.")
            }
            val spokenSize = formatSpokenSize(context, part.sizeBytes)
            if (spokenSize != null) {
                append(" Size $spokenSize.")
            }
            append(" Available.")
        }
    } else {
        "Part ${part.ordinal} of ${part.total}. Unavailable."
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isAvailable) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
            }
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isAvailable) {
                MaterialTheme.colorScheme.outlineVariant
            } else {
                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        contentDescription = rowAccessibilityText
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.video_part_row_label, part.ordinal, part.total),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (isAvailable) {
                    if (metricsText.isNotEmpty()) {
                        Text(
                            text = metricsText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.video_part_unavailable_label, part.ordinal),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            val rowPolicy = VideoPartSetPolicy.rowActionPolicy(part)
            if (rowPolicy.showOpen || rowPolicy.showShare || rowPolicy.showPrivacySafeShare) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (rowPolicy.showOpen) {
                        val openCd = stringResource(R.string.video_part_open_cd, part.ordinal)
                        FilledTonalButton(
                            onClick = onOpen,
                            enabled = !isShareActionPending,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .semantics { contentDescription = openCd },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.video_part_open_label))
                        }
                    }

                    if (rowPolicy.showShare) {
                        val shareCd = stringResource(R.string.video_part_share_cd, part.ordinal)
                        OutlinedButton(
                            onClick = onShare,
                            enabled = !isShareActionPending,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .semantics { contentDescription = shareCd },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.video_part_share_label))
                        }
                    }

                    if (rowPolicy.showPrivacySafeShare) {
                        val privacySafeCd = stringResource(R.string.privacy_safe_share_part_cd, part.ordinal)
                        OutlinedIconButton(
                            onClick = onSharePrivacySafeCopy,
                            enabled = !isShareActionPending,
                            modifier = Modifier
                                .size(48.dp)
                                .semantics { contentDescription = privacySafeCd },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoPartSetActions(
    partSet: VideoPartSet,
    isShareActionPending: Boolean,
    onShareAll: () -> Unit,
    onPrepareAnother: () -> Unit
) {
    val actionPolicy = VideoPartSetPolicy.uiActionPolicy(partSet)
    if (actionPolicy.showAggregateShare) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val buttonText = stringResource(
                R.string.video_part_share_all_main,
                actionPolicy.aggregateSharePartCount
            )
            val buttonCd = stringResource(
                R.string.video_part_share_all_main_cd,
                actionPolicy.aggregateSharePartCount
            )

            StatusPrimaryButton(
                text = buttonText,
                icon = Icons.Default.Share,
                enabled = !isShareActionPending,
                onClick = onShareAll,
                modifier = Modifier.semantics { contentDescription = buttonCd }
            )

            OutlinedButton(
                onClick = onPrepareAnother,
                enabled = !isShareActionPending,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(text = stringResource(R.string.video_prepare_another))
            }
        }
    } else {
        OutlinedButton(
            onClick = onPrepareAnother,
            enabled = !isShareActionPending,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(text = stringResource(R.string.video_prepare_another))
        }
    }
}

private fun formatSpokenSize(context: Context, sizeBytes: Long?): String? {
    if (sizeBytes == null || sizeBytes <= 0L) return null
    val formatted = Formatter.formatShortFileSize(context, sizeBytes).trim()
    if (formatted.isEmpty()) return null
    return formatted
        .replace(" GB", " gigabytes", ignoreCase = true)
        .replace(" MB", " megabytes", ignoreCase = true)
        .replace(" kB", " kilobytes", ignoreCase = true)
        .replace(" KB", " kilobytes", ignoreCase = true)
        .replace(" B", " bytes", ignoreCase = true)
}
