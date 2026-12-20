package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.AppConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings_prefs")

data class AppSettings(
    val apiKey: String,
    val primaryModel: String,
    val fallbackModel: String
)

object ApiKeyManager {
    private val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
    private val PRIMARY_MODEL = stringPreferencesKey("primary_model")
    private val FALLBACK_MODEL = stringPreferencesKey("fallback_model")

    fun getSettingsFlow(context: Context): Flow<AppSettings> {
        return context.dataStore.data.map { preferences ->
            AppSettings(
                apiKey = preferences[GEMINI_API_KEY] ?: "",
                primaryModel = preferences[PRIMARY_MODEL]?.takeIf { it.isNotBlank() } ?: AppConfig.GEMINI_PRIMARY_MODEL,
                fallbackModel = preferences[FALLBACK_MODEL]?.takeIf { it.isNotBlank() } ?: AppConfig.GEMINI_FALLBACK_MODEL
            )
        }
    }

    suspend fun saveSettings(context: Context, key: String, primary: String, fallback: String) {
        context.dataStore.edit { preferences ->
            preferences[GEMINI_API_KEY] = key.trim()
            if (primary.isNotBlank()) preferences[PRIMARY_MODEL] = primary.trim()
            if (fallback.isNotBlank()) preferences[FALLBACK_MODEL] = fallback.trim()
        }
    }

    suspend fun saveApiKey(context: Context, key: String) {
        context.dataStore.edit { preferences ->
            preferences[GEMINI_API_KEY] = key.trim()
        }
    }
}
