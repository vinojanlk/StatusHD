package com.techwin.statushd.ui.photo

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techwin.statushd.PhotoQualityMode
import com.techwin.statushd.PhotoUiState
import com.techwin.statushd.PhotoViewModel
import com.techwin.statushd.R
import com.techwin.statushd.feature.privacy.PrivacySafeMediaType
import com.techwin.statushd.feature.privacy.PrivacySafeSharePolicy
import com.techwin.statushd.feature.privacy.PrivacySafeShareViewModel
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import com.techwin.statushd.feature.recent.RecentCreationsIntents
import com.techwin.statushd.ui.components.EmptyState
import com.techwin.statushd.ui.components.FlowDeckDestination
import com.techwin.statushd.ui.components.FlowDeckHeader
import com.techwin.statushd.ui.components.FlowDeckMotion
import com.techwin.statushd.ui.components.FlowDeckPolicy
import com.techwin.statushd.ui.components.MediaInfoCard
import com.techwin.statushd.ui.components.ModeSelectionRail
import com.techwin.statushd.ui.components.PhotoCompressionArtwork
import com.techwin.statushd.ui.components.PrivacySafeShareHost
import com.techwin.statushd.ui.components.PrivacyStrip
import com.techwin.statushd.ui.components.ReadyMediaDock
import com.techwin.statushd.ui.components.StatusPrimaryButton
import com.techwin.statushd.ui.components.StorageLowWarningBanner
import com.techwin.statushd.ui.components.StoragePreflightDialog
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion

@Composable
fun PhotoScreenContent(
    viewModel: PhotoViewModel,
    paddingValues: PaddingValues,
    onNavigateToBatch: (List<Uri>) -> Unit,
    onPhotoSelectedForTool: () -> Unit = {},
    onPickerCanceled: () -> Unit = {},
    privacySafeShareViewModel: PrivacySafeShareViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val proofState by viewModel.proofState.collectAsState()
    val smartCropState by viewModel.smartCropState.collectAsState()
    val isCaptionStudioOpen by viewModel.isCaptionStudioOpen.collectAsState()
    val captionDraft by viewModel.captionDraft.collectAsState()
    val impactPreview by viewModel.impactPreview.collectAsState()
    val preflightPrompt by viewModel.preflightPrompt.collectAsState()
    val isCheckingStorage by viewModel.isCheckingStorage.collectAsState()
    val lowStorageWarning by viewModel.lowStorageWarning.collectAsState()
    val context = LocalContext.current
    val reducedMotion = rememberFlowDeckReducedMotion()
    var idlePreferredMode by rememberSaveable { mutableStateOf(PhotoQualityMode.STATUS_HD) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.selectPhoto(uri)
            viewModel.setMode(idlePreferredMode)
            onPhotoSelectedForTool()
        } else {
            onPickerCanceled()
        }
    }

    val batchPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        when {
            uris.isEmpty() -> {
                // preserve current screen
            }
            uris.size == 1 || uris.size > 10 -> {
                Toast.makeText(context, "Select 2 to 10 photos for a batch.", Toast.LENGTH_LONG).show()
            }
            else -> {
                onNavigateToBatch(uris)
            }
        }
    }

    LaunchedEffect(uiState) {
        if (uiState is PhotoUiState.Error) {
            Toast.makeText(context, (uiState as PhotoUiState.Error).message, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
    }

    val selectedState = uiState as? PhotoUiState.Selected
    val isSelected = selectedState != null
    val isProcessing = uiState is PhotoUiState.Processing || uiState is PhotoUiState.Saving || uiState is PhotoUiState.Canceling

    val dockTitle = if (selectedState != null) {
        FlowDeckPolicy.sanitizeDisplayName(selectedState.fileName, RecentCreationMediaType.PHOTO)
    } else {
        "Selected photo"
    }
    val dockSubtitle = if (selectedState != null) {
        "${selectedState.inputWidth} × ${selectedState.inputHeight} • ${Formatter.formatShortFileSize(context, selectedState.inputSize)}"
    } else {
        ""
    }
    val dockBadge = if (selectedState?.mode == PhotoQualityMode.SMALLER_FILE) "Quality 80" else "Quality 90"

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        bottomBar = {
            ReadyMediaDock(
                visible = isSelected,
                previewModel = selectedState?.uri,
                fallbackIcon = Icons.Default.Photo,
                title = dockTitle,
                subtitle = dockSubtitle,
                modeBadge = dockBadge,
                actionLabel = "Prepare photo",
                actionEnabled = isSelected && !isProcessing && !isCheckingStorage,
                onActionClick = { viewModel.startProcessing() },
                bottomPadding = paddingValues.calculateBottomPadding(),
                reducedMotion = reducedMotion
            )
        },
        containerColor = Color.Transparent
    ) { innerPadding ->
        val contentBottomPadding = if (isSelected) {
            innerPadding.calculateBottomPadding() + 24.dp
        } else {
            paddingValues.calculateBottomPadding() + 24.dp
        }
        val stateTransitionMs = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)

        AnimatedContent(
            targetState = uiState,
            transitionSpec = { fadeIn(tween(stateTransitionMs)) togetherWith fadeOut(tween(stateTransitionMs)) },
            label = "PhotoStateTransition"
        ) { state ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        top = paddingValues.calculateTopPadding() + 16.dp,
                        start = 20.dp,
                        end = 20.dp,
                        bottom = contentBottomPadding
                    ),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                when (state) {
                    is PhotoUiState.Idle, is PhotoUiState.Error -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Photo preparation",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        Button(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Choose photo",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        PrivacyStrip(
                            icon = Icons.Default.Security,
                            title = "Personal metadata is not copied",
                            subtitle = "Source location and camera details stay out of the optimized copy."
                        )

                        OutlinedButton(
                            onClick = {
                                batchPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .semantics {
                                    this[SemanticsProperties.Text] = listOf(
                                        AnnotatedString("Choose multiple photos"),
                                        AnnotatedString("Prepare multiple photos")
                                    )
                                },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Collections,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Choose multiple photos",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        ModeSelectionRail(
                            sectionTitle = "Choose your output",
                            options = FlowDeckPolicy.photoModeOptions(idlePreferredMode),
                            iconForOption = { mode ->
                                if (mode == PhotoQualityMode.STATUS_HD) Icons.Default.HighQuality else Icons.Default.Compress
                            },
                            onSelect = { mode -> idlePreferredMode = mode },
                            reducedMotion = reducedMotion
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    is PhotoUiState.Selected -> {
                        MediaInfoCard(
                            uri = state.uri,
                            filename = FlowDeckPolicy.sanitizeDisplayName(state.fileName, RecentCreationMediaType.PHOTO),
                            badgeText = "JPEG",
                            dimensions = "${state.inputWidth} × ${state.inputHeight}",
                            sizeStr = Formatter.formatShortFileSize(context, state.inputSize),
                            isVideo = false
                        )

                        ModeSelectionRail(
                            sectionTitle = "Choose your output",
                            options = FlowDeckPolicy.photoModeOptions(state.mode, impactPreview),
                            iconForOption = { mode ->
                                if (mode == PhotoQualityMode.STATUS_HD) Icons.Default.HighQuality else Icons.Default.Compress
                            },
                            onSelect = { mode ->
                                idlePreferredMode = mode
                                viewModel.setMode(mode)
                            },
                            reducedMotion = reducedMotion
                        )

                        if (impactPreview != null || state.inputWidth <= 0) {
                            val duration = FlowDeckMotion.resolveDuration(240, reducedMotion)
                            val slideOffset = with(LocalDensity.current) { if (reducedMotion) 0 else 8.dp.roundToPx() }
                            AnimatedVisibility(
                                visible = true, // We only enter this block when it is selected, so it plays once per selection
                                enter = fadeIn(tween(duration)) + slideInVertically(tween(duration)) { slideOffset }
                            ) {
                                if (impactPreview != null) {
                                    val selectedOption = impactPreview!!.options.find { it.mode == state.mode }
                                    if (selectedOption != null) {
                                        AnimatedContent(
                                            targetState = selectedOption,
                                            transitionSpec = {
                                                val modeDuration = FlowDeckMotion.resolveDuration(200, reducedMotion)
                                                fadeIn(tween(modeDuration)) togetherWith fadeOut(tween(modeDuration))
                                            },
                                            label = "ImpactSummaryTransition"
                                        ) { option ->
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                if (!option.noUpscaleApplied) {
                                                    Text(
                                                        text = "Original ${impactPreview!!.sourceWidth} × ${impactPreview!!.sourceHeight} → Prepared ${option.outputWidth} × ${option.outputHeight}",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                                        textAlign = TextAlign.Center
                                                    )
                                                }

                                                if (smartCropState.cropState != null && com.techwin.statushd.SmartCropGeometry.isEffectiveCrop(smartCropState.cropState!!.normalizedCrop)) {
                                                    Spacer(Modifier.height(4.dp))
                                                    Text(
                                                        text = "Active crop applied",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        textAlign = TextAlign.Center
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "Dimensions unavailable",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                        ) {
                            Text("Choose another photo")
                        }
                    }

                    is PhotoUiState.Processing, PhotoUiState.Saving, PhotoUiState.Canceling -> {
                        val realProgress = (state as? PhotoUiState.Processing)?.progress
                        val headline = when (state) {
                            is PhotoUiState.Canceling -> "Canceling operation..."
                            is PhotoUiState.Saving -> "Saving photo"
                            else -> "Preparing your photo"
                        }
                        val subtext = when (state) {
                            is PhotoUiState.Processing -> "Resizing photo • ${state.progress}%"
                            is PhotoUiState.Saving -> "Writing optimized JPEG to Pictures/StatusHD"
                            is PhotoUiState.Canceling -> "Stopping safely"
                            else -> ""
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            PhotoCompressionArtwork(
                                isSaving = state is PhotoUiState.Saving,
                                isCanceling = state is PhotoUiState.Canceling,
                                progressPercent = realProgress,
                                reducedMotion = reducedMotion
                            )

                            Text(
                                text = headline,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center
                            )

                            if (subtext.isNotEmpty()) {
                                Text(
                                    text = subtext,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }

                            if (realProgress != null) {
                                LinearProgressIndicator(
                                    progress = { (realProgress.coerceIn(0, 100)) / 100f },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }

                            lowStorageWarning?.let { warning ->
                                StorageLowWarningBanner(warning = warning)
                            }

                            if (state !is PhotoUiState.Canceling) {
                                OutlinedButton(
                                    onClick = { viewModel.cancelProcessing() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }

                    is PhotoUiState.Saved -> {
                        EmptyState(
                            icon = Icons.Default.CheckCircle,
                            title = "Photo ready",
                            description = "Saved to Pictures/StatusHD"
                        )

                        MediaInfoCard(
                            uri = state.outputUri,
                            filename = "Optimized Photo",
                            badgeText = "JPEG",
                            dimensions = "${state.outputWidth} × ${state.outputHeight}",
                            sizeStr = Formatter.formatShortFileSize(context, state.outputSize),
                            isVideo = false
                        )

                        FilledTonalButton(
                            onClick = { viewModel.openProof() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Compare,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.proof_open_button),
                                maxLines = 2
                            )
                        }

                        StatusPrimaryButton(
                            text = "Share photo",
                            icon = Icons.Default.Share,
                            onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, state.outputUri)
                                    clipData = ClipData.newRawUri(null, state.outputUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                try {
                                    context.startActivity(Intent.createChooser(intent, "Share Photo"))
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(context, "No sharing app found", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )

                        FilledTonalButton(
                            onClick = {
                                PrivacySafeSharePolicy.createRequest(
                                    outputIdentifier = state.outputUri.toString(),
                                    mediaType = PrivacySafeMediaType.PHOTO,
                                    outputMode = viewModel.savedQualityMode.name
                                )?.let { privacySafeShareViewModel.openPrompt(it) }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.privacy_safe_share_button),
                                maxLines = 2
                            )
                        }

                        OutlinedButton(
                            onClick = { viewModel.reset() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                        ) {
                            Text("Choose another photo")
                        }
                    }
                }
            }
        }
    }

    val savedState = uiState as? PhotoUiState.Saved
    val deckEntryMs = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)

    BackHandler(enabled = proofState.isOpen && savedState != null) {
        viewModel.closeProof()
    }

    AnimatedVisibility(
        visible = proofState.isOpen && savedState != null,
        enter = fadeIn(tween(deckEntryMs)) + slideInVertically(tween(deckEntryMs)) { it / 16 },
        exit = fadeOut(tween(deckEntryMs)),
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
    ) {
        if (savedState != null) {
            val outputCreation = RecentCreation(
                id = RecentCreation.generateId(savedState.outputUri.toString()),
                outputUri = savedState.outputUri.toString(),
                mediaType = RecentCreationMediaType.PHOTO,
                origin = RecentCreationOrigin.SINGLE_PHOTO,
                outputMode = proofState.facts?.modeLabel ?: "",
                mimeType = "image/jpeg",
                displayName = null,
                sizeBytes = savedState.outputSize,
                width = savedState.outputWidth,
                height = savedState.outputHeight,
                durationMs = null,
                videoPartIndex = null,
                videoPartCount = null,
                createdAtEpochMs = 0L,
                availability = RecentCreationAvailability.AVAILABLE
            )

            Box(modifier = Modifier.fillMaxSize()) {
                PhotoProofDeck(
                    proofState = proofState,
                    outputUri = savedState.outputUri,
                    outputWidth = savedState.outputWidth,
                    outputHeight = savedState.outputHeight,
                    outputSize = savedState.outputSize,
                    loadPreviews = { maxLongEdgePx -> viewModel.loadProofPreviews(maxLongEdgePx) },
                    onBack = { viewModel.closeProof() },
                    onClose = { viewModel.reset() },
                    onSelectViewMode = { mode -> viewModel.setProofViewMode(mode) },
                    onOpenOutput = {
                        try {
                            context.startActivity(RecentCreationsIntents.createOpenChooser(outputCreation))
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(context, "No viewer app found", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onShareOutput = {
                        try {
                            context.startActivity(RecentCreationsIntents.createShareChooser(outputCreation))
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(context, "No sharing app found", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onSharePrivacySafeCopy = {
                        PrivacySafeSharePolicy.createRequest(
                            outputIdentifier = savedState.outputUri.toString(),
                            mediaType = PrivacySafeMediaType.PHOTO,
                            outputMode = viewModel.savedQualityMode.name
                        )?.let { privacySafeShareViewModel.openPrompt(it) }
                    },
                    onPreviewCrop = { viewModel.openSmartCrop() },
                    onAddCaption = { viewModel.openCaptionStudio() },
                    onPrepareAnother = { viewModel.reset() },
                    reducedMotion = reducedMotion
                )
            }
        }
    }

    BackHandler(enabled = proofState.isOpen && savedState != null) {
        if (proofState.viewMode != com.techwin.statushd.ProofViewMode.PREPARED) {
            viewModel.setProofViewMode(com.techwin.statushd.ProofViewMode.PREPARED)
        } else {
            viewModel.closeProof()
        }
    }

    BackHandler(enabled = smartCropState.isOpen && savedState != null) {
        viewModel.closeSmartCrop()
    }

    AnimatedVisibility(
        visible = smartCropState.isOpen && savedState != null,
        enter = fadeIn(tween(deckEntryMs)) + slideInVertically(tween(deckEntryMs)) { it / 16 },
        exit = fadeOut(tween(deckEntryMs)),
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
    ) {
        if (savedState != null) {
            SmartCropPreview(
                smartCropState = smartCropState,
                outputUri = savedState.outputUri,
                loadPreview = { maxLongEdgePx -> viewModel.loadSmartCropPreview(maxLongEdgePx) },
                onClose = { viewModel.closeSmartCrop() },
                onSelectRatio = { ratio -> viewModel.selectSmartCropRatio(ratio) },
                onDragDelta = { dx, dy, vw, vh ->
                    viewModel.moveSmartCropByViewportDelta(dx, dy, vw, vh)
                },
                onResizeHandle = { handle, dx, dy ->
                    viewModel.resizeSmartCropFrame(handle, dx, dy)
                },
                onZoomFactor = { zoom ->
                    viewModel.zoomSmartCropFrame(zoom)
                },
                onMoveStep = { direction -> viewModel.moveSmartCropByStep(direction) },
                onReset = { viewModel.resetSmartCrop() },
                onPrepareCropped = { viewModel.prepareCroppedPhoto() },
                reducedMotion = reducedMotion
            )
        }
    }

    BackHandler(enabled = isCaptionStudioOpen && savedState != null) {
        viewModel.closeCaptionStudio()
    }

    AnimatedVisibility(
        visible = isCaptionStudioOpen && savedState != null,
        enter = fadeIn(tween(deckEntryMs)) + slideInVertically(tween(deckEntryMs)) { it / 16 },
        exit = fadeOut(tween(deckEntryMs)),
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
    ) {
        if (savedState != null) {
            PhotoCaptionStudio(
                captionDraft = captionDraft,
                preparedOutputUri = savedState.outputUri,
                outputWidth = savedState.outputWidth,
                outputHeight = savedState.outputHeight,
                onClose = { viewModel.closeCaptionStudio() },
                onUpdateText = { text -> viewModel.updateCaptionText(text) },
                onUpdateStyle = { style -> viewModel.updateCaptionStyle(style) },
                onUpdateAnchor = { anchor -> viewModel.updateCaptionAnchor(anchor) },
                onUpdateSizeFraction = { size -> viewModel.updateCaptionSizeFraction(size) },
                onUpdateBackground = { bg -> viewModel.updateCaptionBackground(bg) },
                onResetDraft = { viewModel.resetCaptionDraft() },
                reducedMotion = reducedMotion
            )
        }
    }

    StoragePreflightDialog(
        prompt = preflightPrompt,
        onContinueUnavailable = { viewModel.continueAfterUnavailableStorage() },
        onDismissForManageStorage = { viewModel.dismissStoragePrompt() },
        onCancel = { viewModel.dismissStoragePrompt() }
    )

    PrivacySafeShareHost(viewModel = privacySafeShareViewModel)
    }
}
