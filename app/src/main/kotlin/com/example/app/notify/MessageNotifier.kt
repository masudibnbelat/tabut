package com.example.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import com.example.app.MainActivity
import com.example.app.R

/**
 * System notifications for incoming messages and calls.
 *
 * Message notifications use the phone's default notification sound
 * (channel sound), so a message arriving while the chat is closed
 * actually makes a noise. Call notifications carry no sound of their
 * own — the call manager plays the ringtone itself so it can route
 * it to Bluetooth / speaker correctly.
 */
object MessageNotifier {
    // v2: channels are immutable once created, so installs
    // whose "tabut_messages" channel was created by an older
    // build (possibly without vibration) get a fresh channel
    // with sound + vibration guaranteed.
    private const val MESSAGE_CHANNEL = "tabut_messages_v2"
    private const val LEGACY_MESSAGE_CHANNEL = "tabut_messages"
    private const val CALL_CHANNEL = "tabut_calls_incoming"
    private const val CALL_NOTIFICATION_ID = 7001

<<<<<<< HEAD
    // Per-chat notification bookkeeping. The FCM wake-up uses
    // it to avoid posting a generic alert when the real
    // (decrypted) notification already landed, when the chat
    // was read in the meantime, or when the push turned out
    // to be a control envelope with no visible message behind
    // it. Notified/cleared state is PERSISTED (v4.3.4): kept
    // in memory only, a process restart (or a delayed push
    // arriving after the chat was read) forgot the message
    // had already been seen and the same notification came
    // back. Activity stays in memory — it only orders events
    // inside one process lifetime.
    private val notifiedAt = mutableMapOf<String, Long>()
    private val activityAt = mutableMapOf<String, Long>()
    private val clearedAt = mutableMapOf<String, Long>()
    private val notifiedMessageId = mutableMapOf<String, String>()

    private fun prefs(context: Context) =
        context.getSharedPreferences("tabut_notif_state", Context.MODE_PRIVATE)
=======
    // Per-chat notification bookkeeping, in memory only. The
    // FCM wake-up uses it to avoid posting a generic alert
    // when the real (decrypted) notification already landed,
    // when the chat was read in the meantime, or when the
    // push turned out to be a control envelope with no
    // visible message behind it.
    private val notifiedAt = mutableMapOf<String, Long>()
    private val activityAt = mutableMapOf<String, Long>()
    private val clearedAt = mutableMapOf<String, Long>()
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450

    fun noteActivity(chatId: String) {
        if (chatId.isNotBlank()) activityAt[chatId] = System.currentTimeMillis()
    }

<<<<<<< HEAD
    fun lastNotifiedAt(context: Context, chatId: String): Long =
        notifiedAt[chatId] ?: prefs(context).getLong("notified_at_$chatId", 0L)

    fun lastActivityAt(chatId: String): Long = activityAt[chatId] ?: 0L

    fun lastClearedAt(context: Context, chatId: String): Long =
        clearedAt[chatId] ?: prefs(context).getLong("cleared_at_$chatId", 0L)

    /** Id of the newest message already alerted for this chat,
     * across process restarts. The FCM fallback must never
     * re-alert this id once it has been seen. */
    fun lastNotifiedMessageId(context: Context, chatId: String): String =
        notifiedMessageId[chatId] ?: prefs(context).getString("notified_id_$chatId", "") ?: ""
=======
    fun lastNotifiedAt(chatId: String): Long = notifiedAt[chatId] ?: 0L

    fun lastActivityAt(chatId: String): Long = activityAt[chatId] ?: 0L

    fun lastClearedAt(chatId: String): Long = clearedAt[chatId] ?: 0L
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450

    private fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.deleteNotificationChannel(LEGACY_MESSAGE_CHANNEL) }
        if (manager.getNotificationChannel(MESSAGE_CHANNEL) == null) {
            val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val channel = NotificationChannel(
                MESSAGE_CHANNEL,
                "Messages",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "New Tabut messages"
                setSound(
                    sound,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_REQUEST)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 250, 150, 250)
            }
            manager.createNotificationChannel(channel)
        }
        if (manager.getNotificationChannel(CALL_CHANNEL) == null) {
            val channel = NotificationChannel(
                CALL_CHANNEL,
                "Calls",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Incoming Tabut calls"
                setSound(null, null)
                enableVibration(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun notifyMessage(
        context: Context,
        chatId: String,
        title: String,
        body: String,
        senderName: String? = null,
        peerUsername: String? = null,
        messageId: String? = null,
        onlyAlertOnce: Boolean = false,
    ) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("tabut://chat/${Uri.encode(chatId)}")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            chatId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = body.ifBlank { "New message" }
        // MessagingStyle renders the real message text in the
        // shade (expandable, multi-line), so the message can
        // be read from the notification itself instead of a
        // one-line truncation. Group messages name their
        // sender; the conversation title carries the group.
        val sender = androidx.core.app.Person.Builder()
            .setName(senderName?.takeIf { it.isNotBlank() } ?: title.ifBlank { "Tabut" })
            .build()
        val self = androidx.core.app.Person.Builder().setName("You").build()
        val style = NotificationCompat.MessagingStyle(self)
            .setConversationTitle(title.ifBlank { "Tabut" })
            .setGroupConversation(senderName != null)
            .addMessage(text, System.currentTimeMillis(), sender)
        val builder = NotificationCompat.Builder(context, MESSAGE_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_tabut)
            .setColor(ContextCompat.getColor(context, R.color.notification_icon_tint))
            .setContentTitle(title.ifBlank { "Tabut" })
            .setContentText(text)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setContentIntent(pending)
        // Reply straight from the shade, and Like (the same
        // heart a double-tap sends) without opening the app.
        // No large icon on the right — the user asked for
        // that space to stay empty.
        if (!peerUsername.isNullOrBlank()) {
            val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_REPLY
                putExtra(NotificationActionReceiver.EXTRA_CHAT_ID, chatId)
                putExtra(NotificationActionReceiver.EXTRA_PEER, peerUsername)
                putExtra(NotificationActionReceiver.EXTRA_TITLE, title)
                putExtra(NotificationActionReceiver.EXTRA_BODY, text)
                putExtra(NotificationActionReceiver.EXTRA_SENDER, senderName)
            }
            val replyPending = PendingIntent.getBroadcast(
                context,
                chatId.hashCode() * 31 + 1,
                replyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            val remoteInput = androidx.core.app.RemoteInput.Builder(NotificationActionReceiver.KEY_REPLY)
                .setLabel("Reply\u2026")
                .build()
            builder.addAction(
                NotificationCompat.Action.Builder(0, "Reply", replyPending)
                    .addRemoteInput(remoteInput)
                    .setAllowGeneratedReplies(false)
                    .build(),
            )
            if (!messageId.isNullOrBlank()) {
                val likeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                    action = NotificationActionReceiver.ACTION_LIKE
                    putExtra(NotificationActionReceiver.EXTRA_CHAT_ID, chatId)
                    putExtra(NotificationActionReceiver.EXTRA_PEER, peerUsername)
                    putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, messageId)
                }
                val likePending = PendingIntent.getBroadcast(
                    context,
                    chatId.hashCode() * 31 + 2,
                    likeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                builder.addAction(0, "\u2764\uFE0F Like", likePending)
            }
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(chatId.hashCode(), builder.build())
<<<<<<< HEAD
            val now = System.currentTimeMillis()
            notifiedAt[chatId] = now
            val edit = prefs(context).edit().putLong("notified_at_$chatId", now)
            if (!messageId.isNullOrBlank()) {
                notifiedMessageId[chatId] = messageId
                edit.putString("notified_id_$chatId", messageId)
            }
            edit.apply()
=======
            notifiedAt[chatId] = System.currentTimeMillis()
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        }
    }

    fun cancelMessage(context: Context, chatId: String) {
<<<<<<< HEAD
        if (chatId.isNotBlank()) {
            val now = System.currentTimeMillis()
            clearedAt[chatId] = now
            runCatching {
                prefs(context).edit().putLong("cleared_at_$chatId", now).apply()
            }
        }
=======
        if (chatId.isNotBlank()) clearedAt[chatId] = System.currentTimeMillis()
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        runCatching {
            NotificationManagerCompat.from(context).cancel(chatId.hashCode())
        }
    }

    /** Heads-up / full-screen surface for an incoming call while the
     * app is in the background. The ringtone itself is played by the
     * call manager. */
    fun notifyIncomingCall(context: Context, peerName: String, video: Boolean) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            CALL_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val answerIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("tabut://call/answer")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val answerPending = PendingIntent.getActivity(
            context,
            CALL_NOTIFICATION_ID + 1,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
<<<<<<< HEAD
        // CallStyle (v4.3.4): the system call template draws
        // the green Receive and red End buttons the user asked
        // for, in the shade and on the lock screen. Answer
        // routes through the existing tabut://call/answer
        // auto-answer permission flow; Decline through the
        // existing end intent. No large icon; small icon tint
        // unchanged.
        val caller = androidx.core.app.Person.Builder()
            .setName(peerName.ifBlank { "Tabut call" })
            .setImportant(true)
            .build()
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        val builder = NotificationCompat.Builder(context, CALL_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_tabut)
            .setColor(ContextCompat.getColor(context, R.color.notification_icon_tint))
            .setContentTitle(peerName.ifBlank { "Tabut call" })
            .setContentText(if (video) "Incoming video call" else "Incoming voice call")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(pending)
<<<<<<< HEAD
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    caller,
                    com.example.app.call.CallForegroundService.endPendingIntent(context),
                    answerPending,
                ),
            )
            .addPerson(caller)
=======
            .addAction(0, "Answer", answerPending)
            .addAction(0, "Decline", com.example.app.call.CallForegroundService.endPendingIntent(context))
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()) {
            builder.setFullScreenIntent(pending, true)
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(CALL_NOTIFICATION_ID, builder.build())
        }
    }

    fun cancelIncomingCall(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(CALL_NOTIFICATION_ID)
        }
    }
}
