package com.example.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After a reboot the connection service is gone; restart it so
 * messages and calls arrive without opening the app first.
 * The service itself checks for a signed-in session. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED ||
            intent?.action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            ConnectionService.start(context.applicationContext)
        }
    }
}
