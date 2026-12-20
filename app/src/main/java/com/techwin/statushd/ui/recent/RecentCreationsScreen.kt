package com.techwin.statushd.ui.recent

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.techwin.statushd.feature.recent.RecentMultiShareIntents
import com.techwin.statushd.feature.recent.RecentSelectionPolicy
import com.techwin.statushd.ui.components.FlowDeckMotion
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion
import com.techwin.statushd.ui.theme.studioTokens
import com.techwin.statushd.ui.theme.tabular
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Security
import androidx.compose.ui.res.stringResource
import com.techwin.statushd.R
import com.techwin.statushd.feature.privacy.PrivacySafeMediaType
import com.techwin.statushd.feature.privacy.PrivacySafeSharePolicy
import com.techwin.statushd.feature.privacy.PrivacySafeShareViewModel
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import com.techwin.statushd.feature.recent.RecentCreationsIntents
import com.techwin.statushd.feature.recent.RecentCreationsPolicy
import com.techwin.statushd.feature.recent.RecentCreationsViewModel
import com.techwin.statushd.ui.components.EmptyState
import com.techwin.statushd.ui.components.PrivacySafeShareHost
import com.techwin.statushd.ui.components.TonalBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RecentCreationsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    pendingToolRequest: com.techwin.statushd.ui.navigation.PendingToolRequest? = null,
    onClearPendingToolRequest: () -> Unit = {},
    onCancelPendingToolRequest: () -> Unit = {},
    viewModel: RecentCreationsViewModel = viewModel(),
    privacySafeShareViewModel: PrivacySafeShareViewModel = viewModel(),
    sequenceDeckViewModel: com.techwin.statushd.feature.sequence.SequenceDeckViewModel = viewModel()
) {
    val context = LocalContext.current
    val allCreations by viewModel.creations.collectAsStateWithLifecycle()
    val filteredCreations by viewModel.filteredCreations.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }

    var selectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var isPreparingShare by remember { mutableStateOf(false) }
    var showSequenceDeck by rememberSaveable { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val reducedMotion = rememberFlowDeckReducedMotion()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(pendingToolRequest) {
        if (pendingToolRequest != null && pendingToolRequest.phase == com.techwin.statushd.ui.navigation.ToolRequestPhase.AWAITING_SELECTION) {
            selectionMode = true
        }
    }

    if (showSequenceDeck) {
        // Controlled side effect: reconcile the Deck against Recent Creations only when
        // their availability fingerprint genuinely changes, never during composition.
        LaunchedEffect(filteredCreations.map { it.id to it.availability }) {
            sequenceDeckViewModel.reconcileAvailability(filteredCreations)
        }
        com.techwin.statushd.ui.sequence.SequenceDeckScreen(
            viewModel = sequenceDeckViewModel,
            latestCreations = filteredCreations,
            onBack = { showSequenceDeck = false }
        )
        return
    }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIds = emptySet()
        if (pendingToolRequest != null) {
            onCancelPendingToolRequest()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.reconcileAvailability()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.reconcileAvailability()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            val animDuration = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)
            AnimatedContent(
                targetState = selectionMode,
                transitionSpec = { fadeIn(tween(animDuration)) togetherWith fadeOut(tween(animDuration)) },
                label = "SelectionTopAppBar"
            ) { isSelectionMode ->
                if (isSelectionMode) {
                    val visibleAvailable = remember(filteredCreations) {
                        RecentSelectionPolicy.selectAllAvailable(filteredCreations)
                    }
                    val shareableItems = remember(filteredCreations, selectedIds) {
                        RecentSelectionPolicy.resolveShareableItems(filteredCreations, selectedIds)
                    }
                    val shareableCount = shareableItems.size
                    val allSelected = visibleAvailable.isNotEmpty() && selectedIds.containsAll(visibleAvailable)

                    TopAppBar(
                        title = {
                            Text(
                                text = "${selectedIds.size} selected",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                }
                            )
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    selectionMode = false
                                    selectedIds = emptySet()
                                    if (pendingToolRequest != null) {
                                        onCancelPendingToolRequest()
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close selection",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = {
                                    if (allSelected) {
                                        selectedIds = emptySet()
                                    } else {
                                        selectedIds = visibleAvailable
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (allSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                                    contentDescription = if (allSelected) "Clear selection" else "Select all",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (isPreparingShare) return@IconButton
                                    val selectedItems = filteredCreations.filter { it.id in selectedIds }
                                    sequenceDeckViewModel.clear()
                                    sequenceDeckViewModel.initialize(selectedItems)
                                    showSequenceDeck = true
                                    if (pendingToolRequest != null) {
                                        onClearPendingToolRequest()
                                    }
                                },
                                enabled = selectedIds.isNotEmpty() && selectedIds.size <= 20 && !isPreparingShare,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Sequence Deck",
                                    tint = if (selectedIds.isNotEmpty() && selectedIds.size <= 20) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (isPreparingShare) return@IconButton
                                    val snapshotList = filteredCreations
                                    val snapshotSelectedIds = selectedIds
                                    isPreparingShare = true
                                    coroutineScope.launch {
                                        try {
                                            val (reconciledList, detectedNewlyUnavailable) = withContext(Dispatchers.IO) {
                                                var foundUnavailable = false
                                                val checked = snapshotList.map { item ->
                                                    if (item.id in snapshotSelectedIds &&
                                                        item.availability == RecentCreationAvailability.AVAILABLE
                                                    ) {
                                                        if (isContentUriAccessible(context.contentResolver, item.outputUri)) {
                                                            item
                                                        } else {
                                                            foundUnavailable = true
                                                            item.copy(availability = RecentCreationAvailability.MISSING)
                                                        }
                                                    } else {
                                                        item
                                                    }
                                                }
                                                checked to foundUnavailable
                                            }
                                            if (detectedNewlyUnavailable) {
                                                viewModel.reconcileAvailability()
                                            }
                                            val resolved = RecentSelectionPolicy.resolveShareableItems(
                                                reconciledList,
                                                snapshotSelectedIds
                                            )
                                            val availableSelectedCount = reconciledList.count {
                                                it.id in snapshotSelectedIds &&
                                                    it.availability == RecentCreationAvailability.AVAILABLE &&
                                                    it.outputUri.trim().startsWith("content://", ignoreCase = true)
                                            }
                                            if (resolved.isEmpty()) {
                                                selectedIds = emptySet()
                                                Toast.makeText(
                                                    context,
                                                    "No selected files are available to share.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                if (availableSelectedCount < snapshotSelectedIds.size) {
                                                    Toast.makeText(
                                                        context,
                                                        "Some selected files are no longer available.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                    selectedIds = resolved.map { it.id }.toSet()
                                                }
                                                val intent = RecentMultiShareIntents.createShareIntent(resolved)
                                                if (intent != null) {
                                                    try {
                                                        context.startActivity(intent)
                                                    } catch (_: ActivityNotFoundException) {
                                                        Toast.makeText(
                                                            context,
                                                            "No sharing app found",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    } catch (_: SecurityException) {
                                                        viewModel.reconcileAvailability()
                                                        Toast.makeText(
                                                            context,
                                                            "No selected files are available to share.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                            }
                                        } finally {
                                            isPreparingShare = false
                                        }
                                    }
                                },
                                enabled = selectedIds.isNotEmpty() && !isPreparingShare,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = if (shareableCount == 1) "Share selected item" else "Share $shareableCount selected items",
                                    tint = if (selectedIds.isNotEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (allCreations.isNotEmpty()) {
                            IconButton(
                                onClick = { showClearDialog = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = "Clear all creations",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedFilter == RecentCreationsPolicy.Filter.ALL,
                    onClick = { viewModel.setFilter(RecentCreationsPolicy.Filter.ALL) },
                    label = { Text("All (${allCreations.size})") }
                )
                FilterChip(
                    selected = selectedFilter == RecentCreationsPolicy.Filter.PHOTOS,
                    onClick = { viewModel.setFilter(RecentCreationsPolicy.Filter.PHOTOS) },
                    label = {
                        val count = allCreations.count { it.mediaType == RecentCreationMediaType.PHOTO }
                        Text("Photos ($count)")
                    }
                )
                FilterChip(
                    selected = selectedFilter == RecentCreationsPolicy.Filter.VIDEOS,
                    onClick = { viewModel.setFilter(RecentCreationsPolicy.Filter.VIDEOS) },
                    label = {
                        val count = allCreations.count { it.mediaType == RecentCreationMediaType.VIDEO }
                        Text("Videos ($count)")
                    }
                )
            }

            if (filteredCreations.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (allCreations.isEmpty()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            EmptyState(
                                icon = Icons.Default.History,
                                title = "No creations yet",
                                description = "Your prepared photos and videos will appear here."
                            )
                            Button(
                                onClick = onBack,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Create something")
                            }
                        }
                    } else if (selectedFilter == RecentCreationsPolicy.Filter.PHOTOS) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            EmptyState(
                                icon = Icons.Default.Image,
                                title = "No prepared photos yet",
                                description = ""
                            )
                            Button(
                                onClick = onBack,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Prepare a photo")
                            }
                        }
                    } else if (selectedFilter == RecentCreationsPolicy.Filter.VIDEOS) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            EmptyState(
                                icon = Icons.Default.Videocam,
                                title = "No prepared videos yet",
                                description = ""
                            )
                            Button(
                                onClick = onBack,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Prepare a video")
                            }
                        }
                    } else {
                        EmptyState(
                            icon = Icons.Default.FilterList,
                            title = "No matching creations",
                            description = "Try selecting a different filter."
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = filteredCreations,
                        key = { it.id }
                    ) { creation ->
                        RecentCreationCard(
                            creation = creation,
                            selectionMode = selectionMode,
                            isSelected = selectedIds.contains(creation.id),
                            onToggleSelection = {
                                if (creation.availability == RecentCreationAvailability.AVAILABLE) {
                                    selectedIds = RecentSelectionPolicy.toggleSelection(selectedIds, creation.id)
                                    if (selectedIds.isEmpty()) {
                                        selectionMode = false
                                    }
                                }
                            },
                            onEnterSelectionMode = {
                                if (creation.availability == RecentCreationAvailability.AVAILABLE) {
                                    selectionMode = true
                                    selectedIds = setOf(creation.id)
                                }
                            },
                            onOpen = { openCreation(context, creation) },
                            onShare = { shareCreation(context, creation) },
                            onSharePrivacySafeCopy = {
                                val mediaType = if (creation.mediaType == RecentCreationMediaType.PHOTO) {
                                    PrivacySafeMediaType.PHOTO
                                } else {
                                    PrivacySafeMediaType.VIDEO
                                }
                                PrivacySafeSharePolicy.createRequest(
                                    outputIdentifier = creation.outputUri,
                                    mediaType = mediaType,
                                    outputMode = creation.outputMode
                                )?.let {
                                    privacySafeShareViewModel.openPrompt(it)
                                    if (pendingToolRequest != null) {
                                        onClearPendingToolRequest()
                                    }
                                }
                            },
                            onRemove = { viewModel.removeFromHistory(creation.id) },
                            reducedMotion = reducedMotion
                        )
                    }
                    item {
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }

        if (showClearDialog) {
            AlertDialog(
                onDismissRequest = { showClearDialog = false },
                title = {
                    Text(
                        text = "Clear recent creations?",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(text = "This clears the StatusHD list. Gallery files will not be deleted.")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.clearHistory()
                            showClearDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text("Clear list")
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = { showClearDialog = false }
                    ) {
                        Text("Cancel")
                    }
                },
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        PrivacySafeShareHost(viewModel = privacySafeShareViewModel)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentCreationCard(
    creation: RecentCreation,
    selectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelection: () -> Unit,
    onEnterSelectionMode: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSharePrivacySafeCopy: () -> Unit,
    onRemove: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isMissing = creation.availability == RecentCreationAvailability.MISSING
    val isPhoto = creation.mediaType == RecentCreationMediaType.PHOTO
    val effectiveSelected = isSelected && !isMissing

    val animDuration = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)
    val containerColor by animateColorAsState(
        targetValue = if (effectiveSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = tween(animDuration),
        label = "CardContainerColor"
    )
    val borderColor by animateColorAsState(
        targetValue = if (effectiveSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(animDuration),
        label = "CardBorderColor"
    )
    val borderWidth = if (effectiveSelected) 2.dp else 0.dp

    Card(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {
                    if (selectionMode) {
                        if (!isMissing) onToggleSelection()
                    } else if (!isMissing) {
                        onOpen()
                    }
                },
                onLongClick = {
                    if (!selectionMode && !isMissing) onEnterSelectionMode()
                }
            )
            .semantics(mergeDescendants = true) {
                if (selectionMode) {
                    selected = effectiveSelected
                }
                contentDescription = if (isMissing) {
                    if (isPhoto) "Prepared photo. Unavailable. Cannot be selected."
                    else "Prepared video. Unavailable. Cannot be selected."
                } else if (selectionMode) {
                    if (effectiveSelected) {
                        if (isPhoto) "Prepared photo. Selected." else "Prepared video. Selected."
                    } else {
                        if (isPhoto) "Prepared photo. Available." else "Prepared video. Available."
                    }
                } else {
                    if (isPhoto) "Prepared photo. Available. Double tap to open. Long press to select."
                    else "Prepared video. Available. Double tap to open. Long press to select."
                }
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(borderWidth, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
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
                            modifier = Modifier.size(24.dp),
                            tint = if (isPhoto) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondary
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = effectiveSelected,
                        enter = fadeIn(tween(animDuration)) + scaleIn(tween(animDuration)),
                        exit = fadeOut(tween(animDuration)) + scaleOut(tween(animDuration)),
                        modifier = Modifier.align(Alignment.BottomEnd)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(16.dp)
                                .background(MaterialTheme.colorScheme.onPrimary, CircleShape)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    val fallbackName = if (isPhoto) "Prepared photo" else "Prepared video"
                    Text(
                        text = creation.displayName ?: fallbackName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatTimestamp(creation.createdAtEpochMs),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AnimatedVisibility(
                    visible = !selectionMode,
                    enter = fadeIn(tween(animDuration)),
                    exit = fadeOut(tween(animDuration))
                ) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Remove from history",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val inlineSpec = buildList {
                add(if (isPhoto) "PHOTO" else "VIDEO")
                if (creation.videoPartIndex != null && (creation.videoPartCount ?: 0) > 1) {
                    add("Part ${creation.videoPartIndex}/${creation.videoPartCount}")
                }
                if (creation.width != null && creation.height != null) {
                    add("${creation.width}×${creation.height}")
                }
                if (creation.durationMs != null && creation.durationMs > 0) {
                    val sec = (creation.durationMs + 500) / 1000
                    add("${sec}s")
                }
                if (creation.sizeBytes != null && creation.sizeBytes > 0) {
                    add(Formatter.formatFileSize(context, creation.sizeBytes))
                }
            }.joinToString(" · ")

            Text(
                text = inlineSpec,
                style = MaterialTheme.typography.bodySmall.tabular(),
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (isMissing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "File no longer available",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            AnimatedVisibility(
                visible = !selectionMode,
                enter = fadeIn(tween(animDuration)),
                exit = fadeOut(tween(animDuration))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onShare,
                            enabled = !isMissing,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share", fontWeight = FontWeight.SemiBold)
                        }

                        FilledTonalButton(
                            onClick = onOpen,
                            enabled = !isMissing,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open")
                        }
                    }

                    Surface(
                        onClick = onSharePrivacySafeCopy,
                        enabled = !isMissing,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.studioTokens.privacyContainer,
                        contentColor = MaterialTheme.studioTokens.onPrivacyContainer,
                        border = BorderStroke(1.dp, MaterialTheme.studioTokens.privacyAccent.copy(alpha = 0.25f)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = MaterialTheme.studioTokens.privacyAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Privacy copy",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatTimestamp(epochMs: Long): String {
    val sdf = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
    return sdf.format(Date(epochMs))
}

private fun openCreation(context: Context, creation: RecentCreation) {
    try {
        val chooser = RecentCreationsIntents.createOpenChooser(creation)
        context.startActivity(chooser)
    } catch (_: Exception) {
        Toast.makeText(context, "No app available to open this file", Toast.LENGTH_SHORT).show()
    }
}

private fun shareCreation(context: Context, creation: RecentCreation) {
    try {
        val chooser = RecentCreationsIntents.createShareChooser(creation)
        context.startActivity(chooser)
    } catch (_: Exception) {
        Toast.makeText(context, "No app available to share this file", Toast.LENGTH_SHORT).show()
    }
}

private fun isContentUriAccessible(resolver: ContentResolver, uriString: String): Boolean {
    val trimmed = uriString.trim()
    if (!trimmed.startsWith("content://", ignoreCase = true)) return false
    val uri = try {
        trimmed.toUri()
    } catch (_: Exception) {
        return false
    }
    return try {
        val existsInQuery = resolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns._ID),
            null,
            null,
            null
        )?.use { cursor ->
            cursor.moveToFirst()
        } ?: false
        if (existsInQuery) {
            true
        } else {
            resolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        }
    } catch (_: Exception) {
        false
    }
}
