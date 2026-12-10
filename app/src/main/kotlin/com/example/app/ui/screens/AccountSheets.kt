package com.example.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.app.data.local.LinkedDevicesStore
import com.example.app.data.model.ServerDevice
import com.example.app.data.remote.ApiException
import com.example.app.ui.components.TabutToast
import com.example.app.data.remote.ApiClient
import com.example.app.ui.components.PillButton
import com.example.app.ui.components.SheetTitle
import com.example.app.ui.components.TabutBottomSheet
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.theme.destructiveRed
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun normalizedWords(value: String) = value.trim().lowercase().replace(Regex("\\s+"), " ")
private fun validWords(value: String): Boolean {
    val words = normalizedWords(value).split(' ').filter { it.isNotEmpty() }
    return words.size in 1..3 && words.all { it.all(Char::isLetter) }
}

@Composable
fun RecoveryWordsSheet(hasWords: Boolean, api: ApiClient, token: String, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var words by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    TabutBottomSheet(onDismiss = { if (!busy) onDismiss() }) {
        SheetTitle(if (hasWords) "Change recovery words" else "Set recovery words")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Choose 1 to 3 words you will remember. These same words reset your account password and your Black Hole PIN. We never show them back.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(words, { words = it }, label = { Text("Secret words (1-3 words)") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
            OutlinedTextField(confirm, { confirm = it }, label = { Text("Confirm secret words") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
            OutlinedTextField(password, { password = it.filter(Char::isDigit) }, label = { Text("Current password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        Spacer(Modifier.height(16.dp))
        PillButton(if (busy) "Saving…" else "Save recovery words", {
            when {
                !validWords(words) -> error = "Enter 1 to 3 words using letters only."
                normalizedWords(words) != normalizedWords(confirm) -> error = "Recovery words do not match."
                password.isEmpty() -> error = "Enter your current password."
                else -> {
                    busy = true; error = null
                    scope.launch {
                        runCatching { api.setRecoveryWords(token, normalizedWords(words), password) }
                            .onSuccess { onSaved() }.onFailure { error = it.message; busy = false }
                    }
                }
            }
        }, Modifier.fillMaxWidth())
        TextButton(onDismiss, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
    }
}

@Composable
fun DeleteAccountSheet(wordsSet: Boolean?, username: String, api: ApiClient, onSetWords: () -> Unit, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    val context = LocalContext.current
    var words by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    TabutBottomSheet(onDismiss = { if (!busy) onDismiss() }) {
        SheetTitle("Delete account")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("This is permanent and cannot be undone. Your account, stories and group memberships will be deleted from the server, and this phone's chats and local data will be wiped. You will be signed out.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (wordsSet == false) {
                Text("Set your recovery words in Settings first.", color = MaterialTheme.colorScheme.error)
                PillButton("Set recovery words", onSetWords, Modifier.fillMaxWidth())
            } else {
                OutlinedTextField(words, { words = it }, label = { Text("Secret words (1-3 words)") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
                Text("Enter your secret words to delete your account.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        }
        if (wordsSet != false) {
            Spacer(Modifier.height(16.dp))
            Surface(
                color = destructiveRed(),
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                modifier = Modifier.fillMaxWidth().clickableScale(0.97f) {
                    if (!busy) {
                        if (!validWords(words)) { error = "Enter your secret words." } else {
                            busy = true; error = null
                            scope.launch {
                                runCatching { api.deleteAccount(username, normalizedWords(words)) }.onSuccess {
                                    busy = false
                                    (context.applicationContext as? com.example.app.TabutApplication)?.let { it.database.close() }
                                    context.cacheDir.deleteRecursively()
                                    context.getSharedPreferences("tabut_profiles", 0).edit().clear().apply()
                                    context.getSharedPreferences("tabut_linked_devices", 0).edit().clear().apply()
                                    (context as? android.app.Activity)?.finishAndRemoveTask()
                                    onDeleted()
                                }.onFailure { error = it.message; busy = false }
                            }
                        }
                    }
                },
            ) {
                Text(if (busy) "Deleting…" else "Delete my account", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = TextAlign.Center)
            }
        }
        TextButton(onDismiss, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
    }
}

@Composable
fun LinkedDevicesSheet(api: ApiClient, token: String, ownDeviceId: String?, onDismiss: () -> Unit, onAdd: () -> Unit) {
    // The server's device list is the truth (server 1.5.0):
    // this phone, the web, and anything waiting for approval.
    var devices by remember { mutableStateOf<List<ServerDevice>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<ServerDevice?>(null) }
    val scope = rememberCoroutineScope()

    fun refresh() {
        scope.launch {
            runCatching { api.listDevices(token) }
                .onSuccess { devices = it; error = null }
                .onFailure { e ->
                    error = if (e is ApiException && e.statusCode == 404) {
                        "Linked devices need server 1.5.0. Update the server, then try again."
                    } else {
                        "Could not load devices. Check your connection and try again."
                    }
                }
        }
    }
    LaunchedEffect(Unit) { refresh() }

    TabutBottomSheet(onDismiss = onDismiss) {
        SheetTitle("Linked devices")
        val list = devices
        when {
            list == null && error == null -> {
                Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp))
                    Text("Loading devices…", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            error != null -> {
                Text(error.orEmpty(), Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { error = null; refresh() }) { Text("Retry") }
            }
            list != null -> {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    item {
                        DeviceRow(Icons.Outlined.Smartphone, LinkedDevicesStore.currentLabel(), "Active now", "This device")
                    }
                    val others = list.filter { it.deviceId != ownDeviceId }
                    if (others.isEmpty()) item {
                        Text("No other devices linked. Add a device by scanning its link code on this phone.", Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(others, key = { it.deviceId }) { device ->
                        val subtitle = when {
                            !device.approved -> "Waiting for approval"
                            device.lastSeenAt != null -> "Last seen " + SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(device.lastSeenAt * 1000))
                            else -> "Linked"
                        }
                        DeviceRow(
                            icon = if (device.platform == "android") Icons.Outlined.Smartphone else Icons.Outlined.Devices,
                            name = device.name?.takeIf { it.isNotBlank() } ?: "Tabut device",
                            subtitle = subtitle,
                            badge = null,
                            busy = busyId == device.deviceId,
                            onApprove = if (!device.approved) {
                                {
                                    busyId = device.deviceId
                                    scope.launch {
                                        runCatching { api.approveDevice(token, device.deviceId) }
                                            .onSuccess { TabutToast.show("Device linked"); refresh() }
                                            .onFailure { TabutToast.show("Could not link this device. Try again.") }
                                        busyId = null
                                    }
                                }
                            } else null,
                            onRemove = { removing = device },
                        )
                    }
                    item {
                        Text("Linked devices receive your messages end-to-end encrypted, each with its own key. Unlinking stops a device right away.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        PillButton("Add new device", onAdd, Modifier.fillMaxWidth())
        TextButton(onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Close") }
    }
    removing?.let { device ->
        TabutBottomSheet(onDismiss = { if (busyId == null) removing = null }) {
            SheetTitle("Unlink this device?")
            Text("${device.name?.takeIf { it.isNotBlank() } ?: "This device"} will stop receiving your messages right away and will need to be linked again to come back.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Surface(
                color = destructiveRed(),
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                modifier = Modifier.fillMaxWidth().clickableScale(0.97f) {
                    if (busyId == null) {
                        busyId = device.deviceId
                        scope.launch {
                            runCatching { api.deleteDevice(token, device.deviceId) }
                                .onSuccess { TabutToast.show("Device unlinked"); removing = null; refresh() }
                                .onFailure { TabutToast.show("Could not unlink this device. Try again.") }
                            busyId = null
                        }
                    }
                },
            ) {
                Text(if (busyId == device.deviceId) "Unlinking…" else "Unlink", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = TextAlign.Center)
            }
            TextButton(onClick = { removing = null }, enabled = busyId == null, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
}

@Composable private fun DeviceRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    name: String,
    subtitle: String,
    badge: String?,
    busy: Boolean = false,
    onApprove: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, fontWeight = FontWeight.W600)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (badge != null) Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        if (onApprove != null) TextButton(onApprove, enabled = !busy) { Text(if (busy) "Linking…" else "Link") }
        if (onRemove != null) TextButton(onRemove, enabled = !busy) { Text("Unlink", color = TabutColors.DeleteRed) }
    }
}
