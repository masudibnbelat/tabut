package com.example.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.data.local.BlackHoleStore
import com.example.app.data.model.Contact
import com.example.app.data.remote.ApiClient
import com.example.app.data.repository.ChatRepository
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.PinSetupContent
import com.example.app.ui.components.PinUnlockContent
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.app.ui.components.formatChatTime
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlackHoleScreen(repository: ChatRepository, api: ApiClient, username: String, token: String, onBack: () -> Unit, onOpenChat: (Contact) -> Unit, onNavigate: (Int) -> Unit = {}) {
    val context = LocalContext.current
    val store = remember { BlackHoleStore(context) }
    val scope = rememberCoroutineScope()
    var verified by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lockout by remember { mutableIntStateOf(store.lockoutLeftSeconds) }
    var changePin by remember { mutableStateOf(false) }
    var forgot by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val contacts by repository.contacts().collectAsState(initial = emptyList())
    val hidden = contacts.filter { it.hidden }.sortedByDescending { it.lastTime }
    LaunchedEffect(lockout) { if (lockout > 0) { kotlinx.coroutines.delay(1000); lockout = store.lockoutLeftSeconds } }

    if (!verified) {
        val firstTime = !store.isPinSet
        if (firstTime) {
            PinSetupContent(
                title = "Set a Black Hole PIN",
                subtitle = "Numbers only — exactly 4 digits. This PIN only opens Black Hole. It is separate from App lock.",
                icon = Icons.Outlined.Visibility,
                onComplete = { newPin -> if (store.setPin(newPin)) verified = true else error = "Use exactly 4 digits." },
                onCancel = onBack,
            )
        } else {
            PinUnlockContent(
                title = "Black Hole",
                subtitle = "Enter your Black Hole PIN.",
                icon = Icons.Outlined.Visibility,
                error = error,
                lockoutSeconds = lockout,
                onSubmit = { entered ->
                    if (store.verify(entered)) verified = true
                    else {
                        error = "Wrong PIN. ${store.failsLeft} attempts left."
                        lockout = store.lockoutLeftSeconds
                    }
                },
                footer = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TextButton({ forgot = true }) { Text("Forgot PIN?") }
                        TextButton(onBack) { Text("Cancel") }
                    }
                },
            )
        }
    } else {
        Scaffold(
            bottomBar = {
                // The main app navbar, not a Black Hole one: tapping
                // a tab leaves Black Hole for that tab, and coming
                // back asks for the PIN again.
                com.example.app.ui.components.MainBottomNav(selectedTab = -1, onSelect = onNavigate)
            },
            topBar = {
            TopAppBar(title = { Text("Black Hole") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }, actions = {
                IconButton({ changePin = true }) { Icon(Icons.Outlined.Password, "Change Black Hole PIN") }
            })
        }) { padding ->
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(androidx.compose.animation.core.tween(300)) +
                    slideInVertically(androidx.compose.animation.core.tween(300)) { it / 12 },
            ) {
            if (hidden.isEmpty()) Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Hidden chats appear here. Long-press a chat in your inbox and choose Hide chat.", Modifier.padding(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                itemsIndexed(hidden, key = { _, it -> it.chatId }) { index, chat ->
                    var shown by remember(chat.chatId) { mutableStateOf(false) }
                    LaunchedEffect(chat.chatId) {
                        kotlinx.coroutines.delay(index * 45L)
                        shown = true
                    }
                    AnimatedVisibility(
                        visible = shown,
                        enter = fadeIn(androidx.compose.animation.core.tween(260)) +
                            slideInVertically(androidx.compose.animation.core.tween(260)) { it / 3 },
                        modifier = Modifier.animateItem(),
                    ) {
                    Row(Modifier.fillMaxWidth().clickable { onOpenChat(chat) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        AvatarImage(chat.username, chat.name, size = 52.dp, kind = chat.kind)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(chat.name, fontWeight = FontWeight.W600)
                            Text(chat.lastMessage, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (chat.lastTime > 0) Text(formatChatTime(chat.lastTime), style = MaterialTheme.typography.labelSmall)
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, "Options") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Unhide chat") }, onClick = { scope.launch { repository.setHidden(chat.chatId, false) }; menu = false })
                            }
                        }
                    }
                    }
                }
            }
            }
        }
    }
    if (changePin) {
        var oldVerified by remember { mutableStateOf<String?>(null) }
        Dialog(
            onDismissRequest = { changePin = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                AnimatedVisibility(visible = true, enter = slideInVertically { it / 4 } + fadeIn()) {
                val old = oldVerified
                if (old == null) {
                    PinUnlockContent(
                        title = "Enter current PIN",
                        subtitle = "Confirm your current Black Hole PIN first.",
                        icon = Icons.Outlined.Visibility,
                        error = error,
                        lockoutSeconds = lockout,
                        onSubmit = { entered ->
                            if (store.verify(entered)) { oldVerified = entered; error = null }
                            else {
                                error = "Wrong PIN. ${store.failsLeft} attempts left."
                                lockout = store.lockoutLeftSeconds
                            }
                        },
                        footer = {
                            TextButton({ changePin = false }) { Text("Cancel") }
                        },
                    )
                } else {
                    PinSetupContent(
                        title = "Set a new Black Hole PIN",
                        subtitle = "Numbers only — exactly 4 digits. Separate from App lock — this PIN only opens Black Hole.",
                        icon = Icons.Outlined.Visibility,
                        onComplete = { newPin ->
                            if (store.changePin(old, newPin)) {
                                changePin = false
                                error = null
                                message = "Black Hole PIN changed."
                            } else error = "Could not change the PIN."
                        },
                        onCancel = { changePin = false },
                    )
                }
                }
            }
        }
    }
    if (forgot) {
        var words by remember { mutableStateOf("") }; var newPin by remember { mutableStateOf("") }
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { forgot = false }) {
            com.example.app.ui.components.SheetTitle("Forgot Black Hole PIN")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Enter your recovery words, then choose a new PIN.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(words, { words = it }, label = { Text("Recovery words") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
                OutlinedTextField(newPin, { newPin = it.filter(Char::isDigit).take(4) }, singleLine = true, label = { Text("New 4-digit PIN") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(16.dp))
            com.example.app.ui.components.PillButton("Reset PIN", {
                scope.launch {
                    runCatching { api.verifyRecoveryWords(username, words.trim().lowercase().replace(Regex("\\s+"), " ")) }.onSuccess {
                        if (store.setPin(newPin)) { forgot = false; error = null; message = "Black Hole PIN reset." } else error = "New PIN must be exactly 4 digits."
                    }.onFailure { error = it.message }
                }
            }, Modifier.fillMaxWidth())
            TextButton({ forgot = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
    LaunchedEffect(message) { message?.let { com.example.app.ui.components.TabutToast.show(it); message = null } }
}


