package com.techwin.statushd.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techwin.statushd.BatchPhotoSelectionPolicy
import com.techwin.statushd.BatchPhotoViewModel
import com.techwin.statushd.BatchState
import com.techwin.statushd.PhotoViewModel
import com.techwin.statushd.VideoViewModel
import com.techwin.statushd.feature.recent.RecentCreationsViewModel
import com.techwin.statushd.feature.status.SavedStatusViewModel
import com.techwin.statushd.ui.components.FlowDeckPolicy
import com.techwin.statushd.ui.components.FlowNavigationBar
import com.techwin.statushd.ui.components.ThemeModeOrb
import com.techwin.statushd.ui.components.VinojanSignaturePlate
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion
import com.techwin.statushd.ui.photo.BatchPhotoScreenContent
import com.techwin.statushd.ui.photo.PhotoScreenContent
import com.techwin.statushd.ui.recent.RecentCreationsScreen
import com.techwin.statushd.ui.saved.SavedStatusScreenContent
import com.techwin.statushd.ui.theme.AppearanceViewModel
import com.techwin.statushd.ui.video.VideoScreenContent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusHdApp(
    videoViewModel: VideoViewModel = viewModel(),
    photoViewModel: PhotoViewModel = viewModel(),
    batchPhotoViewModel: BatchPhotoViewModel = viewModel(),
    savedStatusViewModel: SavedStatusViewModel = viewModel(),
    appearanceViewModel: AppearanceViewModel = viewModel(),
    recentCreationsViewModel: RecentCreationsViewModel = viewModel()
) {
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var showRecentCreations by rememberSaveable { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var isBatchActive by rememberSaveable { mutableStateOf(false) }
    var pendingNavigationTab by remember { mutableStateOf<Int?>(null) }
    var pendingBatchNavigationTab by remember { mutableStateOf<Int?>(null) }

    val context = LocalContext.current
    val density = LocalDensity.current
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    val showSubtitle = with(density) { containerWidthPx.toDp() >= 600.dp }
    val reducedMotion = rememberFlowDeckReducedMotion()

    val currentThemeMode by appearanceViewModel.themeMode.collectAsStateWithLifecycle()
    val videoUiState by videoViewModel.uiState.collectAsStateWithLifecycle()
    val batchSnapshot by batchPhotoViewModel.snapshot.collectAsStateWithLifecycle()
    val allCreations by recentCreationsViewModel.creations.collectAsStateWithLifecycle()

    val isVideoProcessing = videoUiState.isProcessing
    val isBatchRunningOrStopping = isBatchActive &&
        (batchSnapshot?.state == BatchState.Running || batchSnapshot?.state == BatchState.Stopping)

    val ribbonItems = remember(allCreations) {
        FlowDeckPolicy.selectRecentRibbonItems(allCreations)
    }

    LaunchedEffect(Unit) {
        recentCreationsViewModel.reconcileAvailability()
    }

    LaunchedEffect(batchSnapshot?.state, pendingBatchNavigationTab) {
        val target = pendingBatchNavigationTab
        if (target != null && batchSnapshot?.state == BatchState.Finished) {
            pendingBatchNavigationTab = null
            batchPhotoViewModel.reset()
            isBatchActive = false
            selectedTab = target
        }
    }

    fun handleTabClick(targetTab: Int) {
        if (selectedTab == targetTab) return
        when {
            selectedTab == 0 && isVideoProcessing -> {
                pendingNavigationTab = targetTab
            }
            selectedTab == 1 && isBatchRunningOrStopping -> {
                pendingBatchNavigationTab = targetTab
            }
            else -> {
                selectedTab = targetTab
            }
        }
    }

    if (showRecentCreations) {
        BackHandler(enabled = true) {
            showRecentCreations = false
        }
        RecentCreationsScreen(
            onBack = { showRecentCreations = false }
        )
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "StatusHD",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (showSubtitle) {
                                Text(
                                    text = "Private media preparation",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        Box(
                            modifier = Modifier
                                .padding(start = 16.dp, end = 8.dp)
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.MovieFilter,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showRecentCreations = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = "Recent creations",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ThemeModeOrb(
                            selectedMode = currentThemeMode,
                            onSelectMode = { mode -> appearanceViewModel.setThemeMode(mode) }
                        )
                        IconButton(
                            onClick = { showAbout = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "About",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                FlowNavigationBar(
                    selectedTab = selectedTab,
                    onSelectTab = { handleTabClick(it) },
                    reducedMotion = reducedMotion
                )
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { paddingValues ->
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                when (selectedTab) {
                    0 -> VideoScreenContent(
                        viewModel = videoViewModel,
                        paddingValues = paddingValues,
                        recentRibbonItems = ribbonItems,
                        onOpenRecentCreations = { showRecentCreations = true }
                    )
                    1 -> if (isBatchActive) {
                        BatchPhotoScreenContent(
                            viewModel = batchPhotoViewModel,
                            paddingValues = paddingValues,
                            onBack = { isBatchActive = false },
                            onViewCreations = { showRecentCreations = true }
                        )
                    } else {
                        PhotoScreenContent(
                            viewModel = photoViewModel,
                            paddingValues = paddingValues,
                            onNavigateToBatch = { uris ->
                                val identifiers = uris.map { it.toString() }
                                val policyResult = BatchPhotoSelectionPolicy.validateAndDeduplicate(identifiers)
                                if (policyResult.isValidForStart) {
                                    batchPhotoViewModel.initializeQueue(identifiers)
                                    isBatchActive = true
                                } else {
                                    Toast.makeText(context, "Select 2 to 10 photos for a batch.", Toast.LENGTH_LONG).show()
                                }
                            },
                            recentRibbonItems = ribbonItems,
                            onOpenRecentCreations = { showRecentCreations = true }
                        )
                    }
                    2 -> SavedStatusScreenContent(
                        viewModel = savedStatusViewModel,
                        paddingValues = paddingValues,
                        onNavigateToPhoto = { uri ->
                            photoViewModel.selectPhoto(uri)
                            selectedTab = 1
                        },
                        onNavigateToVideo = { uri, duration, w, h, bitrate ->
                            videoViewModel.selectVideo(uri, duration, w, h, bitrate)
                            selectedTab = 0
                        }
                    )
                }
            }

            if (pendingNavigationTab != null) {
                AlertDialog(
                    onDismissRequest = { pendingNavigationTab = null },
                    title = {
                        Text(
                            text = "Video preparation is active",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            text = "Leave this screen while StatusHD continues preparing the video?",
                            modifier = Modifier.verticalScroll(rememberScrollState())
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val target = pendingNavigationTab ?: 0
                                pendingNavigationTab = null
                                selectedTab = target
                            }
                        ) {
                            Text("Continue in background")
                        }
                    },
                    dismissButton = {
                        OutlinedButton(
                            onClick = { pendingNavigationTab = null }
                        ) {
                            Text("Stay")
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (pendingBatchNavigationTab != null) {
                AlertDialog(
                    onDismissRequest = { pendingBatchNavigationTab = null },
                    title = {
                        Text(
                            text = "Batch processing is active",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            text = "Stop batch processing after current photo and leave?",
                            modifier = Modifier.verticalScroll(rememberScrollState())
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val target = pendingBatchNavigationTab ?: 0
                                batchPhotoViewModel.stopAfterCurrent()
                                if (batchSnapshot?.state == BatchState.Finished) {
                                    pendingBatchNavigationTab = null
                                    batchPhotoViewModel.reset()
                                    isBatchActive = false
                                    selectedTab = target
                                }
                            }
                        ) {
                            Text("Stop after current and leave")
                        }
                    },
                    dismissButton = {
                        OutlinedButton(
                            onClick = { pendingBatchNavigationTab = null }
                        ) {
                            Text("Stay")
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (showAbout) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showAbout = false },
                    sheetState = sheetState,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = "About StatusHD",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text("StatusHD prepares media locally on your device.")
                        Text("Messaging platforms may apply additional compression.")
                        Text("StatusHD is an independent project and is not affiliated with, endorsed by or sponsored by WhatsApp or Meta.")
                        VinojanSignaturePlate()
                    }
                }
            }
        }
    }
}
