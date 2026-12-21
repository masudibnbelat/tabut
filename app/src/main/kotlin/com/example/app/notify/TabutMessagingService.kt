package com.example.app.notify

import com.example.app.TabutApplication
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Receives FCM pushes. Server 1.5.1 sends data-only pushes,
 * so this handler always runs (even for a closed app) and
 * the app itself decides what notification to show — the
 * decrypted sender + text for real messages, nothing for
 * control envelopes.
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
            // The device slot too: stored per-device envelopes
            // and sync copies sync on its reconnect.
            if (session != null && app.e2eeService.ownDeviceReady()) {
                app.e2eeService.ownDeviceId()?.let { app.deviceSocket.connect(session.token, session.username, it) }
            }
            app?.deviceSocket?.reconnectNow()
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
                    // The push itself carries no readable text
                    // (the message is end-to-end encrypted):
                    // the socket reconnect above syncs the
                    // stored envelope and the receive path
                    // posts the real notification with the
                    // sender and the decrypted text. Posting a
                    // generic alert here too would duplicate
                    // it — and pushes also fire for control
                    // envelopes (reactions, edits, timer
                    // changes) that have no visible message.
                    // So: wait for the sync, then post a
                    // generic alert only if a real unread
                    // message is sitting there unannounced.
                    val pushAt = System.currentTimeMillis()
                    val context = applicationContext
                    // A short wake lock keeps the CPU (and this
                    // just-woken process) alive while the socket
                    // syncs (v3.15.2): without it Android could
                    // put the phone back to sleep before the
                    // stored envelope arrived, and the closed-app
                    // notification never appeared. (goAsync is a
                    // BroadcastReceiver API — a Service has none.)
                    val wakeLock = runCatching {
                        val power = context.getSystemService(android.content.Context.POWER_SERVICE)
                            as android.os.PowerManager
                        power.newWakeLock(
                            android.os.PowerManager.PARTIAL_WAKE_LOCK,
                            "tabut:push-sync",
                        ).apply { acquire(30_000L) }
                    }.getOrNull()
                    CoroutineScope(Dispatchers.IO).launch {
                      try {
                        delay(10_000)
                        val repo = app?.chatRepository ?: return@launch
                        if (com.example.app.data.repository.ChatRepository.isChatVisible(chatId)) return@launch
                        if (MessageNotifier.lastClearedAt(chatId) > pushAt) return@launch
                        if (MessageNotifier.lastNotifiedAt(chatId) > pushAt - 30_000) return@launch
                        val unread = runCatching { repo.hasUnread(chatId) }.getOrDefault(false)
                        val synced = MessageNotifier.lastActivityAt(chatId) > pushAt
                        if (unread || !synced) {
                            val latest = runCatching { repo.latestIncomingMessage(chatId) }.getOrNull()
                            MessageNotifier.notifyMessage(
                                context,
                                chatId,
                                fromUser.ifBlank { "Tabut" },
                                latest?.preview?.ifBlank { "New message" } ?: "New message",
                                peerUsername = fromUser.takeIf { it.isNotBlank() },
                                messageId = latest?.id,
                            )
                        }
                      } finally {
                        runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
                      }
                    }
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
                        peerUsername = fromUser.takeIf { it.isNotBlank() },
                    )
                }
            }
        }
    }
}
