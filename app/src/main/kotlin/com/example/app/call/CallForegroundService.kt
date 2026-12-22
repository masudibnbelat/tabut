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
<<<<<<< HEAD
import android.util.Log
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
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
<<<<<<< HEAD
    private var foregroundFailed = false
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
<<<<<<< HEAD
        // Nothing in here may crash the app: a failure to build
        // the call notification degrades to a plain
        // notification + stopSelf, never a process death.
        runCatching { ensureChannel() }
            .onFailure { Log.e("TabutCall", "call channel setup failed", it) }
        val manager = runCatching { (application as TabutApplication).callManager }
            .onFailure { Log.e("TabutCall", "call manager unavailable in service", it) }
            .getOrNull()
        if (manager == null) {
            stopSelf()
            return
        }
        scope.launch {
            manager.state.collect { state ->
                runCatching {
                    if (state.phase == CallPhase.IDLE || state.phase == CallPhase.ENDED) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else if (!foregroundFailed) {
                        val notification = buildNotification(state)
                        if (state.phase != lastPhase || state.video != lastVideo) {
                            lastPhase = state.phase
                            lastVideo = state.video
                            if (!startForegroundWithTypes(notification, state.video)) {
                                onForegroundStartFailed(notification)
                            }
                        } else {
                            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                            nm.notify(NOTIFICATION_ID, notification)
                        }
                    }
                }.onFailure { Log.e("TabutCall", "call service state update failed", it) }
=======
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
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            }
        }
    }

<<<<<<< HEAD
    /** Every startForeground variant was refused. Post the
     * notification plainly and stop promptly: a service that
     * was started with startForegroundService but never goes
     * foreground gets the whole app killed by Android a few
     * seconds later (ForegroundServiceDidNotStartInTime). */
    private fun onForegroundStartFailed(notification: Notification) {
        foregroundFailed = true
        Log.e("TabutCall", "startForeground refused for every type; plain notification + stopSelf")
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, notification)
        }.onFailure { Log.e("TabutCall", "plain call notification failed", it) }
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        runCatching {
            if (intent?.action == ACTION_END) {
                val manager = (application as TabutApplication).callManager
                if (manager.state.value.phase == CallPhase.INCOMING) manager.decline() else manager.hangUp()
            }
            // Android requires startForeground soon after start; the
            // state collector above does it, but cover the race where
            // the call already ended before collection began.
            val state = (application as TabutApplication).callManager.state.value
            if (state.phase != CallPhase.IDLE && state.phase != CallPhase.ENDED) {
                if (!foregroundFailed) {
                    val notification = buildNotification(state)
                    if (startForegroundWithTypes(notification, state.video)) {
                        lastPhase = state.phase
                        lastVideo = state.video
                    } else {
                        onForegroundStartFailed(notification)
                    }
                }
            } else {
                stopSelf()
            }
        }.onFailure {
            Log.e("TabutCall", "call service onStartCommand failed", it)
=======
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
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

<<<<<<< HEAD
    private fun startForegroundWithTypes(notification: Notification, video: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < 30) {
            return runCatching { startForeground(NOTIFICATION_ID, notification) }
                .onFailure { Log.e("TabutCall", "startForeground failed", it) }
                .isSuccess
=======
    private fun startForegroundWithTypes(notification: Notification, video: Boolean) {
        if (Build.VERSION.SDK_INT < 30) {
            startForeground(NOTIFICATION_ID, notification)
            return
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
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
<<<<<<< HEAD
        return runCatching { startForeground(NOTIFICATION_ID, notification, full) }
=======
        runCatching { startForeground(NOTIFICATION_ID, notification, full) }
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            .recoverCatching { startForeground(NOTIFICATION_ID, notification, withoutCamera) }
            .recoverCatching {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
                )
            }
<<<<<<< HEAD
            .recoverCatching { startForeground(NOTIFICATION_ID, notification) }
            .onFailure { Log.e("TabutCall", "startForeground failed for every type", it) }
            .isSuccess
=======
            .onFailure { runCatching { startForeground(NOTIFICATION_ID, notification) } }
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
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
<<<<<<< HEAD
            // CallStyle (v4.3.4): system green Receive / red
            // End buttons in the shade and on the lock screen.
            // Answer keeps the tabut://call/answer auto-answer
            // flow, Decline the existing end intent.
            val caller = androidx.core.app.Person.Builder()
                .setName(state.peerName.ifBlank { "Tabut call" })
                .setImportant(true)
                .build()
            builder.setStyle(
                NotificationCompat.CallStyle.forIncomingCall(caller, endPending, answerPending),
            ).addPerson(caller)
=======
            builder.addAction(0, "Answer", answerPending)
            builder.addAction(0, "Decline", endPending)
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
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
<<<<<<< HEAD
        val nm = runCatching {
            getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        }.getOrNull() ?: return
=======
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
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
