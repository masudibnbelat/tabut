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
        val endIntent = Intent(this, CallForegroundService::class.java).setAction(ACTION_END)
        val endPending = PendingIntent.getService(
            this,
            2,
            endIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val status = when (state.phase) {
            CallPhase.INCOMING -> if (state.video) "Incoming video call" else "Incoming voice call"
            CallPhase.DIALING -> "Ringing..."
            CallPhase.CONNECTING -> "Connecting..."
            CallPhase.CONNECTED -> formatCallDuration(state.elapsedSeconds)
            else -> ""
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(state.peerName.ifBlank { "Tabut call" })
            .setContentText(status)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "End call", endPending)
        if (state.phase == CallPhase.INCOMING) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()) {
                builder.setFullScreenIntent(openPending, true)
            }
        }
        return builder.build()
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Calls", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Ongoing Tabut calls"
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "tabut_calls"
        private const val NOTIFICATION_ID = 7002
        private const val ACTION_END = "com.example.app.call.END"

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
