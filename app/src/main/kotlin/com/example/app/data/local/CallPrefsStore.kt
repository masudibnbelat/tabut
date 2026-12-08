package com.example.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.callPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "tabut_call_prefs")

/** Call display preferences. The call timer is the small elapsed
 * time shown at the top centre of the app while a call runs. */
class CallPrefsStore(private val context: Context) {
    private val showTimerKey = booleanPreferencesKey("show_call_timer_v1")

    val showCallTimer: Flow<Boolean> = context.callPrefsDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[showTimerKey] ?: true }

    suspend fun setShowCallTimer(show: Boolean) {
        context.callPrefsDataStore.edit { it[showTimerKey] = show }
    }
}
