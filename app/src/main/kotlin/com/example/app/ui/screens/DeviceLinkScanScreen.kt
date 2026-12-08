package com.example.app.ui.screens

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.app.data.local.LinkedDevicesStore

@androidx.compose.runtime.Composable
fun DeviceLinkScanScreen(onBack: () -> Unit, onLinked: () -> Unit) {
    val context = LocalContext.current
    val store = remember { LinkedDevicesStore(context) }
    var saved = remember { false }
    QrScanScreen(
        onBack = onBack,
        title = "Scan device code",
        invalidMessage = "This is not a device link code. Try again.",
        accept = { raw ->
            val parsed = LinkedDevicesStore.parse(raw) ?: return@QrScanScreen false
            if (saved) return@QrScanScreen true
            if (!store.add(parsed.first, parsed.second)) {
                // Duplicate codes are also consumed; the user can scan again after returning.
                saved = true
                return@QrScanScreen true
            }
            saved = true
            true
        },
        onResult = { onLinked() },
    )
}
