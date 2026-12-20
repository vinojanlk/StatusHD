package com.techwin.statushd.feature.sequence

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

val Context.sequenceDeckDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sequence_deck_store",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

data class SequenceDeckPersistedState(
    val items: List<SequenceDeckItem>,
    val captions: Map<String, String>,
    val photoDurationSeconds: Int,
    val mode: SequenceDeckMode,
    val guidedShareIndex: Int,
    val completedIds: Set<String>,
    val skippedIds: Set<String>,
    val unavailableIds: Set<String>
)

object SequenceDeckCodec {
    private const val HEADER_V1 = "SEQ_V1"

    fun encode(state: SequenceDeckPersistedState): String {
        val sb = StringBuilder()
        sb.append(HEADER_V1).append('\n')

        // 1. Items
        sb.append(state.items.size).append('\n')
        for (item in state.items) {
            val record = StringBuilder()
            when (item) {
                is SequenceMediaItem -> {
                    writeField(record, "media")
                    writeField(record, item.id)
                    writeField(record, item.ordinal.toString())
                    writeField(record, item.mediaType.name)
                    writeField(record, item.durationMs?.toString())
                    writeField(record, item.availability.name)
                }
                is SequenceTextCardItem -> {
                    writeField(record, "text_card")
                    writeField(record, item.id)
                    writeField(record, item.ordinal.toString())
                    writeField(record, item.title)
                    writeField(record, item.style.name)
                    writeField(record, item.previewDurationMs.toString())
                    writeField(record, item.availability.name)
                }
            }
            val str = record.toString()
            sb.append(str.length).append(':').append(str).append('\n')
        }

        // 2. Captions
        sb.append(state.captions.size).append('\n')
        for ((key, value) in state.captions) {
            val record = StringBuilder()
            writeField(record, key)
            writeField(record, value)
            val str = record.toString()
            sb.append(str.length).append(':').append(str).append('\n')
        }

        // 3. Settings & Guided share progress
        val settings = StringBuilder()
        writeField(settings, state.photoDurationSeconds.toString())
        writeField(settings, state.mode.name)
        writeField(settings, state.guidedShareIndex.toString())
        writeField(settings, state.completedIds.joinToString(","))
        writeField(settings, state.skippedIds.joinToString(","))
        writeField(settings, state.unavailableIds.joinToString(","))
        val setStr = settings.toString()
        sb.append(setStr.length).append(':').append(setStr)

        return sb.toString()
    }

    fun decode(encoded: String): SequenceDeckPersistedState? {
        if (encoded.isBlank()) return null
        try {
            val lines = encoded.split('\n')
            if (lines.isEmpty() || lines[0] != HEADER_V1) return null

            var lineIdx = 1
            val itemCount = lines[lineIdx++].toIntOrNull() ?: 0
            val items = mutableListOf<SequenceDeckItem>()
            for (i in 0 until itemCount) {
                if (lineIdx >= lines.size) break
                val line = lines[lineIdx++]
                val colon = line.indexOf(':')
                if (colon != -1) {
                    val content = line.substring(colon + 1)
                    val fields = readFields(content)
                    if (fields.isNotEmpty()) {
                        val type = fields[0]
                        if (type == "media" && fields.size >= 6) {
                            items.add(
                                SequenceMediaItem(
                                    id = fields[1],
                                    ordinal = fields[2].toIntOrNull() ?: i,
                                    mediaType = try { SequenceMediaType.valueOf(fields[3]) } catch (_: Exception) { SequenceMediaType.PHOTO },
                                    durationMs = fields[4].toLongOrNull(),
                                    availability = try { SequenceAvailability.valueOf(fields[5]) } catch (_: Exception) { SequenceAvailability.AVAILABLE }
                                )
                            )
                        } else if (type == "text_card" && fields.size >= 7) {
                            items.add(
                                SequenceTextCardItem(
                                    id = fields[1],
                                    ordinal = fields[2].toIntOrNull() ?: i,
                                    title = fields[3],
                                    style = try { TextCardStyle.valueOf(fields[4]) } catch (_: Exception) { TextCardStyle.SIGNAL },
                                    previewDurationMs = fields[5].toLongOrNull() ?: 5000L,
                                    availability = try { SequenceAvailability.valueOf(fields[6]) } catch (_: Exception) { SequenceAvailability.AVAILABLE }
                                )
                            )
                        }
                    }
                }
            }

            if (lineIdx >= lines.size) return null
            val captionCount = lines[lineIdx++].toIntOrNull() ?: 0
            val captions = mutableMapOf<String, String>()
            for (i in 0 until captionCount) {
                if (lineIdx >= lines.size) break
                val line = lines[lineIdx++]
                val colon = line.indexOf(':')
                if (colon != -1) {
                    val content = line.substring(colon + 1)
                    val fields = readFields(content)
                    if (fields.size >= 2) {
                        captions[fields[0]] = fields[1]
                    }
                }
            }

            if (lineIdx >= lines.size) return null
            val setLine = lines[lineIdx++]
            val setColon = setLine.indexOf(':')
            var photoDurationSeconds = 3
            var mode = SequenceDeckMode.BOARD
            var guidedShareIndex = -1
            val completedIds = mutableSetOf<String>()
            val skippedIds = mutableSetOf<String>()
            val unavailableIds = mutableSetOf<String>()

            if (setColon != -1) {
                val content = setLine.substring(setColon + 1)
                val fields = readFields(content)
                if (fields.size >= 6) {
                    photoDurationSeconds = fields[0].toIntOrNull() ?: 3
                    mode = try { SequenceDeckMode.valueOf(fields[1]) } catch (_: Exception) { SequenceDeckMode.BOARD }
                    guidedShareIndex = fields[2].toIntOrNull() ?: -1
                    if (fields[3].isNotBlank()) completedIds.addAll(fields[3].split(','))
                    if (fields[4].isNotBlank()) skippedIds.addAll(fields[4].split(','))
                    if (fields[5].isNotBlank()) unavailableIds.addAll(fields[5].split(','))
                }
            }

            return SequenceDeckPersistedState(
                items = items,
                captions = captions,
                photoDurationSeconds = photoDurationSeconds,
                mode = mode,
                guidedShareIndex = guidedShareIndex,
                completedIds = completedIds,
                skippedIds = skippedIds,
                unavailableIds = unavailableIds
            )
        } catch (e: Exception) {
            return null
        }
    }

    private fun writeField(sb: StringBuilder, value: String?) {
        if (value == null) {
            sb.append("-1:")
        } else {
            sb.append(value.length).append(':').append(value)
        }
    }

    private fun readFields(content: String): List<String> {
        val result = mutableListOf<String>()
        var cursor = 0
        while (cursor < content.length) {
            val colon = content.indexOf(':', cursor)
            if (colon == -1) break
            val len = content.substring(cursor, colon).toIntOrNull() ?: break
            cursor = colon + 1
            if (len == -1) {
                result.add("")
            } else if (cursor + len <= content.length) {
                result.add(content.substring(cursor, cursor + len))
                cursor += len
            } else {
                break
            }
        }
        return result
    }
}

class SequenceDeckRepository(
    private val dataStore: DataStore<Preferences>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context) : this(
        dataStore = context.applicationContext.sequenceDeckDataStore
    )

    val persistedState: Flow<SequenceDeckPersistedState?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val raw = preferences[DECK_KEY] ?: ""
            SequenceDeckCodec.decode(raw)
        }

    suspend fun saveState(state: SequenceDeckPersistedState) = withContext(ioDispatcher) {
        try {
            dataStore.edit { preferences ->
                preferences[DECK_KEY] = SequenceDeckCodec.encode(state)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save sequence deck state", e)
        }
    }

    suspend fun clearState() = withContext(ioDispatcher) {
        try {
            dataStore.edit { preferences ->
                preferences.remove(DECK_KEY)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear sequence deck state", e)
        }
    }

    companion object {
        private const val TAG = "SequenceDeckRepo"
        val DECK_KEY = stringPreferencesKey("sequence_deck_payload")

        @Volatile
        private var instance: SequenceDeckRepository? = null

        fun getInstance(context: Context): SequenceDeckRepository {
            return instance ?: synchronized(this) {
                instance ?: SequenceDeckRepository(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
