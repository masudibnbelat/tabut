package com.example.app.notify

import android.content.Context
import com.example.app.TabutApplication
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Registers this phone's FCM token with the Tabut server so a
 * fully closed app can still be woken for messages and calls.
 *
 * FCM only becomes active once `google-services.json` (for
 * package `com.example.app`, Tabut's Firebase project — id
 * `buraq-69`, project ids cannot be renamed) is in the app
 * folder and the app is rebuilt. Until then every call
 * here fails soft — the background connection service covers
 * the app-in-recents case, and nothing crashes.
 */
object PushRegistrar {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val PREFS = "tabut_push"
    private const val KEY_TOKEN = "fcm_token"

    fun savedToken(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TOKEN, null)

    fun register(context: Context, sessionToken: String?) {
        if (sessionToken.isNullOrBlank()) return
        val appContext = context.applicationContext
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { fcmToken ->
                if (fcmToken.isNullOrBlank()) return@addOnSuccessListener
                appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_TOKEN, fcmToken).apply()
                upload(appContext, sessionToken, fcmToken)
            }
        }
    }

    fun onTokenRefreshed(context: Context, fcmToken: String) {
        val appContext = context.applicationContext
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_TOKEN, fcmToken).apply()
        val app = appContext as? TabutApplication ?: return
        val sessionToken = app.authRepository.session.value?.token ?: return
        upload(appContext, sessionToken, fcmToken)
    }

    private fun upload(context: Context, sessionToken: String, fcmToken: String) {
        val app = context as? TabutApplication ?: return
        scope.launch {
            runCatching { app.api.registerFcmToken(sessionToken, fcmToken) }
        }
    }
}
