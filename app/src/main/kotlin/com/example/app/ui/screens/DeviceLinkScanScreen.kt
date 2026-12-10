package com.example.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.app.data.local.LinkedDevicesStore
import com.example.app.data.remote.ApiClient
import com.example.app.data.remote.ApiException
import com.example.app.ui.components.PillButton
import com.example.app.ui.components.SheetTitle
import com.example.app.ui.components.TabutBottomSheet
import com.example.app.ui.components.TabutToast
import kotlinx.coroutines.launch

/**
 * Links a second device (Tabut Web): scanning its QR code
 * shows a confirm sheet, and tapping Link approves the
 * device on the server — only then does it become a real
 * device that receives messages. The QR code itself is the
 * device id (server 1.5.0).
 */
@Composable
fun DeviceLinkScanScreen(api: ApiClient, token: String, onBack: () -> Unit, onLinked: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scannedCode by remember { mutableStateOf<String?>(null) }
    var scannedName by remember { mutableStateOf<String?>(null) }
    var scannedLinkCode by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    QrScanScreen(
        onBack = onBack,
        title = "Scan device code",
        invalidMessage = "This is not a device link code. Try again.",
        accept = { raw ->
            val parsed = LinkedDevicesStore.parse(raw) ?: return@QrScanScreen false
            if (scannedCode == null) {
                scannedCode = parsed.deviceId
                scannedName = parsed.name
                scannedLinkCode = parsed.linkCode
            }
            true
        },
        onResult = { },
    )

    val code = scannedCode
    if (code != null) {
        TabutBottomSheet(onDismiss = { if (!busy) onBack() }) {
            SheetTitle("Link this device?")
            Column {
                Text(
                    scannedName?.takeIf { it.isNotBlank() } ?: "Tabut Web",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "It will receive your messages end-to-end encrypted, with its own key. Only link devices you own.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(18.dp))
            PillButton(if (busy) "Linking…" else "Link device", {
                if (!busy) {
                    busy = true
                    error = null
                    scope.launch {
                        runCatching {
                            val linkCode = scannedLinkCode
                            if (linkCode != null) api.approveLink(token, linkCode, code)
                            else api.approveDevice(token, code)
                        }
                            .onSuccess {
                                LinkedDevicesStore(context).add(code, scannedName)
                                TabutToast.show("Device linked")
                                onLinked()
                            }
                            .onFailure { e ->
                                busy = false
                                error = if (e is ApiException && e.statusCode == 410) {
                                    "This code expired. Scan the fresh code on Tabut Web."
                                } else if (e is ApiException && e.statusCode == 404) {
                                    "This device is not waiting to link. Open Tabut Web and scan its code again."
                                } else {
                                    "Could not link this device. Check your connection and try again."
                                }
                            }
                    }
                }
            }, Modifier.fillMaxWidth())
            TextButton(onBack, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
}
