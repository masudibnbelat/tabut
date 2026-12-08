package com.example.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.app.data.model.Session
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "tabut_session")

class SessionStore(private val context: Context) {
    private object Keys {
        val TOKEN = stringPreferencesKey("auth_token")
        val USER_ID = stringPreferencesKey("auth_user_id")
        val USERNAME = stringPreferencesKey("auth_username")
        val LAST_USERNAME = stringPreferencesKey("auth_last_username")
        val EXPIRES = longPreferencesKey("auth_expires_at")
    }

    val session: Flow<Session?> = context.sessionDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs ->
            val token = prefs[Keys.TOKEN] ?: return@map null
            Session(
                token = token,
                userId = prefs[Keys.USER_ID] ?: "",
                username = prefs[Keys.USERNAME] ?: prefs[Keys.LAST_USERNAME] ?: "",
                expiresAt = prefs[Keys.EXPIRES] ?: 0L,
            )
        }

    val lastUsername: Flow<String?> = context.sessionDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it[Keys.LAST_USERNAME] ?: it[Keys.USERNAME] }

    suspend fun current(): Session? = session.first()

    /** Imports the Flutter build's saved login once, so an APK update keeps the user signed in. */
    suspend fun migrateLegacySession() {
        if (current() != null) return
        val prefs = context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        fun read(key: String): String? = prefs.all.entries.firstOrNull { it.key == "flutter.$key" || it.key == key }?.value?.toString()
        val token = read("auth_token") ?: return
        val username = read("auth_username") ?: read("auth_last_username") ?: ""
        val expires = prefs.all.entries.firstOrNull { it.key == "flutter.auth_expires_at" || it.key == "auth_expires_at" }?.value
        val session = Session(
            token = token,
            userId = read("auth_user_id") ?: "",
            username = username,
            expiresAt = (expires as? Number)?.toLong() ?: (expires?.toString()?.toLongOrNull() ?: 0L),
        )
        if (session.isLoggedIn) save(session)
    }

    suspend fun save(session: Session) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.TOKEN] = session.token
            prefs[Keys.USER_ID] = session.userId
            prefs[Keys.USERNAME] = session.username
            prefs[Keys.LAST_USERNAME] = session.username
            prefs[Keys.EXPIRES] = session.expiresAt
        }
    }

    suspend fun updateUsername(username: String) {
        context.sessionDataStore.edit { it[Keys.USERNAME] = username }
    }

    /** Clears only a dead session, retaining the username and all chat data. */
    suspend fun clearDeadSession(username: String?) {
        context.sessionDataStore.edit { prefs ->
            prefs.remove(Keys.TOKEN)
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.EXPIRES)
            if (!username.isNullOrBlank()) prefs[Keys.LAST_USERNAME] = username
        }
    }

    suspend fun logout(username: String?) {
        context.sessionDataStore.edit { prefs ->
            prefs.remove(Keys.TOKEN)
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.USERNAME)
            prefs.remove(Keys.EXPIRES)
            if (!username.isNullOrBlank()) prefs[Keys.LAST_USERNAME] = username
        }
    }
}
