package com.example.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.data.model.Contact
import com.example.app.data.model.Session
import com.example.app.data.repository.ChatRepository
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.EmptyIllustration
import com.example.app.ui.components.FilterPill
import com.example.app.ui.components.SearchPill
import com.example.app.ui.theme.TabutColors
import kotlinx.coroutines.launch

private enum class RequestFilter(val label: String) {
    REQUEST("Request"), ACTIVE("Active"), BUDDIES("Buddies")
}

/**
 * The Request tab: incoming friend requests, requests I sent
 * that are still waiting (Active), and my accepted buddies.
 */
@Composable
fun RequestScreen(
    session: Session,
    repository: ChatRepository,
    onOpenChat: (Contact) -> Unit,
    onOpenProfile: (Contact) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf(RequestFilter.REQUEST) }
    // One search for the whole tab: the bar stays put under the
    // title, the text survives filter switches, and it filters
    // whichever list (Request / Active / Buddies) is showing.
    var search by remember { mutableStateOf("") }
    val contacts by repository.contacts().collectAsState(initial = emptyList())

    val incomingCount = remember(contacts) {
        contacts.count { it.kind == "request" && !it.hidden }
    }
    val base = remember(contacts, filter, session.username) {
        when (filter) {
            RequestFilter.REQUEST -> contacts.filter { it.kind == "request" && !it.hidden }
            RequestFilter.ACTIVE -> contacts.filter { it.kind == "outgoing" && !it.hidden }
            RequestFilter.BUDDIES -> contacts.filter {
                it.kind == "chat" && !it.hidden && it.username.isNotBlank() &&
                    !it.username.equals(session.username, true)
            }.sortedBy { it.name.lowercase() }
        }
    }
    // "@name" and "name" find the same person; matching is on
    // the display name and the username, live while typing.
    val query = search.trim().removePrefix("@").lowercase()
    val searching = query.isNotEmpty()
    val shown = remember(base, query) {
        if (query.isEmpty()) base
        else base.filter {
            it.name.lowercase().contains(query) || it.username.lowercase().contains(query)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Request", fontSize = 24.sp, fontWeight = FontWeight.W800, modifier = Modifier.weight(1f))
            if (incomingCount > 0) {
                Surface(color = TabutColors.Blue, shape = CircleShape) {
                    Text(
                        "$incomingCount",
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.W700,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
        }
        SearchPill(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            placeholder = when (filter) {
                RequestFilter.REQUEST -> "Search requests"
                RequestFilter.ACTIVE -> "Search waiting requests"
                RequestFilter.BUDDIES -> "Search buddies"
            },
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RequestFilter.entries.forEach { item ->
                FilterPill(item.label, item == filter) { filter = item }
            }
        }
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (searching) {
                    EmptyIllustration(
                        icon = Icons.Outlined.Search,
                        title = "No results",
                        subtitle = "No one in ${filter.label} matches \"${search.trim()}\".",
                        buttonText = "Clear search",
                        onButton = { search = "" },
                    )
                } else when (filter) {
                    RequestFilter.REQUEST -> EmptyIllustration(
                        icon = Icons.Outlined.PersonAdd,
                        title = "No requests",
                        subtitle = "Friend requests people send you appear here.",
                    )
                    RequestFilter.ACTIVE -> EmptyIllustration(
                        icon = Icons.Outlined.Schedule,
                        title = "Nothing waiting",
                        subtitle = "Requests you sent that are still waiting appear here.",
                    )
                    RequestFilter.BUDDIES -> EmptyIllustration(
                        icon = Icons.Outlined.People,
                        title = "No buddies yet",
                        subtitle = "Friends you accept appear here.",
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                items(shown, key = { it.chatId }) { contact ->
                    Box(Modifier.animateItem()) {
                        when (filter) {
                            RequestFilter.REQUEST -> RequestRow(
                                contact = contact,
                                onOpen = { onOpenProfile(contact) },
                                onAccept = { scope.launch { repository.acceptRequest(contact.username) } },
                                onDecline = { scope.launch { repository.declineRequest(contact.username) } },
                            )
                            RequestFilter.ACTIVE -> ActiveRow(contact) { onOpenProfile(contact) }
                            RequestFilter.BUDDIES -> BuddyRow(contact) { onOpenChat(contact) }
                        }
                    }
                }
                item { Spacer(Modifier.height(84.dp)) }
            }
        }
    }
}

@Composable
private fun RequestRow(contact: Contact, onOpen: () -> Unit, onAccept: () -> Unit, onDecline: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarImage(contact.username, contact.name, size = 52.dp)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(contact.name, fontSize = 17.sp, fontWeight = FontWeight.W600, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${contact.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(
            onClick = onAccept,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = TabutColors.Blue, contentColor = androidx.compose.ui.graphics.Color.White),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Outlined.Check, null, Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
            Text("Accept", fontWeight = FontWeight.W700, fontSize = 14.sp)
        }
        Spacer(Modifier.width(4.dp))
        IconButton(onClick = onDecline, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Outlined.Close, "Decline", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun ActiveRow(contact: Contact, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarImage(contact.username, contact.name, size = 52.dp)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(contact.name, fontSize = 17.sp, fontWeight = FontWeight.W600, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${contact.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(50)) {
            Row(
                Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Schedule, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(5.dp))
                Text("Waiting", fontSize = 13.sp, fontWeight = FontWeight.W600, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun BuddyRow(contact: Contact, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarImage(contact.username, contact.name, size = 52.dp)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(contact.name, fontSize = 17.sp, fontWeight = FontWeight.W600, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${contact.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
