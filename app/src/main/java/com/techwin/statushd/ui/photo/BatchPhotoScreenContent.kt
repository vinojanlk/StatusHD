package com.techwin.statushd.ui.photo

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import com.techwin.statushd.BatchPhotoItem
import com.techwin.statushd.BatchPhotoSummary
import com.techwin.statushd.BatchPhotoViewModel
import com.techwin.statushd.BatchShareIntents
import com.techwin.statushd.BatchSharePolicy
import com.techwin.statushd.BatchState
import com.techwin.statushd.ItemState
import com.techwin.statushd.PhotoQualityMode
import com.techwin.statushd.R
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
    onBack: () -> Unit
) {
    val snapshot by viewModel.snapshot.collectAsState()
    val draftMode by viewModel.draftMode.collectAsState()
    val preflightPrompt by viewModel.preflightPrompt.collectAsState()
    val isCheckingStorage by viewModel.isCheckingStorage.collectAsState()
    val lowStorageWarning by viewModel.lowStorageWarning.collectAsState()
    val context = LocalContext.current
    val reducedMotion = rememberFlowDeckReducedMotion()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val currentSnapshot = snapshot
    if (currentSnapshot == null) {
        LaunchedEffect(Unit) {
            onBack()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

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
            title = { Text("Batch processing is active", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground) },
            text = { Text("Stop batch processing after current photo and leave?") },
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
                val modeBadge = if (draftMode == PhotoQualityMode.STATUS_HD) "Quality 90" else "Quality 80"
                val modeSubtitle = if (draftMode == PhotoQualityMode.STATUS_HD) {
                    "Status HD • Quality 90"
                } else {
                    "Smaller File • Quality 80"
                }

                Scaffold(
                    bottomBar = {
                        ReadyMediaDock(
                            visible = true,
                            previewModel = currentSnapshot.items.firstOrNull()?.sourceIdentifier?.toUri(),
                            fallbackIcon = Icons.Default.Collections,
                            title = "${currentSnapshot.items.size} photos selected",
                            subtitle = modeSubtitle,
                            modeBadge = modeBadge,
                            actionLabel = "Prepare ${currentSnapshot.items.size} photos",
                            actionEnabled = !isCheckingStorage,
                            onActionClick = { viewModel.startBatch(draftMode) },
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
                                text = "Batch Preparation",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${currentSnapshot.items.size} photos selected",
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
                                                    viewModel.initializeQueue(newIdentifiers)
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
                                                viewModel.initializeQueue(newIdentifiers)
                                            }
                                        }
                                    )
                                }
                            }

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

            BatchState.Running, BatchState.Stopping -> {
                val processingIndex = currentSnapshot.items.indexOfFirst { it.state == ItemState.Processing }
                    .takeIf { it >= 0 } ?: currentSnapshot.items.indexOfFirst { it.state == ItemState.Waiting }

                val displayIndex = if (processingIndex >= 0) processingIndex + 1 else currentSnapshot.items.size
                val total = currentSnapshot.items.size
                val summary = BatchPhotoSummary.fromItems(currentSnapshot.items)
                val progressPercent = summary.done.toFloat() / total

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
                        text = if (state == BatchState.Stopping) "Stopping batch..." else "Preparing photos",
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
                val summary = BatchPhotoSummary.fromItems(currentSnapshot.items)
                val shareableOutputUris = remember(currentSnapshot) {
                    BatchSharePolicy.extractShareableOutputUris(currentSnapshot)
                }
                val shareCount = shareableOutputUris.size
                val canShare = BatchSharePolicy.canShareBatch(currentSnapshot) && shareCount > 0
                val totalOutputSize = currentSnapshot.items.sumOf { it.outputData?.outputSize ?: 0L }
                val formattedSize = Formatter.formatShortFileSize(context, totalOutputSize)

                val shareLabel = if (shareCount == 1) {
                    stringResource(R.string.batch_share_single)
                } else {
                    stringResource(R.string.batch_share_all, shareCount)
                }
                val shareContentDescription = if (shareCount == 1) {
                    stringResource(R.string.batch_share_single_cd)
                } else {
                    stringResource(R.string.batch_share_all_cd, shareCount)
                }

                val onShareClick = {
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

                val onOpenGalleryClick = {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        type = "image/*"
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    try {
                        context.startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "No gallery app found", Toast.LENGTH_SHORT).show()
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
                    val useLandscapeSplit = isLandscape || (maxWidth > maxHeight && maxWidth >= 520.dp)
                    val compactPortrait = !useLandscapeSplit && maxHeight < 560.dp

                    if (useLandscapeSplit) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                BatchFinishedHeader(doneCount = summary.done)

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
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                BatchSummaryCard(
                                    summary = summary,
                                    formattedSize = formattedSize
                                )

                                BatchFinishedActions(
                                    canShare = canShare,
                                    shareLabel = shareLabel,
                                    shareContentDescription = shareContentDescription,
                                    onShareClick = onShareClick,
                                    hasDone = summary.done > 0,
                                    onOpenGalleryClick = onOpenGalleryClick,
                                    hasFailed = summary.failed > 0,
                                    onRetryFailed = { viewModel.retryFailed() },
                                    onStartAnother = {
                                        viewModel.reset()
                                        onBack()
                                    }
                                )
                            }
                        }
                    } else if (compactPortrait) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            BatchFinishedHeader(doneCount = summary.done)

                            BatchSummaryCard(
                                summary = summary,
                                formattedSize = formattedSize
                            )

                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(currentSnapshot.items, key = { it.id }) { item ->
                                    BatchStatusItemRow(item = item, reducedMotion = reducedMotion)
                                }
                            }

                            BatchFinishedActions(
                                canShare = canShare,
                                shareLabel = shareLabel,
                                shareContentDescription = shareContentDescription,
                                onShareClick = onShareClick,
                                hasDone = summary.done > 0,
                                onOpenGalleryClick = onOpenGalleryClick,
                                hasFailed = summary.failed > 0,
                                onRetryFailed = { viewModel.retryFailed() },
                                onStartAnother = {
                                    viewModel.reset()
                                    onBack()
                                }
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            BatchFinishedHeader(doneCount = summary.done)

                            BatchSummaryCard(
                                summary = summary,
                                formattedSize = formattedSize
                            )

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

                            BatchFinishedActions(
                                canShare = canShare,
                                shareLabel = shareLabel,
                                shareContentDescription = shareContentDescription,
                                onShareClick = onShareClick,
                                hasDone = summary.done > 0,
                                onOpenGalleryClick = onOpenGalleryClick,
                                hasFailed = summary.failed > 0,
                                onRetryFailed = { viewModel.retryFailed() },
                                onStartAnother = {
                                    viewModel.reset()
                                    onBack()
                                }
                            )
                        }
                    }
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
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Photo,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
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
                Text(
                    text = "Photo ${item.originalOrderIndex + 1}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Photo,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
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
                Text(
                    text = "Photo ${item.originalOrderIndex + 1}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusText = when (item.state) {
                    ItemState.Waiting -> "Waiting"
                    ItemState.Processing -> "Processing..."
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

            AnimatedContent(
                targetState = item.state,
                transitionSpec = { fadeIn(tween(animMs)) togetherWith fadeOut(tween(animMs)) },
                label = "BatchStatusIcon"
            ) { rowState ->
                when (rowState) {
                    ItemState.Done -> Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    ItemState.Failed -> Icon(Icons.Default.Error, null, tint = MaterialTheme.colorScheme.error)
                    ItemState.Processing -> CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    ItemState.Skipped -> Icon(Icons.Default.SkipNext, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    ItemState.Waiting -> Icon(Icons.Default.Schedule, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                }
            }
        }
    }
}

@Composable
private fun BatchFinishedHeader(doneCount: Int) {
    if (doneCount > 0) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Batch ready",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    } else {
        Text(
            text = "Batch finished",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun BatchSummaryCard(
    summary: BatchPhotoSummary,
    formattedSize: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Prepared: ${summary.done}", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
            if (summary.failed > 0) {
                Text("Failed: ${summary.failed}", color = MaterialTheme.colorScheme.error)
            }
            if (summary.skipped > 0) {
                Text("Skipped: ${summary.skipped}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (summary.done > 0) {
                Spacer(modifier = Modifier.height(2.dp))
                Text("Total output size: $formattedSize", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Saved to Pictures/StatusHD/Batch", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun BatchFinishedActions(
    canShare: Boolean,
    shareLabel: String,
    shareContentDescription: String,
    onShareClick: () -> Unit,
    hasDone: Boolean,
    onOpenGalleryClick: () -> Unit,
    hasFailed: Boolean,
    onRetryFailed: () -> Unit,
    onStartAnother: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (canShare) {
            Button(
                onClick = onShareClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 52.dp)
                    .semantics { contentDescription = shareContentDescription },
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = shareLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2
                )
            }
        }

        if (hasDone) {
            FilledTonalButton(
                onClick = onOpenGalleryClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 50.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoLibrary,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Open Gallery",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2
                )
            }
        }

        if (hasFailed) {
            Button(
                onClick = onRetryFailed,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 52.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Retry failed", maxLines = 2)
            }
        }

        OutlinedButton(
            onClick = onStartAnother,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minWidth = 48.dp, minHeight = 50.dp),
            shape = RoundedCornerShape(18.dp)
        ) {
            Text("Start another batch", maxLines = 2)
        }
    }
}
