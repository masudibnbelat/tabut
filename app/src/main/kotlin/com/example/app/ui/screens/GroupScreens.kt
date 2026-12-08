package com.example.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import com.example.app.data.model.Contact
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiConfig
import com.example.app.data.repository.ChatRepository
import com.example.app.ui.components.QrCodes
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.TabutAvatar
import com.example.app.ui.theme.TabutColors
import kotlinx.coroutines.launch
import com.example.app.ui.components.clickableScale
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape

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
                )
                Text("Members", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
                OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Search contacts") }, singleLine = true)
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
) {
    val owner by repository.owner.collectAsState()
    val current by remember(owner, contact.chatId) { repository.contacts() }.collectAsState(initial = listOf(contact))
    val shown = current.firstOrNull { it.chatId == contact.chatId } ?: contact
    val groupId = shown.chatId.removePrefix("group-")
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var rename by remember { mutableStateOf<String?>(null) }
    var addMember by remember { mutableStateOf<String?>(null) }
    var inviteCode by remember { mutableStateOf<String?>(null) }
    var showInvite by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(groupId) {
        repository.refreshGroup(groupId)
        runCatching { repository.groupInviteCode(groupId) }.onSuccess { inviteCode = it }
    }

    fun action(block: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            runCatching { block() }.onFailure { error = it.message ?: "Could not update the group." }
            busy = false
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Group info") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            if (busy) LinearProgressIndicatorCompat()
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) { TabutAvatar(shown.name, size = 72.dp) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                Text(shown.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable { rename = shown.name })
                IconButton(onClick = { rename = shown.name }) { Icon(Icons.Outlined.Edit, "Rename group") }
            }
            Text("${shown.members.size} members", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).let { it })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { addMember = "" }) { Icon(Icons.Outlined.Add, null); Text("Add") }
                TextButton(onClick = { showInvite = true }) { Icon(Icons.Outlined.Settings, null); Text("Invite") }
                TextButton(onClick = {
                    val code = inviteCode ?: return@TextButton
                    val link = "${ApiConfig.BASE_URL}/invite-group/$code"
                    val intent = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "Join my Tabut group: $link") }
                    context.startActivity(Intent.createChooser(intent, "Invite to group"))
                }) { Icon(Icons.Outlined.Share, null); Text("Share") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 6.dp)) }
            LazyColumn(Modifier.weight(1f)) {
                items(shown.members, key = { it }) { member ->
                    Surface(Modifier.fillMaxWidth().padding(vertical = 3.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AvatarImage(member, member, size = 38.dp)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(member)
                                if (member.equals(session.username, true)) Text("You", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!member.equals(session.username, true)) {
                                TextButton(onClick = { action { repository.removeGroupMember(groupId, member) } }) { Text("Remove", color = TabutColors.DeleteRed) }
                            }
                        }
                    }
                }
            }
            Button(onClick = { confirmLeave = true }, enabled = !busy, modifier = Modifier.fillMaxWidth(), shape = CircleShape) { Text("Leave group", color = MaterialTheme.colorScheme.onError) }
        }
    }

    rename?.let { value ->
        var draft by remember { mutableStateOf(value) }
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { rename = null }) {
            com.example.app.ui.components.SheetTitle("Rename group")
            OutlinedTextField(draft, { draft = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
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
            OutlinedTextField(draft, { draft = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
            Spacer(Modifier.height(16.dp))
            com.example.app.ui.components.PillButton("Add", {
                val text = draft.trim(); addMember = null; if (text.isNotEmpty()) action { repository.addGroupMember(groupId, text) }
            }, Modifier.fillMaxWidth())
            TextButton(onClick = { addMember = null }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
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
                color = TabutColors.DeleteRed,
                shape = RoundedCornerShape(com.example.app.ui.theme.AppDimens.RadiusPill),
                modifier = Modifier.fillMaxWidth().clickableScale(0.97f) { confirmLeave = false; action { repository.leaveGroup(groupId); onLeft() } },
            ) {
                Text("Leave", color = androidx.compose.ui.graphics.Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            TextButton(onClick = { confirmLeave = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
}

@Composable
private fun LinearProgressIndicatorCompat() {
    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
}
