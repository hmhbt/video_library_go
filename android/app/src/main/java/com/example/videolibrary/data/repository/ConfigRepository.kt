package com.example.videolibrary.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.videolibrary.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class ConfigRepository(
    private val context: Context,
) {
    companion object {
        val SERVER_URL = stringPreferencesKey("server_url")
    }

    val serverUrl: Flow<String> =
        context.dataStore.data.map { prefs ->
            prefs[SERVER_URL] ?: BuildConfig.DEFAULT_SERVER_URL
        }

    suspend fun saveServerUrl(url: String) {
        context.dataStore.edit { prefs ->
            prefs[SERVER_URL] = url
        }
    }
}
