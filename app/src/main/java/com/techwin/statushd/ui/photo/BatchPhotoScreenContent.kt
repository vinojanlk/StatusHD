package com.techwin.statushd.ui.photo

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.techwin.statushd.BatchMediaType
import com.techwin.statushd.BatchPhotoItem
import com.techwin.statushd.BatchPhotoSelectionPolicy
import com.techwin.statushd.BatchPhotoSummary
import com.techwin.statushd.BatchPhotoViewModel
import com.techwin.statushd.BatchShareIntents
import com.techwin.statushd.BatchSharePolicy
import com.techwin.statushd.BatchState
import com.techwin.statushd.ItemState
import com.techwin.statushd.PhotoQualityMode
import com.techwin.statushd.QualityMode
import com.techwin.statushd.R
import com.techwin.statushd.VideoTrimPolicy
import com.techwin.statushd.ui.components.EmptyState
import com.techwin.statushd.ui.components.FlowDeckMotion
import com.techwin.statushd.ui.components.FlowDeckPolicy
import com.techwin.statushd.ui.components.ModeSelectionRail
import com.techwin.statushd.ui.components.ReadyMediaDock
import com.techwin.statushd.ui.components.StorageLowWarningBanner
import com.techwin.statushd.ui.components.StoragePreflightDialog
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion

@Composable
fun BatchPhotoScreenContent(
    viewModel: BatchPhotoViewModel,
    paddingValues: PaddingValues,
    onBack: () -> Unit,
    onViewCreations: () -> Unit
) {
    val snapshot by viewModel.snapshot.collectAsState()
    val draftMode by viewModel.draftMode.collectAsState()
    val draftVideoMode by viewModel.draftVideoMode.collectAsState()
    val preflightPrompt by viewModel.preflightPrompt.collectAsState()
    val isCheckingStorage by viewModel.isCheckingStorage.collectAsState()
    val lowStorageWarning by viewModel.lowStorageWarning.collectAsState()
    val context = LocalContext.current
    val reducedMotion = rememberFlowDeckReducedMotion()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val batchPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        when {
            uris.isEmpty() -> {}
            uris.size == 1 || uris.size > 10 -> {
                Toast.makeText(context, "Select 2 to 10 photos for a batch.", Toast.LENGTH_LONG).show()
            }
            else -> {
                val identifiers = uris.map { it.toString() }
                val policyResult = BatchPhotoSelectionPolicy.validateAndDeduplicate(identifiers)
                if (policyResult.isValidForStart) {
                    viewModel.initializeQueue(identifiers, BatchMediaType.PHOTO)
                } else {
                    Toast.makeText(context, "Select 2 to 10 photos for a batch.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val batchVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        when {
            uris.isEmpty() -> {}
            uris.size == 1 || uris.size > 10 -> {
                Toast.makeText(context, "Select 2 to 10 videos for a batch.", Toast.LENGTH_LONG).show()
            }
            else -> {
                val identifiers = uris.map { it.toString() }
                val policyResult = BatchPhotoSelectionPolicy.validateAndDeduplicate(identifiers)
                if (policyResult.isValidForStart) {
                    val durationMap = mutableMapOf<String, Long>()
                    val retriever = android.media.MediaMetadataRetriever()
                    try {
                        identifiers.forEach { id ->
                            try {
                                retriever.setDataSource(context, id.toUri())
                                val dur = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                                durationMap[id] = dur
                            } catch (_: Exception) {}
                        }
                    } finally {
                        try { retriever.release() } catch (_: Exception) {}
                    }
                    viewModel.initializeQueue(identifiers, BatchMediaType.VIDEO, durationMap)
                } else {
                    Toast.makeText(context, "Select 2 to 10 videos for a batch.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val currentSnapshot = snapshot
    if (currentSnapshot == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EmptyState(
                icon = Icons.Default.Collections,
                title = "Batch preparation",
                description = "Select up to 10 photos or videos to prepare them all at once."
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        batchPhotoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Batch photos")
                }

                Button(
                    onClick = {
                        batchVideoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Batch videos")
                }
            }
        }
        return
    }

    val isVideo = currentSnapshot.mediaType == BatchMediaType.VIDEO
    val isRunningOrStopping = currentSnapshot.state == BatchState.Running || currentSnapshot.state == BatchState.Stopping

    var pendingNavigationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showStopConfirmDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = isRunningOrStopping || currentSnapshot.state == BatchState.Draft || currentSnapshot.state == BatchState.Finished) {
        if (isRunningOrStopping) {
            showStopConfirmDialog = true
        } else {
            viewModel.reset()
            onBack()
        }
    }

    if (showStopConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showStopConfirmDialog = false },
            title = {
                Text(
                    text = if (isVideo) "Batch video processing is active" else "Batch photo processing is active",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            },
            text = { Text(if (isVideo) "Stop batch video processing after current video and leave?" else "Stop batch photo processing after current photo and leave?") },
            confirmButton = {
                Button(
                    onClick = {
                        showStopConfirmDialog = false
                        viewModel.stopAfterCurrent()
                        pendingNavigationAction = {
                            viewModel.reset()
                            onBack()
                        }
                    }
                ) {
                    Text("Stop after current and leave")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showStopConfirmDialog = false }) {
                    Text("Stay")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    LaunchedEffect(currentSnapshot.state, pendingNavigationAction) {
        if (currentSnapshot.state == BatchState.Finished && pendingNavigationAction != null) {
            val action = pendingNavigationAction
            pendingNavigationAction = null
            action?.invoke()
        }
    }

    StoragePreflightDialog(
        prompt = preflightPrompt,
        onContinueUnavailable = { viewModel.continueAfterUnavailableStorage() },
        onDismissForManageStorage = { viewModel.dismissStoragePrompt() },
        onCancel = { viewModel.dismissStoragePrompt() }
    )

    val stateTransitionMs = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)

    AnimatedContent(
        targetState = currentSnapshot.state,
        transitionSpec = { fadeIn(tween(stateTransitionMs)) togetherWith fadeOut(tween(stateTransitionMs)) },
        label = "BatchPhotoStateTransition"
    ) { state ->
        when (state) {
            BatchState.Draft -> {
                val modeBadge = if (isVideo) {
                    if (draftVideoMode == QualityMode.FULL_HD) "1080p" else "720p"
                } else {
                    if (draftMode == PhotoQualityMode.STATUS_HD) "Quality 90" else "Quality 80"
                }
                val modeSubtitle = if (isVideo) {
                    if (draftVideoMode == QualityMode.FULL_HD) "Full HD • 1080p" else "HD • 720p"
                } else {
                    if (draftMode == PhotoQualityMode.STATUS_HD) "Status HD • Quality 90" else "Smaller File • Quality 80"
                }
                val typeName = if (isVideo) "videos" else "photos"

                Scaffold(
                    bottomBar = {
                        ReadyMediaDock(
                            visible = true,
                            previewModel = currentSnapshot.items.firstOrNull()?.sourceIdentifier?.toUri(),
                            fallbackIcon = if (isVideo) Icons.Default.Videocam else Icons.Default.Collections,
                            title = "${currentSnapshot.items.size} $typeName selected",
                            subtitle = modeSubtitle,
                            modeBadge = modeBadge,
                            actionLabel = "Prepare ${currentSnapshot.items.size} $typeName",
                            actionEnabled = !isCheckingStorage,
                            onActionClick = {
                                if (isVideo) viewModel.startBatch(videoMode = draftVideoMode)
                                else viewModel.startBatch(photoMode = draftMode)
                            },
                            bottomPadding = paddingValues.calculateBottomPadding(),
                            reducedMotion = reducedMotion
                        )
                    },
                    containerColor = Color.Transparent
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = paddingValues.calculateTopPadding() + 16.dp,
                                start = 20.dp,
                                end = 20.dp,
                                bottom = innerPadding.calculateBottomPadding() + 16.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isVideo) "Batch Video Preparation" else "Batch Photo Preparation",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${currentSnapshot.items.size} $typeName selected",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (isLandscape) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                LazyColumn(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(currentSnapshot.items, key = { it.id }) { item ->
                                        BatchDraftItemRow(
                                            item = item,
                                            onRemove = {
                                                val currentIdentifiers = currentSnapshot.items.map { it.sourceIdentifier }
                                                val newIdentifiers = currentIdentifiers - item.sourceIdentifier
                                                if (newIdentifiers.size < 2) {
                                                    viewModel.reset()
                                                    onBack()
                                                } else {
                                                    viewModel.initializeQueue(newIdentifiers, currentSnapshot.mediaType)
                                                }
                                            }
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    if (isVideo) {
                                        ModeSelectionRail(
                                            sectionTitle = "Choose your output",
                                            options = FlowDeckPolicy.videoModeOptions(draftVideoMode, 15000L),
                                            iconForOption = { mode ->
                                                if (mode == QualityMode.FULL_HD) Icons.Default.HighQuality else Icons.Default.Speed
                                            },
                                            onSelect = { mode -> viewModel.setDraftVideoMode(mode) },
                                            reducedMotion = reducedMotion
                                        )
                                    } else {
                                        ModeSelectionRail(
                                            sectionTitle = "Choose your output",
                                            options = FlowDeckPolicy.photoModeOptions(draftMode),
                                            iconForOption = { mode ->
                                                if (mode == PhotoQualityMode.STATUS_HD) Icons.Default.HighQuality else Icons.Default.Compress
                                            },
                                            onSelect = { mode -> viewModel.setDraftMode(mode) },
                                            reducedMotion = reducedMotion
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(currentSnapshot.items, key = { it.id }) { item ->
                                    BatchDraftItemRow(
                                        item = item,
                                        onRemove = {
                                            val currentIdentifiers = currentSnapshot.items.map { it.sourceIdentifier }
                                            val newIdentifiers = currentIdentifiers - item.sourceIdentifier
                                            if (newIdentifiers.size < 2) {
                                                viewModel.reset()
                                                onBack()
                                            } else {
                                                viewModel.initializeQueue(newIdentifiers, currentSnapshot.mediaType)
                                            }
                                        }
                                    )
                                }
                            }

                            if (isVideo) {
                                ModeSelectionRail(
                                    sectionTitle = "Choose your output",
                                    options = FlowDeckPolicy.videoModeOptions(draftVideoMode, 15000L),
                                    iconForOption = { mode ->
                                        if (mode == QualityMode.FULL_HD) Icons.Default.HighQuality else Icons.Default.Speed
                                    },
                                    onSelect = { mode -> viewModel.setDraftVideoMode(mode) },
                                    reducedMotion = reducedMotion
                                )
                            } else {
                                ModeSelectionRail(
                                    sectionTitle = "Choose your output",
                                    options = FlowDeckPolicy.photoModeOptions(draftMode),
                                    iconForOption = { mode ->
                                        if (mode == PhotoQualityMode.STATUS_HD) Icons.Default.HighQuality else Icons.Default.Compress
                                    },
                                    onSelect = { mode -> viewModel.setDraftMode(mode) },
                                    reducedMotion = reducedMotion
                                )
                            }
                        }
                    }
                }
            }

            BatchState.Running, BatchState.Stopping -> {
                val processingIndex = currentSnapshot.items.indexOfFirst { it.state == ItemState.Processing }
                    .takeIf { it >= 0 } ?: currentSnapshot.items.indexOfFirst { it.state == ItemState.Waiting }

                val displayIndex = if (processingIndex >= 0) processingIndex + 1 else currentSnapshot.items.size
                val total = currentSnapshot.items.size
                val summary = BatchPhotoSummary.fromItems(currentSnapshot.items)
                val progressPercent = summary.done.toFloat() / total
                val typeName = if (isVideo) "videos" else "photos"

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = paddingValues.calculateTopPadding() + 16.dp,
                            start = 20.dp,
                            end = 20.dp,
                            bottom = paddingValues.calculateBottomPadding() + 24.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (state == BatchState.Stopping) "Stopping batch..." else "Preparing $typeName",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Item $displayIndex of $total",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    LinearProgressIndicator(
                        progress = { progressPercent },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )

                    lowStorageWarning?.let { warning ->
                        StorageLowWarningBanner(warning = warning)
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(currentSnapshot.items, key = { it.id }) { item ->
                            BatchStatusItemRow(item = item, reducedMotion = reducedMotion)
                        }
                    }

                    if (state == BatchState.Running) {
                        OutlinedButton(
                            onClick = { viewModel.stopAfterCurrent() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text("Stop after current")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { },
                            enabled = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text("Stopping...")
                        }
                    }
                }
            }

            BatchState.Finished -> {
                val summary = com.techwin.statushd.BatchResultSummaryPolicy.compute(currentSnapshot) { resId -> context.getString(resId) }
                val shareableOutputUris = remember(currentSnapshot) {
                    com.techwin.statushd.BatchSharePolicy.extractShareableOutputUris(currentSnapshot)
                }

                val onShareClick = {
                    val shareContentDescription = if (summary.uniqueOutputCount == 1) {
                        context.getString(R.string.batch_share_single_cd)
                    } else {
                        context.getString(R.string.batch_share_all_cd, summary.uniqueOutputCount)
                    }
                    val chooser = BatchShareIntents.createShareIntentFromStrings(
                        outputUriStrings = shareableOutputUris,
                        chooserTitle = shareContentDescription
                    )
                    if (chooser != null) {
                        try {
                            context.startActivity(chooser)
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.batch_share_no_app),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = paddingValues.calculateTopPadding() + 16.dp,
                            start = 20.dp,
                            end = 20.dp,
                            bottom = paddingValues.calculateBottomPadding() + 24.dp
                        )
                ) {
                    BatchResultSummaryCard(
                        summary = summary,
                        onShareAll = onShareClick,
                        onRetryFailed = { viewModel.retryFailed() },
                        onViewCreations = onViewCreations,
                        onPrepareAnother = {
                            viewModel.reset()
                            onBack()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun BatchDraftItemRow(
    item: BatchPhotoItem,
    onRemove: () -> Unit
) {
    val isVideo = item.mediaType == BatchMediaType.VIDEO
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isVideo) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.primaryContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isVideo) Icons.Default.Videocam else Icons.Default.Photo,
                    contentDescription = null,
                    tint = if (isVideo) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                AsyncImage(
                    model = item.sourceIdentifier.toUri(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val label = if (isVideo) "Video" else "Photo"
                Text(
                    text = "$label ${item.originalOrderIndex + 1}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isVideo && item.durationMs != null && item.durationMs > 0) {
                    Text(
                        text = VideoTrimPolicy.formatTimestamp(item.durationMs),
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Remove item", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun BatchStatusItemRow(
    item: BatchPhotoItem,
    reducedMotion: Boolean = rememberFlowDeckReducedMotion()
) {
    val isVideo = item.mediaType == BatchMediaType.VIDEO
    val animMs = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)
    val borderColor by animateColorAsState(
        targetValue = when (item.state) {
            ItemState.Processing -> MaterialTheme.colorScheme.primary
            ItemState.Failed -> MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(animMs),
        label = "BatchRowBorderColor"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(if (item.state == ItemState.Processing) 1.5.dp else 1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isVideo) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.primaryContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isVideo) Icons.Default.Videocam else Icons.Default.Photo,
                    contentDescription = null,
                    tint = if (isVideo) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                AsyncImage(
                    model = item.sourceIdentifier.toUri(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val label = if (isVideo) "Video" else "Photo"
                Text(
                    text = "$label ${item.originalOrderIndex + 1}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusText = when (item.state) {
                    ItemState.Waiting -> "Waiting"
                    ItemState.Processing -> "Preparing..."
                    ItemState.Done -> "Done"
                    ItemState.Failed -> "Failed"
                    ItemState.Skipped -> "Skipped"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = when (item.state) {
                        ItemState.Done -> MaterialTheme.colorScheme.primary
                        ItemState.Failed -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}
