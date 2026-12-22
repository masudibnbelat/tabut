package com.example.app.data.local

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
import java.io.IOException

enum class AppThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

private val Context.themeDataStore: DataStore<Preferences> by preferencesDataStore(name = "tabut_theme")

class ThemeStore(private val context: Context) {
    private val key = stringPreferencesKey("theme_mode_v1")

    val mode: Flow<AppThemeMode> = context.themeDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs ->
            runCatching { AppThemeMode.valueOf(prefs[key] ?: "LIGHT") }
                .getOrDefault(AppThemeMode.LIGHT)
        }

    suspend fun setMode(mode: AppThemeMode) {
        context.themeDataStore.edit { it[key] = mode.name }
    }
}
