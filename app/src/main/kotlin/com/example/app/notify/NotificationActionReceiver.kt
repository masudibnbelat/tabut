package com.example.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.app.TabutApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Reply and Like straight from the notification shade
 * (v4.1.6). Reply sends the typed text through the normal
 * encrypted send path; Like sends the same heart reaction
 * a double-tap in the chat sends. Both mark the chat read
 * and clear its notification. If sending fails, the
 * notification is reposted quietly so nothing is lost.
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()
        val peer = intent.getStringExtra(EXTRA_PEER).orEmpty()
        if (chatId.isBlank() || peer.isBlank()) return
        val app = context.applicationContext as? TabutApplication ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = app.chatRepository
                // A cold process binds the session from
                // TabutApplication.onCreate; wait for it.
                withTimeoutOrNull(5_000) { repo.owner.first { it.isNotBlank() } }
                    ?: return@launch
                when (intent.action) {
                    ACTION_REPLY -> {
                        val text = RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(KEY_REPLY)?.toString()?.trim().orEmpty()
                        if (text.isBlank()) return@launch
                        runCatching { repo.sendText(peer, text, chatId) }
                            .onSuccess { repo.markChatRead(chatId) }
                            .onFailure {
                                MessageNotifier.notifyMessage(
                                    context,
                                    chatId,
                                    intent.getStringExtra(EXTRA_TITLE).orEmpty(),
                                    intent.getStringExtra(EXTRA_BODY).orEmpty(),
                                    senderName = intent.getStringExtra(EXTRA_SENDER),
                                    peerUsername = peer,
                                    onlyAlertOnce = true,
                                )
                            }
                    }
                    ACTION_LIKE -> {
                        val messageId = intent.getStringExtra(EXTRA_MESSAGE_ID).orEmpty()
                        if (messageId.isBlank()) return@launch
                        runCatching { repo.react(peer, chatId, messageId, "❤️") }
                        repo.markChatRead(chatId)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "com.example.app.action.NOTIFICATION_REPLY"
        const val ACTION_LIKE = "com.example.app.action.NOTIFICATION_LIKE"
        const val KEY_REPLY = "key_reply_text"
        const val EXTRA_CHAT_ID = "chat_id"
        const val EXTRA_PEER = "peer"
        const val EXTRA_MESSAGE_ID = "message_id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_BODY = "body"
        const val EXTRA_SENDER = "sender"
    }
}
