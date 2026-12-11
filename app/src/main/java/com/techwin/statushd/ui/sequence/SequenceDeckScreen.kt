package com.techwin.statushd.ui.sequence

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.techwin.statushd.R
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationsIntents
import com.techwin.statushd.feature.sequence.*
import com.techwin.statushd.feature.sequence.textcard.*
import com.techwin.statushd.ui.components.FlowDeckMotion
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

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
            if (deckItem is SequenceMediaItem) {
                latestCreations.firstOrNull {
                    it.id == deckItem.id &&
                        it.availability == RecentCreationAvailability.AVAILABLE
                }
            } else null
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
                onAddTextCard = { viewModel.startEditTextCard(null) },
                onMoveEarlier = viewModel::moveEarlier,
                onMoveLater = viewModel::moveLater,
                onMoveToBeginning = viewModel::moveToBeginning,
                onMoveToEnd = viewModel::moveToEnd,
                onRemove = viewModel::remove,
                onPreviewItem = { item -> viewModel.startPreview(item.id) },
                onEditItem = { item -> viewModel.startEditTextCard(item.id) }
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
                onOpen = { item -> openCreation(context, resolveAvailable(item)!!) }
            )
        }
        SequenceDeckMode.GUIDED_SHARE -> {
            GuidedShareContent(
                uiState = uiState,
                resolveAvailable = resolveAvailable,
                onShare = { item ->
                    if (item is SequenceMediaItem) {
                        val creation = resolveAvailable(item)
                        if (creation == null) {
                            viewModel.markCurrentUnavailable()
                        } else {
                            shareCreation(context, creation)
                            viewModel.markChooserActive(true)
                        }
                    }
                },
                onDone = viewModel::markCurrentCompleteAndContinue,
                onShareAgain = viewModel::shareCurrentAgain,
                onSkip = viewModel::skipCurrentItem,
                onUnavailable = viewModel::markCurrentUnavailable,
                onExit = viewModel::exitGuidedShare,
                viewModel = viewModel
            )
        }
        SequenceDeckMode.EDIT_TEXT_CARD -> {
            val itemToEdit = uiState.items.find { it.id == uiState.editingTextCardId } as? SequenceTextCardItem
            EditTextCardContent(
                initialTitle = itemToEdit?.title ?: "",
                initialStyle = itemToEdit?.style ?: TextCardStyle.SIGNAL,
                reducedMotion = reducedMotion,
                onSave = { title, style -> viewModel.saveTextCard(uiState.editingTextCardId, title, style) },
                onExit = viewModel::exitEditTextCard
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
    onAddTextCard: () -> Unit,
    onMoveEarlier: (String) -> Unit,
    onMoveLater: (String) -> Unit,
    onMoveToBeginning: (String) -> Unit,
    onMoveToEnd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onPreviewItem: (SequenceDeckItem) -> Unit,
    onEditItem: (SequenceDeckItem) -> Unit,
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
                onShareAll = onShareAll,
                onAddTextCard = onAddTextCard,
                canAddTextCard = uiState.items.size < SequenceDeckViewModel.MAX_ITEMS && uiState.textCardCount < TextCardPolicy.MAX_DECK_TEXT_CARDS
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
                    key = { _, item -> item.id }
                ) { index, item ->
                    SequenceDeckItemCard(
                        item = item,
                        index = index,
                        totalCount = uiState.items.size,
                        onMoveEarlier = { onMoveEarlier(item.id) },
                        onMoveLater = { onMoveLater(item.id) },
                        onMoveToBeginning = { onMoveToBeginning(item.id) },
                        onMoveToEnd = { onMoveToEnd(item.id) },
                        onRemove = { onRemove(item.id) },
                        onPreview = { onPreviewItem(item) },
                        onEdit = { onEditItem(item) }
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
    onShareAll: () -> Unit,
    onAddTextCard: () -> Unit,
    canAddTextCard: Boolean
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            OutlinedButton(onClick = onAddTextCard, enabled = canAddTextCard) {
                Icon(Icons.Default.TextFields, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.sequence_text_card_add))
            }
        }

        if (!canAddTextCard) {
            Text(
                text = stringResource(R.string.sequence_capacity_deck) + " " + stringResource(R.string.sequence_capacity_text_cards),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
    onPreview: () -> Unit,
    onEdit: () -> Unit
) {
    val isPhoto = item is SequenceMediaItem && item.mediaType == SequenceMediaType.PHOTO
    val isVideo = item is SequenceMediaItem && item.mediaType == SequenceMediaType.VIDEO
    val isTextCard = item is SequenceTextCardItem
    val isUnavailable = item.availability == SequenceAvailability.UNAVAILABLE

    val itemContentDescription = if (isTextCard) {
        val styleRes = when ((item as SequenceTextCardItem).style) {
            TextCardStyle.SIGNAL -> R.string.sequence_text_card_row_desc_signal
            TextCardStyle.JOURNAL -> R.string.sequence_text_card_row_desc_journal
            TextCardStyle.TERMINAL -> R.string.sequence_text_card_row_desc_terminal
        }
        stringResource(styleRes, index + 1, totalCount)
    } else null

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                itemContentDescription?.let { contentDescription = it }
            },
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
                                when {
                                    isPhoto -> MaterialTheme.colorScheme.primaryContainer
                                    isVideo -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> MaterialTheme.colorScheme.tertiaryContainer
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isPhoto -> Icons.Default.Image
                                isVideo -> Icons.Default.Videocam
                                else -> Icons.Default.TextFields
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = when {
                                isPhoto -> MaterialTheme.colorScheme.primary
                                isVideo -> MaterialTheme.colorScheme.secondary
                                else -> MaterialTheme.colorScheme.tertiary
                            }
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
                        } else if (isVideo) {
                            Text(
                                text = stringResource(
                                    R.string.sequence_video_with_duration,
                                    item.previewDurationMs?.let { formatDuration(it) }
                                        ?: stringResource(R.string.sequence_unknown_duration)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (isTextCard) {
                            Text(
                                text = stringResource(R.string.sequence_text_card_label),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = (item as SequenceTextCardItem).title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val styleString = when ((item as SequenceTextCardItem).style) {
                                TextCardStyle.SIGNAL -> stringResource(R.string.sequence_text_card_subtitle_signal)
                                TextCardStyle.JOURNAL -> stringResource(R.string.sequence_text_card_subtitle_journal)
                                TextCardStyle.TERMINAL -> stringResource(R.string.sequence_text_card_subtitle_terminal)
                            }
                            Text(
                                text = styleString,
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
                if (isTextCard) {
                    OutlinedButton(onClick = onEdit, enabled = !isUnavailable) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.sequence_text_card_edit))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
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
    val hasPrevious = hasAvailableBefore(items, index)
    val hasNext = hasAvailableAfter(items, index)
    val transitionMs = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)
    val context = LocalContext.current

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
                        shown is SequenceMediaItem && shown.mediaType == SequenceMediaType.PHOTO -> {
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
                        shown is SequenceTextCardItem -> {
                            val layoutRes = TextCardLayoutPolicy.calculateLayout(shown.title, shown.style)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                if (layoutRes is LayoutResult.Success) {
                                    TextCardPreviewView(
                                        layout = layoutRes.layout,
                                        contentDescription = context.getString(
                                            when (shown.style) {
                                                TextCardStyle.SIGNAL -> R.string.sequence_text_card_preview_desc_signal
                                                TextCardStyle.JOURNAL -> R.string.sequence_text_card_preview_desc_journal
                                                TextCardStyle.TERMINAL -> R.string.sequence_text_card_preview_desc_terminal
                                            },
                                            shown.title
                                        ),
                                        modifier = Modifier.fillMaxWidth(0.8f)
                                    )
                                } else {
                                    Text(
                                        text = stringResource(R.string.sequence_text_card_render_failed),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = stringResource(R.string.sequence_text_card_duration_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 32.dp)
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
                                        shown.previewDurationMs?.let { formatDuration(it) }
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
    onExit: () -> Unit,
    viewModel: SequenceDeckViewModel
) {
    val currentItem = uiState.currentGuidedShareItem
    val index = uiState.guidedShareIndex
    val totalCount = uiState.items.size
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var renderError by remember { mutableStateOf(false) }
    var renderErrorMsg by remember { mutableStateOf<String?>(null) }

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
                (currentItem is SequenceMediaItem && resolveAvailable(currentItem) == null)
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
            } else if (renderError) {
                val errorText = when (renderErrorMsg) {
                    "NotEnoughTemporarySpace" -> stringResource(R.string.sequence_text_card_error_storage)
                    else -> stringResource(R.string.sequence_text_card_render_failed)
                }
                Text(
                    text = errorText,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button(onClick = { renderError = false; renderErrorMsg = null }) {
                        Text(stringResource(R.string.sequence_text_card_try_again))
                    }
                    OutlinedButton(onClick = onSkip) {
                        Text(stringResource(R.string.sequence_skip))
                    }
                }
            } else {
                Text(stringResource(R.string.sequence_deck_item_count, index + 1, totalCount))
                Spacer(Modifier.height(32.dp))
                Button(
                    onClick = {
                        if (currentItem is SequenceTextCardItem) {
                            coroutineScope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    val renderResult = TextCardRenderer.render(currentItem)
                                    if (renderResult is TextCardRenderResult.Success) {
                                        TextCardStorage.storeRenderedCard(context, renderResult.bitmap)
                                    } else {
                                        TextCardStorageResult.Failure("RenderFailed")
                                    }
                                }
                                if (result is TextCardStorageResult.Success) {
                                    val chooser = TextCardShareIntents.createShareChooser(result.uri)
                                    context.startActivity(chooser)
                                    viewModel.markChooserActive(true)
                                } else {
                                    renderErrorMsg = (result as? TextCardStorageResult.Failure)?.reason
                                    renderError = true
                                }
                            }
                        } else {
                            onShare(currentItem)
                        }
                    },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditTextCardContent(
    initialTitle: String,
    initialStyle: TextCardStyle,
    reducedMotion: Boolean,
    onSave: (String, TextCardStyle) -> Unit,
    onExit: () -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var style by remember { mutableStateOf(initialStyle) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    val validation = TextCardPolicy.validateTitle(title)
    val isValidValidation = validation is TextCardValidationResult.Valid
    val transitionMs = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)
    val context = LocalContext.current

    val layoutRes = remember(title, style, isValidValidation) {
        if (isValidValidation) {
            TextCardLayoutPolicy.calculateLayout((validation as TextCardValidationResult.Valid).normalizedTitle, style)
        } else {
            null
        }
    }

    val isValid = isValidValidation && layoutRes is LayoutResult.Success

    BackHandler {
        if (title != initialTitle || style != initialStyle) {
            showDiscardDialog = true
        } else {
            onExit()
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.sequence_text_card_discard_prompt)) },
            confirmButton = {
                Button(onClick = {
                    showDiscardDialog = false
                    onExit()
                }) {
                    Text(stringResource(R.string.sequence_text_card_discard))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.sequence_text_card_keep_editing))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (initialTitle.isEmpty()) R.string.sequence_text_card_add else R.string.sequence_text_card_edit)) },
                navigationIcon = {
                    IconButton(onClick = {
                        if (title != initialTitle || style != initialStyle) {
                            showDiscardDialog = true
                        } else {
                            onExit()
                        }
                    }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.sequence_back))
                    }
                },
                actions = {
                    Button(
                        onClick = { onSave(title, style) },
                        enabled = isValid,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text(stringResource(if (initialTitle.isEmpty()) R.string.sequence_text_card_add_to_deck else R.string.sequence_text_card_save))
                    }
                }
            )
        }
    ) { padding ->
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val length = title.trim().let { if (it.isEmpty()) 0 else it.codePointCount(0, it.length) }
            val lines = title.trim().let { if (it.isEmpty()) 0 else it.split('\n').size }

            val errorMessage = when {
                validation is TextCardValidationResult.EmptyTitle && title.isNotBlank() ->
                    stringResource(R.string.sequence_text_card_error_empty)
                validation is TextCardValidationResult.TooLong ->
                    stringResource(R.string.sequence_text_card_error_too_long)
                validation is TextCardValidationResult.TooManyLines ->
                    stringResource(R.string.sequence_text_card_error_too_many_lines)
                validation is TextCardValidationResult.UnsupportedControlCharacter ->
                    stringResource(R.string.sequence_text_card_error_unsupported_char)
                layoutRes is LayoutResult.CannotFit ->
                    stringResource(R.string.sequence_text_card_error_cannot_fit)
                else -> null
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.sequence_text_card_title_hint)) },
                modifier = Modifier.fillMaxWidth(),
                isError = errorMessage != null,
                supportingText = {
                    if (errorMessage != null) {
                        Text(errorMessage, color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("$length/80 chars, $lines/3 lines")
                    }
                }
            )

            Spacer(Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = style == TextCardStyle.SIGNAL,
                    onClick = { style = TextCardStyle.SIGNAL },
                    label = { Text(stringResource(R.string.sequence_text_card_signal_style)) }
                )
                FilterChip(
                    selected = style == TextCardStyle.JOURNAL,
                    onClick = { style = TextCardStyle.JOURNAL },
                    label = { Text(stringResource(R.string.sequence_text_card_journal_style)) }
                )
                FilterChip(
                    selected = style == TextCardStyle.TERMINAL,
                    onClick = { style = TextCardStyle.TERMINAL },
                    label = { Text(stringResource(R.string.sequence_text_card_terminal_style)) }
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AssistChip(
                    onClick = {},
                    label = { Text(stringResource(R.string.sequence_text_card_portrait_spec)) }
                )
                AssistChip(
                    onClick = {},
                    label = { Text(stringResource(R.string.sequence_text_card_duration)) }
                )
            }

            Spacer(Modifier.height(24.dp))

            AnimatedVisibility(
                visible = isValid,
                enter = fadeIn(tween(transitionMs)),
                exit = fadeOut(tween(transitionMs))
            ) {
                if (layoutRes is LayoutResult.Success) {
                    TextCardPreviewView(
                        layout = layoutRes.layout,
                        contentDescription = context.getString(
                            when (style) {
                                TextCardStyle.SIGNAL -> R.string.sequence_text_card_preview_desc_signal
                                TextCardStyle.JOURNAL -> R.string.sequence_text_card_preview_desc_journal
                                TextCardStyle.TERMINAL -> R.string.sequence_text_card_preview_desc_terminal
                            },
                            (validation as TextCardValidationResult.Valid).normalizedTitle
                        ),
                        modifier = Modifier.fillMaxWidth(0.8f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TextCardPreviewView(
    layout: TextCardLayout,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val backgroundColor = androidx.compose.ui.graphics.Color(layout.backgroundColor)

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1080f / 1920f)
            .clip(RoundedCornerShape(8.dp))
            .background(backgroundColor)
            .semantics {
                this.contentDescription = contentDescription
            }
    ) {
        val scale = maxWidth.value / 1080f
        val density = LocalDensity.current

        val titleLeftDp = (layout.titleBounds.left * scale).dp
        val titleTopDp = (layout.titleBounds.top * scale).dp
        val titleFontSizeSp = with(density) { (layout.titleSizePx * scale).toSp() }

        val accentColor = androidx.compose.ui.graphics.Color(layout.accentColor)
        val titleColor = androidx.compose.ui.graphics.Color(layout.titleColor)

        Box(modifier = Modifier.fillMaxSize()) {
            val accentWidthDp = (layout.accentBounds.width() * scale).dp
            val accentHeightDp = (layout.accentBounds.height() * scale).dp
            val accentLeftDp = (layout.accentBounds.left * scale).dp
            val accentTopDp = (layout.accentBounds.top * scale).dp

            when (layout.style) {
                TextCardStyle.SIGNAL, TextCardStyle.JOURNAL -> {
                    Box(
                        modifier = Modifier
                            .offset(x = accentLeftDp, y = accentTopDp)
                            .width(accentWidthDp)
                            .height(accentHeightDp)
                            .background(accentColor)
                    )
                }
                TextCardStyle.TERMINAL -> {
                    // Border panel around prompt and title
                    Box(
                        modifier = Modifier
                            .offset(x = accentLeftDp, y = accentTopDp)
                            .width(accentWidthDp)
                            .height(accentHeightDp)
                            .border(1.dp, accentColor)
                    )
                }
            }

            if (layout.promptMarkerText != null && layout.promptMarkerBounds != null) {
                val markerLeftDp = (layout.promptMarkerBounds.left * scale).dp
                val markerTopDp = (layout.promptMarkerBounds.top * scale).dp
                Text(
                    text = layout.promptMarkerText,
                    color = titleColor,
                    fontSize = titleFontSizeSp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    lineHeight = titleFontSizeSp * 1.15f,
                    modifier = Modifier.offset(x = markerLeftDp, y = markerTopDp)
                )
            }

            Text(
                text = layout.formattedTitle,
                color = titleColor,
                fontSize = titleFontSizeSp,
                fontFamily = when (layout.fontFamily) {
                    FontFamily.SANS_SERIF -> androidx.compose.ui.text.font.FontFamily.SansSerif
                    FontFamily.SERIF -> androidx.compose.ui.text.font.FontFamily.Serif
                    FontFamily.MONOSPACE -> androidx.compose.ui.text.font.FontFamily.Monospace
                },
                fontWeight = FontWeight.Bold,
                lineHeight = titleFontSizeSp * 1.15f,
                modifier = Modifier.offset(x = titleLeftDp, y = titleTopDp)
            )
        }
    }
}

private fun openCreation(context: Context, creation: RecentCreation) {
    try {
        val intent = RecentCreationsIntents.createOpenIntent(creation)
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, R.string.sequence_open_no_app, Toast.LENGTH_SHORT).show()
    }
}

private fun shareCreation(context: Context, creation: RecentCreation) {
    try {
        val chooser = RecentCreationsIntents.createShareChooser(creation)
        context.startActivity(chooser)
    } catch (_: Exception) {
        Toast.makeText(context, R.string.sequence_share_no_app, Toast.LENGTH_SHORT).show()
    }
}

private fun formatDuration(millis: Long): String {
    val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(millis)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}

private fun hasAvailableBefore(items: List<SequenceDeckItem>, index: Int): Boolean {
    if (items.isEmpty() || index <= 0) return false
    val start = (index - 1).coerceAtMost(items.lastIndex)
    for (i in start downTo 0) {
        if (items[i].availability == SequenceAvailability.AVAILABLE) return true
    }
    return false
}

private fun hasAvailableAfter(items: List<SequenceDeckItem>, index: Int): Boolean {
    if (items.isEmpty()) return false
    val start = (index + 1).coerceAtLeast(0)
    for (i in start..items.lastIndex) {
        if (items[i].availability == SequenceAvailability.AVAILABLE) return true
    }
    return false
}
