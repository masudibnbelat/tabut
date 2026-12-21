package com.example.app.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.app.MainActivity
import com.example.app.R
import com.example.app.TabutApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps a call alive when the user leaves the call screen or the
 * app goes to the background. Without a foreground service Android
 * (and Realme's battery manager) can mute the microphone and kill
 * the process mid-call.
 *
 * The ongoing notification shows who the call is with and how long
 * it has run, ends the call from its End action, and returns to
 * the call screen when tapped.
 */
class CallForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastPhase: CallPhase? = null
    private var lastVideo: Boolean? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val manager = (application as TabutApplication).callManager
        scope.launch {
            manager.state.collect { state ->
                if (state.phase == CallPhase.IDLE || state.phase == CallPhase.ENDED) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    val notification = buildNotification(state)
                    if (state.phase != lastPhase || state.video != lastVideo) {
                        lastPhase = state.phase
                        lastVideo = state.video
                        startForegroundWithTypes(notification, state.video)
                    } else {
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(NOTIFICATION_ID, notification)
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_END) {
            val manager = (application as TabutApplication).callManager
            if (manager.state.value.phase == CallPhase.INCOMING) manager.decline() else manager.hangUp()
        }
        // Android requires startForeground soon after start; the
        // state collector above does it, but cover the race where
        // the call already ended before collection began.
        val state = (application as TabutApplication).callManager.state.value
        if (state.phase != CallPhase.IDLE && state.phase != CallPhase.ENDED) {
            startForegroundWithTypes(buildNotification(state), state.video)
            lastPhase = state.phase
            lastVideo = state.video
        } else {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundWithTypes(notification: Notification, video: Boolean) {
        if (Build.VERSION.SDK_INT < 30) {
            startForeground(NOTIFICATION_ID, notification)
            return
        }
        // Android 14+ throws SecurityException when a type's
        // permission is not granted yet (e.g. camera on an
        // incoming video call before it is accepted). Fall back
        // to fewer types instead of crashing the service.
        val full = ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
            (if (video) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0)
        val withoutCamera = ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        runCatching { startForeground(NOTIFICATION_ID, notification, full) }
            .recoverCatching { startForeground(NOTIFICATION_ID, notification, withoutCamera) }
            .recoverCatching {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
                )
            }
            .onFailure { runCatching { startForeground(NOTIFICATION_ID, notification) } }
    }

    private fun buildNotification(state: CallState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("tabut://call")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val endPending = endPendingIntent(this)
        val incoming = state.phase == CallPhase.INCOMING
        val status = when {
            state.reconnecting -> "Reconnecting…"
            else -> when (state.phase) {
                CallPhase.INCOMING -> if (state.video) "Incoming video call" else "Incoming voice call"
                CallPhase.DIALING -> "Ringing..."
                CallPhase.CONNECTING -> "Connecting..."
                CallPhase.CONNECTED -> formatCallDuration(state.elapsedSeconds)
                else -> ""
            }
        }
        // Only an incoming call may pop up over the screen. A call
        // the user started (or one already running) stays quiet in
        // the shade: low-importance channel, no heads-up.
        val builder = NotificationCompat.Builder(this, if (incoming) INCOMING_CHANNEL_ID else ONGOING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tabut)
            .setColor(ContextCompat.getColor(this, R.color.notification_icon_tint))
            .setContentTitle(state.peerName.ifBlank { "Tabut call" })
            .setContentText(status)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(if (incoming) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
        if (incoming) {
            val answerIntent = Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse("tabut://call/answer")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val answerPending = PendingIntent.getActivity(
                this,
                3,
                answerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Answer", answerPending)
            builder.addAction(0, "Decline", endPending)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()) {
                builder.setFullScreenIntent(openPending, true)
            }
        } else {
            builder.addAction(0, "End call", endPending)
        }
        return builder.build()
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // The old single channel was high-importance, so even the
        // user's own outgoing call popped up. Channel importance
        // cannot be lowered after creation, so retire it and use
        // separate incoming (high) and ongoing (low) channels.
        runCatching { nm.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
        if (nm.getNotificationChannel(INCOMING_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(INCOMING_CHANNEL_ID, "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Incoming Tabut calls"
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        }
        if (nm.getNotificationChannel(ONGOING_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(ONGOING_CHANNEL_ID, "Ongoing calls", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Calls in progress"
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        }
    }

    companion object {
        private const val LEGACY_CHANNEL_ID = "tabut_calls"
        private const val INCOMING_CHANNEL_ID = "tabut_calls_incoming"
        private const val ONGOING_CHANNEL_ID = "tabut_calls_ongoing"
        private const val NOTIFICATION_ID = 7002
        private const val ACTION_END = "com.example.app.call.END"

        /** Ends or declines the current call; shared by the call
         * notifications' Decline / End call actions. */
        fun endPendingIntent(context: Context): PendingIntent {
            val endIntent = Intent(context, CallForegroundService::class.java).setAction(ACTION_END)
            return PendingIntent.getService(
                context,
                2,
                endIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /** Returns false when Android refuses the start (background
         * restrictions); the caller then falls back to a plain
         * notification and retries once the UI is visible. */
        fun start(context: Context): Boolean = runCatching {
            val intent = Intent(context, CallForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
            true
        }.getOrDefault(false)

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, CallForegroundService::class.java)) }
        }
    }
}
