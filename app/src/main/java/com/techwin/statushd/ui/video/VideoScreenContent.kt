package com.techwin.statushd.ui.video

import android.content.ActivityNotFoundException
import android.content.res.Configuration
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techwin.statushd.QualityMode
import com.techwin.statushd.R
import com.techwin.statushd.VideoPartSetUiState
import com.techwin.statushd.VideoSharingHelper
import com.techwin.statushd.VideoViewModel
import com.techwin.statushd.feature.privacy.PrivacySafeMediaType
import com.techwin.statushd.feature.privacy.PrivacySafeSharePolicy
import com.techwin.statushd.feature.privacy.PrivacySafeShareViewModel
import com.techwin.statushd.ui.components.EmptyState
import com.techwin.statushd.ui.components.FlowDeckDestination
import com.techwin.statushd.ui.components.FlowDeckHeader
import com.techwin.statushd.ui.components.FlowDeckMotion
import com.techwin.statushd.ui.components.FlowDeckPolicy
import com.techwin.statushd.ui.components.MediaInfoCard
import com.techwin.statushd.ui.components.ModeSelectionRail
import com.techwin.statushd.ui.components.PixelLaundryArtwork
import com.techwin.statushd.ui.components.PixelLaundryPolicy
import com.techwin.statushd.ui.components.PrivacySafeShareHost
import com.techwin.statushd.ui.components.PrivacyStrip
import com.techwin.statushd.ui.components.ReadyMediaDock
import com.techwin.statushd.ui.components.StorageLowWarningBanner
import com.techwin.statushd.ui.components.StoragePreflightDialog
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion

@Composable
fun VideoScreenContent(
    viewModel: VideoViewModel,
    paddingValues: PaddingValues,
    onVideoSelectedForTool: () -> Unit = {},
    onPickerCanceled: () -> Unit = {},
    privacySafeShareViewModel: PrivacySafeShareViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val videoPartSetState by viewModel.videoPartSetState.collectAsState()
    val trimStudioState by viewModel.trimStudioState.collectAsState()
    val isShareActionPending by viewModel.isShareActionPending.collectAsState()
    val preflightPrompt by viewModel.preflightPrompt.collectAsState()
    val isCheckingStorage by viewModel.isCheckingStorage.collectAsState()
    val lowStorageWarning by viewModel.lowStorageWarning.collectAsState()
    val context = LocalContext.current
    val reducedMotion = rememberFlowDeckReducedMotion()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                val wStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                val hStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                val rotStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                val bitStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE)

                var width = wStr?.toIntOrNull() ?: 0
                var height = hStr?.toIntOrNull() ?: 0
                val rot = rotStr?.toIntOrNull() ?: 0
                val bitKbps = (bitStr?.toIntOrNull() ?: 0) / 1000

                if (rot == 90 || rot == 270) {
                    val tmp = width
                    width = height
                    height = tmp
                }
                viewModel.selectVideo(uri, durStr?.toLongOrNull() ?: 0L, width, height, bitKbps)
                onVideoSelectedForTool()
            } catch (_: Exception) {
                Toast.makeText(context, "The selected video could not be read.", Toast.LENGTH_SHORT).show()
                onPickerCanceled()
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        } else {
            onPickerCanceled()
        }
    }

    LaunchedEffect(uiState.error) {
        uiState.error?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
    }

    val hasSelection = uiState.selectedVideoUri != null
    val isProcessing = uiState.isProcessing
    val isSuccess = uiState.completedUris.isNotEmpty() || videoPartSetState !is VideoPartSetUiState.Idle
    val showPersistentBar = hasSelection && !isProcessing && !isSuccess

    val trimRange = trimStudioState.trimRange
    val isTrimActive = trimRange != null &&
        com.techwin.statushd.VideoTrimPolicy.validate(trimRange.startMs, trimRange.endMs, uiState.durationMs) == com.techwin.statushd.VideoTrimValidation.VALID &&
        (trimRange.startMs > 0L || trimRange.endMs < uiState.durationMs)
    val effectiveDurationMs = trimRange?.takeIf { isTrimActive }?.selectedDurationMs ?: uiState.durationMs
    val effectiveSeconds = effectiveDurationMs / 1000L

    val expectedParts = VideoSharingHelper.calculatePartCount(effectiveDurationMs, uiState.selectedMode.splitTime)
    val selectedBadge = if (uiState.selectedMode == QualityMode.FULL_HD) "1080p" else "720p"
    val dockSubtitle = buildString {
        if (uiState.width > 0 && uiState.height > 0) {
            append("${uiState.width} × ${uiState.height}")
        }
        if (effectiveSeconds > 0L) {
            if (isNotEmpty()) append(" • ")
            append("${effectiveSeconds}s")
        }
        if (expectedParts > 0) {
            if (isNotEmpty()) append(" • ")
            append("$expectedParts ${if (expectedParts == 1) "part" else "parts"}")
        }
    }

    Scaffold(
        bottomBar = {
            ReadyMediaDock(
                visible = showPersistentBar,
                previewModel = uiState.selectedVideoUri,
                fallbackIcon = Icons.Default.Videocam,
                title = "Selected Video",
                subtitle = dockSubtitle,
                modeBadge = selectedBadge,
                actionLabel = if (isTrimActive) stringResource(R.string.video_trim_prepare_button) else "Prepare video",
                actionEnabled = !isCheckingStorage,
                onActionClick = { viewModel.startProcessing() },
                bottomPadding = paddingValues.calculateBottomPadding(),
                reducedMotion = reducedMotion
            )
        },
        containerColor = Color.Transparent
    ) { innerPadding ->
        val contentBottomPadding = if (showPersistentBar) {
            innerPadding.calculateBottomPadding() + 24.dp
        } else {
            paddingValues.calculateBottomPadding() + 24.dp
        }
        val stateTransitionMs = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)
        val noViewerMsg = stringResource(R.string.video_no_viewer_app)
        val noShareAppMsg = stringResource(R.string.video_no_share_app)

        AnimatedContent(
            targetState = Triple(hasSelection, isProcessing, isSuccess),
            transitionSpec = { fadeIn(tween(stateTransitionMs)) togetherWith fadeOut(tween(stateTransitionMs)) },
            label = "VideoStateTransition"
        ) { (selected, processing, success) ->
            val standardPadding = PaddingValues(
                top = paddingValues.calculateTopPadding() + 16.dp,
                start = 20.dp,
                end = 20.dp,
                bottom = contentBottomPadding
            )

            when {
                processing -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(standardPadding),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        val isOrientationLandscape =
                            LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
                        val clampedProgress = PixelLaundryPolicy.clampProgressPercent(uiState.progress)
                        val expectedPartCount = VideoSharingHelper.calculatePartCount(
                            uiState.durationMs,
                            uiState.selectedMode.splitTime
                        )

                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val isLandscape = isOrientationLandscape || (maxWidth > maxHeight && maxWidth >= 520.dp)

                            if (isLandscape) {
                                val artworkSize = if (maxWidth < 600.dp) 196.dp else 208.dp
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.wrapContentSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        PixelLaundryArtwork(
                                            progressPercent = clampedProgress,
                                            expectedPartCount = expectedPartCount,
                                            artworkSize = artworkSize
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Text(
                                            text = "Preparing your video",
                                            style = MaterialTheme.typography.headlineSmall,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = "$clampedProgress%",
                                            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1
                                        )
                                        lowStorageWarning?.let { warning ->
                                            StorageLowWarningBanner(warning = warning)
                                        }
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
                            } else {
                                val artworkSize = if (maxWidth < 340.dp) 232.dp else 248.dp
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(20.dp)
                                ) {
                                    Text(
                                        text = "Preparing your video",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        textAlign = TextAlign.Center
                                    )
                                    PixelLaundryArtwork(
                                        progressPercent = clampedProgress,
                                        expectedPartCount = expectedPartCount,
                                        artworkSize = artworkSize
                                    )
                                    Text(
                                        text = "$clampedProgress%",
                                        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1
                                    )
                                    lowStorageWarning?.let { warning ->
                                        StorageLowWarningBanner(warning = warning)
                                    }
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
                    }
                }

                success -> {
                    when (val partSetState = videoPartSetState) {
                        is VideoPartSetUiState.Ready -> {
                            VideoPartSetCard(
                                partSet = partSetState.partSet,
                                isShareActionPending = isShareActionPending,
                                onOpenPart = { part ->
                                    viewModel.prepareOpenPart(
                                        part = part,
                                        onLaunch = { intent ->
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: ActivityNotFoundException) {
                                                Toast.makeText(context, noViewerMsg, Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onNotice = { msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                },
                                onSharePart = { part ->
                                    viewModel.prepareSharePart(
                                        part = part,
                                        onLaunch = { intent ->
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: ActivityNotFoundException) {
                                                Toast.makeText(context, noShareAppMsg, Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onNotice = { msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                },
                                onShareAll = {
                                    viewModel.prepareShareAll(
                                        onLaunch = { intent ->
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: ActivityNotFoundException) {
                                                Toast.makeText(context, noShareAppMsg, Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onNotice = { msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                },
                                onSharePrivacySafeCopy = { part ->
                                    PrivacySafeSharePolicy.createRequest(
                                        outputIdentifier = part.outputIdentifier,
                                        mediaType = PrivacySafeMediaType.VIDEO,
                                        sourceIdentifier = uiState.selectedVideoUri?.toString()
                                    )?.let { privacySafeShareViewModel.openPrompt(it) }
                                },
                                onBack = { viewModel.returnToVideoEditor() },
                                onClose = { viewModel.prepareAnotherVideo() },
                                onPrepareAnother = { viewModel.prepareAnotherVideo() },
                                contentPadding = standardPadding
                            )
                        }

                        is VideoPartSetUiState.Loading, is VideoPartSetUiState.Idle -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(standardPadding),
                                verticalArrangement = Arrangement.spacedBy(20.dp)
                            ) {
                                EmptyState(
                                    icon = Icons.Default.CheckCircle,
                                    title = stringResource(R.string.video_ready_heading),
                                    description = stringResource(R.string.video_part_loading_metadata)
                                )
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                OutlinedButton(
                                    onClick = { viewModel.prepareAnotherVideo() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                ) {
                                    Text(stringResource(R.string.video_prepare_another))
                                }
                            }
                        }
                    }
                }

                selected -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(standardPadding),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        MediaInfoCard(
                            uri = uiState.selectedVideoUri!!,
                            filename = "Selected Video",
                            badgeText = "MP4",
                            dimensions = "${uiState.width} × ${uiState.height}",
                            sizeStr = "",
                            durationStr = "${uiState.durationMs / 1000}s",
                            isVideo = true
                        )

                        ModeSelectionRail(
                            sectionTitle = "Choose your output",
                            options = FlowDeckPolicy.videoModeOptions(
                                selectedMode = uiState.selectedMode,
                                durationMs = uiState.durationMs
                            ),
                            iconForOption = { mode ->
                                if (mode == QualityMode.FULL_HD) Icons.Default.HighQuality else Icons.Default.Speed
                            },
                            onSelect = { mode -> viewModel.setMode(mode) },
                            reducedMotion = reducedMotion
                        )

                        OutlinedButton(
                            onClick = { viewModel.openTrimStudio() },
                            enabled = uiState.durationMs > 0L,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.video_trim_open_button))
                        }

                        OutlinedButton(
                            onClick = {
                                launcher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                        ) {
                            Text("Choose another video")
                        }
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(standardPadding),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Video preparation",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        Button(
                            onClick = {
                                launcher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VideoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Choose video",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        PrivacyStrip(
                            icon = Icons.Default.Lock,
                            title = "Private by design",
                            subtitle = "Processing happens on this device."
                        )

                        ModeSelectionRail(
                            sectionTitle = "Choose your output",
                            options = FlowDeckPolicy.videoModeOptions(
                                selectedMode = uiState.selectedMode,
                                durationMs = 0L
                            ),
                            iconForOption = { mode ->
                                if (mode == QualityMode.FULL_HD) Icons.Default.HighQuality else Icons.Default.Speed
                            },
                            onSelect = { mode -> viewModel.setMode(mode) },
                            reducedMotion = reducedMotion
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    BackHandler(enabled = videoPartSetState is VideoPartSetUiState.Ready) {
        viewModel.returnToVideoEditor()
    }

    BackHandler(enabled = trimStudioState.isOpen) {
        viewModel.closeTrimStudio()
    }

    AnimatedVisibility(
        visible = trimStudioState.isOpen && uiState.selectedVideoUri != null,
        enter = fadeIn(tween(if (reducedMotion) 0 else 200)),
        exit = fadeOut(tween(if (reducedMotion) 0 else 200)),
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
    ) {
        if (uiState.selectedVideoUri != null) {
            VideoTrimStudio(
                trimStudioState = trimStudioState,
                videoUri = uiState.selectedVideoUri!!,
                durationMs = uiState.durationMs,
                onClose = { viewModel.closeTrimStudio() },
                onAdjustStart = { newStart -> viewModel.adjustTrimStart(newStart) },
                onAdjustEnd = { newEnd -> viewModel.adjustTrimEnd(newEnd) },
                onSelectAudioTrack = { uri, name, dur, start, end -> viewModel.selectAudioTrack(uri, name, dur, start, end) },
                onRemoveAudioTrack = { viewModel.removeAudioTrack() },
                onToggleMuteOriginal = { muted -> viewModel.toggleMuteOriginal(muted) },
                onSetVolumeBalance = { balance -> viewModel.setVolumeBalance(balance) },
                onSetPlaybackSpeed = { speed -> viewModel.setPlaybackSpeed(speed) },
                onSetAudioStartOffset = { offset -> viewModel.setAudioStartOffset(offset) },
                onSetAudioTrimRange = { start, end -> viewModel.setAudioTrimRange(start, end) },
                onToggleLoopAudio = { loop -> viewModel.toggleLoopAudio(loop) },
                onToggleAudioFade = { fade -> viewModel.toggleAudioFade(fade) },
                onFitAudioToVideo = { viewModel.fitAudioToVideo() },
                onResetTrim = { viewModel.resetTrimRange() },
                onPrepareTrimmed = {
                    viewModel.closeTrimStudio()
                    viewModel.startProcessing()
                },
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
