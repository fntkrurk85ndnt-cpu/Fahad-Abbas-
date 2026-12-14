package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.metaSettingsDataStore by preferencesDataStore(name = "meta_preferences")

class ThemePreferences(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_mode")

    val themeMode: Flow<ThemeMode> = context.metaSettingsDataStore.data.map { prefs ->
        ThemeMode.fromRaw(prefs[themeKey])
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.metaSettingsDataStore.edit { prefs ->
            prefs[themeKey] = mode.name
        }
    }
}
