package com.example.app.notify

import com.example.app.TabutApplication
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives FCM pushes while the app process is alive (for a
 * fully closed app Android shows the server's notification
 * payload itself and MainActivity routes the tap).
 *
 * A `call` push is the push-to-ring wake-up: the server holds
 * the call offer for up to 30 seconds, so we reconnect the
 * socket immediately and the real incoming call rings through
 * the normal path. The call notification here is only the
 * surface that brings the user to it in the meantime.
 */
class TabutMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        PushRegistrar.onTokenRefreshed(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val type = data["type"].orEmpty()
        val fromUser = data["from_user"].orEmpty()
        val chatId = data["chat_id"].orEmpty()
        val app = application as? TabutApplication

        // Any push means the server has something for us:
        // reconnect now so the stored envelopes sync. This is
        // the WhatsApp model — no persistent foreground
        // service, FCM is the wake-up.
        runCatching {
            val session = app?.authRepository?.session?.value
            if (session != null) app.socket.connect(session.token, session.username)
            app?.socket?.reconnectNow()
        }

        when (type) {
            "call" -> {
                val video = data["is_video"] == "true"
                // Ring from the push itself: the socket
                // reconnect above delivers the held invite
                // (with the encrypted call key) a moment
                // later, but the phone rings now — on a slow
                // mobile network that moment can be most of
                // the ring window.
                runCatching {
                    app?.callManager?.onCallPush(fromUser, video, data["room"].orEmpty())
                }
                MessageNotifier.notifyIncomingCall(
                    applicationContext,
                    fromUser.ifBlank { "Tabut call" },
                    video,
                )
            }
            "missed_call" -> {
                val video = data["is_video"] == "true"
                if (chatId.isNotBlank()) {
                    MessageNotifier.notifyMessage(
                        applicationContext,
                        chatId,
                        fromUser.ifBlank { "Tabut" },
                        if (video) "Missed video call" else "Missed voice call",
                    )
                }
            }
            "message" -> {
                if (chatId.isNotBlank()) {
                    MessageNotifier.notifyMessage(
                        applicationContext,
                        chatId,
                        fromUser.ifBlank { "Tabut" },
                        message.notification?.body ?: data["preview"] ?: "New message",
                    )
                }
            }
            else -> {
                val notification = message.notification
                if (notification != null && chatId.isNotBlank()) {
                    MessageNotifier.notifyMessage(
                        applicationContext,
                        chatId,
                        notification.title ?: "Tabut",
                        notification.body ?: "New message",
                    )
                }
            }
        }
    }
}
