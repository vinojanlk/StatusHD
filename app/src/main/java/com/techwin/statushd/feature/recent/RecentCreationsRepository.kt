package com.techwin.statushd.feature.recent

import android.content.ContentResolver
import android.content.Context
import android.provider.MediaStore
import android.util.Log
import androidx.core.net.toUri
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.IOException

val Context.recentCreationsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "recent_creations",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

class RecentCreationsRepository internal constructor(
    private val dataStore: DataStore<Preferences>,
    private val contentResolver: ContentResolver? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context) : this(
        dataStore = context.applicationContext.recentCreationsDataStore,
        contentResolver = context.applicationContext.contentResolver
    )

    private val reconciliationMutex = Mutex()
    private val editVersion = MutableStateFlow(0L)

    private val safePreferences: Flow<Preferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    val creations: Flow<List<RecentCreation>> = merge(
        safePreferences,
        editVersion.map { safePreferences.first() }
    )
        .map { preferences ->
            val raw = preferences[PAYLOAD_KEY] ?: ""
            RecentCreationsCodec.decode(raw)
        }
        .distinctUntilChanged()
        .flowOn(ioDispatcher)

    suspend fun record(creation: RecentCreation) = recordAll(listOf(creation))

    suspend fun recordAll(newCreations: List<RecentCreation>) = withContext(ioDispatcher) {
        val valid = newCreations.filter { RecentCreationsPolicy.isValid(it) }
        if (valid.isEmpty()) return@withContext

        try {
            dataStore.edit { preferences ->
                val raw = preferences[PAYLOAD_KEY] ?: ""
                val currentList = RecentCreationsCodec.decode(raw)
                val updatedList = RecentCreationsPolicy.addEntries(currentList, valid)
                preferences[PAYLOAD_KEY] = RecentCreationsCodec.encode(updatedList)
            }
            editVersion.update { it + 1 }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: Exception) {
            Log.e(TAG, "Failed to record recent creations", e)
        }
    }

    suspend fun recordAllIfAbsent(newCreations: List<RecentCreation>) = withContext(ioDispatcher) {
        val valid = newCreations.filter { RecentCreationsPolicy.isValid(it) }
        if (valid.isEmpty()) return@withContext

        try {
            dataStore.edit { preferences ->
                val raw = preferences[PAYLOAD_KEY] ?: ""
                val currentList = RecentCreationsCodec.decode(raw)
                val existingUris = currentList.mapTo(HashSet()) { it.outputUri }
                val novel = valid.filter { it.outputUri !in existingUris }
                if (novel.isEmpty()) return@edit
                val updatedList = RecentCreationsPolicy.addEntries(currentList, novel)
                preferences[PAYLOAD_KEY] = RecentCreationsCodec.encode(updatedList)
            }
            editVersion.update { it + 1 }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: Exception) {
            Log.e(TAG, "Failed to record new recent creations", e)
        }
    }

    suspend fun removeFromHistory(id: String) = withContext(ioDispatcher) {
        try {
            dataStore.edit { preferences ->
                val raw = preferences[PAYLOAD_KEY] ?: ""
                val currentList = RecentCreationsCodec.decode(raw)
                val updatedList = RecentCreationsPolicy.removeEntry(currentList, id)
                preferences[PAYLOAD_KEY] = RecentCreationsCodec.encode(updatedList)
            }
            editVersion.update { it + 1 }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: Exception) {
            Log.e(TAG, "Failed to remove entry from history", e)
        }
    }

    suspend fun clearHistory() = withContext(ioDispatcher) {
        try {
            dataStore.edit { preferences ->
                preferences[PAYLOAD_KEY] = RecentCreationsCodec.encode(emptyList())
            }
            editVersion.update { it + 1 }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear history", e)
        }
    }

    suspend fun reconcileAvailability() = withContext(ioDispatcher) {
        val resolver = contentResolver ?: return@withContext
        if (!reconciliationMutex.tryLock()) {
            return@withContext
        }
        try {
            dataStore.edit { preferences ->
                val raw = preferences[PAYLOAD_KEY] ?: ""
                val currentList = RecentCreationsCodec.decode(raw)
                if (currentList.isEmpty()) return@edit

                val updatedList = currentList.map { item ->
                    val status = checkUriAvailability(resolver, item.outputUri)
                    if (item.availability != status) {
                        item.copy(availability = status)
                    } else {
                        item
                    }
                }
                preferences[PAYLOAD_KEY] = RecentCreationsCodec.encode(updatedList)
            }
            editVersion.update { it + 1 }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: Exception) {
            Log.e(TAG, "Failed to reconcile availability", e)
        } finally {
            reconciliationMutex.unlock()
        }
    }

    private fun checkUriAvailability(resolver: ContentResolver, uriString: String): RecentCreationAvailability {
        val uri = try {
            uriString.toUri()
        } catch (_: Exception) {
            return RecentCreationAvailability.MISSING
        }

        return try {
            val existsInQuery = resolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns._ID),
                null,
                null,
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false

            if (existsInQuery) {
                RecentCreationAvailability.AVAILABLE
            } else {
                resolver.openFileDescriptor(uri, "r")?.use {
                    RecentCreationAvailability.AVAILABLE
                } ?: RecentCreationAvailability.MISSING
            }
        } catch (_: Exception) {
            RecentCreationAvailability.MISSING
        }
    }

    companion object {
        private const val TAG = "RecentCreationsRepo"
        val PAYLOAD_KEY = stringPreferencesKey("recent_creations_payload")

        @Volatile
        private var instance: RecentCreationsRepository? = null

        fun getInstance(context: Context): RecentCreationsRepository {
            return instance ?: synchronized(this) {
                instance ?: RecentCreationsRepository(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
