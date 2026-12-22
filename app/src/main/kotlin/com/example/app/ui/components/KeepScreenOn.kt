package com.example.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

/**
 * Keeps the screen awake while [enabled] and this composable
 * is on screen — watching a camera/screen share or a video
 * call must not let the display time out mid-watch.
 *
 * Reference-counted: the share screen and the call screen can
 * both hold it (a call can come in over a share), and one
 * letting go must not clear the other's hold. If the flag was
 * already set by someone else before the first hold, it is
 * left set when the last hold ends. Nothing else in the app
 * sets FLAG_KEEP_SCREEN_ON today (checked 3.16.10), so in
 * practice the flag is ours alone.
 */
@Composable
fun KeepScreenOn(enabled: Boolean) {
    val context = LocalContext.current
    DisposableEffect(enabled, context) {
        val window = if (enabled) context.findActivity()?.window else null
        if (window != null) KeepScreenOnHold.acquire(window)
        onDispose {
            if (window != null) KeepScreenOnHold.release(window)
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

private object KeepScreenOnHold {
    private var holds = 0
    private var heldWindow: Window? = null
    private var wasAlreadySet = false

    @Synchronized
    fun acquire(window: Window) {
        if (holds == 0) {
            heldWindow = window
            wasAlreadySet =
                window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
            if (!wasAlreadySet) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        holds++
    }

    @Synchronized
    fun release(window: Window) {
        if (holds == 0) return
        holds--
        if (holds == 0) {
            if (!wasAlreadySet) {
                (heldWindow ?: window).clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            heldWindow = null
            wasAlreadySet = false
        }
    }
}
