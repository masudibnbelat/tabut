package com.example.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.data.local.AppLockStore
import com.example.app.data.local.ThemeStore
import com.example.app.data.model.Contact
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.repository.ChatRepository
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.BlueSectionLabel
import com.example.app.ui.components.BuiltInAvatar
import com.example.app.ui.components.FilterPill
import com.example.app.ui.components.IconTile
import com.example.app.ui.components.SearchPill
import com.example.app.ui.components.builtInAvatarIndex
import com.example.app.ui.components.formatChatTime
import com.example.app.ui.components.SheetTitle
import com.example.app.ui.components.TabutBottomSheet
import com.example.app.ui.components.TabutToast
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.scaled
import com.example.app.ui.components.pressScale
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.theme.destructiveRed
import kotlinx.coroutines.launch
import com.example.app.ui.components.ChatRoundIcon

private enum class ChatFilter(val label: String) {
    ALL("All"), UNREAD("Unread"), PEOPLE("People"), GROUP("Group")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    session: Session,
    repository: ChatRepository,
    themeStore: ThemeStore,
    callPrefsStore: com.example.app.data.local.CallPrefsStore,
    api: ApiClient,
    appLockStore: AppLockStore,
    authRepository: com.example.app.data.repository.AuthRepository,
    updateManager: com.example.app.update.UpdateManager,
    onLogout: () -> Unit,
    onOpenChat: (Contact) -> Unit,
    onNewChat: () -> Unit,
    onOpenProfile: (Contact) -> Unit = onOpenChat,
    homeTab: Int = 0,
    onHomeTabChange: (Int) -> Unit = {},
    /** Bumped by the root when the app returns from the
     * background out of Black Hole/Share: land on Chats with
     * the All filter active. */
    resetNonce: Int = 0,
    onNewGroup: () -> Unit,
    onScanQr: () -> Unit,
    onScanDeviceCode: () -> Unit,
    onAccountDeleted: () -> Unit,
    onOpenBlackHole: () -> Unit,
    onOpenSettings: () -> Unit,
    /** "screen" or "camera" — opens Share preselected to that kind. */
    onOpenShare: () -> Unit = {},
    /** A share is live: the eye button carries a red dot, and
     * every share control stays inside the Share screen. */
    shareLive: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    // Each tab's list state lives here, above the tab
    // switch, so it survives leaving and returning to that
    // tab. Tapping a tab bumps its signal below and its
    // list smoothly scrolls back to the top.
    val chatListState = rememberLazyListState()
    var chatScrollTopSignal by remember { mutableIntStateOf(0) }
    val buddiesListState = rememberLazyListState()
    var buddiesScrollTopSignal by remember { mutableIntStateOf(0) }
    val storyGridState = rememberLazyGridState()
    var storyScrollTopSignal by remember { mutableIntStateOf(0) }
    val settingsListState = rememberLazyListState()
    var settingsScrollTopSignal by remember { mutableIntStateOf(0) }
    // The four tabs switch directly on this one value: the
    // highlight, the page on screen, the parent state and Back
    // all read it, so they can never disagree. (The tabs used
    // to live in a pager; its scroll races kept landing taps
    // on the wrong tab, so the pager is gone — tabs were never
    // swipeable here anyway, Story has its own swipe.)
    var requestedTab by remember { mutableIntStateOf(homeTab.coerceIn(0, 3)) }
    val tab = requestedTab
    fun setTab(value: Int) {
        val target = value.coerceIn(0, 3)
        requestedTab = target
        onHomeTabChange(target)
    }
    // Tab changes that come from outside (leaving Black Hole,
    // the minimize/reopen reset) arrive through homeTab.
    LaunchedEffect(homeTab) {
        val target = homeTab.coerceIn(0, 3)
        if (target != requestedTab) requestedTab = target
    }
    // Back from Story/Settings returns to Chats instead of leaving the app.
    androidx.activity.compose.BackHandler(enabled = tab != 0) { setTab(0) }
    var filter by remember { mutableStateOf(ChatFilter.ALL) }
    var search by remember { mutableStateOf("") }
    // Coming back to Chats from any other tab always lands on
    // the All filter — a Group/People/Unread filter never
    // stays stuck across a tab switch.
    LaunchedEffect(tab) {
        if (tab == 0) filter = ChatFilter.ALL
    }
    // Returning from the background out of Black Hole/Share:
    // Chats tab, All filter, no leftover search.
    LaunchedEffect(resetNonce) {
        if (resetNonce > 0) {
            filter = ChatFilter.ALL
            search = ""
            requestedTab = 0
        }
    }
    val eyeTaps = remember { mutableListOf<Long>() }
    var eyeTapSignal by remember { androidx.compose.runtime.mutableIntStateOf(0) }

    // Eye taps (v4.2.2): two quick taps open the Share
    // page, three quick taps open Black Hole, and a single
    // tap does nothing. The short wait lets the next tap
    // land before deciding which one it was.
    LaunchedEffect(eyeTapSignal) {
        if (eyeTapSignal == 0) return@LaunchedEffect
        kotlinx.coroutines.delay(300)
        if (eyeTaps.size == 2) onOpenShare()
        eyeTaps.clear()
    }
    var newSheetOpen by remember { mutableStateOf(false) }
    var newChatSheetOpen by remember { mutableStateOf(false) }
    val owner by repository.owner.collectAsState()
    val contacts by remember(owner) { repository.contacts() }.collectAsState(initial = emptyList())
    val presence by repository.presence.collectAsState()

    LaunchedEffect(owner) {
        if (owner.isNotBlank()) {
            repository.refreshGroups()
            repository.reconcileBuddiesWithServer()
        }
    }

    // Presence poll for the chat list (v3.15.3): same reason as
    // the chat header — already-online peers send no frame, so
    // their dot stayed grey while they were active.
    val dmUsernames = contacts.filter { it.kind == "chat" }.map { it.username }
    LaunchedEffect(dmUsernames) {
        while (true) {
            repository.refreshPresenceFor(dmUsernames)
            kotlinx.coroutines.delay(30_000)
        }
    }

    val note = Contact(
        owner = session.username,
        chatId = "note-self",
        username = "",
        name = "Idea",
        kind = "note",
        lastMessage = "Your private notes, on this phone only",
        pinned = true,
    )
    val all = listOf(note) + contacts
    val query = search.trim().lowercase()
    // Filtering + sorting runs once per data change, not on
    // every recomposition (typing, presence ticks, timers).
    val filtered = remember(all, filter, query) { all.filter { contact ->
        val matchesFilter = when (filter) {
            ChatFilter.ALL -> contact.kind != "request" && contact.kind != "outgoing" && !contact.hidden
            ChatFilter.UNREAD -> contact.unread > 0 && contact.kind != "request" && contact.kind != "outgoing" && !contact.hidden
            ChatFilter.PEOPLE -> contact.kind == "chat" && !contact.hidden
            ChatFilter.GROUP -> contact.kind == "group" && !contact.hidden
        }
        matchesFilter && (query.isEmpty() || contact.name.lowercase().contains(query) || contact.username.lowercase().contains(query) || contact.lastMessage.lowercase().contains(query))
    }.sortedWith(compareByDescending<Contact> { it.pinned }.thenByDescending { it.lastTime }) }

    Scaffold(
        floatingActionButton = {
            if (tab == 0) {
                FloatingActionButton(
                    onClick = { newSheetOpen = true },
                    containerColor = TabutColors.Blue,
                    contentColor = Color.White,
                    shape = CircleShape,
                    modifier = Modifier.size(AppDimens.FabSize.scaled()).pressScale(remember { MutableInteractionSource() }, 0.92f),
                ) { Icon(Icons.Outlined.Add, "New chat or group", Modifier.size(34.dp)) }
            }
        },
        bottomBar = {
            com.example.app.ui.components.MainBottomNav(
                tab,
                buddiesBadge = contacts.count { it.kind == "request" },
            ) { target ->
                setTab(target)
                // Tapping any tab always lands at the top of
                // its list: from another tab it navigates
                // there and scrolls up, and tapping it again
                // while already on that tab just scrolls up.
                when (target) {
                    0 -> chatScrollTopSignal++
                    1 -> buddiesScrollTopSignal++
                    2 -> storyScrollTopSignal++
                    3 -> settingsScrollTopSignal++
                }
            }
        },
    ) { padding ->
        // One tab on screen at a time, swapped the instant the
        // navbar is tapped — a short fade, no pager to race.
        androidx.compose.animation.AnimatedContent(
            targetState = tab,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120)) togetherWith
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90))
            },
            label = "homeTab",
        ) { page ->
        when (page) {
            0 -> Column(Modifier.fillMaxSize().padding(padding)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp, top = 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Tabut",
                        fontSize = AppDimens.TextDisplay.scaled(),
                        lineHeight = AppDimens.TextDisplay.scaled(),
                        fontWeight = FontWeight.W800,
                        modifier = Modifier.weight(1f),
                    )
                    Box {
                        IconButton(
                            onClick = {
                                val now = android.os.SystemClock.elapsedRealtime()
                                eyeTaps.removeAll { now - it > 900 }
                                eyeTaps += now
                                if (eyeTaps.size >= 3) {
                                    eyeTaps.clear()
                                    onOpenBlackHole()
                                } else {
                                    eyeTapSignal++
                                }
                            },
                            // No circle behind the eye: it sits
                            // on the plain page background so
                            // it is not highlighted. The touch
                            // area is a little larger instead.
                            modifier = Modifier.size(60.dp)
                                .pressScale(remember { MutableInteractionSource() }, 0.9f),
                        ) {
                            // The red dot lives inside the icon's
                            // own box, centred on the pupil point
                            // itself, so it always sits exactly
                            // in the middle of the eye.
                            Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Visibility, "Share", Modifier.size(30.dp))
                                // While a camera/screen share is
                                // live, a red dot sits on the
                                // pupil — like a recording eye.
                                // No share, no dot. Everything
                                // else about the share stays
                                // inside the Share screen.
                                if (shareLive) {
                                    Box(
                                        Modifier.size(8.dp).clip(CircleShape)
                                            .background(TabutColors.CallRed),
                                    )
                                }
                            }
                        }
                    }
                }
                SearchPill(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                )
                ChatList(
                    contacts = filtered,
                    allContacts = contacts,
                    filter = filter,
                    onFilter = { filter = it },
                    search = search,
                    presence = presence,
                    repository = repository,
                    onOpen = onOpenChat,
                    onSuggest = { name ->
                        scope.launch {
                            runCatching { repository.searchUser(name) }
                                .onSuccess { onOpenProfile(it) }
                                .onFailure { TabutToast.show("Could not load @$name") }
                        }
                    },
                    onOpenProfile = onOpenProfile,
                    listState = chatListState,
                    scrollToTopSignal = chatScrollTopSignal,
                    modifier = Modifier.weight(1f),
                )
            }
            // Keep the top inset too: dropping it slid Story/Settings
            // up under the status bar. Padding alone does not consume
            // window insets, so the Story screen's own Scaffold sets
            // zero content insets — together the status-bar space is
            // applied exactly once, with no blank strip on top.
            1 -> Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())) {
                BuddiesScreen(session, repository, onOpenChat, onOpenProfile, listState = buddiesListState, scrollToTopSignal = buddiesScrollTopSignal)
            }
            2 -> Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())) { StoriesScreen(session, api, repository, onOpenChat, gridState = storyGridState, scrollToTopSignal = storyScrollTopSignal) }
            3 -> SettingsScreen(
                session = session,
                themeStore = themeStore,
                callPrefsStore = callPrefsStore,
                api = api,
                repository = repository,
                appLockStore = appLockStore,
                authRepository = authRepository,
                updateManager = updateManager,
                onScanDeviceCode = onScanDeviceCode,
                onAccountDeleted = onAccountDeleted,
                onLogout = onLogout,
                listState = settingsListState,
                scrollToTopSignal = settingsScrollTopSignal,
                modifier = Modifier.padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            )
        }
        }
    }

    if (newChatSheetOpen) {
        TabutBottomSheet(onDismiss = { newChatSheetOpen = false }) {
            SearchContent(
                repository = repository,
                initialUsername = search.trim().removePrefix("@"),
                onOpenChat = { contact -> newChatSheetOpen = false; onOpenProfile(contact) },
                onJoinGroup = { newChatSheetOpen = false; onNewGroup() },
                onScanQr = { newChatSheetOpen = false; onScanQr() },
            )
        }
    }

    if (newSheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { newSheetOpen = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            scrimColor = Color.Black.copy(alpha = 0.55f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) },
        ) {
            Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).padding(horizontal = 4.dp).navigationBarsPadding().padding(bottom = 24.dp)) {
                NewSheetTile("New chat", "Start a 1-1 chat with anyone", ChatRoundIcon) {
                    newSheetOpen = false
                    newChatSheetOpen = true
                }
                NewSheetTile("New group", "Create a group with your people", Icons.Outlined.GroupAdd) {
                    newSheetOpen = false
                    onNewGroup()
                }
            }
        }
    }
}

@Composable
private fun NewSheetTile(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clickableScale(0.98f, onClick),
        shape = RoundedCornerShape(AppDimens.RadiusLg),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon)
            Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                Text(title, fontSize = AppDimens.TextBodyLg, fontWeight = FontWeight.W600)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppDimens.TextCaption)
            }
        }
    }
}

@Composable
private fun ChatList(
    contacts: List<Contact>,
    allContacts: List<Contact> = contacts,
    filter: ChatFilter,
    onFilter: (ChatFilter) -> Unit,
    search: String,
    presence: Map<String, Boolean>,
    repository: ChatRepository,
    onOpen: (Contact) -> Unit,
    onSuggest: (String) -> Unit,
    onOpenProfile: (Contact) -> Unit = onOpen,
    listState: LazyListState,
    scrollToTopSignal: Int,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val typing by repository.typingFrom.collectAsState()
    val disappearing by repository.disappearing.collectAsState()

    // Typing shows in the chat list too, not only inside
    // the chat: the row's preview line becomes the dots.
    fun typingLabelFor(contact: Contact): String? = when {
        contact.kind == "chat" && contact.username in typing -> "typing…"
        contact.kind == "group" -> {
            val typists = contact.members.filter { it in typing }
            when {
                typists.isEmpty() -> null
                typists.size == 1 -> {
                    val who = typists.first()
                    val name = allContacts.firstOrNull { it.username == who }?.name?.ifBlank { who } ?: who
                    "$name is typing…"
                }
                else -> "typing…"
            }
        }
        else -> null
    }
    // The Chats tab was tapped: smoothly scroll back to the
    // very top of the list. Already at the top does nothing.
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0 &&
            (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
        ) {
            listState.animateScrollToItem(0)
        }
    }
    var menuFor by remember { mutableStateOf<Contact?>(null) }
    var confirmDelete by remember { mutableStateOf<Contact?>(null) }
    val searching = search.isNotBlank()
    val pinned = contacts.filter { it.pinned || it.kind == "note" }
    val rest = contacts.filterNot { it.pinned || it.kind == "note" }
    val showSections = filter == ChatFilter.ALL && !searching

    // Swipe left or right anywhere on the list to change
    // the filter: All → Unread → People → Group, wrapping
    // around at the ends. The pills stay small and tappable;
    // the swipe is just a faster way between them. The
    // detector only takes over once the drag is clearly
    // horizontal, so vertical list scrolling, taps and
    // long-presses keep working — the same pattern as
    // swipe-to-reply inside a chat.
    val filters = ChatFilter.entries
    val nextFilter = filters[(filter.ordinal + 1) % filters.size]
    val prevFilter = filters[(filter.ordinal - 1 + filters.size) % filters.size]
    var swiping by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val animatedDragX by animateFloatAsState(
        targetValue = if (swiping) dragX else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "filterSwipe",
    )
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 64.dp.toPx() }
    val maxDragPx = with(density) { 140.dp.toPx() }
    val swipeProgress = (kotlin.math.abs(animatedDragX) / swipeThresholdPx).coerceIn(0f, 1f)

    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ChatFilter.entries.forEach { item ->
                FilterPill(item.label, item == filter) { onFilter(item) }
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
                            dragX <= -swipeThresholdPx -> onFilter(nextFilter)
                            dragX >= swipeThresholdPx -> onFilter(prevFilter)
                        }
                        swiping = false
                    },
                    onDragCancel = { swiping = false },
                )
            },
        ) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = animatedDragX * 0.45f }) {
        when {
            contacts.isEmpty() && searching -> {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        "No chats found for '@${search.trim()}'.",
                        fontSize = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                    val candidate = search.trim().removePrefix("@").lowercase()
                    if (candidate.length >= 4 && candidate.all { it.isLetterOrDigit() || it == '.' || it == '_' }) {
                        // Only suggest an account the server
                        // confirms exists — never dress the
                        // typed text up as a person.
                        var found by remember(candidate) { mutableStateOf<com.example.app.data.model.Contact?>(null) }
                        var checked by remember(candidate) { mutableStateOf(false) }
                        LaunchedEffect(candidate) {
                            kotlinx.coroutines.delay(600)
                            found = runCatching { repository.searchUser(candidate) }.getOrNull()
                            checked = true
                        }
                        val suggestion = found
                        if (suggestion != null) {
                            BlueSectionLabel("Suggestions")
                            Row(
                                Modifier.fillMaxWidth().clickable { onSuggest(candidate) }.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AvatarImage(suggestion.username, suggestion.name, size = AppDimens.AvatarLg, kind = suggestion.kind)
                                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                    Text(suggestion.name, fontSize = 18.sp, fontWeight = FontWeight.W600)
                                    Text("@${suggestion.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                                }
                                IconButton(onClick = { onSuggest(candidate) }) {
                                    Icon(Icons.Outlined.PersonAdd, "Add buddy", tint = TabutColors.Blue)
                                }
                            }
                        } else if (checked) {
                            Text(
                                "No account named '@$candidate'.",
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
            contacts.isEmpty() -> {
                Column(
                    Modifier.fillMaxWidth().padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        ChatRoundIcon,
                        null,
                        Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    )
                    Text(
                        when (filter) {
                            ChatFilter.ALL -> "No chats yet. Tap + to start one."
                            ChatFilter.UNREAD -> "No unread chats."
                            ChatFilter.PEOPLE -> "No people yet."
                            ChatFilter.GROUP -> "No groups yet."
                        },
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                    Text(
                        "Swipe left or right to change filter.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    )
                }
            }
            else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                if (showSections) {
                    if (pinned.isNotEmpty()) {
                        item { BlueSectionLabel("Pinned") }
                        items(pinned, key = { "pin-${it.chatId}" }) { contact ->
                            Box(Modifier.animateItem()) { ChatRow(contact, presence[contact.username], typingLabelFor(contact), disappearing[contact.chatId] ?: 0, onOpen = { onOpen(contact) }, onMenu = { menuFor = contact }) }
                        }
                    }
                    if (rest.isNotEmpty()) {
                        item { BlueSectionLabel("Chats") }
                        items(rest, key = { it.chatId }) { contact ->
                            Box(Modifier.animateItem()) { ChatRow(contact, presence[contact.username], typingLabelFor(contact), disappearing[contact.chatId] ?: 0, onOpen = { onOpen(contact) }, onMenu = { menuFor = contact }) }
                        }
                    }
                } else {
                    items(contacts, key = { it.chatId }) { contact ->
                        Box(Modifier.animateItem()) { ChatRow(contact, presence[contact.username], typingLabelFor(contact), disappearing[contact.chatId] ?: 0, onOpen = { onOpen(contact) }, onMenu = { menuFor = contact }) }
                    }
                }
                item { Spacer(Modifier.height(96.dp)) }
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

    // Long-press menu: a full-width sheet rising from the
    // bottom — who it is at the top, then the actions as
    // modern icon rows in one card.
    menuFor?.let { contact ->
        TabutBottomSheet(onDismiss = { menuFor = null }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarImage(contact.username, contact.name, size = 60.dp, kind = contact.kind)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(contact.name, fontSize = 18.sp, fontWeight = FontWeight.W700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            contact.kind == "group" -> if (contact.members.size == 1) "Group · 1 member" else "Group · ${contact.members.size} members"
                            contact.kind == "note" -> "Private notes"
                            contact.username.isNotBlank() -> "@${contact.username}"
                            else -> ""
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    if (contact.kind == "request") {
                        ChatMenuRow(Icons.Outlined.Check, "Accept request") {
                            scope.launch { repository.acceptRequest(contact.username) }; menuFor = null
                        }
                        ChatMenuRow(Icons.Outlined.Close, "Decline request") {
                            scope.launch { repository.declineRequest(contact.username) }; menuFor = null
                        }
                    }
                    if (contact.kind != "group" && contact.kind != "note" && contact.username.isNotBlank()) {
                        ChatMenuRow(Icons.Outlined.Person, "View profile") {
                            menuFor = null; onOpenProfile(contact)
                        }
                    }
                    ChatMenuRow(Icons.Outlined.PushPin, if (contact.pinned) "Unpin chat" else "Pin chat") {
                        scope.launch { repository.setPinned(contact.chatId, !contact.pinned) }; menuFor = null
                    }
                    ChatMenuRow(
                        if (contact.muted) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff,
                        if (contact.muted) "Unmute" else "Mute",
                    ) {
                        scope.launch { repository.setMuted(contact.chatId, !contact.muted) }; menuFor = null
                    }
                    if (contact.kind != "note") {
                        ChatMenuRow(
                            if (contact.hidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                            if (contact.hidden) "Unhide chat" else "Hide chat",
                        ) {
                            scope.launch { repository.setHidden(contact.chatId, !contact.hidden) }; menuFor = null
                        }
                        ChatMenuRow(Icons.Outlined.Delete, "Delete chat", destructive = true) {
                            confirmDelete = contact; menuFor = null
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { contact ->
        TabutBottomSheet(onDismiss = { confirmDelete = null }) {
            SheetTitle("Delete chat?")
            Text("This removes the chat and its messages from this phone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Surface(
                color = destructiveRed(),
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                modifier = Modifier.fillMaxWidth().clickableScale(0.97f) {
                    scope.launch { repository.deleteChat(contact.chatId) }
                    confirmDelete = null
                },
            ) {
                Text("Delete", color = Color.White, fontWeight = FontWeight.W700, modifier = Modifier.padding(vertical = 15.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            TextButton(onClick = { confirmDelete = null }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
}

/** One action row in the chat long-press sheet: a round icon
 * tile and a label, red for the destructive action. */
@Composable
private fun ChatMenuRow(icon: ImageVector, label: String, destructive: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickableScale(0.98f, onClick).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).clip(CircleShape)
                .background(if (destructive) TabutColors.DeleteRed.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                label,
                Modifier.size(21.dp),
                tint = if (destructive) TabutColors.DeleteRed else TabutColors.Blue,
            )
        }
        Text(
            label,
            color = if (destructive) TabutColors.DeleteRed else MaterialTheme.colorScheme.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.W600,
            modifier = Modifier.padding(start = 14.dp),
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(contact: Contact, online: Boolean?, typingLabel: String? = null, disappearingSeconds: Int = 0, onOpen: () -> Unit, onMenu: () -> Unit) {
    val rowInteraction = remember { MutableInteractionSource() }
<<<<<<< HEAD
    // Messenger-matched row: 64dp avatar, 16sp name, 14sp
    // preview, ~78dp tall. Unread chats read bolder and
=======
    // Messenger-scale row: 66dp avatar, 17sp name, 15sp
    // preview, ~86dp tall. Unread chats read bolder and
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    // darker, the way Messenger marks them.
    val unread = contact.unread > 0
    Row(
        modifier = Modifier.fillMaxWidth()
            .pressScale(rowInteraction, 0.98f)
            .combinedClickable(interactionSource = rowInteraction, indication = null, onClick = onOpen, onLongClick = onMenu)
<<<<<<< HEAD
            .padding(horizontal = 16.dp, vertical = 8.dp),
=======
            .padding(horizontal = 16.dp, vertical = 10.dp),
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarImage(
            username = contact.username,
            name = contact.name.ifBlank { contact.username },
            size = AppDimens.AvatarLg,
            kind = contact.kind,
            online = if (contact.kind == "chat") (online ?: false) else null,
        )
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    contact.name.ifBlank { contact.username },
                    fontSize = AppDimens.TextRowTitle,
<<<<<<< HEAD
                    lineHeight = 20.sp,
=======
                    lineHeight = 21.sp,
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                    fontWeight = if (unread) FontWeight.W700 else FontWeight.W600,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (contact.muted) {
                    Icon(Icons.Outlined.NotificationsOff, null, Modifier.padding(start = 4.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (disappearingSeconds > 0) {
                    // Auto-delete is set on this chat: the
                    // timer number sits on the row itself, so
                    // it reads from the list — 1:1 and group
                    // alike — without opening the chat.
                    val timerText = com.example.app.ui.components.disappearingShortLabel(disappearingSeconds)
                    Box(
                        Modifier.padding(start = 8.dp).size(24.dp).clip(CircleShape)
                            .background(TabutColors.Blue.copy(alpha = 0.16f))
                            .drawBehind {
                                drawCircle(
                                    color = TabutColors.Blue.copy(alpha = 0.55f),
                                    radius = size.minDimension / 2 - 0.75.dp.toPx(),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                                        width = 1.2.dp.toPx(),
                                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                                            floatArrayOf(3.5.dp.toPx(), 2.5.dp.toPx()),
                                        ),
                                    ),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            timerText,
                            fontSize = if (timerText.length > 3) 9.sp else 11.sp,
                            fontWeight = FontWeight.W700,
                            color = TabutColors.Blue,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (contact.lastTime > 0L) {
                    Text(
                        formatChatTime(contact.lastTime),
                        fontSize = 13.sp,
                        color = if (unread) TabutColors.Blue else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (unread) FontWeight.W700 else FontWeight.Normal,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
<<<<<<< HEAD
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
=======
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                if (typingLabel != null) {
                    // Someone is typing in this chat right
                    // now — the dots take the preview's place.
                    com.example.app.ui.components.TypingDots(dotSize = 6.dp)
                    Spacer(Modifier.width(7.dp))
                    Text(
                        typingLabel,
<<<<<<< HEAD
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
=======
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                        color = TabutColors.Success,
                        fontWeight = FontWeight.W600,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                val subtitle = cleanPreview(contact)
                subtitleIcon(subtitle)?.let { (icon, tint) ->
                    Icon(icon, null, Modifier.size(17.dp), tint = tint)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    subtitle,
<<<<<<< HEAD
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
=======
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                    color = when {
                        subtitle.contains("Missed") -> TabutColors.DeleteRed
                        unread -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = when {
                        subtitle.contains("Missed") -> FontWeight.W700
                        unread -> FontWeight.W600
                        else -> FontWeight.Normal
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                }
                if (unread) {
                    Badge(
                        containerColor = TabutColors.Blue,
                        contentColor = Color.White,
                        modifier = Modifier.padding(start = 8.dp),
                    ) { Text(if (contact.unread > 99) "99+" else contact.unread.toString(), fontSize = 12.sp, fontWeight = FontWeight.W700) }
                }
            }
        }
    }
}

private fun cleanPreview(contact: Contact): String {
    val raw = contact.lastMessage.trim()
    // Older builds stored this placeholder as the last message; treat
    // it as "no message yet" so the row shows @username / members.
    if (raw.isEmpty() || raw == "Tap to open chat") {
        return when (contact.kind) {
            "group" -> "${contact.members.size.coerceAtLeast(1)} member${if (contact.members.size == 1) "" else "s"}"
            "request" -> "Friend request"
            "outgoing" -> "Request sent"
            "note" -> "Your private notes, on this phone only"
            else -> if (contact.username.isNotBlank()) "@${contact.username}" else "" 
        }
    }
    return raw.removePrefix("📷 ").removePrefix("📥 ").removePrefix("🎤 ").removePrefix("📄 ").removePrefix("✏️ ").removePrefix("✏ ")
        .removePrefix("📞 ").removePrefix("📹 ")
}

@Composable
private fun subtitleIcon(text: String): Pair<ImageVector, Color>? {
    val gray = MaterialTheme.colorScheme.onSurfaceVariant
    return when {
        text.contains("Voice message", ignoreCase = true) -> Icons.Outlined.Mic to gray
        text.contains("Drawing", ignoreCase = true) -> Icons.Outlined.Create to Color(0xFFF5A623)
        text.contains("Missed") && text.contains("video", ignoreCase = true) -> Icons.Outlined.Videocam to TabutColors.DeleteRed
        text.contains("Missed") -> Icons.Outlined.Phone to TabutColors.DeleteRed
        text.contains("video call", ignoreCase = true) -> Icons.Outlined.Videocam to gray
        text.contains("voice call", ignoreCase = true) || text.contains("call", ignoreCase = true) -> Icons.Outlined.Phone to gray
        text.contains("Photo", ignoreCase = true) -> Icons.Outlined.Image to gray
        else -> null
    }
}

