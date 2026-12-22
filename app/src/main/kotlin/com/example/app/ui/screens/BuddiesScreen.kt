package com.example.app.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.theme.scaled
import kotlinx.coroutines.launch

private enum class BuddiesFilter(val label: String) {
    REQUEST("Request"), ACTIVE("Active"), BUDDIES("Buddies")
}

/**
 * The Buddies tab. The filter pills run left to right as
 * Request, Active, Buddies: friend requests (Request —
 * incoming ones to accept/decline, plus mine still
 * waiting), buddies who are online right now (Active —
 * v3.15.6: "active" means active, a buddy who is not
 * online does not belong here), and all my accepted
 * buddies (Buddies). The tab
 * opens on the Request list. Swipe left or right on the
 * list to move between the three, the same as the Chats
 * filters.
 */
@Composable
fun BuddiesScreen(
    session: Session,
    repository: ChatRepository,
    onOpenChat: (Contact) -> Unit,
    onOpenProfile: (Contact) -> Unit,
    listState: LazyListState,
    scrollToTopSignal: Int,
) {
    val scope = rememberCoroutineScope()
    // The Buddies tab was tapped: smoothly scroll back to
    // the very top of the list. Already at the top does nothing.
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0 &&
            (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
        ) {
            listState.animateScrollToItem(0)
        }
    }
    // Opens on the Request list: the Request pill sits
    // first in the row and is the default active filter.
    var filter by remember { mutableStateOf(BuddiesFilter.REQUEST) }
    // One search for the whole tab: the bar stays put under the
    // title, the text survives filter switches, and it filters
    // whichever list (Request / Active / Buddies) is showing.
    var search by remember { mutableStateOf("") }
    val contacts by repository.contacts().collectAsState(initial = emptyList())
    // Opening Buddies re-checks accounts against this
    // server, so former buddies who are not here leave the
    // list instead of sitting grey (v4.0.9).
    LaunchedEffect(Unit) { repository.healStuckRequests(); repository.reconcileBuddiesWithServer() }
    val presence by repository.presence.collectAsState()
    // Keep presence fresh while this tab is open so Active
    // fills and empties as buddies come and go (v3.15.6).
    val buddyUsernames = contacts
        .filter { it.kind == "chat" && it.username.isNotBlank() }
        .map { it.username }
    LaunchedEffect(buddyUsernames) {
        while (true) {
            repository.refreshPresenceFor(buddyUsernames)
            kotlinx.coroutines.delay(20_000)
        }
    }

    val incomingCount = remember(contacts) {
        contacts.count { it.kind == "request" && !it.hidden }
    }
    val base = remember(contacts, filter, session.username, presence) {
        when (filter) {
            BuddiesFilter.REQUEST -> contacts.filter {
                (it.kind == "request" || it.kind == "outgoing") && !it.hidden &&
                    it.username.isNotBlank() && !it.username.equals(session.username, true)
            }
            BuddiesFilter.ACTIVE -> contacts.filter {
                it.kind == "chat" && !it.hidden &&
                    it.username.isNotBlank() && !it.username.equals(session.username, true) &&
                    presence[it.username] == true
            }.sortedBy { it.name.lowercase() }
            BuddiesFilter.BUDDIES -> contacts.filter {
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

    // Swipe left or right anywhere on the list to change
    // the filter: Request → Active → Buddies, wrapping
    // around at the ends — the same swipe as the Chats
    // filters. The pills stay small and tappable; vertical
    // scrolling, taps and the Accept/Decline buttons keep
    // working because the detector only takes over once
    // the drag is clearly horizontal.
    val filters = BuddiesFilter.entries
    val nextFilter = filters[(filter.ordinal + 1) % filters.size]
    val prevFilter = filters[(filter.ordinal - 1 + filters.size) % filters.size]
    var swiping by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val animatedDragX by animateFloatAsState(
        targetValue = if (swiping) dragX else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "buddiesFilterSwipe",
    )
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 64.dp.toPx() }
    val maxDragPx = with(density) { 140.dp.toPx() }
    val swipeProgress = (kotlin.math.abs(animatedDragX) / swipeThresholdPx).coerceIn(0f, 1f)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Buddies",
                fontSize = AppDimens.TextDisplay.scaled(),
                lineHeight = AppDimens.TextDisplay.scaled(),
                fontWeight = FontWeight.W800,
                modifier = Modifier.weight(1f),
            )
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
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            placeholder = when (filter) {
                BuddiesFilter.REQUEST -> "Search requests"
                BuddiesFilter.ACTIVE -> "Search active buddies"
                BuddiesFilter.BUDDIES -> "Search buddies"
            },
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BuddiesFilter.entries.forEach { item ->
                FilterPill(item.label, item == filter) { filter = item }
            }
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().pointerInput(filter) {
                detectHorizontalDragGestures(
                    onDragStart = { swiping = true; dragX = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        dragX = (dragX + dragAmount).coerceIn(-maxDragPx, maxDragPx)
                        change.consume()
                    },
                    onDragEnd = {
                        when {
                            dragX <= -swipeThresholdPx -> filter = nextFilter
                            dragX >= swipeThresholdPx -> filter = prevFilter
                        }
                        swiping = false
                    },
                    onDragCancel = { swiping = false },
                )
            },
        ) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = animatedDragX * 0.45f }) {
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
                    BuddiesFilter.REQUEST -> EmptyIllustration(
                        icon = Icons.Outlined.PersonAdd,
                        title = "No requests",
                        subtitle = "Friend requests people send you appear here.",
                    )
                    BuddiesFilter.ACTIVE -> EmptyIllustration(
                        icon = Icons.Outlined.Schedule,
                        title = "No one active",
                        subtitle = "Buddies who are online right now appear here.",
                    )
                    BuddiesFilter.BUDDIES -> EmptyIllustration(
                        icon = Icons.Outlined.People,
                        title = "No buddies yet",
                        subtitle = "Friends you accept appear here.",
                    )
                }
                Text(
                    "Swipe left or right to change filter.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                items(shown, key = { it.chatId }) { contact ->
                    Box(Modifier.animateItem()) {
                        when (filter) {
                            BuddiesFilter.REQUEST -> if (contact.kind == "outgoing") {
                                WaitingRow(contact) { onOpenProfile(contact) }
                            } else {
                                RequestRow(
                                    contact = contact,
                                    onOpen = { onOpenProfile(contact) },
                                    onAccept = { scope.launch { repository.acceptRequest(contact.username) } },
                                    onDecline = { scope.launch { repository.declineRequest(contact.username) } },
                                )
                            }
                            BuddiesFilter.ACTIVE -> ActiveRow(contact) { onOpenChat(contact) }
                            BuddiesFilter.BUDDIES -> BuddyRow(contact, presence[contact.username]) { onOpenChat(contact) }
                        }
                    }
                }
                item { Spacer(Modifier.height(84.dp)) }
            }
        }
        }
        // While swiping, a small pill at the edge the new
        // filter is coming from names it, fading in as the
        // drag approaches the change threshold.
        if (swipeProgress > 0f) {
            val target = if (animatedDragX < 0f) nextFilter else prevFilter
            Box(
                Modifier.align(if (animatedDragX < 0f) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 12.dp)
                    .graphicsLayer {
                        alpha = swipeProgress
                        scaleX = 0.85f + 0.15f * swipeProgress
                        scaleY = 0.85f + 0.15f * swipeProgress
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            ) {
                Text(
                    target.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.W700,
                    color = TabutColors.Blue,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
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
        AvatarImage(contact.username, contact.name, size = AppDimens.AvatarLg)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(contact.name, fontSize = AppDimens.TextRowTitle, fontWeight = FontWeight.W600, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${contact.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        AvatarImage(contact.username, contact.name, size = AppDimens.AvatarLg, online = true)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(contact.name, fontSize = AppDimens.TextRowTitle, fontWeight = FontWeight.W600, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Active now", color = TabutColors.Success, fontSize = 15.sp, fontWeight = FontWeight.W600, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WaitingRow(contact: Contact, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarImage(contact.username, contact.name, size = AppDimens.AvatarLg)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(contact.name, fontSize = AppDimens.TextRowTitle, fontWeight = FontWeight.W600, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${contact.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun BuddyRow(contact: Contact, online: Boolean?, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarImage(contact.username, contact.name, size = AppDimens.AvatarLg, online = online ?: false)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(contact.name, fontSize = AppDimens.TextRowTitle, fontWeight = FontWeight.W600, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${contact.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
