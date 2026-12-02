package com.techwin.statushd.ui.recent

import android.content.Context
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import com.techwin.statushd.feature.recent.RecentCreationsIntents
import com.techwin.statushd.feature.recent.RecentCreationsPolicy
import com.techwin.statushd.feature.recent.RecentCreationsViewModel
import com.techwin.statushd.ui.components.EmptyState
import com.techwin.statushd.ui.components.TonalBadge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentCreationsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecentCreationsViewModel = viewModel()
) {
    val context = LocalContext.current
    val allCreations by viewModel.creations.collectAsStateWithLifecycle()
    val filteredCreations by viewModel.filteredCreations.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.reconcileAvailability()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Recent creations",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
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
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (allCreations.isEmpty()) {
                        EmptyState(
                            icon = Icons.Default.History,
                            title = "No creations yet",
                            description = "Prepared photos and videos will appear here."
                        )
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
                            onOpen = { openCreation(context, creation) },
                            onShare = { shareCreation(context, creation) },
                            onRemove = { viewModel.removeFromHistory(creation.id) }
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
    }
}

@Composable
private fun RecentCreationCard(
    creation: RecentCreation,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isMissing = creation.availability == RecentCreationAvailability.MISSING
    val isPhoto = creation.mediaType == RecentCreationMediaType.PHOTO

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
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
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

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

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val originLabel = when (creation.origin) {
                    RecentCreationOrigin.SINGLE_PHOTO -> "Single Photo"
                    RecentCreationOrigin.BATCH_PHOTO -> "Batch Photo"
                    RecentCreationOrigin.VIDEO -> "Video"
                }
                TonalBadge(text = originLabel)

                if (creation.outputMode.isNotBlank()) {
                    TonalBadge(
                        text = creation.outputMode.replace("_", " "),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                if (creation.videoPartIndex != null && (creation.videoPartCount ?: 0) > 1) {
                    TonalBadge(
                        text = "Part ${creation.videoPartIndex}/${creation.videoPartCount}",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            val details = buildList {
                if (creation.width != null && creation.height != null) {
                    add("${creation.width} × ${creation.height}")
                }
                if (creation.durationMs != null && creation.durationMs > 0) {
                    val sec = (creation.durationMs + 500) / 1000
                    add("${sec}s")
                }
                if (creation.sizeBytes != null && creation.sizeBytes > 0) {
                    add(Formatter.formatFileSize(context, creation.sizeBytes))
                }
            }

            if (details.isNotEmpty()) {
                Text(
                    text = details.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpen,
                    enabled = !isMissing,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open")
                }

                Button(
                    onClick = onShare,
                    enabled = !isMissing,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share")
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
