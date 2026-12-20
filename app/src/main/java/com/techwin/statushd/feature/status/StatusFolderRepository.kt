package com.techwin.statushd.feature.status

import android.content.ContentResolver
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.util.Locale

data class TreeChildEntry(
    val documentId: String,
    val displayName: String,
    val mimeType: String,
    val size: Long?,
    val lastModified: Long
)

data class VideoMetadata(
    val durationMs: Long,
    val width: Int,
    val height: Int
)

internal data class ScannedStatusEntry(
    val documentId: String,
    val displayName: String,
    val mimeType: String,
    val size: Long,
    val lastModified: Long,
    val mediaType: StatusMediaType,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0
)

sealed interface DirectStatusAccessResult {
    data class Loaded(val items: List<StatusMediaItem>) : DirectStatusAccessResult
    object Blocked : DirectStatusAccessResult
    object Unavailable : DirectStatusAccessResult
}

interface StatusTreeSource {
    fun getRootDisplayName(treeUri: Uri, rootDocumentId: String): String?
    fun listChildren(treeUri: Uri, parentDocumentId: String): List<TreeChildEntry>
    fun readHeader(itemUri: Uri): Pair<ByteArray, Int>?
    fun extractVideoMetadata(itemUri: Uri): VideoMetadata?
}

class AndroidStatusTreeSource(private val context: Context) : StatusTreeSource {
    private val contentResolver: ContentResolver = context.contentResolver

    override fun getRootDisplayName(treeUri: Uri, rootDocumentId: String): String? {
        return try {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocumentId)
            contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    if (idx != -1 && !cursor.isNull(idx)) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun listChildren(treeUri: Uri, parentDocumentId: String): List<TreeChildEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        val cursor = try {
            contentResolver.query(childrenUri, projection, null, null, null)
        } catch (e: Exception) {
            Log.e("StatusFolderRepo", "Failed to query folder children for $parentDocumentId", e)
            null
        } ?: return emptyList()

        val entries = mutableListOf<TreeChildEntry>()
        cursor.use { c ->
            val idIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modifiedIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (c.moveToNext()) {
                val docId = if (idIndex != -1 && !c.isNull(idIndex)) c.getString(idIndex) else continue
                val name = if (nameIndex != -1 && !c.isNull(nameIndex)) c.getString(nameIndex) ?: "" else ""
                val mime = if (mimeIndex != -1 && !c.isNull(mimeIndex)) c.getString(mimeIndex) ?: "" else ""
                val size = if (sizeIndex != -1 && !c.isNull(sizeIndex)) c.getLong(sizeIndex) else null
                val lastModified = if (modifiedIndex != -1 && !c.isNull(modifiedIndex)) c.getLong(modifiedIndex) else 0L
                entries.add(TreeChildEntry(docId, name, mime, size, lastModified))
            }
        }
        return entries
    }

    override fun readHeader(itemUri: Uri): Pair<ByteArray, Int>? {
        return try {
            contentResolver.openInputStream(itemUri)?.use { stream ->
                val buffer = ByteArray(32)
                val bytesRead = stream.read(buffer, 0, 32)
                if (bytesRead >= 8) buffer to bytesRead else null
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun extractVideoMetadata(itemUri: Uri): VideoMetadata? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, itemUri)
            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val wStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val hStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            VideoMetadata(
                durationMs = durStr?.toLongOrNull() ?: 0L,
                width = wStr?.toIntOrNull() ?: 0,
                height = hStr?.toIntOrNull() ?: 0
            )
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }
}

class StatusFolderRepository(
    private val context: Context,
    private val treeSource: StatusTreeSource = AndroidStatusTreeSource(context),
    private val documentUriBuilder: (Uri, String) -> Uri = { treeUri, docId ->
        DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
    },
    private val treeDocIdExtractor: (Uri) -> String = { treeUri ->
        DocumentsContract.getTreeDocumentId(treeUri)
    }
) {

    suspend fun queryStatusFolder(treeUri: Uri): List<StatusMediaItem> = withContext(Dispatchers.IO) {
        val rootDocumentId = try {
            treeDocIdExtractor(treeUri)
        } catch (e: Exception) {
            Log.e("StatusFolderRepo", "Failed to parse tree document ID", e)
            return@withContext emptyList()
        }

        val rootDisplayName = treeSource.getRootDisplayName(treeUri, rootDocumentId)
        val scanned = scanStatusFolder(
            rootDocumentId = rootDocumentId,
            rootDisplayName = rootDisplayName,
            listChildren = { parentId -> treeSource.listChildren(treeUri, parentId) },
            readHeader = { docId -> treeSource.readHeader(documentUriBuilder(treeUri, docId)) },
            extractVideoMetadata = { docId -> treeSource.extractVideoMetadata(documentUriBuilder(treeUri, docId)) }
        )

        scanned.map { entry ->
            StatusMediaItem(
                documentId = entry.documentId,
                uri = documentUriBuilder(treeUri, entry.documentId),
                displayName = entry.displayName,
                mimeType = entry.mimeType,
                size = entry.size,
                lastModified = entry.lastModified,
                mediaType = entry.mediaType,
                durationMs = entry.durationMs,
                width = entry.width,
                height = entry.height
            )
        }
    }

    @Suppress("DEPRECATION")
    suspend fun queryDirectStatusFolders(
        candidateDirs: List<File> = defaultDirectStatusDirectories()
    ): DirectStatusAccessResult = withContext(Dispatchers.IO) {
        var foundReadableDir = false
        var wasBlocked = false
        val items = mutableListOf<StatusMediaItem>()
        val seenPaths = HashSet<String>()

        for (dir in candidateDirs) {
            try {
                val dirExists = dir.exists() && dir.isDirectory
                val parentFile = dir.parentFile
                val parentExists = parentFile?.exists() == true
                val parentNameLower = parentFile?.name?.lowercase(Locale.ROOT) ?: ""

                if (!dirExists && !parentExists) continue

                if (!dirExists && parentExists) {
                    if (parentNameLower in ALLOWED_WHATSAPP_SEGMENTS) {
                        wasBlocked = true
                    }
                    continue
                }

                val files = dir.listFiles()
                if (files == null) {
                    wasBlocked = true
                    continue
                }
                foundReadableDir = true
                for (file in files) {
                    if (!file.isFile) continue
                    if (file.name.startsWith(".")) continue
                    val size = file.length()
                    if (size <= 0L) continue
                    val pathKey = file.absolutePath
                    if (!seenPaths.add(pathKey)) continue

                    val entry = TreeChildEntry(
                        documentId = pathKey,
                        displayName = file.name,
                        mimeType = "",
                        size = size,
                        lastModified = file.lastModified()
                    )
                    val classified = classifyEntry(entry) {
                        readLocalHeader(file)
                    } ?: continue
                    val (mediaType, resolvedMime) = classified
                    val itemUri = Uri.fromFile(file)
                    var durationMs = 0L
                    var width = 0
                    var height = 0
                    if (mediaType == StatusMediaType.VIDEO) {
                        val meta = extractLocalVideoMetadata(file)
                        if (meta != null) {
                            durationMs = meta.durationMs
                            width = meta.width
                            height = meta.height
                        }
                    }
                    items.add(
                        StatusMediaItem(
                            documentId = pathKey,
                            uri = itemUri,
                            displayName = file.name,
                            mimeType = resolvedMime,
                            size = size,
                            lastModified = file.lastModified(),
                            mediaType = mediaType,
                            durationMs = durationMs,
                            width = width,
                            height = height
                        )
                    )
                }
            } catch (_: SecurityException) {
                wasBlocked = true
            } catch (_: Exception) {
                wasBlocked = true
            }
        }

        if (foundReadableDir) {
            items.sortByDescending { it.lastModified }
            val bounded = if (items.size > MAX_INITIAL_ITEMS) items.subList(0, MAX_INITIAL_ITEMS) else items
            DirectStatusAccessResult.Loaded(bounded)
        } else if (wasBlocked) {
            DirectStatusAccessResult.Blocked
        } else {
            DirectStatusAccessResult.Unavailable
        }
    }

    private fun readLocalHeader(file: File): Pair<ByteArray, Int>? {
        return try {
            FileInputStream(file).use { stream ->
                val buffer = ByteArray(32)
                val bytesRead = stream.read(buffer, 0, 32)
                if (bytesRead >= 8) buffer to bytesRead else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractLocalVideoMetadata(file: File): VideoMetadata? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val wStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val hStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            VideoMetadata(
                durationMs = durStr?.toLongOrNull() ?: 0L,
                width = wStr?.toIntOrNull() ?: 0,
                height = hStr?.toIntOrNull() ?: 0
            )
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    @Suppress("DEPRECATION")
    private fun defaultDirectStatusDirectories(): List<File> {
        val roots = mutableListOf<File>()
        try {
            Environment.getExternalStorageDirectory()?.let { roots.add(it) }
        } catch (_: Exception) {}

        listOf(
            "/storage/emulated/0",
            "/storage/emulated/999",
            "/sdcard",
            "/storage/self/primary"
        ).forEach { path ->
            val f = File(path)
            if (f.exists() && f.isDirectory && f !in roots) {
                roots.add(f)
            }
        }

        val relativePaths = listOf(
            "Android/media/com.whatsapp/WhatsApp/Media/.Statuses",
            "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses",
            "WhatsApp/Media/.Statuses",
            "WhatsApp Business/Media/.Statuses",
            "Android/media/com.whatsapp/WhatsApp/Media/.Statuses/.Statuses",
            "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses/.Statuses"
        )

        val result = mutableListOf<File>()
        for (r in roots) {
            for (rel in relativePaths) {
                result.add(File(r, rel))
            }
        }
        return result
    }

    internal fun scanStatusFolder(
        rootDocumentId: String,
        rootDisplayName: String?,
        listChildren: (String) -> List<TreeChildEntry>,
        readHeader: (String) -> Pair<ByteArray, Int>?,
        extractVideoMetadata: (String) -> VideoMetadata?
    ): List<ScannedStatusEntry> {
        val statusFolderIds = resolveStatusFolderIds(rootDocumentId, rootDisplayName, listChildren)
        if (statusFolderIds.isEmpty()) {
            return emptyList()
        }

        val items = mutableListOf<ScannedStatusEntry>()
        val seenDocumentIds = HashSet<String>()

        for (folderDocId in statusFolderIds) {
            val entries = listChildren(folderDocId)
            for (entry in entries) {
                if (entry.mimeType == DocumentsContract.Document.MIME_TYPE_DIR) continue
                if (entry.displayName.startsWith(".")) continue
                if (entry.size != null && entry.size <= 0L) continue
                if (!seenDocumentIds.add(entry.documentId)) continue

                val classified = classifyEntry(entry, readHeader) ?: continue
                val (mediaType, resolvedMime) = classified

                var durationMs = 0L
                var width = 0
                var height = 0
                if (mediaType == StatusMediaType.VIDEO) {
                    val meta = extractVideoMetadata(entry.documentId)
                    if (meta != null) {
                        durationMs = meta.durationMs
                        width = meta.width
                        height = meta.height
                    }
                }

                items.add(
                    ScannedStatusEntry(
                        documentId = entry.documentId,
                        displayName = entry.displayName,
                        mimeType = resolvedMime,
                        size = entry.size ?: 0L,
                        lastModified = entry.lastModified,
                        mediaType = mediaType,
                        durationMs = durationMs,
                        width = width,
                        height = height
                    )
                )
            }
        }

        items.sortByDescending { it.lastModified }

        return if (items.size > MAX_INITIAL_ITEMS) {
            items.subList(0, MAX_INITIAL_ITEMS)
        } else {
            items
        }
    }

    internal fun resolveStatusFolderIds(
        rootDocumentId: String,
        rootDisplayName: String?,
        listChildren: (String) -> List<TreeChildEntry>
    ): List<String> {
        val isDirectStatuses =
            rootDisplayName.equals(STATUSES_DIR_NAME, ignoreCase = true) ||
                rootDocumentId.endsWith("/$STATUSES_DIR_NAME", ignoreCase = true) ||
                rootDocumentId.endsWith(":$STATUSES_DIR_NAME", ignoreCase = true)

        if (isDirectStatuses) {
            return listOf(rootDocumentId)
        }

        val found = mutableListOf<String>()
        val visited = HashSet<String>()
        collectStatusFolders(
            currentDocId = rootDocumentId,
            depth = 0,
            visited = visited,
            listChildren = listChildren,
            outFolders = found
        )
        return found
    }

    private fun collectStatusFolders(
        currentDocId: String,
        depth: Int,
        visited: MutableSet<String>,
        listChildren: (String) -> List<TreeChildEntry>,
        outFolders: MutableList<String>
    ) {
        if (depth > MAX_TRAVERSAL_DEPTH) return
        if (!visited.add(currentDocId)) return

        val children = listChildren(currentDocId)
        for (child in children) {
            if (child.mimeType != DocumentsContract.Document.MIME_TYPE_DIR) continue
            val nameLower = child.displayName.lowercase(Locale.ROOT)
            if (nameLower == STATUSES_DIR_NAME) {
                outFolders.add(child.documentId)
            } else if (nameLower in ALLOWED_WHATSAPP_SEGMENTS) {
                collectStatusFolders(
                    currentDocId = child.documentId,
                    depth = depth + 1,
                    visited = visited,
                    listChildren = listChildren,
                    outFolders = outFolders
                )
            }
        }
    }

    private fun classifyEntry(
        entry: TreeChildEntry,
        readHeader: (String) -> Pair<ByteArray, Int>?
    ): Pair<StatusMediaType, String>? {
        val byMimeOrExt = StatusSignatureValidator.classifyByMimeOrExtension(
            displayName = entry.displayName,
            mimeType = entry.mimeType
        )
        if (byMimeOrExt != null) {
            return byMimeOrExt
        }

        val headerPair = readHeader(entry.documentId) ?: return null
        val (buffer, length) = headerPair
        val mediaType = StatusSignatureValidator.validateStreamHeader(ByteArrayInputStream(buffer, 0, length))
            ?: return null
        val detectedMime = StatusSignatureValidator.detectMimeType(buffer, length)
            ?: return null
        return mediaType to detectedMime
    }

    companion object {
        private const val STATUSES_DIR_NAME = ".statuses"
        private const val MAX_TRAVERSAL_DEPTH = 6
        private const val MAX_INITIAL_ITEMS = 200

        private val ALLOWED_WHATSAPP_SEGMENTS = setOf(
            "android",
            "media",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "whatsapp",
            "whatsapp business"
        )
    }
}
