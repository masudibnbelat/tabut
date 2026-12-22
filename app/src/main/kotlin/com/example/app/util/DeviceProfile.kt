package com.example.app.util

import android.app.ActivityManager
import android.content.Context

/** Hardware profile helpers. Go-edition and other low-memory
 * phones get lighter call/share pipelines: they cannot
 * encode high-resolution video, run E2EE frame encryption,
 * and render at full rate all at once without stuttering. */
object DeviceProfile {
    @Volatile private var cachedLowEnd: Boolean? = null

    fun isLowEnd(context: Context): Boolean {
        cachedLowEnd?.let { return it }
        val result = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            am.isLowRamDevice || info.totalMem in 1 until 3_500_000_000L
        }.getOrDefault(false)
        cachedLowEnd = result
        return result
    }
}
