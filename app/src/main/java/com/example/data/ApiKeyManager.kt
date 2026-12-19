package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings_prefs")

object ApiKeyManager {
    private val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")

    fun getApiKeyFlow(context: Context): Flow<String> {
        return context.dataStore.data.map { preferences ->
            preferences[GEMINI_API_KEY] ?: ""
        }
    }

    suspend fun saveApiKey(context: Context, key: String) {
        context.dataStore.edit { preferences ->
            preferences[GEMINI_API_KEY] = key.trim()
        }
    }
}
