package com.techwin.statushd.ui.sequence

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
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
                onAddImportedMedia = viewModel::addMediaItems,
                onMoveEarlier = viewModel::moveEarlier,
                onMoveLater = viewModel::moveLater,
                onMoveToBeginning = viewModel::moveToBeginning,
                onMoveToEnd = viewModel::moveToEnd,
                onRemove = viewModel::remove,
                onUpdateCaption = viewModel::updateItemCaption,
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
                onResetProgress = viewModel::resetGuidedShareProgress,
                onUpdateCaption = viewModel::updateItemCaption,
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
    onAddImportedMedia: (List<SequenceMediaItem>) -> Unit,
    onMoveEarlier: (String) -> Unit,
    onMoveLater: (String) -> Unit,
    onMoveToBeginning: (String) -> Unit,
    onMoveToEnd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onUpdateCaption: (String, String) -> Unit,
    onPreviewItem: (SequenceDeckItem) -> Unit,
    onEditItem: (SequenceDeckItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val newItems = uris.mapIndexed { idx, uri ->
                SequenceMediaItem(
                    id = uri.toString(),
                    ordinal = uiState.items.size + idx,
                    mediaType = if (uri.toString().contains("video", ignoreCase = true)) {
                        SequenceMediaType.VIDEO
                    } else {
                        SequenceMediaType.PHOTO
                    },
                    durationMs = null,
                    availability = SequenceAvailability.AVAILABLE
                )
            }
            onAddImportedMedia(newItems)
        }
    }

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
                onImportMedia = {
                    pickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
                },
                canAddMore = uiState.items.size < SequenceDeckViewModel.MAX_ITEMS,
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(
                    items = uiState.items,
                    key = { _, item -> item.id }
                ) { index, item ->
                    SequenceDeckItemCard(
                        item = item,
                        index = index,
                        totalCount = uiState.items.size,
                        caption = uiState.captions[item.id] ?: "",
                        onUpdateCaption = { caption -> onUpdateCaption(item.id, caption) },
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
    onImportMedia: () -> Unit,
    canAddMore: Boolean,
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
                Text("Start Posting")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onImportMedia, enabled = canAddMore, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Import Media")
            }
            OutlinedButton(onClick = onAddTextCard, enabled = canAddTextCard, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.TextFields, contentDescription = null)
                Spacer(Modifier.width(6.dp))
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
    caption: String,
    onUpdateCaption: (String) -> Unit,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    onMoveToBeginning: () -> Unit,
    onMoveToEnd: () -> Unit,
    onRemove: () -> Unit,
    onPreview: () -> Unit,
    onEdit: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current

    val isPhoto = item is SequenceMediaItem && item.mediaType == SequenceMediaType.PHOTO
    val isVideo = item is SequenceMediaItem && item.mediaType == SequenceMediaType.VIDEO
    val isTextCard = item is SequenceTextCardItem
    val isUnavailable = item.availability == SequenceAvailability.UNAVAILABLE

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Index Badge
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "#${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    // Chips
                    AssistChip(
                        onClick = {},
                        label = {
                            Text(
                                when {
                                    isPhoto -> "Photo"
                                    isVideo -> "Video"
                                    else -> "Text Card"
                                }
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = when {
                                    isPhoto -> Icons.Default.Image
                                    isVideo -> Icons.Default.Videocam
                                    else -> Icons.Default.TextFields
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )

                    if (isTextCard) {
                        val card = item as SequenceTextCardItem
                        AssistChip(
                            onClick = onEdit,
                            label = { Text(card.style.name) },
                            leadingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = "Edit text card", modifier = Modifier.size(16.dp))
                            }
                        )
                    }

                    if (isUnavailable) {
                        AssistChip(
                            onClick = {},
                            label = { Text("Missing") },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                labelColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        )
                    }
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Remove item",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (isTextCard) {
                Text(
                    text = (item as SequenceTextCardItem).title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // Caption / Note Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = caption,
                    onValueChange = onUpdateCaption,
                    label = { Text("Caption / Note") },
                    placeholder = { Text("Add status text or note...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = {
                        if (caption.isNotBlank()) {
                            clipboardManager.setText(AnnotatedString(caption))
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            Toast.makeText(context, "Caption copied to clipboard", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy caption",
                        tint = if (caption.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    )
                }
            }

            // Reordering Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onMoveToBeginning,
                        enabled = index > 0,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.KeyboardDoubleArrowUp, contentDescription = "Move to top")
                    }
                    IconButton(
                        onClick = onMoveEarlier,
                        enabled = index > 0,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move earlier")
                    }
                    IconButton(
                        onClick = onMoveLater,
                        enabled = index < totalCount - 1,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move later")
                    }
                    IconButton(
                        onClick = onMoveToEnd,
                        enabled = index < totalCount - 1,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.KeyboardDoubleArrowDown, contentDescription = "Move to bottom")
                    }
                }

                OutlinedButton(onClick = onPreview) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Preview")
                }
            }
        }
    }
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
    val currentItem = uiState.currentPreviewItem
    val index = uiState.previewIndex
    val totalCount = uiState.items.size

    val transitionMs = FlowDeckMotion.resolveDuration(180, reducedMotion)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Item ${(index + 1).coerceAtLeast(1)} of $totalCount"
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onExit, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.sequence_exit_preview))
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center
        ) {
            if (currentItem != null) {
                Crossfade(targetState = currentItem, animationSpec = tween(transitionMs), label = "PreviewCrossfade") { item ->
                    val creation = resolveAvailable(item)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (item is SequenceTextCardItem) {
                            val layoutRes = TextCardLayoutPolicy.calculateLayout(item.title, item.style)
                            if (layoutRes is LayoutResult.Success) {
                                TextCardPreviewView(
                                    layout = layoutRes.layout,
                                    contentDescription = item.title,
                                    modifier = Modifier.fillMaxWidth(0.85f)
                                )
                            }
                        } else if (creation != null) {
                            AsyncImage(
                                model = creation.outputUri,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                stringResource(R.string.sequence_item_unavailable, index + 1),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onPrevious,
                    enabled = hasAvailableBefore(uiState.items, index),
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.sequence_previous)
                    )
                }

                if (currentItem != null && resolveAvailable(currentItem) != null) {
                    FilledTonalButton(onClick = { onOpen(currentItem) }) {
                        Text("Open")
                    }
                }

                IconButton(
                    onClick = onNext,
                    enabled = hasAvailableAfter(uiState.items, index),
                    modifier = Modifier.size(56.dp)
                ) {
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
    onResetProgress: () -> Unit,
    onUpdateCaption: (String, String) -> Unit,
    onUnavailable: () -> Unit,
    onExit: () -> Unit,
    viewModel: SequenceDeckViewModel
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    var renderError by remember { mutableStateOf(false) }
    var renderErrorMsg by remember { mutableStateOf<String?>(null) }

    val currentItem = uiState.currentGuidedShareItem
    val index = uiState.guidedShareIndex
    val totalCount = uiState.items.size

    val isComplete = uiState.isGuidedShareComplete || currentItem == null

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Story Posting Queue") },
                navigationIcon = {
                    IconButton(onClick = onExit, modifier = Modifier.size(48.dp)) {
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (isComplete) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Story Posting Complete!",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Shared ${uiState.completedIds.size} of $totalCount items.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            OutlinedButton(onClick = onResetProgress) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Reset Progress")
                            }
                            Button(onClick = onExit) {
                                Text(stringResource(R.string.sequence_return_to_deck))
                            }
                        }
                    }
                }
            } else {
                // Progress Tracker
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Posting item ${index + 1} of $totalCount",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${((index + 1) * 100) / totalCount}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    LinearProgressIndicator(
                        progress = { (index + 1).toFloat() / totalCount.toFloat() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }

                // Active Item Card
                val activeCaption = uiState.captions[currentItem.id] ?: ""

                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "Item #${index + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }

                            OutlinedButton(onClick = onResetProgress) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset")
                            }
                        }

                        // Caption & Copy Button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = activeCaption,
                                onValueChange = { onUpdateCaption(currentItem.id, it) },
                                label = { Text("Caption for this story item") },
                                modifier = Modifier.weight(1f)
                            )

                            IconButton(
                                onClick = {
                                    if (activeCaption.isNotBlank()) {
                                        clipboardManager.setText(AnnotatedString(activeCaption))
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        Toast.makeText(context, "Caption copied to clipboard", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = "Copy caption",
                                    tint = if (activeCaption.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                )
                            }
                        }

                        // Primary Share Button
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Share this item", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }

                        if (uiState.chooserActive) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(onClick = onDone, modifier = Modifier.weight(1f)) {
                                    Text("Mark Shared & Continue")
                                }
                                OutlinedButton(onClick = onShareAgain) {
                                    Text("Share Again")
                                }
                            }
                        } else {
                            OutlinedButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                                Text("Skip this item")
                            }
                        }
                    }
                }

                // Story Posting Queue Status List
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Queue Status",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    uiState.items.forEachIndexed { itemIdx, deckItem ->
                        val isCurrent = itemIdx == index
                        val isShared = deckItem.id in uiState.completedIds
                        val isSkipped = deckItem.id in uiState.skippedIds
                        val isMissing = deckItem.id in uiState.unavailableIds

                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f) else MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            border = BorderStroke(
                                width = if (isCurrent) 1.5.dp else 1.dp,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "#${itemIdx + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (deckItem is SequenceTextCardItem) deckItem.title else "Media item",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1
                                    )
                                }

                                AssistChip(
                                    onClick = {},
                                    label = {
                                        Text(
                                            when {
                                                isShared -> "Shared ✓"
                                                isSkipped -> "Skipped -"
                                                isMissing -> "Missing !"
                                                isCurrent -> "Active •"
                                                else -> "Pending"
                                            }
                                        )
                                    },
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = when {
                                            isShared -> MaterialTheme.colorScheme.primaryContainer
                                            isSkipped -> MaterialTheme.colorScheme.surfaceContainerHigh
                                            isMissing -> MaterialTheme.colorScheme.errorContainer
                                            isCurrent -> MaterialTheme.colorScheme.secondaryContainer
                                            else -> MaterialTheme.colorScheme.surfaceContainer
                                        }
                                    )
                                )
                            }
                        }
                    }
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
    val context = LocalContext.current
    var title by remember { mutableStateOf(initialTitle) }
    var style by remember { mutableStateOf(initialStyle) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val transitionMs = FlowDeckMotion.resolveDuration(180, reducedMotion)

    val validation = remember(title) { TextCardPolicy.validateTitle(title) }
    val isValid = validation is TextCardValidationResult.Valid

    val layoutRes = remember(title, style, isValid) {
        if (isValid) {
            val valid = validation as TextCardValidationResult.Valid
            TextCardLayoutPolicy.calculateLayout(valid.normalizedTitle, style)
        } else {
            null
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.sequence_text_card_discard_prompt)) },
            text = { Text(stringResource(R.string.sequence_text_card_discard_prompt)) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onExit()
                }) {
                    Text(stringResource(R.string.sequence_text_card_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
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
                    }, modifier = Modifier.size(48.dp)) {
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
    val backgroundColor = Color(layout.backgroundColor)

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

        val accentColor = Color(layout.accentColor)
        val titleColor = Color(layout.titleColor)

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
