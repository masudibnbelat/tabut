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
fun LinkedDevicesSheet(onDismiss: () -> Unit, onAdd: () -> Unit) {
    val context = LocalContext.current
    val store = remember { LinkedDevicesStore(context) }
    var devices by remember { mutableStateOf(store.load()) }
    var removing by remember { mutableStateOf<LinkedDevicesStore.Device?>(null) }
    TabutBottomSheet(onDismiss = onDismiss) {
        SheetTitle("Linked devices")
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            item {
                DeviceRow(Icons.Outlined.Smartphone, LinkedDevicesStore.currentLabel(), "Active now", "This device")
            }
            if (devices.isEmpty()) item { Text("No other devices linked. Add a device by scanning its link code on this phone.", Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(devices, key = { it.id }) { device ->
                DeviceRow(Icons.Outlined.Devices, device.name, SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(device.linkedAtMs)), null, onRemove = { removing = device })
            }
            item { Text("This list is stored only on this phone. Linking does not sync chats or sign another device in.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp)) }
        }
        Spacer(Modifier.height(16.dp))
        PillButton("Add new device", onAdd, Modifier.fillMaxWidth())
        TextButton(onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Close") }
    }
    removing?.let { device ->
        TabutBottomSheet(onDismiss = { removing = null }) {
            SheetTitle("Unlink this device?")
            Text("Tabut will forget ${device.name} on this phone. It does not log that device out — linked devices are only listed here, they are not synced.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Surface(
                color = destructiveRed(),
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                modifier = Modifier.fillMaxWidth().clickableScale(0.97f) { store.remove(device.id); devices = store.load(); removing = null },
            ) {
                Text("Unlink", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = TextAlign.Center)
            }
            TextButton(onClick = { removing = null }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
}

@Composable private fun DeviceRow(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, subtitle: String, badge: String?, onRemove: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, fontWeight = FontWeight.W600)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (badge != null) Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        if (onRemove != null) TextButton(onRemove) { Text("Unlink", color = TabutColors.DeleteRed) }
    }
}
