package com.techwin.statushd.ui.video

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.techwin.statushd.QualityMode
import com.techwin.statushd.VideoSharingHelper
import com.techwin.statushd.VideoViewModel
import com.techwin.statushd.ui.components.EmptyState
import com.techwin.statushd.ui.components.FlowDeckDestination
import com.techwin.statushd.ui.components.FlowDeckHeader
import com.techwin.statushd.ui.components.FlowDeckMotion
import com.techwin.statushd.ui.components.FlowDeckPolicy
import com.techwin.statushd.ui.components.MediaInfoCard
import com.techwin.statushd.ui.components.ModeSelectionRail
import com.techwin.statushd.ui.components.PixelLaundryArtwork
import com.techwin.statushd.ui.components.PixelLaundryPolicy
import com.techwin.statushd.ui.components.PrivacyStrip
import com.techwin.statushd.ui.components.ReadyMediaDock
import com.techwin.statushd.ui.components.RecentCreationRibbonItem
import com.techwin.statushd.ui.components.RecentCreationsRibbon
import com.techwin.statushd.ui.components.StatusPrimaryButton
import com.techwin.statushd.ui.components.StorageLowWarningBanner
import com.techwin.statushd.ui.components.StoragePreflightDialog
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class VideoPartMetadata(
    val partNumber: Int,
    val uri: Uri,
    val durationMs: Long?,
    val width: Int?,
    val height: Int?,
    val sizeBytes: Long?,
    val destination: String
)

@Composable
fun VideoScreenContent(
    viewModel: VideoViewModel,
    paddingValues: PaddingValues,
    recentRibbonItems: List<RecentCreationRibbonItem> = emptyList(),
    onOpenRecentCreations: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val preflightPrompt by viewModel.preflightPrompt.collectAsState()
    val isCheckingStorage by viewModel.isCheckingStorage.collectAsState()
    val lowStorageWarning by viewModel.lowStorageWarning.collectAsState()
    val context = LocalContext.current
    val reducedMotion = rememberFlowDeckReducedMotion()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, it)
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
                viewModel.selectVideo(it, durStr?.toLongOrNull() ?: 0L, width, height, bitKbps)
            } catch (_: Exception) {
                Toast.makeText(context, "The selected video could not be read.", Toast.LENGTH_SHORT).show()
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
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
    val isSuccess = uiState.completedUris.isNotEmpty()
    val showPersistentBar = hasSelection && !isProcessing && !isSuccess

    val partMetadataList by produceState<List<VideoPartMetadata>>(initialValue = emptyList(), uiState.completedUris) {
        if (uiState.completedUris.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            uiState.completedUris.mapIndexed { index, uri ->
                var durationMs: Long? = null
                var width: Int? = null
                var height: Int? = null
                var sizeBytes: Long? = null
                var destination = "Movies/HDStatus"

                try {
                    val retriever = android.media.MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        durationMs = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                        width = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                        height = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                    } finally {
                        try { retriever.release() } catch (_: Exception) {}
                    }
                } catch (_: Exception) {}

                try {
                    context.contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.SIZE, MediaStore.Video.Media.RELATIVE_PATH),
                        null, null, null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                sizeBytes = cursor.getLong(sizeIdx)
                            }
                            val pathIdx = cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                            if (pathIdx >= 0 && !cursor.isNull(pathIdx)) {
                                val path = cursor.getString(pathIdx)
                                if (!path.isNullOrBlank()) {
                                    destination = path.trimEnd('/')
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}

                if (sizeBytes == null || sizeBytes == 0L) {
                    try {
                        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                            if (pfd.statSize > 0) sizeBytes = pfd.statSize
                        }
                    } catch (_: Exception) {}
                }

                VideoPartMetadata(
                    partNumber = index + 1,
                    uri = uri,
                    durationMs = durationMs,
                    width = width,
                    height = height,
                    sizeBytes = sizeBytes,
                    destination = destination
                )
            }
        }
    }

    val expectedParts = VideoSharingHelper.calculatePartCount(uiState.durationMs, uiState.selectedMode.splitTime)
    val selectedBadge = if (uiState.selectedMode == QualityMode.FULL_HD) "1080p" else "720p"
    val dockSubtitle = buildString {
        if (uiState.width > 0 && uiState.height > 0) {
            append("${uiState.width} × ${uiState.height}")
        }
        if (uiState.durationMs > 0) {
            if (isNotEmpty()) append(" • ")
            append("${uiState.durationMs / 1000}s")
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
                actionLabel = "Prepare video",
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

        AnimatedContent(
            targetState = Triple(hasSelection, isProcessing, isSuccess),
            transitionSpec = { fadeIn(tween(stateTransitionMs)) togetherWith fadeOut(tween(stateTransitionMs)) },
            label = "VideoStateTransition"
        ) { (selected, processing, success) ->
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
                when {
                    processing -> {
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

                    success -> {
                        val isPartialSuccess = expectedParts > 0 && uiState.completedUris.size < expectedParts

                        if (isPartialSuccess) {
                            EmptyState(
                                icon = Icons.Default.Warning,
                                title = "Some parts are ready",
                                description = "${uiState.completedUris.size} ${if (uiState.completedUris.size == 1) "part was" else "parts were"} saved to Movies/HDStatus."
                            )

                            StatusPrimaryButton(
                                text = "Share successful parts",
                                icon = Icons.Default.Share,
                                onClick = {
                                    val intent = VideoSharingHelper.createShareIntent(
                                        uris = uiState.completedUris,
                                        sourceUri = uiState.selectedVideoUri,
                                        chooserTitle = "Share successful parts"
                                    )
                                    if (intent != null) {
                                        try {
                                            context.startActivity(intent)
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "No sharing app found", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )

                            OutlinedButton(
                                onClick = { openGallery(context) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                            ) {
                                Text("Open Gallery")
                            }

                            OutlinedButton(
                                onClick = {
                                    viewModel.clearError()
                                    viewModel.startProcessing()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                            ) {
                                Text("Try again")
                            }
                        } else {
                            val count = uiState.completedUris.size
                            EmptyState(
                                icon = Icons.Default.CheckCircle,
                                title = "Video ready",
                                description = "$count ${if (count == 1) "part" else "parts"} saved to Movies/HDStatus."
                            )

                            if (count >= 2) {
                                StatusPrimaryButton(
                                    text = "Share all parts",
                                    icon = Icons.Default.Share,
                                    enabled = true,
                                    onClick = {
                                        val intent = VideoSharingHelper.createShareIntent(
                                            uris = uiState.completedUris,
                                            sourceUri = uiState.selectedVideoUri,
                                            chooserTitle = "Share all video parts"
                                        )
                                        if (intent != null) {
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                Toast.makeText(context, "No sharing app found", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            } else {
                                StatusPrimaryButton(
                                    text = "Share video",
                                    icon = Icons.Default.Share,
                                    enabled = true,
                                    onClick = {
                                        val intent = VideoSharingHelper.createShareIntent(
                                            uris = uiState.completedUris,
                                            sourceUri = uiState.selectedVideoUri,
                                            chooserTitle = "Share video"
                                        )
                                        if (intent != null) {
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                Toast.makeText(context, "No sharing app found", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        Text(
                            text = "Created parts (${uiState.completedUris.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )

                        partMetadataList.forEach { part ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Part ${part.partNumber} of ${uiState.completedUris.size}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                try {
                                                    val shareIntent = VideoSharingHelper.createSinglePartShareIntent(part.uri)
                                                    context.startActivity(shareIntent)
                                                } catch (_: Exception) {
                                                    Toast.makeText(context, "No sharing app found", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Share", style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }

                                    if (part.durationMs != null && part.durationMs > 0) {
                                        Text(
                                            text = "Duration: ${part.durationMs / 1000}s",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (part.width != null && part.height != null && part.width > 0 && part.height > 0) {
                                        Text(
                                            text = "Resolution: ${part.width} × ${part.height}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (part.sizeBytes != null && part.sizeBytes > 0) {
                                        Text(
                                            text = "Size: ${Formatter.formatShortFileSize(context, part.sizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "Saved to: ${part.destination}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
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
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    selected -> {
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

                    else -> {
                        FlowDeckHeader(
                            state = FlowDeckPolicy.headerStateFor(FlowDeckDestination.VIDEO),
                            actionIcon = Icons.Default.VideoLibrary,
                            onActionClick = {
                                launcher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            reducedMotion = reducedMotion
                        )

                        if (recentRibbonItems.isNotEmpty()) {
                            RecentCreationsRibbon(
                                items = recentRibbonItems,
                                onSeeAll = onOpenRecentCreations,
                                onItemClick = { onOpenRecentCreations() }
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

    StoragePreflightDialog(
        prompt = preflightPrompt,
        onContinueUnavailable = { viewModel.continueAfterUnavailableStorage() },
        onDismissForManageStorage = { viewModel.dismissStoragePrompt() },
        onCancel = { viewModel.dismissStoragePrompt() }
    )
}

private fun openGallery(context: Context) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                type = "video/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(fallback)
        } catch (_: Exception) {
            Toast.makeText(context, "Could not open Gallery", Toast.LENGTH_SHORT).show()
        }
    }
}
