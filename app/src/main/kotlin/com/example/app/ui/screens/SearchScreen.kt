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
import androidx.compose.material.icons.rounded.PersonSearch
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

    fun search(requested: String = query) {
        val name = requested.trim().lowercase()
        val validation = usernameError(name)
        if (validation != null) {
            error = validation
            return
        }
        scope.launch {
            loading = true
            error = null
            runCatching { repository.searchUser(name) }
                .onSuccess { result = it }
                .onFailure { result = null; error = it.message ?: "User not found." }
            loading = false
        }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                SearchPill(
                    value = query,
                    onValueChange = { query = it.lowercase().replace(" ", "").removePrefix("@") },
                    modifier = Modifier.weight(1f),
                    placeholder = "Search by username",
                )
                IconButton(onClick = ::search, enabled = !loading) {
                    Icon(Icons.Rounded.Search, "Search", tint = TabutColors.Blue, modifier = Modifier.size(24.dp))
                }
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp))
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
            } else {
                Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                    EmptyIllustration(
                        icon = Icons.Rounded.PersonSearch,
                        title = "Find someone on Tabut",
                        subtitle = "Enter a username, then tap search. Your first message becomes a friend request.",
                    )
                }
            }
    }
}
