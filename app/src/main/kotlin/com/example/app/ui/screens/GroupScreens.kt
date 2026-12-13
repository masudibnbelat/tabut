package com.example.app.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.QrCode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import com.example.app.data.model.Contact
import com.example.app.data.model.GroupDetails
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiConfig
import com.example.app.data.repository.ChatRepository
import com.example.app.ui.components.QrCodes
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.TabutAvatar
import com.example.app.ui.components.formatTime
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.theme.destructiveRed
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.app.ui.components.clickableScale
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.app.ui.components.ChatRoundIconFilled
import com.example.app.ui.components.ProfilePhotoViewer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupCreateContent(
    session: Session,
    repository: ChatRepository,
    initialInvite: String = "",
    onCreated: (Contact) -> Unit,
) {
    val owner by repository.owner.collectAsState()
    val contacts by remember(owner) { repository.contacts() }.collectAsState(initial = emptyList())
    var name by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    val selected = remember { mutableStateOf(setOf<String>()) }
    var creating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var joining by remember { mutableStateOf(initialInvite.isNotBlank()) }
    var invite by remember { mutableStateOf(initialInvite) }
    val scope = rememberCoroutineScope()
    val friends = contacts.filter {
        it.kind == "chat" && it.username.isNotBlank() && !it.username.equals(owner, true) && !it.hidden
    }.sortedBy { it.name.lowercase() }
    val shown = friends.filter {
        search.isBlank() || it.name.contains(search, true) || it.username.contains(search, true)
    }

    fun create() {
        val clean = name.trim()
        if (clean.isEmpty()) { error = "Give the group a name."; return }
        creating = true
        error = null
        scope.launch {
            runCatching { repository.createGroup(clean, selected.value.toList()) }
                .onSuccess { onCreated(it) }
                .onFailure { error = it.message ?: "Could not create the group." }
            creating = false
        }
    }

    Column(Modifier.fillMaxWidth()) {
        com.example.app.ui.components.SheetTitle(if (joining) "Join a group" else "New group")
            if (joining) {
                Text("Paste a group invite code or link.", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = invite,
                    onValueChange = { invite = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                    label = { Text("Invite") },
                    singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant),
)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp)) }
                Button(
                    onClick = {
                        val code = QrCodes.parseGroupInvite(invite) ?: invite.trim()
                        if (code.isBlank()) { error = "Enter a group invite."; return@Button }
                        creating = true
                        error = null
                        scope.launch {
                            runCatching { repository.joinGroup(code) }
                                .onSuccess { onCreated(it) }
                                .onFailure { error = it.message ?: "Could not join the group." }
                            creating = false
                        }
                    },
                    enabled = !creating,
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                    shape = CircleShape,
                ) { if (creating) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Join group") }
                TextButton(onClick = { joining = false; error = null }, modifier = Modifier.padding(top = 8.dp)) { Text("Create a new group instead") }
            } else {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Group name") },
                    singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant),
)
                Text("Members", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
                OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Search contacts") }, singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
                if (friends.isEmpty()) {
                    Text("Add contacts from New chat first, then create your group.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 18.dp))
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp).fillMaxWidth().padding(top = 8.dp)) {
                        items(shown, key = { it.username }) { contact ->
                            val checked = contact.username in selected.value
                            Surface(
                                color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).clickable {
                                    selected.value = if (checked) selected.value - contact.username else selected.value + contact.username
                                },
                            ) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    AvatarImage(contact.username, contact.name, size = 38.dp)
                                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                        Text(contact.name)
                                        Text("@${contact.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (checked) Icon(Icons.Outlined.Check, null, tint = TabutColors.Blue)
                                }
                            }
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
                Button(onClick = ::create, enabled = !creating, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = CircleShape) {
                    if (creating) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(if (selected.value.isEmpty()) "Create group" else "Create group (${selected.value.size + 1})")
                }
                TextButton(onClick = { joining = true; error = null }, modifier = Modifier.fillMaxWidth()) { Text("Join with an invite") }
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupInfoScreen(
    contact: Contact,
    session: Session,
    repository: ChatRepository,
    onBack: () -> Unit,
    onLeft: () -> Unit,
    onCall: (Boolean) -> Unit = {},
    onOpenMedia: (String, Int) -> Unit = { _, _ -> },
    onJumpToMessage: (String) -> Unit = {},
) {
    val owner by repository.owner.collectAsState()
    val current by remember(owner, contact.chatId) { repository.contacts() }.collectAsState(initial = listOf(contact))
    val shown = current.firstOrNull { it.chatId == contact.chatId } ?: contact
    val groupId = shown.chatId.removePrefix("group-")
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf(GroupDetails()) }
    var rename by remember { mutableStateOf<String?>(null) }
    var addMember by remember { mutableStateOf<String?>(null) }
    var inviteCode by remember { mutableStateOf<String?>(null) }
    var showInvite by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var pinnedOpen by remember { mutableStateOf(false) }
    var photoOptionsOpen by remember { mutableStateOf(false) }
    var photoOpen by remember { mutableStateOf(false) }
    var timerOpen by remember { mutableStateOf(false) }
    val disappearing by repository.disappearing.collectAsState()
    val screenProtect by repository.screenProtect.collectAsState()
    val protectOn = shown.chatId in screenProtect
    var nicknameFor by remember { mutableStateOf<String?>(null) }
    var removeFor by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(groupId) {
        runCatching { details = repository.groupDetails(groupId) }
            .onFailure { repository.refreshGroup(groupId) }
        runCatching { repository.groupInviteCode(groupId) }.onSuccess { inviteCode = it }
    }
    val pinned = remember(shown.chatId, pinnedOpen) { repository.pinned(shown.chatId) }

    fun action(block: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            runCatching { block() }.onFailure { error = it.message ?: "Could not update the group." }
            busy = false
        }
    }

    // Group photo goes through the in-app Photo manager, same as
    // chat and story: gallery grid, then the editor
    // (crop/markup/rotate), then the edited picture uploads.
    var photoManagerOpen by remember { mutableStateOf(false) }
    var editorUri by remember { mutableStateOf<android.net.Uri?>(null) }

    fun uploadEditedPhoto(jpeg: ByteArray) {
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                val bmp = runCatching { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) }.getOrNull()
                if (bmp == null) {
                    jpeg
                } else {
                    val scale = minOf(1f, 512f / maxOf(bmp.width, bmp.height))
                    val scaled = Bitmap.createScaledBitmap(
                        bmp,
                        (bmp.width * scale).toInt().coerceAtLeast(1),
                        (bmp.height * scale).toInt().coerceAtLeast(1),
                        true,
                    )
                    ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
                }
            }
            action { details = repository.uploadGroupPhoto(groupId, bytes) }
        }
    }

    Scaffold(topBar = {
        // Compact custom header: the stock TopAppBar's fixed
        // height left a tall blank strip above the title.
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding().height(52.dp).padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.size(22.dp)) }
            Text("Group info", fontSize = 20.sp, fontWeight = FontWeight.W700, modifier = Modifier.weight(1f).padding(start = 4.dp))
            IconButton(onClick = { showInvite = true }, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.QrCode, "Group invite QR", Modifier.size(23.dp)) }
        }
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).navigationBarsPadding(),
        ) {
            if (busy) LinearProgressIndicatorCompat()
            Spacer(Modifier.height(10.dp))
            Box(Modifier.align(Alignment.CenterHorizontally)) {
                AvatarImage(
                    shown.username,
                    shown.name,
                    modifier = Modifier.clickableScale(0.97f) { photoOpen = true },
                    size = 160.dp,
                    kind = "group",
                    photoVersion = details.photoVersion,
                )
                Box(
                    Modifier.align(Alignment.BottomEnd).size(44.dp).clip(CircleShape)
                        .background(TabutColors.Blue).clickableScale(0.92f) { photoOptionsOpen = true },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.PhotoCamera, "Change group photo", tint = Color.White, modifier = Modifier.size(22.dp)) }
            }
            Text(
                shown.name,
                fontSize = 28.sp,
                fontWeight = FontWeight.W700,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            Text(
                if (shown.members.size == 1) "1 member" else "${shown.members.size} members",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                GroupActionCircle(ChatRoundIconFilled, "Message", primary = true) { onBack() }
                GroupActionCircle(Icons.Filled.Call, "Audio call") { onCall(false) }
                GroupActionCircle(Icons.Filled.Videocam, "Video call") { onCall(true) }
                GroupActionCircle(
                    if (shown.muted) Icons.Filled.NotificationsOff else Icons.Filled.Notifications,
                    if (shown.muted) "Unmute group" else "Mute group",
                ) { action { repository.setMuted(shown.chatId, !shown.muted) } }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp)) }
            Spacer(Modifier.height(18.dp))
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    GroupInfoRow(
                        Icons.Filled.PushPin,
                        "Pinned messages",
                        if (pinned.isEmpty()) "No pinned messages" else if (pinned.size == 1) "1 pinned message" else "${pinned.size} pinned messages",
                        chevron = true,
                    ) { pinnedOpen = true }
                    GroupInfoRow(Icons.Filled.Edit, "Change group name") { rename = shown.name }
                    GroupInfoRow(Icons.Filled.PersonAdd, "Add member") { addMember = "" }
                    GroupInfoRow(
                        Icons.Filled.Timer,
                        "Delete message",
                        if ((disappearing[shown.chatId] ?: 0) > 0) "Auto-delete on" else "Off",
                        chevron = true,
                        timerSeconds = disappearing[shown.chatId] ?: 0,
                    ) { timerOpen = true }
                    // Screen protect holds for every member:
                    // one switch here blocks screenshots, screen
                    // recording and photo/video saving in this
                    // group on all phones.
                    GroupInfoSwitchRow(
                        Icons.Filled.Shield,
                        "Screen protect",
                        if (protectOn) "On — screenshots & saving blocked" else "Off",
                        checked = protectOn,
                    ) { on ->
                        action {
                            repository.setGroupScreenProtect(groupId, on)
                            com.example.app.ui.components.TabutToast.show(
                                if (on) "Screen protect on" else "Screen protect off",
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                GroupInfoRow(Icons.Filled.Folder, "Media and Files", "Photos, videos, documents & links", chevron = true) {
                    onOpenMedia(shown.chatId, 0)
                }
            }
            Text(
                "Members (${shown.members.size})",
                fontSize = 17.sp,
                fontWeight = FontWeight.W700,
                modifier = Modifier.padding(top = 20.dp, bottom = 10.dp),
            )
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    val ordered = shown.members.sortedWith(
                        compareByDescending<String> { it.equals(details.creator, true) }.thenBy { it.lowercase() },
                    )
                    ordered.forEach { member ->
                        val isSelf = member.equals(session.username, true)
                        val nickname = details.nicknames[member.lowercase()]
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AvatarImage(member, member, size = 52.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(nickname ?: "@$member", fontSize = 16.sp, fontWeight = FontWeight.W600)
                                when {
                                    isSelf -> Text("You", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                    nickname != null -> Text("@$member", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                }
                            }
                            if (details.creator.isNotBlank()) {
                                val admin = member.equals(details.creator, true)
                                Surface(
                                    color = if (admin) TabutColors.Blue else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(50),
                                ) {
                                    Text(
                                        if (admin) "Admin" else "Member",
                                        color = if (admin) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.W700,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                            }
                            if (isSelf) {
                                IconButton(onClick = { nicknameFor = member }) {
                                    Icon(Icons.Filled.Edit, "Set your nickname", tint = TabutColors.Blue, modifier = Modifier.size(20.dp))
                                }
                            } else {
                                Box {
                                    IconButton(onClick = { menuFor = member }) {
                                        Icon(Icons.Filled.MoreVert, "Member options", tint = TabutColors.Blue)
                                    }
                                    DropdownMenu(expanded = menuFor == member, onDismissRequest = { menuFor = null }) {
                                        DropdownMenuItem(
                                            text = { Text("Set nickname") },
                                            onClick = { menuFor = null; nicknameFor = member },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Remove from group", color = TabutColors.DeleteRed) },
                                            onClick = { menuFor = null; removeFor = member },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Surface(
                color = destructiveRed(),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().clickableScale(0.98f) { confirmLeave = true },
            ) {
                Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Leave group", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.W700)
                }
            }
            Text(
                "Name, photo, members and nicknames sync to all members.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 24.dp),
            )
        }
    }

    rename?.let { value ->
        var draft by remember { mutableStateOf(value) }
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { rename = null }) {
            com.example.app.ui.components.SheetTitle("Rename group")
            OutlinedTextField(draft, { draft = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
            Spacer(Modifier.height(16.dp))
            com.example.app.ui.components.PillButton("Save", {
                val text = draft.trim(); rename = null; if (text.isNotEmpty()) action { repository.renameGroup(groupId, text) }
            }, Modifier.fillMaxWidth())
            TextButton(onClick = { rename = null }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
    addMember?.let {
        var draft by remember { mutableStateOf("") }
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { addMember = null }) {
            com.example.app.ui.components.SheetTitle("Add member")
            OutlinedTextField(draft, { draft = it }, label = { Text("Search buddies or type a username") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
            // Friend list: buddies can be added with one tap;
            // the field above also searches this list, and Add
            // still works for a username that is not a buddy.
            val query = draft.trim().removePrefix("@").lowercase()
            val memberNames = shown.members.map { it.lowercase() }.toSet()
            val buddies = current.filter { it.kind == "chat" && it.username.isNotBlank() && it.username.lowercase() != owner.lowercase() }
            val shownBuddies = buddies.filter {
                query.isBlank() || it.name.lowercase().contains(query) || it.username.lowercase().contains(query)
            }
            Spacer(Modifier.height(14.dp))
            Text("Your buddies", fontSize = 15.sp, fontWeight = FontWeight.W700)
            Spacer(Modifier.height(6.dp))
            when {
                buddies.isEmpty() -> Text(
                    "No buddies yet — type a username above and tap Add.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                )
                shownBuddies.isEmpty() -> Text(
                    "No buddy matches — tap Add to add @${draft.trim().removePrefix("@")} by username.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                )
                else -> Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    shownBuddies.forEach { buddy ->
                        val inGroup = buddy.username.lowercase() in memberNames
                        Row(
                            Modifier.fillMaxWidth()
                                .then(if (inGroup) Modifier else Modifier.clickableScale(0.98f) {
                                    addMember = null
                                    action { repository.addGroupMember(groupId, buddy.username) }
                                })
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AvatarImage(buddy.username, buddy.name, size = 46.dp, kind = buddy.kind)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(buddy.name, fontSize = 16.sp, fontWeight = FontWeight.W600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("@${buddy.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (inGroup) {
                                Text("In group", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.W600)
                            } else {
                                Box(
                                    Modifier.size(38.dp).clip(CircleShape).background(TabutColors.Blue),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.PersonAdd, "Add ${buddy.name}", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            com.example.app.ui.components.PillButton("Add", {
                val text = draft.trim().removePrefix("@"); addMember = null; if (text.isNotEmpty()) action { repository.addGroupMember(groupId, text) }
            }, Modifier.fillMaxWidth())
            TextButton(onClick = { addMember = null }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
    if (timerOpen) {
        com.example.app.ui.components.DisappearingTimerSheet(
            currentSeconds = disappearing[shown.chatId] ?: 0,
            onDismiss = { timerOpen = false },
        ) { picked ->
            timerOpen = false
            action { repository.setGroupDisappearing(groupId, picked) }
        }
    }
    nicknameFor?.let { member ->
        var draft by remember(member) { mutableStateOf(details.nicknames[member.lowercase()] ?: "") }
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { nicknameFor = null }) {
            com.example.app.ui.components.SheetTitle("Nickname for @$member")
            OutlinedTextField(draft, { draft = it }, label = { Text("Nickname") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
            Text(
                "Leave empty to remove the nickname. Everyone in the group sees it.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(16.dp))
            com.example.app.ui.components.PillButton("Save", {
                nicknameFor = null
                action { details = repository.setGroupNickname(groupId, member, draft) }
            }, Modifier.fillMaxWidth())
            TextButton(onClick = { nicknameFor = null }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
    removeFor?.let { member ->
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { removeFor = null }) {
            com.example.app.ui.components.SheetTitle("Remove @$member?")
            Text("They will stop receiving new messages from this group.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Surface(
                color = destructiveRed(),
                shape = RoundedCornerShape(com.example.app.ui.theme.AppDimens.RadiusPill),
                modifier = Modifier.fillMaxWidth().clickableScale(0.97f) {
                    removeFor = null
                    action {
                        repository.removeGroupMember(groupId, member)
                        details = repository.groupDetails(groupId)
                    }
                },
            ) {
                Text("Remove", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = TextAlign.Center)
            }
            TextButton(onClick = { removeFor = null }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
    if (pinnedOpen) {
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { pinnedOpen = false }) {
            com.example.app.ui.components.SheetTitle("Pinned messages")
            if (pinned.isEmpty()) {
                Text("No pinned messages in this group yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    pinned.forEach { message ->
                        Row(
                            Modifier.fillMaxWidth().clickableScale(0.99f) {
                                pinnedOpen = false
                                onJumpToMessage(message.id)
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.PushPin, null, tint = TabutColors.Blue, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(message.text.ifBlank { message.preview }, maxLines = 2)
                                Text(formatTime(message.timestamp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            TextButton(onClick = { pinnedOpen = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Close") }
        }
    }
    if (photoOpen) {
        ProfilePhotoViewer(shown.username, shown.name, "group") { photoOpen = false }
    }
    if (photoOptionsOpen) {
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { photoOptionsOpen = false }) {
            com.example.app.ui.components.SheetTitle("Group photo")
            GroupInfoRow(Icons.Outlined.Image, "Choose from gallery") {
                photoOptionsOpen = false
                photoManagerOpen = true
            }
            if (details.hasPhoto) {
                GroupInfoRow(Icons.Outlined.Close, "Remove group photo") {
                    photoOptionsOpen = false
                    action { details = repository.deleteGroupPhoto(groupId) }
                }
            }
            TextButton(onClick = { photoOptionsOpen = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
    if (photoManagerOpen) {
        PhotoManagerScreen(
            topInset = true,
            onBack = { photoManagerOpen = false },
            onPick = { uri -> photoManagerOpen = false; editorUri = uri },
        )
    }
    editorUri?.let { uri ->
        PhotoEditorScreen(
            uri = uri,
            onBack = { editorUri = null },
            onSend = { bytes, _ -> editorUri = null; uploadEditedPhoto(bytes) },
            confirmLabel = "Set group photo",
            squareCrop = true,
            topInset = true,
        )
    }
    if (showInvite) {
        val code = inviteCode
        if (code == null) {
            com.example.app.ui.components.TabutBottomSheet(onDismiss = { showInvite = false }) {
                com.example.app.ui.components.SheetTitle("Invite to ${shown.name}")
                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        } else {
            com.example.app.ui.components.QrModal(
                title = "Invite to ${shown.name}",
                qrContent = "tabut://group-invite/$code",
                label = "Scan to join this group",
                copyText = "${ApiConfig.BASE_URL}/invite-group/$code",
                onDismiss = { showInvite = false },
            )
        }
    }
    if (confirmLeave) {
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { confirmLeave = false }) {
            com.example.app.ui.components.SheetTitle("Leave ${shown.name}?")
            Text("You will stop receiving new messages from this group.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Surface(
                color = destructiveRed(),
                shape = RoundedCornerShape(com.example.app.ui.theme.AppDimens.RadiusPill),
                modifier = Modifier.fillMaxWidth().clickableScale(0.97f) { confirmLeave = false; action { repository.leaveGroup(groupId); onLeft() } },
            ) {
                Text("Leave", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = TextAlign.Center)
            }
            TextButton(onClick = { confirmLeave = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
}

@Composable
private fun GroupActionCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(64.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (primary) TabutColors.Blue else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickableScale(0.92f) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (primary) Color.White else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun GroupInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String? = null,
    chevron: Boolean = false,
    timerSeconds: Int = 0,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickableScale(0.99f) { onClick() }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = TabutColors.Blue, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp)
            subtitle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp) }
        }
        // Active auto-delete timer: small pill with the time.
        if (timerSeconds > 0) {
            com.example.app.ui.components.DisappearingTimerPill(seconds = timerSeconds)
            Spacer(Modifier.width(4.dp))
        }
        if (chevron) Icon(Icons.Filled.KeyboardArrowRight, null, tint = TabutColors.Blue, modifier = Modifier.size(24.dp))
    }
}

/** A group-info row with a switch on the right; tapping the
 * row toggles it too. */
@Composable
private fun GroupInfoSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickableScale(0.99f) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = TabutColors.Blue, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }
        com.example.app.ui.components.TabutSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LinearProgressIndicatorCompat() {
    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
}
