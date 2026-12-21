package com.techwin.statushd.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import com.techwin.statushd.feature.preview.PrivateMessageViewModel
import com.techwin.statushd.ui.preview.PrivateMessagePreviewScreen
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.techwin.statushd.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techwin.statushd.BatchPhotoSelectionPolicy
import com.techwin.statushd.BatchPhotoViewModel
import com.techwin.statushd.BatchState
import com.techwin.statushd.PhotoUiState
import com.techwin.statushd.PhotoViewModel
import com.techwin.statushd.VideoViewModel
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationsViewModel
import com.techwin.statushd.feature.status.MediaAccessState
import com.techwin.statushd.feature.status.MediaPermissionPolicy
import com.techwin.statushd.feature.status.SavedStatusViewModel
import com.techwin.statushd.ui.components.FrameForgeBrandHeader
import com.techwin.statushd.ui.components.FrameForgeBrandMark
import com.techwin.statushd.ui.components.ThemeModeOrb
import com.techwin.statushd.ui.components.VinojanSignaturePlate
import com.techwin.statushd.ui.components.isSystemReducedMotion
import com.techwin.statushd.ui.navigation.CreateWorkflow
import com.techwin.statushd.ui.navigation.FrameForgeCreateScreen
import com.techwin.statushd.ui.navigation.FrameForgeDestination
import com.techwin.statushd.ui.navigation.FrameForgeLibraryScreen
import com.techwin.statushd.ui.navigation.FrameForgeNavigationBar
import com.techwin.statushd.ui.navigation.FrameForgeNavigationPolicy
import com.techwin.statushd.ui.navigation.FrameForgeNavigationState
import com.techwin.statushd.ui.navigation.FrameForgeTool
import com.techwin.statushd.ui.navigation.FrameForgeToolsScreen
import com.techwin.statushd.ui.navigation.LibrarySection
import com.techwin.statushd.ui.navigation.NavigationTransitionResult
import com.techwin.statushd.ui.navigation.PendingToolRequest
import com.techwin.statushd.ui.navigation.ToolAvailabilityContext
import com.techwin.statushd.ui.navigation.ToolRequestPhase
import com.techwin.statushd.ui.navigation.ToolRouteDecision
import com.techwin.statushd.ui.photo.BatchPhotoScreenContent
import com.techwin.statushd.ui.photo.PhotoScreenContent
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
    var destinationOrdinal by rememberSaveable { mutableIntStateOf(FrameForgeDestination.CREATE.ordinal) }
    var activeWorkflowOrdinal by rememberSaveable { mutableIntStateOf(-1) }
    var librarySectionOrdinal by rememberSaveable { mutableIntStateOf(LibrarySection.RECENT_CREATIONS.ordinal) }
    var showAbout by remember { mutableStateOf(false) }
    var isBatchActive by rememberSaveable { mutableStateOf(false) }

    var pendingVideoTargetDest by remember { mutableStateOf<FrameForgeDestination?>(null) }
    var pendingVideoTargetWorkflow by remember { mutableStateOf<CreateWorkflow?>(null) }
    var showPendingVideoDialog by remember { mutableStateOf(false) }

    var pendingBatchTargetDest by remember { mutableStateOf<FrameForgeDestination?>(null) }
    var pendingBatchTargetWorkflow by remember { mutableStateOf<CreateWorkflow?>(null) }
    var showPendingBatchDialog by remember { mutableStateOf(false) }

    var pendingToolRequest by rememberSaveable { mutableStateOf<PendingToolRequest?>(null) }

    val navState = FrameForgeNavigationState(
        destination = FrameForgeDestination.entries[destinationOrdinal.coerceIn(0, FrameForgeDestination.entries.lastIndex)],
        activeCreateWorkflow = activeWorkflowOrdinal.takeIf { it in CreateWorkflow.entries.indices }?.let { CreateWorkflow.entries[it] },
        librarySection = LibrarySection.entries[librarySectionOrdinal.coerceIn(0, LibrarySection.entries.lastIndex)],
        pendingToolRequest = pendingToolRequest
    )

    fun applyNavState(updated: FrameForgeNavigationState) {
        destinationOrdinal = updated.destination.ordinal
        activeWorkflowOrdinal = updated.activeCreateWorkflow?.ordinal ?: -1
        librarySectionOrdinal = updated.librarySection.ordinal
        pendingToolRequest = updated.pendingToolRequest
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    val showSubtitle = with(density) { containerWidthPx.toDp() >= 600.dp }

    val currentThemeMode by appearanceViewModel.themeMode.collectAsStateWithLifecycle()
    val videoUiState by videoViewModel.uiState.collectAsStateWithLifecycle()
    val photoUiState by photoViewModel.uiState.collectAsStateWithLifecycle()
    val batchSnapshot by batchPhotoViewModel.snapshot.collectAsStateWithLifecycle()
    val recentItems by recentCreationsViewModel.creations.collectAsStateWithLifecycle()

    val privateMessageViewModel: PrivateMessageViewModel = viewModel()
    var activeTool by remember { mutableStateOf<FrameForgeTool?>(null) }

    val isVideoProcessing = videoUiState.isProcessing
    val isBatchRunningOrStopping = isBatchActive &&
        (batchSnapshot?.state == BatchState.Running || batchSnapshot?.state == BatchState.Stopping)

    val toolAvailabilityContext = ToolAvailabilityContext(
        hasPreparedPhoto = photoUiState is PhotoUiState.Saved,
        hasSelectedVideo = videoUiState.selectedVideoUri != null,
        hasPreparedRecentOutputs = recentItems.any { it.availability == RecentCreationAvailability.AVAILABLE }
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    var hasRequestedMediaPermissions by rememberSaveable { mutableStateOf(false) }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val updated = MediaPermissionPolicy.checkAccessState(context)
        savedStatusViewModel.onMediaPermissionStateChanged(updated)
    }

    LaunchedEffect(Unit) {
        recentCreationsViewModel.reconcileAvailability()
        val currentAccess = MediaPermissionPolicy.checkAccessState(context)
        savedStatusViewModel.onMediaPermissionStateChanged(currentAccess)
        if (!hasRequestedMediaPermissions && currentAccess == MediaAccessState.DENIED) {
            hasRequestedMediaPermissions = true
            mediaPermissionLauncher.launch(MediaPermissionPolicy.requiredPermissions())
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updated = MediaPermissionPolicy.checkAccessState(context)
                savedStatusViewModel.onMediaPermissionStateChanged(updated)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(navState.pendingToolRequest, photoUiState) {
        val request = navState.pendingToolRequest ?: return@LaunchedEffect
        if (request.tool == FrameForgeTool.SMART_CROP) {
            if (photoUiState is PhotoUiState.Saved) {
                photoViewModel.openSmartCrop()
                applyNavState(FrameForgeNavigationPolicy.clearPendingToolRequest(navState))
            }
        }
    }

    LaunchedEffect(navState.pendingToolRequest, videoUiState.selectedVideoUri, videoUiState.durationMs) {
        val request = navState.pendingToolRequest ?: return@LaunchedEffect
        if (request.tool == FrameForgeTool.VIDEO_TRIM && request.phase == ToolRequestPhase.READY_TO_OPEN) {
            if (videoUiState.selectedVideoUri != null && videoUiState.durationMs > 0L) {
                videoViewModel.openTrimStudio()
                applyNavState(FrameForgeNavigationPolicy.clearPendingToolRequest(navState))
            }
        }
    }

    LaunchedEffect(batchSnapshot?.state, showPendingBatchDialog) {
        if (showPendingBatchDialog && batchSnapshot?.state == BatchState.Finished) {
            val dest = pendingBatchTargetDest ?: FrameForgeDestination.CREATE
            val workflow = pendingBatchTargetWorkflow
            showPendingBatchDialog = false
            pendingBatchTargetDest = null
            pendingBatchTargetWorkflow = null
            batchPhotoViewModel.reset()
            isBatchActive = false
            applyNavState(
                navState.copy(
                    destination = dest,
                    activeCreateWorkflow = workflow
                )
            )
        }
    }

    fun handleTransition(result: NavigationTransitionResult) {
        when (result) {
            is NavigationTransitionResult.Updated -> applyNavState(result.state)
            is NavigationTransitionResult.ConfirmActiveVideo -> {
                pendingVideoTargetDest = result.targetDestination
                pendingVideoTargetWorkflow = result.targetWorkflow
                showPendingVideoDialog = true
            }
            is NavigationTransitionResult.ConfirmActiveBatch -> {
                pendingBatchTargetDest = result.targetDestination
                pendingBatchTargetWorkflow = result.targetWorkflow
                showPendingBatchDialog = true
            }
            NavigationTransitionResult.AllowSystemBack -> Unit
        }
    }

    val shouldInterceptBack = navState.destination != FrameForgeDestination.CREATE ||
        navState.activeCreateWorkflow != null

    BackHandler(enabled = shouldInterceptBack) {
        handleTransition(
            FrameForgeNavigationPolicy.resolveBackNavigation(
                current = navState,
                isVideoProcessing = isVideoProcessing,
                isBatchRunningOrStopping = isBatchRunningOrStopping
            )
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    FrameForgeBrandHeader(
                        showTagline = showSubtitle,
                        isHeading = true
                    )
                },
                navigationIcon = {
                    FrameForgeBrandMark(
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp)
                    )
                },
                actions = {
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
            FrameForgeNavigationBar(
                selectedDestination = navState.destination,
                onSelectDestination = { target ->
                    handleTransition(
                        FrameForgeNavigationPolicy.selectDestination(
                            current = navState,
                            target = target,
                            isVideoProcessing = isVideoProcessing,
                            isBatchRunningOrStopping = isBatchRunningOrStopping
                        )
                    )
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize()) {
            val pendingReq = navState.pendingToolRequest
            if (pendingReq != null && pendingReq.phase == ToolRequestPhase.AWAITING_SELECTION) {
                val msg = when (pendingReq.tool) {
                    FrameForgeTool.SMART_CROP -> stringResource(R.string.tool_guidance_smart_crop)
                    FrameForgeTool.VIDEO_TRIM -> ""
                    FrameForgeTool.SEQUENCE_DECK -> stringResource(R.string.tool_guidance_sequence_deck)
                    FrameForgeTool.PRIVACY_SAFE_SHARE -> stringResource(R.string.tool_guidance_privacy_safe_share)
                    FrameForgeTool.PRIVATE_MESSAGE_PREVIEW -> ""
                }
                if (msg.isNotEmpty()) {
                    ToolGuidanceBanner(
                        message = msg,
                        onCancel = {
                            applyNavState(FrameForgeNavigationPolicy.onMediaSelectionCanceled(navState))
                        },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = paddingValues.calculateTopPadding() + 8.dp)
                            .padding(horizontal = 16.dp)
                            .zIndex(10f)
                    )
                }
            }

            when (navState.destination) {
                FrameForgeDestination.CREATE -> {
                    when (navState.activeCreateWorkflow) {
                        null -> FrameForgeCreateScreen(
                            paddingValues = paddingValues,
                            onOpenPhoto = {
                                handleTransition(
                                    FrameForgeNavigationPolicy.openCreateWorkflow(
                                        current = navState,
                                        workflow = CreateWorkflow.PHOTO,
                                        isVideoProcessing = isVideoProcessing,
                                        isBatchRunningOrStopping = isBatchRunningOrStopping
                                    )
                                )
                            },
                            onOpenBatch = {
                                handleTransition(
                                    FrameForgeNavigationPolicy.openCreateWorkflow(
                                        current = navState,
                                        workflow = CreateWorkflow.BATCH,
                                        isVideoProcessing = isVideoProcessing,
                                        isBatchRunningOrStopping = isBatchRunningOrStopping
                                    )
                                )
                            },
                            onOpenVideo = {
                                handleTransition(
                                    FrameForgeNavigationPolicy.openCreateWorkflow(
                                        current = navState,
                                        workflow = CreateWorkflow.VIDEO,
                                        isVideoProcessing = isVideoProcessing,
                                        isBatchRunningOrStopping = isBatchRunningOrStopping
                                    )
                                )
                            }
                        )
                        CreateWorkflow.PHOTO -> PhotoScreenContent(
                            viewModel = photoViewModel,
                            paddingValues = paddingValues,
                            onNavigateToBatch = { uris ->
                                val identifiers = uris.map { it.toString() }
                                val policyResult = BatchPhotoSelectionPolicy.validateAndDeduplicate(identifiers)
                                if (policyResult.isValidForStart) {
                                    batchPhotoViewModel.initializeQueue(identifiers)
                                    isBatchActive = true
                                    applyNavState(
                                        navState.copy(
                                            destination = FrameForgeDestination.CREATE,
                                            activeCreateWorkflow = CreateWorkflow.BATCH
                                        )
                                    )
                                } else {
                                    Toast.makeText(context, "Select 2 to 10 photos for a batch.", Toast.LENGTH_LONG).show()
                                }
                            },
                            onPhotoSelectedForTool = {
                                applyNavState(
                                    FrameForgeNavigationPolicy.onMediaSelectedForTool(navState)
                                )
                            },
                            onPickerCanceled = {
                                applyNavState(
                                    FrameForgeNavigationPolicy.onMediaSelectionCanceled(navState)
                                )
                            }
                        )
                        CreateWorkflow.BATCH -> BatchPhotoScreenContent(
                            viewModel = batchPhotoViewModel,
                            paddingValues = paddingValues,
                            onBack = {
                                isBatchActive = false
                                applyNavState(navState.copy(activeCreateWorkflow = null))
                            },
                            onViewCreations = {
                                applyNavState(
                                    FrameForgeNavigationPolicy.selectLibrarySection(
                                        current = navState,
                                        section = LibrarySection.RECENT_CREATIONS
                                    )
                                )
                            }
                        )
                        CreateWorkflow.VIDEO -> VideoScreenContent(
                            viewModel = videoViewModel,
                            paddingValues = paddingValues,
                            onVideoSelectedForTool = {
                                applyNavState(
                                    FrameForgeNavigationPolicy.onMediaSelectedForTool(navState)
                                )
                            },
                            onPickerCanceled = {
                                applyNavState(
                                    FrameForgeNavigationPolicy.onMediaSelectionCanceled(navState)
                                )
                            }
                        )
                    }
                }

                FrameForgeDestination.LIBRARY -> FrameForgeLibraryScreen(
                    selectedSection = navState.librarySection,
                    onSelectSection = { section ->
                        applyNavState(
                            FrameForgeNavigationPolicy.selectLibrarySection(
                                current = navState,
                                section = section
                            )
                        )
                    },
                    paddingValues = paddingValues,
                    savedStatusViewModel = savedStatusViewModel,
                    onBackToCreate = {
                        applyNavState(navState.copy(destination = FrameForgeDestination.CREATE))
                    },
                    onNavigateToPhoto = { uri ->
                        photoViewModel.selectPhoto(uri)
                        applyNavState(
                            navState.copy(
                                destination = FrameForgeDestination.CREATE,
                                activeCreateWorkflow = CreateWorkflow.PHOTO
                            )
                        )
                    },
                    onNavigateToVideo = { uri, duration, w, h, bitrate ->
                        videoViewModel.selectVideo(uri, duration, w, h, bitrate)
                        applyNavState(
                            navState.copy(
                                destination = FrameForgeDestination.CREATE,
                                activeCreateWorkflow = CreateWorkflow.VIDEO
                            )
                        )
                    },
                    pendingToolRequest = navState.pendingToolRequest,
                    onClearPendingToolRequest = {
                        applyNavState(FrameForgeNavigationPolicy.clearPendingToolRequest(navState))
                    },
                    onCancelPendingToolRequest = {
                        applyNavState(FrameForgeNavigationPolicy.onMediaSelectionCanceled(navState))
                    }
                )

                FrameForgeDestination.TOOLS -> FrameForgeToolsScreen(
                    paddingValues = paddingValues,
                    availabilityContext = toolAvailabilityContext,
                    onToolSelected = { tool, decision ->
                        when (decision) {
                            ToolRouteDecision.OpenExistingWorkflow -> when (tool) {
                                FrameForgeTool.SMART_CROP -> applyNavState(
                                    navState.copy(
                                        destination = FrameForgeDestination.CREATE,
                                        activeCreateWorkflow = CreateWorkflow.PHOTO
                                    )
                                )
                                FrameForgeTool.VIDEO_TRIM -> applyNavState(
                                    navState.copy(
                                        destination = FrameForgeDestination.CREATE,
                                        activeCreateWorkflow = CreateWorkflow.VIDEO
                                    )
                                )
                                FrameForgeTool.PRIVATE_MESSAGE_PREVIEW -> {
                                    activeTool = FrameForgeTool.PRIVATE_MESSAGE_PREVIEW
                                }
                                FrameForgeTool.SEQUENCE_DECK,
                                FrameForgeTool.PRIVACY_SAFE_SHARE -> {
                                    val msg = if (tool == FrameForgeTool.SEQUENCE_DECK) {
                                        "Select prepared photos or videos to build a sequence."
                                    } else {
                                        "Choose a prepared photo or video to create a privacy-safe sharing copy."
                                    }
                                    Toast.makeText(
                                        context,
                                        msg,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    applyNavState(
                                        FrameForgeNavigationPolicy.selectLibrarySection(
                                            current = navState,
                                            section = LibrarySection.RECENT_CREATIONS
                                        )
                                    )
                                }
                            }
                            ToolRouteDecision.RequirePhotoSelection -> {
                                Toast.makeText(
                                    context,
                                    "Choose a photo to adjust its framing.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                handleTransition(
                                    FrameForgeNavigationPolicy.startToolRequest(navState, tool, decision)
                                )
                            }
                            ToolRouteDecision.RequireVideoSelection -> {
                                Toast.makeText(
                                    context,
                                    "Choose a video to select the portion you want to prepare.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                handleTransition(
                                    FrameForgeNavigationPolicy.startToolRequest(navState, tool, decision)
                                )
                            }
                            ToolRouteDecision.RequireRecentSelection -> {
                                val msg = if (tool == FrameForgeTool.SEQUENCE_DECK) {
                                    "Select prepared photos or videos to build a sequence."
                                } else {
                                    "Choose a prepared photo or video to create a privacy-safe sharing copy."
                                }
                                Toast.makeText(
                                    context,
                                    msg,
                                    Toast.LENGTH_SHORT
                                ).show()
                                handleTransition(
                                    FrameForgeNavigationPolicy.startToolRequest(navState, tool, decision)
                                )
                            }
                            ToolRouteDecision.Unavailable -> Unit
                        }
                    }
                )
            }
        }

        if (activeTool == FrameForgeTool.PRIVATE_MESSAGE_PREVIEW) {
            PrivateMessagePreviewScreen(
                viewModel = privateMessageViewModel,
                paddingValues = paddingValues,
                onBack = { activeTool = null }
            )
        }

        if (showPendingVideoDialog) {
            AlertDialog(
                onDismissRequest = {
                    showPendingVideoDialog = false
                    pendingVideoTargetDest = null
                    pendingVideoTargetWorkflow = null
                },
                title = {
                    Text(
                        text = "Video preparation is active",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "Leave this screen while FrameForge continues preparing the video?",
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val dest = pendingVideoTargetDest ?: FrameForgeDestination.CREATE
                            val workflow = pendingVideoTargetWorkflow
                            showPendingVideoDialog = false
                            pendingVideoTargetDest = null
                            pendingVideoTargetWorkflow = null
                            applyNavState(
                                navState.copy(
                                    destination = dest,
                                    activeCreateWorkflow = workflow
                                )
                            )
                        }
                    ) {
                        Text("Continue in background")
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = {
                            showPendingVideoDialog = false
                            pendingVideoTargetDest = null
                            pendingVideoTargetWorkflow = null
                        }
                    ) {
                        Text("Stay")
                    }
                },
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (showPendingBatchDialog) {
            AlertDialog(
                onDismissRequest = {
                    showPendingBatchDialog = false
                    pendingBatchTargetDest = null
                    pendingBatchTargetWorkflow = null
                },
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
                            batchPhotoViewModel.stopAfterCurrent()
                            if (batchSnapshot?.state == BatchState.Finished) {
                                val dest = pendingBatchTargetDest ?: FrameForgeDestination.CREATE
                                val workflow = pendingBatchTargetWorkflow
                                showPendingBatchDialog = false
                                pendingBatchTargetDest = null
                                pendingBatchTargetWorkflow = null
                                batchPhotoViewModel.reset()
                                isBatchActive = false
                                applyNavState(
                                    navState.copy(
                                        destination = dest,
                                        activeCreateWorkflow = workflow
                                    )
                                )
                            }
                        }
                    ) {
                        Text("Stop after current and leave")
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = {
                            showPendingBatchDialog = false
                            pendingBatchTargetDest = null
                            pendingBatchTargetWorkflow = null
                        }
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
            val isReducedMotion = isSystemReducedMotion()

            ModalBottomSheet(
                onDismissRequest = { showAbout = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                var isSheetVisible by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    isSheetVisible = true
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            // Top edge rim highlight
                            drawLine(
                                color = Color.White.copy(alpha = 0.2f),
                                start = Offset(0f, 0f),
                                end = Offset(size.width, 0f),
                                strokeWidth = 1.5.dp.toPx()
                            )
                            // Soft radial aura behind header
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFF26C6DA).copy(alpha = 0.08f),
                                        Color(0xFF00897B).copy(alpha = 0.04f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width / 2f, 60.dp.toPx()),
                                    radius = 200.dp.toPx()
                                ),
                                center = Offset(size.width / 2f, 60.dp.toPx()),
                                radius = 200.dp.toPx()
                            )
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Stagger 0: Header Title
                        val anim0 by animateFloatAsState(
                            targetValue = if (isSheetVisible || isReducedMotion) 1f else 0f,
                            animationSpec = tween(durationMillis = 300, delayMillis = 0),
                            label = "stagger0"
                        )
                        Box(
                            modifier = Modifier.graphicsLayer {
                                alpha = anim0
                                translationY = (16.dp * (1f - anim0)).toPx()
                            }
                        ) {
                            Text(
                                text = "About FrameForge",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // Stagger 1: Tagline
                        val anim1 by animateFloatAsState(
                            targetValue = if (isSheetVisible || isReducedMotion) 1f else 0f,
                            animationSpec = tween(durationMillis = 300, delayMillis = 40),
                            label = "stagger1"
                        )
                        Box(
                            modifier = Modifier.graphicsLayer {
                                alpha = anim1
                                translationY = (16.dp * (1f - anim1)).toPx()
                            }
                        ) {
                            Text(
                                text = "Prepare. Create. Share.",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        // Stagger 2: Paragraph 1
                        val anim2 by animateFloatAsState(
                            targetValue = if (isSheetVisible || isReducedMotion) 1f else 0f,
                            animationSpec = tween(durationMillis = 300, delayMillis = 80),
                            label = "stagger2"
                        )
                        Box(
                            modifier = Modifier.graphicsLayer {
                                alpha = anim2
                                translationY = (16.dp * (1f - anim2)).toPx()
                            }
                        ) {
                            Text("FrameForge prepares media locally on your device.")
                        }

                        // Stagger 3: Paragraph 2
                        val anim3 by animateFloatAsState(
                            targetValue = if (isSheetVisible || isReducedMotion) 1f else 0f,
                            animationSpec = tween(durationMillis = 300, delayMillis = 120),
                            label = "stagger3"
                        )
                        Box(
                            modifier = Modifier.graphicsLayer {
                                alpha = anim3
                                translationY = (16.dp * (1f - anim3)).toPx()
                            }
                        ) {
                            Text("Messaging platforms may apply additional compression.")
                        }

                        // Stagger 4: Paragraph 3
                        val anim4 by animateFloatAsState(
                            targetValue = if (isSheetVisible || isReducedMotion) 1f else 0f,
                            animationSpec = tween(durationMillis = 300, delayMillis = 160),
                            label = "stagger4"
                        )
                        Box(
                            modifier = Modifier.graphicsLayer {
                                alpha = anim4
                                translationY = (16.dp * (1f - anim4)).toPx()
                            }
                        ) {
                            Text("FrameForge is an independent project and is not affiliated with, endorsed by or sponsored by WhatsApp or Meta.")
                        }

                        // Stagger 5: Creator Signature Card
                        val anim5 by animateFloatAsState(
                            targetValue = if (isSheetVisible || isReducedMotion) 1f else 0f,
                            animationSpec = tween(durationMillis = 350, delayMillis = 200),
                            label = "stagger5"
                        )
                        Box(
                            modifier = Modifier.graphicsLayer {
                                alpha = anim5
                                translationY = (16.dp * (1f - anim5)).toPx()
                            }
                        ) {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                alpha = anim5
                                translationY = (16.dp * (1f - anim5)).toPx()
                            }
                        ) {
                            val coroutineScope = rememberCoroutineScope()
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                VinojanSignaturePlate()
                                OutlinedButton(
                                    onClick = {
                                        val guideRepo = com.techwin.statushd.feature.guide.FrameForgeGuideRepository.getInstance(context)
                                        coroutineScope.launch {
                                            guideRepo.resetAllGuides()
                                            Toast.makeText(context, "Onboarding guides reset. Re-open features to view tips.", Toast.LENGTH_SHORT).show()
                                        }
                                        showAbout = false
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Text("Replay onboarding guides")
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
private fun ToolGuidanceBanner(
    message: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        tonalElevation = 6.dp,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    }
                )
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cancel tool selection",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}
