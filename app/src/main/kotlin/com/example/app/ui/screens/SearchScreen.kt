package com.example.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Share
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.EmptyIllustration
import com.example.app.ui.components.SearchPill
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.TabutColors
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.example.app.data.model.Contact
import com.example.app.data.model.usernameError
import com.example.app.data.repository.ChatRepository
import com.example.app.ui.components.EmptyState
import com.example.app.ui.components.TabutAvatar
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repository: ChatRepository,
    initialUsername: String = "",
    onBack: () -> Unit,
    onOpenChat: (Contact) -> Unit,
    onJoinGroup: (String) -> Unit = {},
) {
    var scanSignal by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("New chat", fontSize = 20.sp, fontWeight = FontWeight.W700) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { scanSignal++ }) { Icon(Icons.Rounded.QrCodeScanner, "Scan QR", tint = TabutColors.Blue) }
                },
            )
        },
    ) { padding ->
        SearchContent(
            repository = repository,
            initialUsername = initialUsername,
            onOpenChat = onOpenChat,
            onJoinGroup = onJoinGroup,
            scanSignal = scanSignal,
            modifier = Modifier.padding(padding).padding(16.dp),
        )
    }
}

/**
 * Username search body, shared by the New chat page and the Home
 * bottom-sheet modal. [onScanQr] lets the sheet hand QR scanning to
 * the full-screen scanner instead of opening it inside the sheet.
 */
@Composable
fun SearchContent(
    repository: ChatRepository,
    initialUsername: String = "",
    onOpenChat: (Contact) -> Unit,
    onJoinGroup: (String) -> Unit = {},
    onScanQr: (() -> Unit)? = null,
    scanSignal: Int = 0,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf(initialUsername) }
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Contact?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var scanOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val owner by repository.owner.collectAsState()
    val contacts by repository.contacts().collectAsState(initial = emptyList())

    fun search(requested: String = query) {
        val name = requested.trim().lowercase().removePrefix("@")
        val validation = usernameError(name)
        if (validation != null) {
            error = validation
            return
        }
        if (name.equals(owner, true)) {
            result = null
            error = "That's you."
            return
        }
        scope.launch {
            loading = true
            error = null
            runCatching { repository.searchUser(name) }
                .onSuccess { result = it }
                .onFailure { failure ->
                    result = null
                    error = when {
                        failure.message?.contains("no such username", true) == true -> "No user found with @$name."
                        failure.message.isNullOrBlank() -> "User not found."
                        else -> failure.message
                    }
                }
            loading = false
        }
    }

    // Live search: typing a valid username searches on its own
    // after a short pause — no extra tap needed.
    LaunchedEffect(query) {
        val name = query.trim().lowercase()
        if (name.isEmpty()) {
            result = null
            error = null
            return@LaunchedEffect
        }
        if (usernameError(name) != null) {
            result = null
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(600)
        if (query.trim().lowercase() == name && !loading) search(name)
    }

    if (scanOpen) {
        QrScanScreen(
            onBack = { scanOpen = false },
            onResult = { value ->
                scanOpen = false
                val name = com.example.app.ui.components.QrCodes.parseUser(value)
                val group = com.example.app.ui.components.QrCodes.parseGroupInvite(value)
                when {
                    name != null -> { query = name; search(name) }
                    group != null -> onJoinGroup(group)
                    else -> error = "This QR code is not a Tabut invite."
                }
            },
        )
        return
    }

    LaunchedEffect(scanSignal) { if (scanSignal > 0) scanOpen = true }
    Column(modifier.fillMaxWidth()) {
        if (onScanQr != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("New chat", fontSize = 20.sp, fontWeight = FontWeight.W700, modifier = Modifier.weight(1f))
                IconButton(onClick = onScanQr) { Icon(Icons.Rounded.QrCodeScanner, "Scan QR", tint = TabutColors.Blue) }
            }
            Spacer(Modifier.height(10.dp))
        }
            SearchPill(
                value = query,
                onValueChange = { query = it.lowercase().replace(" ", "").removePrefix("@") },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "Search by username",
                onSearch = { if (!loading) search() },
            )
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp))
            }
            // People already in my contacts match instantly while
            // typing, before any server search runs.
            val localMatches = contacts.filter { contact ->
                query.isNotBlank() && contact.kind != "note" && !contact.hidden &&
                    (contact.username.lowercase().contains(query.lowercase()) || contact.name.lowercase().contains(query.lowercase()))
            }.take(5)
            if (localMatches.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                localMatches.forEach { contact ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickableScale(0.98f) { onOpenChat(contact) },
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            AvatarImage(contact.username, contact.name, size = 48.dp, kind = contact.kind)
                            Column(Modifier.padding(start = 13.dp)) {
                                Text(contact.name, fontSize = 16.sp, fontWeight = FontWeight.W600)
                                Text("@${contact.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (result != null) {
                val contact = result!!
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp).clickableScale(0.98f) { onOpenChat(contact) },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        AvatarImage(contact.username, contact.name, size = 54.dp)
                        Column(Modifier.padding(start = 13.dp)) {
                            Text(contact.name, fontSize = 17.sp, fontWeight = FontWeight.W600)
                            Text("@${contact.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                        }
                    }
                }
            } else if (localMatches.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                    EmptyIllustration(
                        icon = Icons.Rounded.PersonSearch,
                        title = "Find someone on Tabut",
                        subtitle = "Type a username — search runs by itself. Your first message becomes a friend request.",
                    )
                }
            }
            // Invite link: share my own link so anyone can find
            // me without typing my username.
            if (owner.isNotBlank()) {
                val inviteLink = com.example.app.ui.components.QrCodes.inviteLink(owner)
                Spacer(Modifier.height(16.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Link, null, tint = TabutColors.Blue, modifier = Modifier.size(21.dp))
                            Spacer(Modifier.width(9.dp))
                            Text("Invite link", fontSize = 16.sp, fontWeight = FontWeight.W700)
                        }
                        Text(
                            inviteLink,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(
                                color = TabutColors.Blue,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                                modifier = Modifier.weight(1f).clickableScale(0.97f) {
                                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Tabut invite", inviteLink))
                                    com.example.app.ui.components.TabutToast.show("Invite link copied")
                                },
                            ) {
                                Row(
                                    Modifier.padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text("Copy link", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.W700, fontSize = 14.sp)
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                                modifier = Modifier.weight(1f).clickableScale(0.97f) {
                                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(android.content.Intent.EXTRA_TEXT, inviteLink)
                                    }
                                    context.startActivity(android.content.Intent.createChooser(send, "Share invite link"))
                                },
                            ) {
                                Row(
                                    Modifier.padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text("Share", fontWeight = FontWeight.W700, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            }
    }
}
