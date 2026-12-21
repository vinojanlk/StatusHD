package com.techwin.statushd.feature.preview

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

val Context.privateInboxDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "private_inbox_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

class PrivateInboxCollectionRepository(
    private val dataStore: DataStore<Preferences>
) {
    constructor(context: Context) : this(
        dataStore = context.applicationContext.privateInboxDataStore
    )

    val isCollectionEnabled: Flow<Boolean> = dataStore.data
        .catch { exception -> if (exception is IOException) emit(emptyPreferences()) else throw exception }
        .map { prefs -> prefs[COLLECTION_ENABLED_KEY] ?: false }

    suspend fun setCollectionEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[COLLECTION_ENABLED_KEY] = enabled
        }
    }

    companion object {
        private val COLLECTION_ENABLED_KEY = booleanPreferencesKey("private_inbox_collection_enabled")

        @Volatile
        private var instance: PrivateInboxCollectionRepository? = null

        fun getInstance(context: Context): PrivateInboxCollectionRepository {
            return instance ?: synchronized(this) {
                instance ?: PrivateInboxCollectionRepository(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
