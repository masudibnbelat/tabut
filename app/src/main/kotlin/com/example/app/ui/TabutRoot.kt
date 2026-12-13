package com.example.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.os.SystemClock
import com.example.app.TabutApplication
import com.example.app.data.model.Contact
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.TabutLogo
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.AppColors
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.components.TabutToast
import com.example.app.ui.components.TopToastHost
import com.example.app.ui.components.UpdateInstallSheet
import com.example.app.update.UpdatePhase
import com.example.app.ui.theme.screenWidthPercent
import com.example.app.ui.components.QrCodes
import com.example.app.ui.screens.AppLockUnlockScreen
import com.example.app.ui.screens.AuthScreen
import com.example.app.ui.screens.ChatScreen
import com.example.app.ui.screens.HomeScreen
import com.example.app.ui.screens.RecoveryScreen
import com.example.app.ui.screens.SearchScreen
import com.example.app.ui.screens.QrScanScreen
import com.example.app.ui.screens.WelcomeScreen
import com.example.app.ui.theme.TabutTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun TabutRoot(app: TabutApplication, inPip: Boolean = false) {
    val session by app.authRepository.session.collectAsState()
    val initialized by app.authRepository.initialized.collectAsState()
    val pendingRecovery by app.authRepository.pendingRecovery.collectAsState()
    val mode by app.themeStore.mode.collectAsState(initial = com.example.app.data.local.AppThemeMode.LIGHT)
    val deepLink by app.deepLink.collectAsState()
    val repoOwner by app.chatRepository.owner.collectAsState()
    val appLockState by app.appLockStore.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    var locked by remember { mutableStateOf(false) }
    var backgroundAt by remember { mutableLongStateOf(0L) }
    var authOpen by remember { mutableStateOf(false) }
    var recoveryOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var qrScanOpen by remember { mutableStateOf(false) }
    var deviceScanOpen by remember { mutableStateOf(false) }
    var blackHoleOpen by remember { mutableStateOf(false) }
    var shareOpen by remember { mutableStateOf(false) }
    var wasBackgrounded by remember { mutableStateOf(false) }
    var homeResetNonce by remember { mutableIntStateOf(0) }
    var shareLink by remember { mutableStateOf("") }
    var shareAutoStart by remember { mutableStateOf<String?>(null) }
    var selectedContact by remember { mutableStateOf<Contact?>(null) }
    // A notification tap whose chat is not in the local store
    // yet (cold start, envelope still syncing). Held until the
    // contact appears so the tap opens the chat itself, not
    // the chat list.
    var pendingChatId by remember { mutableStateOf<String?>(null) }
    var profileContact by remember { mutableStateOf<Contact?>(null) }
    var mediaChat by remember { mutableStateOf<String?>(null) }
    var mediaTab by remember { mutableIntStateOf(0) }
    var documentsOpen by remember { mutableStateOf(false) }
    var jumpMessageId by remember { mutableStateOf<String?>(null) }
    val callState by app.callManager.state.collectAsState()
    // Share state for the eye button's live dot. Share controls
    // live only inside the eye (Share) screen — no floating bar
    // over the app — so the dot on the eye is the one outside
    // sign that a share is running. The engine is created the
    // first time Share opens; keying remember on it picks the
    // engine up when it appears.
    val shareEngine = app.currentShareEngine()
    val shareState by remember(shareEngine) {
        shareEngine?.state ?: kotlinx.coroutines.flow.MutableStateFlow(com.example.app.share.ShareEngine.State.IDLE)
    }.collectAsState()
    // The eye's red pupil shows only while a camera/screen
    // share is actually live — not while it is still starting,
    // and never when no share is running.
    val shareLive = shareState == com.example.app.share.ShareEngine.State.LIVE
    val updateState by app.updateManager.state.collectAsState()
    val showCallTimer by app.callPrefsStore.showCallTimer.collectAsState(initial = true)
    // Minimised call: the call keeps running (foreground service)
    // while the user is back in the app; the mini bar brings the
    // call screen back.
    var callMinimized by remember { mutableStateOf(false) }
    var callAutoAnswer by remember { mutableStateOf(false) }
    LaunchedEffect(callState.phase) {
        when (callState.phase) {
            com.example.app.call.CallPhase.INCOMING,
            com.example.app.call.CallPhase.ENDED,
            com.example.app.call.CallPhase.IDLE -> callMinimized = false
            else -> app.callManager.ensureCallService()
        }
        if (callState.phase != com.example.app.call.CallPhase.INCOMING) callAutoAnswer = false
    }
    var pendingCall by remember { mutableStateOf<PendingCall?>(null) }
    fun dispatchCall(call: PendingCall) {
        if (call.groupChatId.isNotBlank()) {
            app.callManager.startGroup(call.groupChatId, call.name, call.members, call.video)
        } else {
            app.callManager.start(call.peer, call.name, call.video)
        }
    }
    val callPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {
        val call = pendingCall
        pendingCall = null
        // Bluetooth permission only affects audio routing, so it
        // must never block the call itself.
        if (call != null) {
            val micOk = androidx.core.content.ContextCompat.checkSelfPermission(app.applicationContext, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val cameraOk = !call.video || androidx.core.content.ContextCompat.checkSelfPermission(app.applicationContext, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (micOk && cameraOk) dispatchCall(call)
        }
    }
    fun launchCall(call: PendingCall) {
        val needed = mutableListOf(android.Manifest.permission.RECORD_AUDIO)
        if (call.video) needed += android.Manifest.permission.CAMERA
        if (android.os.Build.VERSION.SDK_INT >= 31) needed += android.Manifest.permission.BLUETOOTH_CONNECT
        val missing = needed.filter { androidx.core.content.ContextCompat.checkSelfPermission(app.applicationContext, it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) dispatchCall(call)
        else { pendingCall = call; callPermissionLauncher.launch(missing.toTypedArray()) }
    }
    fun startCall(peer: String, name: String, video: Boolean) {
        launchCall(PendingCall(peer = peer, name = name, video = video))
    }
    fun startGroupCall(contact: com.example.app.data.model.Contact, video: Boolean) {
        launchCall(
            PendingCall(
                peer = contact.chatId,
                name = contact.name,
                video = video,
                groupChatId = contact.chatId,
                members = contact.members,
            ),
        )
    }
    var groupCreateOpen by remember { mutableStateOf(false) }
    var homeTab by remember { mutableIntStateOf(0) }
    // Let AvatarImage decrypt profile/group photos anywhere.
    LaunchedEffect(Unit) { com.example.app.ui.components.PhotoLoader.repository.value = app.chatRepository }
    var searchProfile by remember { mutableStateOf<Contact?>(null) }
    var groupInvite by remember { mutableStateOf("") }
    var initialUsername by remember { mutableStateOf("") }
    // Notifications appear as a small toast sliding down from the top.
    val scope = rememberCoroutineScope()
    // Reads a picked document's bytes. The picker list can
    // hold a file that moved or was deleted after the scan;
    // its content URI then fails with ENOENT. When the scan
    // recorded a real path, fall back to reading that path
    // directly (all-files access makes it readable).
    fun readDocumentBytes(uri: android.net.Uri, path: String): ByteArray {
        val context = app.applicationContext
        try {
            return context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read file.")
        } catch (e: java.io.FileNotFoundException) {
            if (path.isNotBlank()) {
                val file = java.io.File(path)
                if (file.exists()) return file.readBytes()
            }
            throw e
        }
    }
    fun documentSendFailure(e: Throwable) {
        if (e is java.io.FileNotFoundException) {
            // Stale picker entry: refresh the scan so the
            // dead entry disappears, and say what happened
            // instead of showing the raw ENOENT text.
            com.example.app.data.local.DeviceMediaCache.warmUp(app.applicationContext, force = true)
            TabutToast.show("This file moved or was deleted. The list is refreshing — tap it again.")
        } else {
            TabutToast.show(e.message ?: "Could not send document.")
        }
    }
    val documentPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        val contact = selectedContact
        if (uri != null && contact != null) scope.launch {
            runCatching {
                val context = app.applicationContext
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val bytes = readDocumentBytes(uri, "")
                var name = "document"
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index >= 0 && cursor.moveToFirst()) name = cursor.getString(index) ?: name
                }
                app.chatRepository.sendMedia(contact.username, contact.chatId, bytes, mime, name, com.example.app.data.model.MessageKind.DOCUMENT) {}
            }.onFailure { documentSendFailure(it) }
        }
    }

    LaunchedEffect(Unit) {
        app.chatRepository.warnings.collect { TabutToast.show(it) }
    }

    LaunchedEffect(session?.token) {
        if (session == null) {
            selectedContact = null
            searchOpen = false
        } else {
            // Pre-scan documents/photos/videos in the background
            // (only when permission was already granted) so the
            // pickers open with files ready, no loading screen.
            com.example.app.data.local.DeviceMediaCache.warmUp(app.applicationContext)
        }
    }

    LaunchedEffect(session?.token, appLockState.enabled) {
        locked = session != null && appLockState.enabled
    }

    DisposableEffect(lifecycleOwner, session?.token, appLockState.enabled, appLockState.delaySeconds) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> backgroundAt = SystemClock.elapsedRealtime()
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> wasBackgrounded = true
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    // Returning after the app was closed or
                    // minimised from Black Hole or Share: leave
                    // those surfaces, land on Chats with the All
                    // filter, and Black Hole is locked again
                    // (its verified state dies with the route).
                    // A live share keeps running — the floating
                    // share bar brings it back; only Stop ends it.
                    if (wasBackgrounded) {
                        wasBackgrounded = false
                        if (blackHoleOpen || shareOpen || selectedContact?.hidden == true) {
                            blackHoleOpen = false
                            shareOpen = false
                            shareLink = ""
                            shareAutoStart = null
                            if (selectedContact?.hidden == true) {
                                selectedContact = null
                                jumpMessageId = null
                            }
                            homeTab = 0
                            homeResetNonce++
                        }
                    }
                }
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    // No media re-scan on every resume: the
                    // cache refreshes on login and when a
                    // picker opens, so returning to the app
                    // stays instant.
                    if (session != null && appLockState.enabled) {
                        val elapsed = if (backgroundAt > 0) SystemClock.elapsedRealtime() - backgroundAt else Long.MAX_VALUE
                        if (appLockState.delaySeconds <= 0 || elapsed >= appLockState.delaySeconds * 1000L) locked = true
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(deepLink, session?.token, repoOwner) {
        val link = deepLink ?: return@LaunchedEffect
        // Update notification tap: show the install sheet.
        if (link == "tabut://update") {
            app.updateManager.showInstallModal()
            app.consumeDeepLink()
            return@LaunchedEffect
        }
        if (session == null) return@LaunchedEffect
        val username = QrCodes.parseUser(link)
        val groupCode = QrCodes.parseGroupInvite(link)
        // Notification tap: tabut://chat/<chatId> opens that chat.
        if (link == "tabut://call") {
            callMinimized = false
            app.consumeDeepLink()
            return@LaunchedEffect
        }
        // Incoming-call notification's Answer button.
        if (link == "tabut://call/answer") {
            callMinimized = false
            callAutoAnswer = true
            app.consumeDeepLink()
            return@LaunchedEffect
        }
        val chatId = if (link.startsWith("tabut://chat/")) {
            android.net.Uri.decode(link.removePrefix("tabut://chat/")).takeIf { it.isNotBlank() }
        } else null
        when {
            chatId != null -> {
                // Hand the tap to the pending-open effect below,
                // which waits for the contact to exist. Looking
                // it up once here dropped cold-start taps on
                // Home whenever the stored envelope had not
                // synced yet.
                pendingChatId = chatId
            }
            QrCodes.parseShareLink(link) != null -> { shareLink = link; shareOpen = true }
            groupCode != null -> { groupInvite = groupCode; groupCreateOpen = true }
            username != null -> { initialUsername = username; searchOpen = true }
        }
        app.consumeDeepLink()
    }

    // Opens the chat a notification tap asked for, as soon as
    // its contact exists locally. Gives up after 30 seconds
    // (deleted chat, wrong account) instead of opening a chat
    // out of nowhere minutes later.
    LaunchedEffect(pendingChatId, repoOwner, session?.token) {
        val target = pendingChatId ?: return@LaunchedEffect
        if (session == null || repoOwner.isBlank()) return@LaunchedEffect
        withTimeoutOrNull(30_000L) {
            app.chatRepository.contactFlow(target).collect { contact ->
                if (contact != null) {
                    if (!contact.hidden) {
                        selectedContact = contact
                        blackHoleOpen = false
                        shareOpen = false
                        shareLink = ""
                        shareAutoStart = null
                        profileContact = null
                        searchProfile = null
                        mediaChat = null
                        documentsOpen = false
                        jumpMessageId = null
                    }
                    pendingChatId = null
                }
            }
        }
        if (pendingChatId == target) pendingChatId = null
    }

    // Ask once per login for the permissions that make message
    // notifications audible and Bluetooth call routing work.
    val systemPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) { }
    LaunchedEffect(session?.token) {
        if (session == null) return@LaunchedEffect
        val needed = mutableListOf<String>()
        if (android.os.Build.VERSION.SDK_INT >= 33) needed += android.Manifest.permission.POST_NOTIFICATIONS
        if (android.os.Build.VERSION.SDK_INT >= 31) needed += android.Manifest.permission.BLUETOOTH_CONNECT
        val missing = needed.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(app.applicationContext, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) systemPermissionLauncher.launch(missing.toTypedArray())
    }

    // System back walks the same path as the on-screen back arrows.
    // Home is the root: back there is left to the system (exit).
    BackHandler(
        enabled = session != null && !locked &&
            (callState.phase == com.example.app.call.CallPhase.IDLE || callMinimized) &&
            (blackHoleOpen || documentsOpen || mediaChat != null || profileContact != null || searchProfile != null || shareOpen ||
                selectedContact != null || qrScanOpen || deviceScanOpen || groupCreateOpen || searchOpen),
    ) {
        when {
            blackHoleOpen -> blackHoleOpen = false
            documentsOpen -> documentsOpen = false
            mediaChat != null -> mediaChat = null
            searchProfile != null -> searchProfile = null
            profileContact != null -> profileContact = null
            shareOpen -> { shareOpen = false; shareLink = ""; shareAutoStart = null }
            selectedContact != null -> { selectedContact = null; jumpMessageId = null }
            qrScanOpen -> qrScanOpen = false
            deviceScanOpen -> deviceScanOpen = false
            groupCreateOpen -> { groupCreateOpen = false; groupInvite = "" }
            searchOpen -> { searchOpen = false; initialUsername = "" }
        }
    }
    BackHandler(enabled = session == null && (recoveryOpen || authOpen)) {
        if (recoveryOpen) recoveryOpen = false else authOpen = false
    }
    // Recovery words are mandatory: Back cannot bypass the
    // set-words step while it is pending.
    BackHandler(enabled = pendingRecovery) { }

    val routeKey = when {
        !initialized -> "splash"
        // Session exists but recovery words are not set yet
        // (new account, or old account that never set them):
        // hold on the auth screen's set-words step.
        pendingRecovery -> "auth"
        session == null -> when {
            recoveryOpen -> "recovery"
            authOpen -> "auth"
            else -> "welcome"
        }
        blackHoleOpen -> "blackhole"
        documentsOpen -> "documents"
        mediaChat != null -> "media"
        profileContact != null || searchProfile != null -> "profile"
        shareOpen -> "share"
        selectedContact != null -> "chat"
        qrScanOpen -> "qrscan"
        deviceScanOpen -> "devicescan"
        groupCreateOpen -> "home"
        searchOpen -> "search"
        else -> "home"
    }

    // Screen protect: while a protected chat is on screen —
    // the chat itself, its profile, its media/files, or a
    // call with that chat — the window is FLAG_SECURE, so
    // Android blocks screenshots, screen recording and the
    // recents thumbnail for it. Leaving the chat clears it.
    val screenProtect by app.chatRepository.screenProtect.collectAsState()
    val callChatId = when {
        callState.phase == com.example.app.call.CallPhase.IDLE -> null
        callState.peer.startsWith("group-") -> callState.peer
        callState.peer.isNotBlank() -> "live-${callState.peer}"
        else -> null
    }
    val secureChatId = when (routeKey) {
        "chat" -> selectedContact?.chatId
        "profile" -> (profileContact ?: searchProfile)?.chatId
        "media" -> mediaChat
        else -> null
    } ?: callChatId
    val screenSecure = secureChatId != null && secureChatId in screenProtect
    val rootView = LocalView.current
    SideEffect {
        val window = (rootView.context as? android.app.Activity)?.window
        if (window != null) {
            if (screenSecure) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    TabutTheme(mode) {
        Scaffold(
            snackbarHost = {},
            containerColor = MaterialTheme.colorScheme.background,
            // Screens run their own Scaffolds and consume the system-bar
            // insets themselves; consuming them here too left a blank
            // strip at the top of every page.
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                AnimatedContent(
                    targetState = routeKey,
                    transitionSpec = {
                        // Fast navigation: 180ms fade with a whisper of
                        // slide, so screens feel instant, not floaty.
                        (slideInHorizontally(androidx.compose.animation.core.tween(180)) { it / 10 } +
                            fadeIn(androidx.compose.animation.core.tween(180))) togetherWith
                            (slideOutHorizontally(androidx.compose.animation.core.tween(150)) { -it / 10 } +
                                fadeOut(androidx.compose.animation.core.tween(150)))
                    },
                    label = "routeTransition",
                ) { route ->
                when (route) {
                    "splash" -> SplashScreen()
                    "recovery" -> RecoveryScreen(app.api, onBack = { recoveryOpen = false })
                    "auth" -> AuthScreen(
                        auth = app.authRepository,
                        api = app.api,
                        onSignedIn = { authOpen = false },
                        onRecovery = { recoveryOpen = true },
                    )
                    "welcome" -> WelcomeScreen { authOpen = true }
                    "blackhole" -> session?.let { com.example.app.ui.screens.BlackHoleScreen(
                        repository = app.chatRepository,
                        api = app.api,
                        username = it.username,
                        token = it.token,
                        onBack = { blackHoleOpen = false },
                        onOpenChat = { selectedContact = it; blackHoleOpen = false },
                        onNavigate = { tab -> homeTab = tab; blackHoleOpen = false },
                    ) }
                    "documents" -> com.example.app.ui.screens.MediaFilesScreen(
                        repository = app.chatRepository,
                        chatId = null,
                        initialTab = 0,
                        onBrowse = { documentsOpen = false; documentPicker.launch(arrayOf("*/*")) },
                        onPick = { uri, name, path ->
                            documentsOpen = false
                            val contact = selectedContact
                            if (contact != null) scope.launch {
                                runCatching {
                                    val context = app.applicationContext
                                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                                    val bytes = readDocumentBytes(uri, path)
                                    app.chatRepository.sendMedia(contact.username, contact.chatId, bytes, mime, name, com.example.app.data.model.MessageKind.DOCUMENT) {}
                                }.onFailure { documentSendFailure(it) }
                            }
                        },
                        onBack = { documentsOpen = false },
                    )
                    "media" -> com.example.app.ui.screens.MediaFilesScreen(
                        repository = app.chatRepository,
                        chatId = mediaChat,
                        initialTab = mediaTab,
                        onBack = { mediaChat = null },
                    )
                    "profile" -> (profileContact ?: searchProfile)?.let { profile -> session?.let { currentSession -> com.example.app.ui.screens.ProfileScreen(
                        initialContact = profile,
                        session = currentSession,
                        repository = app.chatRepository,
                        api = app.api,
                        onBack = { profileContact = null; searchProfile = null },
                        onOpenChat = { selectedContact = it; profileContact = null; searchProfile = null; jumpMessageId = null },
                        onOpenPinned = { contact, id -> selectedContact = contact; profileContact = null; searchProfile = null; jumpMessageId = id },
                        onOpenMedia = { chat, tab -> mediaChat = chat; mediaTab = tab; profileContact = null; searchProfile = null },
                        onCall = { video ->
                            if (profile.username.isNotBlank()) startCall(profile.username, profile.name, video)
                        },
                    ) } }
                    "share" -> session?.let {
                        // One Share page: Screen/Camera pills and the
                        // Share/Join tabs live on it, no hub page.
                        com.example.app.share.ShareScreen(
                            session = it,
                            repository = app.chatRepository,
                            api = app.api,
                            engine = app.shareEngine(it),
                            initialLink = shareLink,
                            autoStart = shareAutoStart,
                            onBack = { shareOpen = false; shareLink = ""; shareAutoStart = null },
                        )
                    }
                    "chat" -> selectedContact?.let { contact -> session?.let { currentSession -> ChatScreen(
                        initialContact = contact,
                        session = currentSession,
                        repository = app.chatRepository,
                        onOpenShare = { shareOpen = true },
                        onJoinShareLink = { link -> shareAutoStart = null; shareLink = link; shareOpen = true },
                        onOpenDocuments = { documentsOpen = true },
                        onOpenProfile = { profileContact = contact },
                        onOpenMedia = { chat, tab -> mediaChat = chat; mediaTab = tab },
                        onCall = { video ->
                            // Group contacts carry the group id as
                            // their username, so the kind — not the
                            // username — decides how the call starts.
                            when (contact.kind) {
                                "group" -> startGroupCall(contact, video)
                                "chat" -> if (contact.username.isNotBlank()) startCall(contact.username, contact.name, video)
                                else -> Unit
                            }
                        },
                        initialJumpMessageId = jumpMessageId,
                        onBack = { selectedContact = null; jumpMessageId = null },
                    ) } }
                    "qrscan" -> QrScanScreen(
                        onBack = { qrScanOpen = false },
                        onResult = { value ->
                            qrScanOpen = false
                            val username = QrCodes.parseUser(value)
                            val groupCode = QrCodes.parseGroupInvite(value)
                            when {
                                groupCode != null -> { groupInvite = groupCode; groupCreateOpen = true }
                                username != null -> { initialUsername = username; searchOpen = true }
                            }
                        },
                    )
                    "devicescan" -> com.example.app.ui.screens.DeviceLinkScanScreen(
                        api = app.api,
                        token = session?.token.orEmpty(),
                        onBack = { deviceScanOpen = false },
                        onLinked = {
                            deviceScanOpen = false
                            scope.launch { app.chatRepository.refreshDevices() }
                        },
                    )
                    "search" -> SearchScreen(
                        repository = app.chatRepository,
                        initialUsername = initialUsername,
                        onBack = { searchOpen = false; initialUsername = "" },
                        onOpenChat = { searchProfile = it; searchOpen = false },
                        onJoinGroup = { groupInvite = it; searchOpen = false; groupCreateOpen = true },
                    )
                    else -> session?.let { HomeScreen(
                        session = it,
                        repository = app.chatRepository,
                        themeStore = app.themeStore,
                        callPrefsStore = app.callPrefsStore,
                        api = app.api,
                        appLockStore = app.appLockStore,
                        authRepository = app.authRepository,
                        updateManager = app.updateManager,
                        onLogout = { scope.launch { app.authRepository.logout() } },
                        onOpenChat = { selectedContact = it },
                        onNewChat = { searchOpen = true },
                        onNewGroup = { groupInvite = ""; groupCreateOpen = true },
                        onScanQr = { qrScanOpen = true },
                        onScanDeviceCode = { deviceScanOpen = true },
                        onAccountDeleted = {
                            scope.launch {
                                val owner = session?.username.orEmpty()
                                app.chatRepository.deleteChatData(owner)
                                app.database.clearAllTables()
                                app.appLockStore.disable()
                                com.example.app.data.local.BlackHoleStore(app).clear()
                                app.authRepository.logout()
                            }
                        },
                        onOpenBlackHole = { blackHoleOpen = true },
                        onOpenSettings = {},
                        onOpenShare = { shareAutoStart = null; shareLink = ""; shareOpen = true },
                        shareLive = shareLive,
                        onOpenProfile = { searchProfile = it },
                        homeTab = homeTab,
                        onHomeTabChange = { homeTab = it },
                        resetNonce = homeResetNonce,
                    ) }
                }
                }
                if (locked && session != null) {
                    AppLockUnlockScreen(app.appLockStore) { locked = false }
                }
                // Calls draw above the app lock so an incoming call can
                // always be answered or declined.
                if (session != null && callState.phase != com.example.app.call.CallPhase.IDLE) {
                    if (callMinimized && !inPip) {
                        // Floating bar for a background call: tap to
                        // return, mute or end without opening it.
                        Surface(
                            modifier = Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = 96.dp, start = 14.dp, end = 14.dp).fillMaxWidth()
                                .clickableScale(0.99f) { callMinimized = false },
                            shape = RoundedCornerShape(18.dp),
                            color = AppColors.DarkSurface,
                            shadowElevation = 8.dp,
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(38.dp).clip(CircleShape).background(Color.White),
                                    contentAlignment = Alignment.Center,
                                ) { AvatarImage(callState.peer, callState.peerName, size = 38.dp) }
                                Spacer(Modifier.width(10.dp))
                                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                                    Text(callState.peerName, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.W700, maxLines = 1)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        com.example.app.ui.components.NetworkQualityDot(callState.networkQuality, callState.reconnecting)
                                        Text(
                                            when {
                                                callState.reconnecting -> "Reconnecting…"
                                                else -> when (callState.phase) {
                                                    com.example.app.call.CallPhase.DIALING -> "Ringing..."
                                                    com.example.app.call.CallPhase.CONNECTING -> "Connecting..."
                                                    com.example.app.call.CallPhase.CONNECTED ->
                                                        if (showCallTimer) com.example.app.call.formatCallDuration(callState.elapsedSeconds) else "In call"
                                                    else -> ""
                                                }
                                            },
                                            color = Color(0xFF9A9AA0),
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            modifier = Modifier.padding(start = 6.dp),
                                        )
                                    }
                                }
                                Box(
                                    Modifier.size(46.dp).clip(CircleShape).background(AppColors.DarkSurface)
                                        .clickable { app.callManager.toggleMute() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (callState.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                        if (callState.muted) "Unmute" else "Mute",
                                        Modifier.size(19.dp),
                                        tint = Color.White,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    Modifier.size(46.dp).clip(CircleShape).background(TabutColors.CallRed)
                                        .clickable { app.callManager.hangUp() },
                                    contentAlignment = Alignment.Center,
                                ) { Icon(Icons.Rounded.CallEnd, "End call", Modifier.size(19.dp), tint = Color.White) }
                            }
                        }
                    } else {
                        Box(Modifier.fillMaxSize()) {
                            com.example.app.ui.screens.CallScreen(
                                callState,
                                app.callManager,
                                onMinimize = { callMinimized = true },
                                pipMode = inPip,
                                showTimer = showCallTimer,
                                autoAnswer = callAutoAnswer,
                            )
                        }
                    }
                }
                // No floating share bar: a live share keeps
                // running after Back, but everything about it —
                // preview, link, Stop — stays inside the eye
                // (Share) screen. The eye button carries a red
                // dot while a share is live.
                // Small call timer at the top centre of the app
                // while a call runs in the background of the app:
                // plain text, no background. Settings can turn it off.
                if (session != null && showCallTimer && callMinimized && !inPip &&
                    callState.phase in listOf(
                        com.example.app.call.CallPhase.DIALING,
                        com.example.app.call.CallPhase.CONNECTING,
                        com.example.app.call.CallPhase.CONNECTED,
                    )
                ) {
                    Row(
                        Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        com.example.app.ui.components.NetworkQualityDot(callState.networkQuality, callState.reconnecting)
                        Text(
                            when {
                                callState.reconnecting -> "Reconnecting…"
                                else -> when (callState.phase) {
                                    com.example.app.call.CallPhase.DIALING -> "Ringing..."
                                    com.example.app.call.CallPhase.CONNECTING -> "Connecting..."
                                    else -> com.example.app.call.formatCallDuration(callState.elapsedSeconds)
                                }
                            },
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.W600,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
                if (groupCreateOpen) {
                    session?.let { currentSession ->
                        com.example.app.ui.components.TabutBottomSheet(onDismiss = { groupCreateOpen = false; groupInvite = "" }) {
                            com.example.app.ui.screens.GroupCreateContent(
                                session = currentSession,
                                repository = app.chatRepository,
                                initialInvite = groupInvite,
                                onCreated = { selectedContact = it; groupCreateOpen = false; groupInvite = "" },
                            )
                        }
                    }
                }
                // A downloaded update offers its install sheet as
                // soon as it is ready, wherever the user is. It
                // never covers an active call or the app lock.
                if (initialized &&
                    updateState.phase == UpdatePhase.READY &&
                    !updateState.installModalDismissed &&
                    !locked &&
                    callState.phase == com.example.app.call.CallPhase.IDLE
                ) {
                    UpdateInstallSheet(app.updateManager) {
                        app.updateManager.dismissInstallModal()
                    }
                }
                TopToastHost()
            }
        }
    }
}

/** A call waiting for its microphone/camera permissions. */
private data class PendingCall(
    val peer: String,
    val name: String,
    val video: Boolean,
    val groupChatId: String = "",
    val members: List<String> = emptyList(),
)

@Composable
private fun SplashScreen() {
    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        TabutLogo(size = screenWidthPercent(40f).coerceAtMost(170.dp), forceWhite = true)
    }
}
