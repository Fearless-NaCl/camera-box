package com.cinetoolkit.pro.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.cineDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cine_toolkit_global_store"
)

class AppPreferencesRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val stateKey = stringPreferencesKey("persisted_app_state_json_v1")

    val appStateFlow: Flow<PersistedAppState> = context.cineDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val raw = prefs[stateKey]
            if (raw.isNullOrBlank()) {
                PersistedAppState()
            } else {
                runCatching { json.decodeFromString(PersistedAppState.serializer(), raw) }
                    .getOrDefault(PersistedAppState())
            }
        }

    suspend fun updateState(transform: (PersistedAppState) -> PersistedAppState) {
        context.cineDataStore.edit { prefs ->
            val current = prefs[stateKey]?.let { raw ->
                runCatching { json.decodeFromString(PersistedAppState.serializer(), raw) }.getOrNull()
            } ?: PersistedAppState()
            val updated = transform(current)
            prefs[stateKey] = json.encodeToString(PersistedAppState.serializer(), updated)
        }
    }
}
