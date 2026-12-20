package com.techwin.statushd.feature.guide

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

val Context.frameforgeGuideDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "frameforge_guide_store",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

class FrameForgeGuideRepository(
    private val dataStore: DataStore<Preferences>
) {
    constructor(context: Context) : this(
        dataStore = context.applicationContext.frameforgeGuideDataStore
    )

    val createGuideSeen: Flow<Boolean> = dataStore.data
        .catch { exception -> if (exception is IOException) emit(emptyPreferences()) else throw exception }
        .map { prefs -> prefs[CREATE_GUIDE_SEEN_KEY] ?: false }

    val trimGuideSeen: Flow<Boolean> = dataStore.data
        .catch { exception -> if (exception is IOException) emit(emptyPreferences()) else throw exception }
        .map { prefs -> prefs[TRIM_GUIDE_SEEN_KEY] ?: false }

    val batchGuideSeen: Flow<Boolean> = dataStore.data
        .catch { exception -> if (exception is IOException) emit(emptyPreferences()) else throw exception }
        .map { prefs -> prefs[BATCH_GUIDE_SEEN_KEY] ?: false }

    val libraryGuideSeen: Flow<Boolean> = dataStore.data
        .catch { exception -> if (exception is IOException) emit(emptyPreferences()) else throw exception }
        .map { prefs -> prefs[LIBRARY_GUIDE_SEEN_KEY] ?: false }

    suspend fun setGuideSeen(flowKey: String, seen: Boolean) {
        dataStore.edit { prefs ->
            when (flowKey) {
                "create" -> prefs[CREATE_GUIDE_SEEN_KEY] = seen
                "trim" -> prefs[TRIM_GUIDE_SEEN_KEY] = seen
                "batch" -> prefs[BATCH_GUIDE_SEEN_KEY] = seen
                "library" -> prefs[LIBRARY_GUIDE_SEEN_KEY] = seen
            }
        }
    }

    suspend fun resetAllGuides() {
        dataStore.edit { prefs ->
            prefs[CREATE_GUIDE_SEEN_KEY] = false
            prefs[TRIM_GUIDE_SEEN_KEY] = false
            prefs[BATCH_GUIDE_SEEN_KEY] = false
            prefs[LIBRARY_GUIDE_SEEN_KEY] = false
        }
    }

    companion object {
        private val CREATE_GUIDE_SEEN_KEY = booleanPreferencesKey("create_guide_seen")
        private val TRIM_GUIDE_SEEN_KEY = booleanPreferencesKey("trim_guide_seen")
        private val BATCH_GUIDE_SEEN_KEY = booleanPreferencesKey("batch_guide_seen")
        private val LIBRARY_GUIDE_SEEN_KEY = booleanPreferencesKey("library_guide_seen")

        @Volatile
        private var instance: FrameForgeGuideRepository? = null

        fun getInstance(context: Context): FrameForgeGuideRepository {
            return instance ?: synchronized(this) {
                instance ?: FrameForgeGuideRepository(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
