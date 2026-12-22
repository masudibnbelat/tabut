package com.example.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PermMedia
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.data.local.ChatLocalStore
import com.example.app.data.model.Contact
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.repository.ChatRepository
import com.example.app.ui.components.ActionCircleButton
import com.example.app.ui.components.clickableScale
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.BlueSectionLabel
import com.example.app.ui.components.IconTile
import com.example.app.ui.components.QrCodes
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.theme.destructiveRed
import kotlinx.coroutines.launch
import com.example.app.ui.components.ChatRoundIcon
import com.example.app.ui.components.ProfilePhotoViewer
import com.example.app.ui.components.TabutSwitch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    initialContact: Contact,
    session: Session,
    repository: ChatRepository,
    api: ApiClient,
    onBack: () -> Unit,
    onOpenChat: (Contact) -> Unit,
    onOpenPinned: (Contact, String) -> Unit,
    onOpenMedia: (String, Int) -> Unit,
    onCall: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val local = remember { ChatLocalStore(context) }
    val owner by repository.owner.collectAsState()
    val contacts by remember(owner) { repository.contacts() }.collectAsState(initial = listOf(initialContact))
    val contact = contacts.firstOrNull { it.chatId == initialContact.chatId } ?: initialContact
    val disappearing by repository.disappearing.collectAsState()
    val screenProtect by repository.screenProtect.collectAsState()
    val protectOn = contact.chatId in screenProtect
    var nickname by remember(contact.chatId) { mutableStateOf(local.nickname(contact.chatId) ?: contact.name) }
    var editNickname by remember { mutableStateOf(false) }
    var qrOpen by remember { mutableStateOf(false) }
    var photoOpen by remember { mutableStateOf(false) }
    var removeOpen by remember { mutableStateOf(false) }
    var pinsOpen by remember { mutableStateOf(false) }
    var timerOpen by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var serverName by remember(contact.username) { mutableStateOf(contact.name) }
    LaunchedEffect(contact.username) {
        runCatching { api.profile(session.token, contact.username) }.getOrNull()?.displayName?.takeIf { it.isNotBlank() }?.let { serverName = it }
    }
    val displayedName = nickname.ifBlank { serverName.ifBlank { contact.username } }
    val isFriend = contact.kind == "chat"
    val requestSent = contact.kind == "outgoing"
    val seconds = disappearing[contact.chatId] ?: 0
    val timerLabel = com.example.app.ui.components.disappearingLabel(seconds)
    val pins = remember(pinsOpen) { repository.pinned(contact.chatId) }

    Scaffold(topBar = {
        // Compact custom header: the stock TopAppBar's fixed
        // height left a tall blank strip above the title.
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding().height(52.dp).padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onBack, Modifier.size(40.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", Modifier.size(22.dp)) }
            Text("Profile", fontSize = 20.sp, fontWeight = FontWeight.W700, modifier = Modifier.weight(1f).padding(start = 4.dp))
            IconButton({ qrOpen = true }, Modifier.size(40.dp)) { Icon(Icons.Outlined.QrCode, "QR code", Modifier.size(23.dp)) }
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AvatarImage(
                        contact.username,
                        displayedName,
                        modifier = Modifier.clickableScale(0.97f) { photoOpen = true },
                        size = com.example.app.ui.theme.AppDimens.AvatarProfile,
                        kind = contact.kind,
                    )
                    Text(displayedName, fontSize = 22.sp, fontWeight = FontWeight.W800, modifier = Modifier.padding(top = 16.dp))
                    // A set auto-delete timer shows as a small pill
                    // right under the name; tapping it opens the
                    // timer picker.
                    if (seconds > 0) {
                        com.example.app.ui.components.DisappearingTimerPill(
                            seconds = seconds,
                            label = "Auto-delete · $timerLabel",
                            modifier = Modifier.padding(top = 10.dp),
                        ) { timerOpen = true }
                    }
                    // Idea (the note chat) is not a user: no
                    // calls, no mute, no buddy button — just
                    // the way into the notes.
                    val isNote = contact.kind == "note"
                    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        ProfileAction(ChatRoundIcon, "Message") { onOpenChat(contact.copy(name = displayedName)) }
                        if (!isNote) {
                            ProfileAction(Icons.Outlined.Phone, "Audio") { onCall(false) }
                            ProfileAction(Icons.Outlined.Videocam, "Video") { onCall(true) }
                            val muted = contact.muted
                            ProfileAction(if (muted) Icons.Outlined.NotificationsOff else Icons.Outlined.Notifications, "Mute") {
                                scope.launch { repository.setMuted(contact.chatId, !muted) }
                            }
                        }
                    }
                    if (!isNote) Button(
                        onClick = {
                            when {
                                isFriend -> removeOpen = true
                                requestSent -> Unit
                                contact.kind == "request" -> scope.launch { repository.acceptRequest(contact.username); message = "Buddy added." }
                                else -> scope.launch { repository.sendBuddyRequest(contact.username); message = "Buddy request sent." }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(52.dp),
                        colors = if (isFriend || requestSent) {
                            ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface)
                        } else {
                            ButtonDefaults.buttonColors(containerColor = TabutColors.Blue, contentColor = Color.White)
                        },
                        shape = RoundedCornerShape(26.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                    ) {
                        Icon(
                            when {
                                isFriend || requestSent -> Icons.Outlined.Check
                                else -> Icons.Outlined.PersonAdd
                            },
                            null,
                            Modifier.size(19.dp),
                        )
                        Text(
                            when {
                                isFriend -> " Buddy"
                                requestSent -> " Request sent"
                                contact.kind == "request" -> " Accept Buddy"
                                else -> " Add Buddy"
                            },
                            fontWeight = FontWeight.W700,
                            fontSize = 16.sp,
                        )
                    }
                }
            }
            item { BlueSectionLabel("Chat") }
            item { ProfileRow(Icons.Outlined.Edit, "Nick Name", nickname, chevron = false) { editNickname = true } }
            item {
                ProfileRow(
                    Icons.Outlined.Timer,
                    "Delete message",
                    if (seconds > 0) "Auto-delete on" else "Off",
                    chevron = false,
                    timerSeconds = seconds,
                ) { timerOpen = true }
            }
            item {
                // Screen protect holds on both phones: turning
                // it on here blocks screenshots, screen
                // recording and photo/video saving in this chat
                // for both sides.
                ProfileSwitchRow(
                    Icons.Outlined.Shield,
                    "Screen protect",
                    if (protectOn) "On — screenshots & saving blocked" else "Off",
                    checked = protectOn,
                ) { on ->
                    scope.launch {
                        repository.setScreenProtect(contact.chatId, on, contact.username)
                        message = if (on) "Screen protect on" else "Screen protect off"
                    }
                }
            }
            item { ProfileRow(Icons.Outlined.PushPin, "Pinned messages", if (pins.isEmpty()) "No pinned messages" else "${pins.size} pinned", chevron = true) { pinsOpen = true } }
            item {
                Surface(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).clickable { onOpenMedia(contact.chatId, 0) },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Outlined.PermMedia)
                        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                            Text("Media and Files", fontSize = 16.sp, fontWeight = FontWeight.W600)
                            Text("Photos, videos, documents & links", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (photoOpen) {
        ProfilePhotoViewer(contact.username, displayedName, contact.kind) { photoOpen = false }
    }
    if (qrOpen) {
        com.example.app.ui.components.QrModal(
            title = contact.name,
            qrContent = QrCodes.inviteLink(contact.username),
            label = "@${contact.username}",
            copyText = QrCodes.inviteLink(contact.username),
            onDismiss = { qrOpen = false },
        )
    }

    if (editNickname) EditTextDialog("Nick Name", "Nickname", nickname, onDismiss = { editNickname = false }, onSave = { name ->
        scope.launch { repository.setNickname(contact.chatId, name); nickname = name.ifBlank { serverName }; editNickname = false }
    })
    if (removeOpen) {
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { removeOpen = false }) {
            com.example.app.ui.components.SheetTitle("Remove Buddy?")
            Text("@${contact.username} will no longer be in your Buddy List.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Surface(
                color = destructiveRed(),
                shape = RoundedCornerShape(com.example.app.ui.theme.AppDimens.RadiusPill),
                modifier = Modifier.fillMaxWidth().clickableScale(0.97f) {
                    scope.launch { repository.removeBuddy(contact.chatId); removeOpen = false; message = "Buddy removed." }
                },
            ) {
                Text("Remove Buddy", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = TextAlign.Center)
            }
            TextButton(onClick = { removeOpen = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
    if (pinsOpen) {
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { pinsOpen = false }) {
            com.example.app.ui.components.SheetTitle("Pinned messages")
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                if (pins.isEmpty()) item { Text("No pinned messages", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(pins.size) { i -> val pinned = pins[i]
                    Row(Modifier.fillMaxWidth().clickable { pinsOpen = false; onOpenPinned(contact.copy(name = displayedName), pinned.id) }.padding(vertical = 10.dp)) {
                        Icon(Icons.Outlined.PushPin, null, Modifier.size(18.dp), tint = TabutColors.Blue)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(if (pinned.mine) "You" else displayedName, fontSize = 12.sp, fontWeight = FontWeight.W700, color = TabutColors.Blue)
                            Text(pinned.text.ifBlank { pinned.preview }, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            com.example.app.ui.components.PillButton("Close", { pinsOpen = false }, Modifier.fillMaxWidth())
        }
    }
    if (timerOpen) {
        com.example.app.ui.components.DisappearingTimerSheet(
            currentSeconds = seconds,
            onDismiss = { timerOpen = false },
        ) { picked ->
            timerOpen = false
            scope.launch {
                repository.setDisappearing(contact.chatId, picked, contact.username)
                message = if (picked > 0) {
                    "Messages will disappear after ${com.example.app.ui.components.disappearingLabel(picked)}"
                } else {
                    "Disappearing messages turned off"
                }
            }
        }
    }
    LaunchedEffect(message) { message?.let { com.example.app.ui.components.TabutToast.show(it); message = null } }
}

@Composable private fun ProfileAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    ActionCircleButton(icon = icon, label = label, onClick = onClick, modifier = Modifier.width(76.dp))
}

@Composable private fun ProfileRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    chevron: Boolean,
    timerSeconds: Int = 0,
    onClick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickableScale(0.98f, onClick).padding(horizontal = 18.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = TabutColors.Blue, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.W600)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Active auto-delete timer: small pill with the time.
        if (timerSeconds > 0) {
            com.example.app.ui.components.DisappearingTimerPill(seconds = timerSeconds)
        }
        if (chevron) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A profile row with a switch on the right; tapping the row
 * toggles it too, so the whole row is the touch target. */
@Composable private fun ProfileSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickableScale(0.98f) { onCheckedChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = TabutColors.Blue, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.W600)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TabutSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
