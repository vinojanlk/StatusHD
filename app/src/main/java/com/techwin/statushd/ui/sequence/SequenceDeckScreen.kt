package com.techwin.statushd.ui.sequence

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.techwin.statushd.R
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationsIntents
import com.techwin.statushd.feature.sequence.PhotoPreviewDuration
import com.techwin.statushd.feature.sequence.SequenceAvailability
import com.techwin.statushd.feature.sequence.SequenceDeckItem
import com.techwin.statushd.feature.sequence.SequenceDeckMode
import com.techwin.statushd.feature.sequence.SequenceDeckState
import com.techwin.statushd.feature.sequence.SequenceDeckViewModel
import com.techwin.statushd.feature.sequence.SequenceMediaType
import com.techwin.statushd.ui.components.FlowDeckMotion
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion
import java.util.concurrent.TimeUnit

/**
 * Sequence Deck Phase 1.
 *
 * Deck state is URI-free. [latestCreations] is the live Recent Creations list; it is
 * consulted transiently, immediately before Open/Share, to resolve a stable id to its
 * current output URI. That URI is never written back into desired deck state.
 */
@Composable
fun SequenceDeckScreen(
    viewModel: SequenceDeckViewModel,
    latestCreations: List<RecentCreation>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val reducedMotion = rememberFlowDeckReducedMotion()

    val resolveAvailable: (SequenceDeckItem?) -> RecentCreation? = { item ->
        item?.let { deckItem ->
            latestCreations.firstOrNull {
                it.id == deckItem.creationId &&
                    it.availability == RecentCreationAvailability.AVAILABLE
            }
        }
    }

    BackHandler {
        if (!viewModel.handleBackPress()) {
            onBack()
        }
    }

    when (uiState.mode) {
        SequenceDeckMode.BOARD -> {
            BoardContent(
                modifier = modifier,
                uiState = uiState,
                onBack = onBack,
                onPhotoDurationSelected = viewModel::setPhotoDuration,
                onPreviewAll = { viewModel.startPreview() },
                onShareAll = viewModel::startGuidedShare,
                onMoveEarlier = viewModel::moveEarlier,
                onMoveLater = viewModel::moveLater,
                onMoveToBeginning = viewModel::moveToBeginning,
                onMoveToEnd = viewModel::moveToEnd,
                onRemove = viewModel::remove,
                onPreviewItem = { item -> viewModel.startPreview(item.creationId) }
            )
        }

        SequenceDeckMode.PREVIEW -> {
            PreviewContent(
                uiState = uiState,
                reducedMotion = reducedMotion,
                resolveAvailable = resolveAvailable,
                onPrevious = viewModel::previewPrevious,
                onNext = viewModel::previewNext,
                onExit = viewModel::exitPreview,
                onOpen = { item -> openCreation(context, resolveAvailable(item)) }
            )
        }

        SequenceDeckMode.GUIDED_SHARE -> {
            GuidedShareContent(
                uiState = uiState,
                resolveAvailable = resolveAvailable,
                onShare = { item ->
                    val creation = resolveAvailable(item)
                    if (creation == null) {
                        viewModel.markCurrentUnavailable()
                    } else {
                        shareCreation(context, creation)
                        viewModel.markChooserActive(true)
                    }
                },
                onDone = viewModel::markCurrentCompleteAndContinue,
                onShareAgain = viewModel::shareCurrentAgain,
                onSkip = viewModel::skipCurrentItem,
                onUnavailable = viewModel::markCurrentUnavailable,
                onExit = viewModel::exitGuidedShare
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BoardContent(
    uiState: SequenceDeckState,
    onBack: () -> Unit,
    onPhotoDurationSelected: (Int) -> Unit,
    onPreviewAll: () -> Unit,
    onShareAll: () -> Unit,
    onMoveEarlier: (String) -> Unit,
    onMoveLater: (String) -> Unit,
    onMoveToBeginning: (String) -> Unit,
    onMoveToEnd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onPreviewItem: (SequenceDeckItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.sequence_deck_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.sequence_back),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SequenceDeckControls(
                photoDurationSeconds = uiState.photoDurationSeconds,
                onPhotoDurationSelected = onPhotoDurationSelected,
                isAllAuthoritative = uiState.isAllAuthoritative,
                totalDurationMs = uiState.totalDurationMs,
                onPreviewAll = onPreviewAll,
                onShareAll = onShareAll
            )

            if (uiState.noAvailableNotice) {
                Text(
                    text = stringResource(R.string.sequence_no_available),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(
                    items = uiState.items,
                    key = { _, item -> item.creationId }
                ) { index, item ->
                    SequenceDeckItemCard(
                        item = item,
                        index = index,
                        totalCount = uiState.items.size,
                        onMoveEarlier = { onMoveEarlier(item.creationId) },
                        onMoveLater = { onMoveLater(item.creationId) },
                        onMoveToBeginning = { onMoveToBeginning(item.creationId) },
                        onMoveToEnd = { onMoveToEnd(item.creationId) },
                        onRemove = { onRemove(item.creationId) },
                        onPreview = { onPreviewItem(item) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SequenceDeckControls(
    photoDurationSeconds: Int,
    onPhotoDurationSelected: (Int) -> Unit,
    isAllAuthoritative: Boolean,
    totalDurationMs: Long,
    onPreviewAll: () -> Unit,
    onShareAll: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it }
            ) {
                OutlinedTextField(
                    value = photoDurationLabel(photoDurationSeconds),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.sequence_photo_preview_label)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                    modifier = Modifier
                        .menuAnchor(
                            type = ExposedDropdownMenuAnchorType.PrimaryNotEditable,
                            enabled = true
                        )
                        .width(180.dp)
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    PhotoPreviewDuration.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(durationOptionLabel(option)) },
                            onClick = {
                                onPhotoDurationSelected(option.seconds)
                                expanded = false
                            }
                        )
                    }
                }
            }

            if (isAllAuthoritative) {
                Text(
                    text = stringResource(
                        R.string.sequence_total_duration,
                        formatDuration(totalDurationMs)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(onClick = onPreviewAll, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.sequence_preview_sequence))
            }
            Button(onClick = onShareAll, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Share, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.sequence_guided_share))
            }
        }
    }
}

@Composable
private fun photoDurationLabel(seconds: Int): String = stringResource(
    when (seconds) {
        5 -> R.string.sequence_photo_duration_5s
        7 -> R.string.sequence_photo_duration_7s
        else -> R.string.sequence_photo_duration_3s
    }
)

@Composable
private fun durationOptionLabel(option: PhotoPreviewDuration): String = stringResource(
    when (option) {
        PhotoPreviewDuration.THREE -> R.string.sequence_photo_duration_3s
        PhotoPreviewDuration.FIVE -> R.string.sequence_photo_duration_5s
        PhotoPreviewDuration.SEVEN -> R.string.sequence_photo_duration_7s
    }
)

@Composable
private fun SequenceDeckItemCard(
    item: SequenceDeckItem,
    index: Int,
    totalCount: Int,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    onMoveToBeginning: () -> Unit,
    onMoveToEnd: () -> Unit,
    onRemove: () -> Unit,
    onPreview: () -> Unit
) {
    val isPhoto = item.mediaType == SequenceMediaType.PHOTO
    val isUnavailable = item.availability == SequenceAvailability.UNAVAILABLE

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(
                                if (isPhoto) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.secondaryContainer
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPhoto) Icons.Default.Image else Icons.Default.Videocam,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (isPhoto) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(
                                R.string.sequence_deck_item_count,
                                index + 1,
                                totalCount
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isUnavailable) {
                            Text(
                                text = stringResource(R.string.sequence_unavailable),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else if (isPhoto) {
                            Text(
                                text = stringResource(R.string.sequence_photo_label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    R.string.sequence_video_with_duration,
                                    item.durationMs?.let { formatDuration(it) }
                                        ?: stringResource(R.string.sequence_unknown_duration)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row {
                    IconButton(
                        onClick = onMoveToBeginning,
                        enabled = index > 0,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardDoubleArrowUp,
                            contentDescription = stringResource(R.string.sequence_action_move_to_beginning),
                            tint = reorderTint(index > 0)
                        )
                    }
                    IconButton(
                        onClick = onMoveEarlier,
                        enabled = index > 0,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = stringResource(R.string.sequence_action_move_earlier),
                            tint = reorderTint(index > 0)
                        )
                    }
                    IconButton(
                        onClick = onMoveLater,
                        enabled = index < totalCount - 1,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.sequence_action_move_later),
                            tint = reorderTint(index < totalCount - 1)
                        )
                    }
                    IconButton(
                        onClick = onMoveToEnd,
                        enabled = index < totalCount - 1,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardDoubleArrowDown,
                            contentDescription = stringResource(R.string.sequence_action_move_to_end),
                            tint = reorderTint(index < totalCount - 1)
                        )
                    }
                    IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.sequence_action_remove),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                FilledTonalButton(onClick = onPreview, enabled = !isUnavailable) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.sequence_preview))
                }
            }
        }
    }
}

@Composable
private fun reorderTint(enabled: Boolean) = if (enabled) {
    MaterialTheme.colorScheme.onSurfaceVariant
} else {
    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreviewContent(
    uiState: SequenceDeckState,
    reducedMotion: Boolean,
    resolveAvailable: (SequenceDeckItem?) -> RecentCreation?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onExit: () -> Unit,
    onOpen: (SequenceDeckItem) -> Unit
) {
    val items = uiState.items
    val index = uiState.previewIndex
    val currentItem = uiState.currentPreviewItem
    val hasPrevious = hasAvailableBefore(items, index)
    val hasNext = hasAvailableAfter(items, index)
    val transitionMs = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            R.string.sequence_deck_item_count,
                            (index + 1).coerceAtLeast(1),
                            items.size
                        )
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onExit) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.sequence_exit_preview)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Crossfade(
                    targetState = index,
                    animationSpec = tween(durationMillis = transitionMs),
                    label = "PreviewTransition"
                ) {
                    val shown = items.getOrNull(it)
                    when {
                        shown == null -> {
                            Text(
                                text = stringResource(R.string.sequence_end_of_sequence),
                                style = MaterialTheme.typography.headlineMedium
                            )
                        }
                        shown.availability == SequenceAvailability.UNAVAILABLE -> {
                            Text(
                                text = stringResource(R.string.sequence_preview_unavailable),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        shown.mediaType == SequenceMediaType.PHOTO -> {
                            val creation = resolveAvailable(shown)
                            if (creation == null) {
                                Text(
                                    text = stringResource(R.string.sequence_preview_unavailable),
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else {
                                AsyncImage(
                                    model = creation.outputUri,
                                    contentDescription = stringResource(R.string.sequence_photo_preview_label),
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        else -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.Videocam,
                                    contentDescription = null,
                                    modifier = Modifier.size(64.dp)
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = stringResource(
                                        R.string.sequence_video_with_duration,
                                        shown.durationMs?.let { formatDuration(it) }
                                            ?: stringResource(R.string.sequence_unknown_duration)
                                    )
                                )
                                Spacer(Modifier.height(24.dp))
                                Button(onClick = { onOpen(shown) }) {
                                    Text(stringResource(R.string.sequence_open_video))
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(onClick = onPrevious, enabled = hasPrevious) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.sequence_previous)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.sequence_previous))
                }

                Button(onClick = onNext, enabled = hasNext) {
                    Text(stringResource(R.string.sequence_next))
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.sequence_next)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuidedShareContent(
    uiState: SequenceDeckState,
    resolveAvailable: (SequenceDeckItem?) -> RecentCreation?,
    onShare: (SequenceDeckItem) -> Unit,
    onDone: () -> Unit,
    onShareAgain: () -> Unit,
    onSkip: () -> Unit,
    onUnavailable: () -> Unit,
    onExit: () -> Unit
) {
    val currentItem = uiState.currentGuidedShareItem
    val index = uiState.guidedShareIndex
    val totalCount = uiState.items.size

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sequence_guided_share_title)) },
                navigationIcon = {
                    IconButton(onClick = onExit) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.sequence_exit_guided_share)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (uiState.isGuidedShareComplete || currentItem == null) {
                Text(
                    text = stringResource(R.string.sequence_complete_title),
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    pluralStringResource(
                        R.plurals.sequence_summary_shared,
                        uiState.completedIds.size,
                        uiState.completedIds.size
                    )
                )
                Text(
                    pluralStringResource(
                        R.plurals.sequence_summary_skipped,
                        uiState.skippedIds.size,
                        uiState.skippedIds.size
                    )
                )
                Text(
                    pluralStringResource(
                        R.plurals.sequence_summary_unavailable,
                        uiState.unavailableIds.size,
                        uiState.unavailableIds.size
                    )
                )
                Spacer(Modifier.height(32.dp))
                Button(onClick = onExit) {
                    Text(stringResource(R.string.sequence_return_to_deck))
                }
            } else if (currentItem.availability == SequenceAvailability.UNAVAILABLE ||
                resolveAvailable(currentItem) == null
            ) {
                Text(
                    text = stringResource(R.string.sequence_item_unavailable, index + 1),
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = onUnavailable) {
                    Text(stringResource(R.string.sequence_next_available))
                }
            } else if (uiState.chooserActive) {
                Text(
                    text = stringResource(R.string.sequence_chooser_confirm, index + 1),
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(32.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button(onClick = onDone) {
                        Text(stringResource(R.string.sequence_done_continue))
                    }
                    OutlinedButton(onClick = onShareAgain) {
                        Text(stringResource(R.string.sequence_share_again))
                    }
                }
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = onSkip) {
                    Text(stringResource(R.string.sequence_skip))
                }
            } else {
                Text(
                    stringResource(
                        R.string.sequence_deck_item_count,
                        index + 1,
                        totalCount
                    )
                )
                Spacer(Modifier.height(32.dp))
                Button(
                    onClick = { onShare(currentItem) },
                    modifier = Modifier.size(120.dp),
                    shape = CircleShape
                ) {
                    Icon(
                        Icons.Default.Share,
                        contentDescription = stringResource(R.string.sequence_share),
                        modifier = Modifier.size(48.dp)
                    )
                }
                Spacer(Modifier.height(32.dp))
                OutlinedButton(onClick = onSkip) {
                    Text(stringResource(R.string.sequence_skip_item))
                }
            }
        }
    }
}

private fun hasAvailableAfter(items: List<SequenceDeckItem>, from: Int): Boolean {
    if (items.isEmpty()) return false
    for (i in (from + 1)..items.lastIndex) {
        if (items[i].availability == SequenceAvailability.AVAILABLE) return true
    }
    return false
}

private fun hasAvailableBefore(items: List<SequenceDeckItem>, from: Int): Boolean {
    if (items.isEmpty() || from <= 0) return false
    for (i in (from - 1) downTo 0) {
        if (items[i].availability == SequenceAvailability.AVAILABLE) return true
    }
    return false
}

private fun openCreation(context: Context, creation: RecentCreation?) {
    if (creation == null) return
    try {
        context.startActivity(RecentCreationsIntents.createOpenIntent(creation))
    } catch (_: Exception) {
        Toast.makeText(
            context,
            context.getString(R.string.sequence_open_no_app),
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun shareCreation(context: Context, creation: RecentCreation) {
    try {
        context.startActivity(RecentCreationsIntents.createShareChooser(creation))
    } catch (_: Exception) {
        Toast.makeText(
            context,
            context.getString(R.string.sequence_share_no_app),
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun formatDuration(millis: Long): String {
    val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(millis)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}
