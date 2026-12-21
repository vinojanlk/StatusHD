package com.techwin.statushd.ui.video

import android.content.ContentUris
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.provider.MediaStore
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.techwin.statushd.VideoProcessor
import com.techwin.statushd.VideoTrimPolicy
import com.techwin.statushd.ui.theme.studioTokens
import com.techwin.statushd.ui.theme.tabular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class LocalAudioTrack(
    val uri: Uri,
    val title: String,
    val artist: String,
    val durationMs: Long
)

internal suspend fun queryLocalAudioTracks(context: Context): List<LocalAudioTrack> =
    withContext(Dispatchers.IO) {
        val tracks = mutableListOf<LocalAudioTrack>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION
        )
        val sortOrder = "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.DURATION} >= 1000",
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                while (cursor.moveToNext() && tracks.size < 100) {
                    val id = cursor.getLong(idCol)
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Audio Track"
                    val artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Local audio"
                    val dur = cursor.getLong(durCol).coerceAtLeast(0L)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    tracks.add(LocalAudioTrack(uri = uri, title = title, artist = artist, durationMs = dur))
                }
            }
        } catch (_: Exception) {
            // Scoped storage or denied permission: user can still use Browse files or Extract Music
        }
        tracks
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPickerSheet(
    initialAudioUri: Uri?,
    initialTrackName: String?,
    initialAudioDurationMs: Long,
    initialTrimStartMs: Long,
    initialTrimEndMs: Long?,
    onDismiss: () -> Unit,
    onOpenExtractMusic: () -> Unit,
    onCommitAudio: (uri: Uri, trackName: String, durationMs: Long, trimStartMs: Long, trimEndMs: Long) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var localTracks by remember { mutableStateOf<List<LocalAudioTrack>>(emptyList()) }
    var isLoadingTracks by remember { mutableStateOf(true) }

    var activeUri by remember { mutableStateOf(initialAudioUri) }
    var activeName by remember { mutableStateOf(initialTrackName ?: "Audio Track") }
    var activeDurationMs by remember { mutableLongStateOf(initialAudioDurationMs) }
    var trimStartMs by remember { mutableLongStateOf(initialTrimStartMs.coerceAtLeast(0L)) }
    var trimEndMs by remember {
        mutableLongStateOf(
            (initialTrimEndMs ?: initialAudioDurationMs).coerceAtLeast(500L)
        )
    }

    var isAuditionPlaying by remember { mutableStateOf(false) }
    var isAuditionPrepared by remember { mutableStateOf(false) }
    var auditionPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val fileBrowseLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = resolvePickedAudioName(context, uri)
            val dur = probeAudioDurationMs(context, uri)
            activeUri = uri
            activeName = name
            activeDurationMs = dur
            trimStartMs = 0L
            trimEndMs = dur.coerceAtLeast(1000L)
            isAuditionPlaying = false
        }
    }

    LaunchedEffect(Unit) {
        isLoadingTracks = true
        localTracks = queryLocalAudioTracks(context)
        isLoadingTracks = false
    }

    // Audition MediaPlayer lifecycle for the currently selected track
    DisposableEffect(activeUri) {
        val uri = activeUri
        if (uri == null) {
            auditionPlayer = null
            isAuditionPrepared = false
            isAuditionPlaying = false
            onDispose { }
        } else {
            val mp = MediaPlayer()
            try {
                mp.setDataSource(context, uri)
                mp.setOnPreparedListener { prepared ->
                    isAuditionPrepared = true
                    if (activeDurationMs <= 0L) {
                        val d = prepared.duration.toLong().coerceAtLeast(1000L)
                        activeDurationMs = d
                        if (trimEndMs <= trimStartMs) trimEndMs = d
                    }
                }
                mp.setOnCompletionListener {
                    isAuditionPlaying = false
                }
                mp.setOnErrorListener { _, _, _ ->
                    isAuditionPrepared = false
                    isAuditionPlaying = false
                    true
                }
                mp.prepareAsync()
                auditionPlayer = mp
            } catch (_: Exception) {
                isAuditionPrepared = false
                try { mp.release() } catch (_: Exception) {}
            }
            onDispose {
                try { mp.stop() } catch (_: Exception) {}
                try { mp.release() } catch (_: Exception) {}
                auditionPlayer = null
                isAuditionPrepared = false
                isAuditionPlaying = false
            }
        }
    }

    // Keep audition playback bounded within [trimStartMs, trimEndMs]
    LaunchedEffect(isAuditionPlaying, isAuditionPrepared, trimStartMs, trimEndMs) {
        val mp = auditionPlayer ?: return@LaunchedEffect
        if (isAuditionPlaying && isAuditionPrepared) {
            while (isActive) {
                val pos = try { mp.currentPosition.toLong() } catch (_: Exception) { trimStartMs }
                if (pos >= trimEndMs) {
                    try {
                        mp.pause()
                        mp.seekTo(trimStartMs.toInt())
                    } catch (_: Exception) {}
                    isAuditionPlaying = false
                    break
                }
                delay(60L)
            }
        }
    }

    val filteredTracks = remember(localTracks, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) localTracks
        else localTracks.filter {
            it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Clean single header title in Obsidian Studio style
            Text(
                text = "Local Music",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Search filter for Local Music
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search Local Music") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Prominent Extract music from video + Browse files row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = {
                        try { auditionPlayer?.pause() } catch (_: Exception) {}
                        isAuditionPlaying = false
                        onOpenExtractMusic()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Extract music from video",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedButton(
                    onClick = { fileBrowseLauncher.launch(arrayOf("audio/*")) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = "Browse audio files", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Files")
                }
            }

            // Local Music list
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 240.dp)
            ) {
                when {
                    isLoadingTracks -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                    filteredTracks.isEmpty() -> {
                        Text(
                            text = if (localTracks.isEmpty()) {
                                "No local music found. Use Files or Extract music from video."
                            } else {
                                "No matching tracks."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(16.dp)
                        )
                    }
                    else -> {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(vertical = 2.dp)
                        ) {
                            items(filteredTracks, key = { it.uri.toString() }) { track ->
                                val isSelected = activeUri == track.uri
                                Surface(
                                    onClick = {
                                        activeUri = track.uri
                                        activeName = track.title
                                        activeDurationMs = track.durationMs
                                        trimStartMs = 0L
                                        trimEndMs = track.durationMs.coerceAtLeast(1000L)
                                        isAuditionPlaying = false
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                        else MaterialTheme.studioTokens.hairlineBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MusicNote,
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = track.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = track.artist,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = VideoTrimPolicy.formatTimestamp(track.durationMs),
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Inline Waveform Trim Bar + Audition + ADD for the selected track
            val selectedUri = activeUri
            if (selectedUri != null && activeDurationMs > 0L) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.studioTokens.hairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val mp = auditionPlayer
                                    if (mp != null && isAuditionPrepared) {
                                        if (isAuditionPlaying) {
                                            try { mp.pause() } catch (_: Exception) {}
                                            isAuditionPlaying = false
                                        } else {
                                            try {
                                                mp.seekTo(trimStartMs.toInt())
                                                mp.start()
                                                isAuditionPlaying = true
                                            } catch (_: Exception) {
                                                isAuditionPlaying = false
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                            ) {
                                Icon(
                                    imageVector = if (isAuditionPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isAuditionPlaying) "Pause audition" else "Play audition",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = activeName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Drag handles to trim track",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Button(
                                onClick = {
                                    try { auditionPlayer?.pause() } catch (_: Exception) {}
                                    isAuditionPlaying = false
                                    onCommitAudio(
                                        selectedUri,
                                        activeName,
                                        activeDurationMs,
                                        trimStartMs,
                                        trimEndMs.coerceAtLeast(trimStartMs + minOf(1000L, activeDurationMs))
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.heightIn(min = 48.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Text("ADD", fontWeight = FontWeight.Bold)
                            }
                        }

                        WaveformTrimBar(
                            totalDurationMs = activeDurationMs,
                            startMs = trimStartMs,
                            endMs = trimEndMs,
                            onTrimChanged = { newStart, newEnd ->
                                trimStartMs = newStart
                                trimEndMs = newEnd
                            },
                            onTrimFinished = {
                                if (isAuditionPrepared) {
                                    try {
                                        auditionPlayer?.seekTo(trimStartMs.toInt())
                                    } catch (_: Exception) {}
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExtractMusicDialog(
    videoUri: Uri,
    videoDurationMs: Long,
    onDismiss: () -> Unit,
    onExtracted: (uri: Uri, trackName: String, durationMs: Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeDurationMs = videoDurationMs.coerceAtLeast(1000L)

    var trimStartMs by remember { mutableLongStateOf(0L) }
    var trimEndMs by remember { mutableLongStateOf(safeDurationMs) }
    var isExtracting by remember { mutableStateOf(false) }

    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var activeSurface by remember { mutableStateOf<Surface?>(null) }

    DisposableEffect(videoUri) {
        val mp = MediaPlayer()
        try {
            mp.setDataSource(context, videoUri)
            mp.setOnPreparedListener { prepared ->
                isPrepared = true
                activeSurface?.let { s ->
                    try { prepared.setSurface(s) } catch (_: Exception) {}
                }
                try { prepared.seekTo(trimStartMs.toInt()) } catch (_: Exception) {}
            }
            mp.setOnCompletionListener { isPlaying = false }
            mp.setOnErrorListener { _, _, _ ->
                isPrepared = false
                isPlaying = false
                true
            }
            mp.prepareAsync()
            mediaPlayer = mp
        } catch (_: Exception) {
            try { mp.release() } catch (_: Exception) {}
        }
        onDispose {
            try { mp.setSurface(null); mp.stop() } catch (_: Exception) {}
            try { mp.release() } catch (_: Exception) {}
            activeSurface?.release()
            activeSurface = null
            mediaPlayer = null
        }
    }

    LaunchedEffect(isPlaying, isPrepared, trimStartMs, trimEndMs) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (isPlaying && isPrepared) {
            while (isActive) {
                val pos = try { mp.currentPosition.toLong() } catch (_: Exception) { trimStartMs }
                if (pos >= trimEndMs) {
                    try {
                        mp.pause()
                        mp.seekTo(trimStartMs.toInt())
                    } catch (_: Exception) {}
                    isPlaying = false
                    break
                }
                delay(60L)
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isExtracting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.studioTokens.hairlineBorder)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Audiotrack,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Extract Music",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = { if (!isExtracting) onDismiss() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close Extract Music")
                    }
                }

                // Video preview with center tap-to-play/pause
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black)
                        .clickable(enabled = !isExtracting) {
                            val mp = mediaPlayer ?: return@clickable
                            if (isPrepared) {
                                if (isPlaying) {
                                    try { mp.pause() } catch (_: Exception) {}
                                    isPlaying = false
                                } else {
                                    try {
                                        val pos = mp.currentPosition.toLong()
                                        if (pos < trimStartMs || pos >= trimEndMs) {
                                            mp.seekTo(trimStartMs.toInt())
                                        }
                                        mp.start()
                                        isPlaying = true
                                    } catch (_: Exception) {
                                        isPlaying = false
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                        activeSurface?.release()
                                        val s = Surface(st)
                                        activeSurface = s
                                        try { mediaPlayer?.setSurface(s) } catch (_: Exception) {}
                                    }
                                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                        try { mediaPlayer?.setSurface(null) } catch (_: Exception) {}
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

                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }

                WaveformTrimBar(
                    totalDurationMs = safeDurationMs,
                    startMs = trimStartMs,
                    endMs = trimEndMs,
                    onTrimChanged = { newStart, newEnd ->
                        trimStartMs = newStart
                        trimEndMs = newEnd
                    },
                    onTrimFinished = {
                        if (isPrepared) {
                            try { mediaPlayer?.seekTo(trimStartMs.toInt()) } catch (_: Exception) {}
                        }
                    }
                )

                Button(
                    onClick = {
                        if (isExtracting) return@Button
                        try { mediaPlayer?.pause() } catch (_: Exception) {}
                        isPlaying = false
                        isExtracting = true
                        scope.launch {
                            val extractedUri = VideoProcessor.extractAudioFromVideo(
                                context = context,
                                videoUri = videoUri,
                                startMs = trimStartMs,
                                endMs = trimEndMs
                            )
                            isExtracting = false
                            if (extractedUri != null) {
                                val dur = (trimEndMs - trimStartMs).coerceAtLeast(500L)
                                onExtracted(extractedUri, "Extracted audio", dur)
                            } else {
                                Toast.makeText(
                                    context,
                                    "Could not extract audio from this video.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    enabled = !isExtracting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    if (isExtracting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Extracting...", fontWeight = FontWeight.SemiBold)
                    } else {
                        Text("ADD", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private enum class DragHandle {
    START,
    END
}

@Composable
fun WaveformTrimBar(
    totalDurationMs: Long,
    startMs: Long,
    endMs: Long,
    onTrimChanged: (startMs: Long, endMs: Long) -> Unit,
    modifier: Modifier = Modifier,
    onTrimFinished: () -> Unit = {}
) {
    val safeTotal = totalDurationMs.coerceAtLeast(1000L)
    val startRatio = (startMs.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
    val endRatio = (endMs.toFloat() / safeTotal.toFloat()).coerceIn(startRatio, 1f)

    val currentStartMs by rememberUpdatedState(startMs)
    val currentEndMs by rememberUpdatedState(endMs)
    val currentTotalMs by rememberUpdatedState(safeTotal)
    val currentOnTrimChanged by rememberUpdatedState(onTrimChanged)
    val currentOnTrimFinished by rememberUpdatedState(onTrimFinished)

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    val handleColor = MaterialTheme.colorScheme.primary
    val handleInk = MaterialTheme.colorScheme.onPrimary

    val amplitudes = remember {
        List(44) { idx ->
            val wave = abs(kotlin.math.sin((idx + 1) * 0.65)).toFloat()
            0.25f + 0.75f * wave
        }
    }

    val density = LocalDensity.current
    val handleSizePx = with(density) { 48.dp.toPx() }
    var barWidthPx by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val usableWidthPx = (barWidthPx.toFloat() - handleSizePx).coerceAtLeast(1f)
        val startXPx = (startRatio * usableWidthPx).roundToInt()
        val endXPx = (endRatio * usableWidthPx).roundToInt()

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .onSizeChanged { barWidthPx = it.width }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val total = currentTotalMs
                        val gap = minOf(1000L, total)
                        val usable = (barWidthPx.toFloat() - handleSizePx).coerceAtLeast(1f)

                        val curStartRatio = (currentStartMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        val curEndRatio = (currentEndMs.toFloat() / total.toFloat()).coerceIn(curStartRatio, 1f)
                        val startCenterX = curStartRatio * usable + handleSizePx / 2f
                        val endCenterX = curEndRatio * usable + handleSizePx / 2f

                        val distToStart = abs(down.position.x - startCenterX)
                        val distToEnd = abs(down.position.x - endCenterX)
                        val activeHandle = when {
                            distToStart <= handleSizePx && distToStart <= distToEnd -> DragHandle.START
                            distToEnd <= handleSizePx -> DragHandle.END
                            distToStart < distToEnd -> DragHandle.START
                            else -> DragHandle.END
                        }

                        down.consume()
                        horizontalDrag(down.id) { change ->
                            val deltaX = change.positionChange().x
                            change.consume()
                            val deltaMs = ((deltaX / usable) * total).roundToLong()
                            if (deltaMs != 0L) {
                                when (activeHandle) {
                                    DragHandle.START -> {
                                        val maxStart = (currentEndMs - gap).coerceAtLeast(0L)
                                        val nextStart = (currentStartMs + deltaMs).coerceIn(0L, maxStart)
                                        currentOnTrimChanged(nextStart, currentEndMs)
                                    }
                                    DragHandle.END -> {
                                        val minEnd = (currentStartMs + gap).coerceAtMost(total)
                                        val nextEnd = (currentEndMs + deltaMs).coerceIn(minEnd, total)
                                        currentOnTrimChanged(currentStartMs, nextEnd)
                                    }
                                }
                            }
                        }
                        currentOnTrimFinished()
                    }
                }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 10.dp)
            ) {
                val barCount = amplitudes.size
                val barStep = size.width / barCount
                val barWidth = (barStep * 0.55f).coerceAtLeast(2f)
                amplitudes.forEachIndexed { index, amp ->
                    val ratio = index.toFloat() / (barCount - 1).coerceAtLeast(1)
                    val inSelection = ratio in startRatio..endRatio
                    val barHeight = size.height * amp
                    val top = (size.height - barHeight) / 2f
                    drawRoundRect(
                        color = if (inSelection) activeColor else inactiveColor,
                        topLeft = Offset(index * barStep, top),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }

            // Visual Start Handle
            Box(
                modifier = Modifier
                    .offset { IntOffset(startXPx, 0) }
                    .size(48.dp)
                    .semantics {
                        contentDescription = "Audio trim start: ${VideoTrimPolicy.formatTimestamp(startMs)}"
                    },
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = handleColor,
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(18.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(handleInk)
                        )
                    }
                }
            }

            // Visual End Handle
            Box(
                modifier = Modifier
                    .offset { IntOffset(endXPx, 0) }
                    .size(48.dp)
                    .semantics {
                        contentDescription = "Audio trim end: ${VideoTrimPolicy.formatTimestamp(endMs)}"
                    },
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = handleColor,
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(18.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(handleInk)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = VideoTrimPolicy.formatTimestamp(startMs),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = VideoTrimPolicy.formatTimestamp(endMs),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun resolvePickedAudioName(context: Context, uri: Uri): String {
    return try {
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                if (idx != -1) cursor.getString(idx) else null
            } else null
        } ?: uri.lastPathSegment ?: "Audio Track"
    } catch (_: Exception) {
        "Audio Track"
    }
}

private fun probeAudioDurationMs(context: Context, uri: Uri): Long {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } catch (_: Exception) {
        0L
    } finally {
        try { retriever.release() } catch (_: Exception) {}
    }
}
