package com.techwin.statushd.ui.saved

import android.content.ClipData
import android.content.Intent
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.text.format.Formatter
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.techwin.statushd.feature.status.SavedStatusUiState
import com.techwin.statushd.feature.status.SavedStatusViewModel
import com.techwin.statushd.feature.status.StatusMediaItem
import com.techwin.statushd.feature.status.StatusMediaType
import com.techwin.statushd.ui.components.ErrorCard
import com.techwin.statushd.ui.components.FlowDeckMotion
import com.techwin.statushd.ui.components.StatusPrimaryButton
import com.techwin.statushd.ui.components.TonalBadge
import com.techwin.statushd.ui.components.rememberFlowDeckReducedMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SavedStatusScreenContent(
    viewModel: SavedStatusViewModel,
    paddingValues: PaddingValues,
    onNavigateToPhoto: (Uri) -> Unit,
    onNavigateToVideo: (Uri, Long, Int, Int, Int) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reducedMotion = rememberFlowDeckReducedMotion()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onForegroundReturned()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.onDestinationActivated()
    }

    val treeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.selectFolder(uri)
        } else {
            viewModel.onFolderPickerCanceled()
        }
    }

    val onGrantFolderAccess: () -> Unit = {
        treeLauncher.launch(SavedStatusViewModel.buildInitialStatusFolderUri())
    }

    val stateTransitionMs = FlowDeckMotion.resolveDuration(FlowDeckMotion.QUICK_MS, reducedMotion)

    AnimatedContent(
        targetState = uiState,
        transitionSpec = { fadeIn(tween(stateTransitionMs)) togetherWith fadeOut(tween(stateTransitionMs)) },
        label = "SavedStatusTransition"
    ) { state ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (state) {
                SavedStatusUiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }

                SavedStatusUiState.NoFolderSelected,
                SavedStatusUiState.PermissionLost -> {
                    SavedEmptyState(
                        isRefreshing = false,
                        onRefresh = { viewModel.refreshItems(isUserInitiated = true) },
                        onGrantFolderAccess = onGrantFolderAccess
                    )
                }

                is SavedStatusUiState.FolderLoaded -> {
                    if (state.items.isEmpty()) {
                        SavedEmptyState(
                            isRefreshing = state.isRefreshing,
                            onRefresh = { viewModel.refreshItems(isUserInitiated = true) },
                            onGrantFolderAccess = onGrantFolderAccess
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
                        ) {
                            items(state.items, key = { it.documentId }) { item ->
                                StatusGridItem(
                                    item = item,
                                    onClick = { viewModel.selectItem(item) }
                                )
                            }
                        }
                    }

                    // Detail Dialog
                    state.selectedItem?.let { selected ->
                        StatusDetailDialog(
                            item = selected,
                            isSaving = state.isSaving,
                            savedUri = state.savedUri,
                            savedMessage = state.savedMessage,
                            isSaveError = state.isSaveError,
                            onDismiss = { viewModel.selectItem(null) },
                            onSave = { viewModel.saveSelectedItem() },
                            onShare = {
                                state.savedUri?.let { uri ->
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = selected.mimeType
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        clipData = ClipData.newRawUri(null, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    try {
                                        context.startActivity(Intent.createChooser(intent, "Share Saved Status"))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "No app available to share", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onOptimize = {
                                viewModel.selectItem(null)
                                if (selected.mediaType == StatusMediaType.PHOTO) {
                                    onNavigateToPhoto(selected.uri)
                                } else {
                                    onNavigateToVideo(
                                        selected.uri,
                                        selected.durationMs,
                                        selected.width,
                                        selected.height,
                                        0
                                    )
                                }
                            }
                        )
                    }

                    // Consent Dialog
                    if (state.showConsentDialog) {
                        AlertDialog(
                            onDismissRequest = { viewModel.dismissConsentDialog() },
                            title = { Text("Privacy & Copyright Notice", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground) },
                            text = {
                                Text("Save only media you own or have permission from the creator and the people shown to keep. Viewing a status does not grant permission to repost it.")
                            },
                            confirmButton = {
                                Button(onClick = { viewModel.confirmConsent() }) {
                                    Text("I understand")
                                }
                            },
                            dismissButton = {
                                OutlinedButton(onClick = { viewModel.dismissConsentDialog() }) {
                                    Text("Cancel")
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is SavedStatusUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        ErrorCard(
                            message = state.message,
                            onRetry = { viewModel.checkAndLoadFolder() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedEmptyState(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onGrantFolderAccess: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.SearchOff,
            contentDescription = null,
            modifier = Modifier.size(52.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "No saved statuses found",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "View a status in your messaging app to load media here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onRefresh,
                enabled = !isRefreshing,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Refresh")
            }
            OutlinedButton(
                onClick = onGrantFolderAccess,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Grant folder")
            }
        }
    }
}

@Composable
fun StatusGridItem(
    item: StatusMediaItem,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(4f / 5f)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            var thumbnailFailed by remember(item.uri) { mutableStateOf(false) }

            AsyncImage(
                model = item.uri,
                contentDescription = item.displayName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = { thumbnailFailed = true },
                onSuccess = { thumbnailFailed = false }
            )

            if (thumbnailFailed) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (item.mediaType == StatusMediaType.VIDEO) {
                            Icons.Default.PlayCircle
                        } else {
                            Icons.Default.Image
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .height(80.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
            )

            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.7f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.mediaType == StatusMediaType.VIDEO) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        val sec = item.durationMs / 1000
                        Text(
                            text = "${sec}s",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall
                        )
                    } else {
                        Text(
                            text = "PHOTO",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            if (item.lastModified > 0) {
                val dateStr = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(item.lastModified))
                Text(
                    text = dateStr,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                )
            }
        }
    }
}

@Composable
fun StatusDetailDialog(
    item: StatusMediaItem,
    isSaving: Boolean,
    savedUri: Uri?,
    savedMessage: String?,
    isSaveError: Boolean = false,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onOptimize: () -> Unit
) {
    val context = LocalContext.current

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Spacer(modifier = Modifier.height(8.dp))

                    if (item.mediaType == StatusMediaType.VIDEO) {
                        StatusInlineVideoPlayer(
                            item = item,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            var previewFailed by remember(item.uri) { mutableStateOf(false) }

                            AsyncImage(
                                model = item.uri,
                                contentDescription = "Preview",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                                onError = { previewFailed = true },
                                onSuccess = { previewFailed = false }
                            )
                            if (previewFailed) {
                                Icon(
                                    imageVector = Icons.Default.BrokenImage,
                                    contentDescription = "Preview unavailable",
                                    tint = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(56.dp)
                                )
                            }
                        }
                    }

                    // Compact pill/chip row (format, resolution, duration, size)
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TonalBadge(text = if (item.mediaType == StatusMediaType.PHOTO) "Photo" else "Video")
                        if (item.width > 0 && item.height > 0) {
                            TonalBadge(
                                text = "${item.width} × ${item.height}",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (item.durationMs > 0) {
                            TonalBadge(
                                text = "${item.durationMs / 1000}s",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        TonalBadge(
                            text = Formatter.formatShortFileSize(context, item.size),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    savedMessage?.let { msg ->
                        Text(
                            text = msg,
                            color = if (isSaveError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (isSaving) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(48.dp), color = MaterialTheme.colorScheme.primary)
                            Text("Saving to Gallery", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                        }
                    } else {
                        if (savedUri != null) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onDismiss,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(52.dp),
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        Text("Done")
                                    }
                                    Button(
                                        onClick = onShare,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(52.dp),
                                        shape = RoundedCornerShape(16.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Share", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Button(
                                    onClick = onSave,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Save to Gallery", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                }

                                OutlinedButton(
                                    onClick = onOptimize,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Optimize with StatusHD", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close dialog",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusInlineVideoPlayer(
    item: StatusMediaItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isPlaying by remember { mutableStateOf(false) }
    var isPrepared by remember { mutableStateOf(false) }
    var isPlaybackError by remember { mutableStateOf(false) }
    var activeSurface by remember { mutableStateOf<Surface?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(item.uri) {
        val player = MediaPlayer()
        try {
            player.setDataSource(context, item.uri)
            player.isLooping = true
            player.setOnPreparedListener { mp ->
                isPrepared = true
                activeSurface?.let { surface ->
                    try { mp.setSurface(surface) } catch (_: Exception) {}
                }
            }
            player.setOnErrorListener { _, what, extra ->
                Log.e("StatusDetailDialog", "MediaPlayer error: what=$what extra=$extra")
                isPlaying = false
                isPrepared = false
                isPlaybackError = true
                true
            }
            player.prepareAsync()
            mediaPlayer = player
        } catch (e: Exception) {
            Log.e("StatusDetailDialog", "MediaPlayer setup failed", e)
            isPrepared = false
            isPlaying = false
            isPlaybackError = true
            try { player.release() } catch (_: Exception) {}
        }

        onDispose {
            try {
                player.setSurface(null)
                player.stop()
            } catch (_: Exception) {}
            try {
                player.release()
            } catch (_: Exception) {}
            activeSurface?.release()
            activeSurface = null
            mediaPlayer = null
            isPrepared = false
            isPlaying = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                try {
                    if (mediaPlayer?.isPlaying == true) {
                        mediaPlayer?.pause()
                    }
                } catch (_: Exception) {}
                isPlaying = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val togglePlayPause: () -> Unit = {
        val player = mediaPlayer
        if (player != null && isPrepared && !isPlaybackError) {
            try {
                if (player.isPlaying) {
                    player.pause()
                    isPlaying = false
                } else {
                    player.start()
                    isPlaying = true
                }
            } catch (e: Exception) {
                Log.e("StatusDetailDialog", "Failed to toggle play/pause", e)
                isPlaying = false
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(240.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black)
            .clickable(onClick = togglePlayPause)
            .semantics {
                contentDescription = if (isPlaying) "Pause video" else "Play video"
            },
        contentAlignment = Alignment.Center
    ) {
        if (!isPlaybackError) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                activeSurface?.release()
                                val surface = Surface(st)
                                activeSurface = surface
                                try {
                                    mediaPlayer?.setSurface(surface)
                                } catch (_: Exception) {}
                            }

                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}

                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                try {
                                    mediaPlayer?.setSurface(null)
                                } catch (_: Exception) {}
                                activeSurface?.release()
                                activeSurface = null
                                return true
                            }

                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (!isPlaying) {
            var thumbnailFailed by remember(item.uri) { mutableStateOf(false) }
            AsyncImage(
                model = item.uri,
                contentDescription = "Preview",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                onError = { thumbnailFailed = true },
                onSuccess = { thumbnailFailed = false }
            )

            if (thumbnailFailed || isPlaybackError) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.BrokenImage,
                        contentDescription = "Preview unavailable",
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(56.dp)
                    )
                    Text(
                        text = "Video preview unavailable",
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        if (!isPlaybackError) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.55f),
                contentColor = Color.White,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayCircle,
                        contentDescription = if (isPlaying) "Pause video" else "Play video",
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(48.dp)
                    )
                }
            }
        }
    }
}
