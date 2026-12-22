package com.example.app

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.example.app.call.CallPhase
import com.example.app.call.CallState
import com.example.app.ui.TabutRoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val inPip = mutableStateOf(false)
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as TabutApplication
        app.handleDeepLink(intent?.dataString ?: pushDeepLink(intent))
        // Keep the PiP parameters current: a live video call enters
        // picture-in-picture automatically when the user leaves the
        // app, so the camera and the call keep running.
        activityScope.launch {
            app.callManager.state.collect { state ->
                updatePipParams(state)
                updateLockScreenVisibility(state)
            }
        }
        setContent {
            TabutRoot(app, inPip = inPip.value)
        }
    }

    override fun onStart() {
        super.onStart()
<<<<<<< HEAD
        // Immediate foreground flag for notifications:
        // ProcessLifecycleOwner delays its ON_STOP by ~700ms,
        // and a message landing in that window in the open
        // chat was swallowed as "being read".
        com.example.app.data.repository.ChatRepository.appInForeground = true
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        // Back in the app: offer a downloaded update again and
        // refresh a stale update check in the background.
        val app = application as TabutApplication
        app.updateManager.onForeground()
        // Returning to the app: reconnect at once instead of
        // waiting out the socket backoff.
        app.socket.reconnectNow()
        app.deviceSocket.reconnectNow()
    }

    /** A tapped FCM notification carries its routing in intent
     * extras (chat_id / type), not in a tabut:// link. */
    private fun pushDeepLink(intent: android.content.Intent?): String? {
        val extras = intent?.extras ?: return null
        val chatId = extras.getString("chat_id")?.takeIf { it.isNotBlank() }
        return when {
            extras.getString("type") == "call" -> "tabut://call"
            chatId != null -> "tabut://chat/${android.net.Uri.encode(chatId)}"
            else -> null
        }
    }

<<<<<<< HEAD
    override fun onStop() {
        // Minimized: the still-open chat must notify like any
        // other chat from this moment, not after the
        // ProcessLifecycleOwner delay.
        com.example.app.data.repository.ChatRepository.appInForeground = false
        super.onStop()
    }

=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    override fun onDestroy() {
        activityScope.cancel()
        super.onDestroy()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        (application as TabutApplication).handleDeepLink(intent.dataString ?: pushDeepLink(intent))
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip.value = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android < 12 has no auto-enter; enter PiP manually when a
        // video call is live and the user leaves the app.
        if (Build.VERSION.SDK_INT < 31) {
            val state = (application as TabutApplication).callManager.state.value
            if (state.video && state.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING, CallPhase.CONNECTED)) {
                runCatching { enterPictureInPictureMode(pipParams(autoEnter = false)) }
            }
        }
    }

    /**
     * While a call is ringing, show over the lock screen and wake
     * the display so the user can see and answer it. Without this
     * the full-screen intent launches the activity behind the
     * keyguard and the call can only be heard, not answered.
     * The flags are cleared as soon as ringing stops.
     */
    private fun updateLockScreenVisibility(state: CallState) {
        val ringing = state.phase == CallPhase.INCOMING
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(ringing)
            setTurnScreenOn(ringing)
        } else {
            @Suppress("DEPRECATION")
            if (ringing) {
                window.addFlags(
                    android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
                )
            } else {
                window.clearFlags(
                    android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
                )
            }
        }
    }

    private fun updatePipParams(state: CallState) {
        if (Build.VERSION.SDK_INT < 26) return
        val liveVideoCall = state.video &&
            state.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING, CallPhase.CONNECTED)
        runCatching { setPictureInPictureParams(pipParams(autoEnter = liveVideoCall)) }
    }

    private fun pipParams(autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(9, 16))
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }
}
