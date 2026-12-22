package com.example.app.share

import android.content.Intent

/** Holds the one-use MediaProjection consent until the capture service starts. */
object ScreenShareActivity {
    @Volatile var pendingConsent: Pair<Int, Intent>? = null
}
