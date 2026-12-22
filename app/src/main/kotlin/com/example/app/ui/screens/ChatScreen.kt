package com.example.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.core.content.ContextCompat
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.imePadding
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.ui.graphics.graphicsLayer
import android.media.MediaPlayer
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.app.data.model.ChatMessage
import com.example.app.data.model.Contact
import com.example.app.data.model.DeliveryStatus
import com.example.app.data.model.MessageKind
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiConfig
import com.example.app.data.repository.ChatRepository
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.SearchPill
import com.example.app.ui.components.SystemPill
import com.example.app.ui.components.TabutAvatar
import com.example.app.ui.components.formatLastSeen
import com.example.app.ui.components.formatTime
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.theme.destructiveRed
import com.example.app.ui.theme.replyQuoteBackground
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.key
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.example.app.ui.components.clickableScale
import com.example.app.ui.components.tabutFilledInputColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    initialContact: Contact,
    session: Session,
    repository: ChatRepository,
    onBack: () -> Unit,
    onOpenGroupInfo: (Contact) -> Unit = {},
    onOpenShare: () -> Unit = {},
    onJoinShareLink: (String) -> Unit = {},
    onOpenDocuments: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenMedia: (String, Int) -> Unit = { _, _ -> },
    onCall: (Boolean) -> Unit = {},
    initialJumpMessageId: String? = null,
) {
    val owner by repository.owner.collectAsState()
    val liveContact by remember(owner, initialContact.chatId) { repository.contactFlow(initialContact.chatId) }.collectAsState(initial = initialContact)
    val contact = liveContact ?: initialContact
    var groupInfoOpen by remember { mutableStateOf(false) }
    var photoManagerOpen by remember { mutableStateOf(false) }
    var videoManagerOpen by remember { mutableStateOf(false) }
    var contactsManagerOpen by remember { mutableStateOf(false) }
    var repeaterOpen by remember { mutableStateOf(false) }
    var insertDraft by remember { mutableStateOf<String?>(null) }
    var editorUri by remember { mutableStateOf<Uri?>(null) }
    // Windowed history (v4.2.6): open on the newest 120
    // messages and grow the window as the user scrolls
    // up, instead of decoding the whole chat every time.
    var messageLimit by remember(contact.chatId) { mutableIntStateOf(120) }
    // Kept in plain state (not collectAsState on a flow
    // that changes with the limit) so growing the window
    // never flashes an empty chat or loses scroll place.
    var messages by remember(owner, contact.chatId) { mutableStateOf<List<ChatMessage>>(emptyList()) }
    LaunchedEffect(owner, contact.chatId, messageLimit) {
        repository.messagesWindow(contact.chatId, messageLimit).collect { messages = it }
    }
    // Screen-protect changes are silent: older builds left
    // "Screen protect turned on/off" pills in the timeline —
    // keep those out of the list too.
    val visibleMessages = remember(messages) {
        messages.filterNot {
            it.kind == MessageKind.SYSTEM &&
                (it.text == "Screen protect turned on" || it.text == "Screen protect turned off")
        }
    }
    val reversedMessages = remember(visibleMessages) { visibleMessages.asReversed() }
    // Reply quotes resolve their sender from the original
    // message itself: the stored replyMine flag is relative
    // to whoever sent the reply, so reading it directly
    // named the wrong person on every incoming reply.
    val messagesById = remember(messages) { messages.associateBy { it.id } }
    var lastTypingSentAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Only THIS chat's online/last-seen (v4.2.9): the
    // whole presence map changes on every batch poll,
    // and collecting it redrew the entire chat screen
    // every 20 seconds. These emit only on real change.
    val peerOnline by remember(contact.username) {
        repository.presence.map { it[contact.username] == true }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val peerLastSeen by remember(contact.username) {
        repository.lastSeen.map { it[contact.username] }.distinctUntilChanged()
    }.collectAsState(initial = null)
    // Presence poll (v3.15.3): frames only announce changes, so
    // ask directly while this chat is open — a peer already
    // active on web must show Online + the green dot at once.
    LaunchedEffect(contact.username, contact.kind) {
        if (contact.kind != "chat") return@LaunchedEffect
        while (true) {
            repository.refreshPresence(contact.username)
            kotlinx.coroutines.delay(20_000)
        }
    }
    var restoreDraft by remember { mutableStateOf<String?>(null) }
    var reply by remember { mutableStateOf<ChatMessage?>(null) }
    var selectedMessage by remember { mutableStateOf<ChatMessage?>(null) }
    // Where the selected bubble sits on screen, so the reaction
    // bar can float right next to it while everything else blurs.
    var selectedRect by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(selectedMessage?.id) { if (selectedMessage == null) selectedRect = null }
    var viewingMedia by remember { mutableStateOf<ChatMessage?>(null) }
    // The message waiting for a forward destination, and the
    // chat list the forward sheet picks from.
    var forwardTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var forwardSearch by remember { mutableStateOf("") }
    val allContacts by remember(owner) { repository.contacts() }.collectAsState(initial = emptyList())
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf("") }
    var showTimerMenu by remember { mutableStateOf(false) }
    val disappearing by repository.disappearing.collectAsState()
    val disappearingSeconds = disappearing[contact.chatId] ?: 0
    val screenProtect by repository.screenProtect.collectAsState()
    val screenProtected = contact.chatId in screenProtect
    // Pinned messages, newest pin first (the store keeps
    // them in pin order). The bar at the top and the pin
    // badge on each pinned bubble read from this; the live
    // message objects are used so an edited pin shows its
    // current text, and a pin whose message was deleted
    // drops out on its own.
    var pins by remember(contact.chatId) { mutableStateOf(repository.pinned(contact.chatId)) }
    val displayPins = remember(pins, messages) {
        // Live copy when it is inside the loaded window,
        // the stored pin snapshot when it is older than
        // the window — the bar must not lose old pins.
        pins.map { pin -> messages.firstOrNull { it.id == pin.id } ?: pin }
            .filter { it.deletedBy == null }
    }
    val pinnedIds = remember(displayPins) { displayPins.map { it.id }.toSet() }
    // Which pin the top bar shows. It starts on the newest
    // pin; each tap jumps to the shown pin and moves the
    // bar to the previous (older) one, wrapping back to
    // the newest after the oldest.
    var pinCycle by remember(contact.chatId) { mutableIntStateOf(0) }
    LaunchedEffect(displayPins.firstOrNull()?.id) { pinCycle = 0 }
    // The last pin the bar showed, kept so unpinning the
    // final pin still shrinks the bar away with its
    // content visible instead of blinking out empty.
    var lastBarPin by remember(contact.chatId) { mutableStateOf<ChatMessage?>(null) }
    LaunchedEffect(displayPins, pinCycle) {
        displayPins.getOrNull(pinCycle.coerceIn(0, displayPins.lastIndex.coerceAtLeast(0)))
            ?.let { lastBarPin = it }
    }
    // The bubble a pin jump landed on flashes briefly so
    // the eye finds it; the nonce restarts the flash even
    // when the same pin is tapped twice.
    var highlightedId by remember { mutableStateOf<String?>(null) }
    var highlightNonce by remember { mutableIntStateOf(0) }
    LaunchedEffect(highlightNonce) {
        if (highlightNonce > 0) {
            delay(1900)
            highlightedId = null
        }
    }
    val clipboard = LocalClipboardManager.current
    var uploadProgress by remember { mutableStateOf(-1) }
    var sending by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var recordingPaused by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var amplitudes by remember { mutableStateOf(listOf<Float>()) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<java.io.File?>(null) }
    var pendingRecord by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var currentKind by remember { mutableStateOf(contact.kind) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val readIds = remember { mutableSetOf<String>() }

    DisposableEffect(contact.chatId) {
        ChatRepository.currentOpenChatId = contact.chatId
        com.example.app.notify.MessageNotifier.cancelMessage(context, contact.chatId)
        onDispose { ChatRepository.currentOpenChatId = null }
    }

    LaunchedEffect(contact.username) {
        if (contact.username.isNotBlank()) repository.warmPeerKey(contact.username)
    }

    LaunchedEffect(contact.chatId, disappearingSeconds) {
        repository.pruneExpired(contact.chatId, disappearingSeconds)
        while (disappearingSeconds > 0) {
            delay(30_000)
            repository.pruneExpired(contact.chatId, disappearingSeconds)
        }
    }

    var jumpTargetId by remember { mutableStateOf(initialJumpMessageId) }
    // An initial jump (profile pinned list, search) may
    // target a message older than the first window.
    LaunchedEffect(initialJumpMessageId) {
        val target = initialJumpMessageId ?: return@LaunchedEffect
        repository.windowLimitForMessage(contact.chatId, target, messageLimit)
            ?.let { if (it > messageLimit) messageLimit = it }
    }
    // Scrolling up near the top of the loaded window
    // grows it by another page of older messages. In
    // this reversed list the oldest loaded message is
    // the highest index.
    LaunchedEffect(listState, messages.size, messageLimit) {
        androidx.compose.runtime.snapshotFlow { listState.layoutInfo }
            .collect { info ->
                val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                if (messages.size >= messageLimit && info.totalItemsCount > 0 &&
                    lastVisible >= info.totalItemsCount - 30
                ) {
                    messageLimit += 120
                }
            }
    }
    LaunchedEffect(jumpTargetId, visibleMessages.size) {
        val target = jumpTargetId
        if (target != null) {
            val index = visibleMessages.indexOfFirst { it.id == target }
            // +1: the typing indicator occupies LazyColumn
            // index 0, so every message sits one slot later.
            if (index >= 0) listState.animateScrollToItem(visibleMessages.size - index)
        }
    }

    // Jump to one message (a pinned-message tap): glide
    // the list to it, flash its bubble, and pause the
    // keep-at-bottom pinning until the user scrolls back
    // down themselves (jumpTargetId does that).
    fun jumpToMessage(id: String) {
        jumpTargetId = id
        highlightedId = id
        highlightNonce++
        val reversedIndex = reversedMessages.indexOfFirst { it.id == id }
        if (reversedIndex >= 0) {
            scope.launch { listState.animateScrollToItem(reversedIndex + 1) }
        } else {
            // Older than the loaded window: grow the window
            // until it reaches the message; the jump effect
            // above scrolls once it lands in the list.
            scope.launch {
                repository.windowLimitForMessage(contact.chatId, id, messageLimit)
                    ?.let { if (it > messageLimit) messageLimit = it }
            }
        }
    }

    // Keep the conversation pinned to the newest message: a new
    // message arriving or being sent, the other side typing,
    // me typing, or the keyboard opening all glide the list to
    // the very bottom (index 0 in this reversed list) and hold
    // it there. A pinned-message jump pauses the pinning until
    // the user scrolls back to the bottom themselves.
    // Who is typing in this chat: the peer in a 1:1, or any
    // other member in a group. Drives the header line, the
    // dots bubble, and the keep-at-bottom glide.
    // Only who is typing IN THIS CHAT (v4.2.9), for the
    // same reason as peerOnline above.
    val typingNames by remember(contact.chatId, contact.kind, contact.members, session.username) {
        repository.typingFrom.map { typing ->
            if (contact.kind == "group") {
                contact.members.filter { it != session.username && it in typing }
            } else if (typing.contains(contact.username)) {
                listOf(contact.username)
            } else {
                emptyList()
            }
        }.distinctUntilChanged()
    }.collectAsState(initial = emptyList())
    val peerTyping = typingNames.isNotEmpty()
    val newestMessageId = messages.lastOrNull()?.id
    LaunchedEffect(newestMessageId, peerTyping) {
        if (jumpTargetId == null && messages.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }
    // Keyboard opening glides to the bottom too — read
    // through snapshotFlow (v4.2.9) so every frame of
    // the keyboard animation does not redraw the whole
    // chat screen.
    val imeInsets = androidx.compose.foundation.layout.WindowInsets.ime
    val imeDensity = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(listState, imeInsets, imeDensity) {
        androidx.compose.runtime.snapshotFlow { imeInsets.getBottom(imeDensity) > 0 }
            .distinctUntilChanged()
            .collect { keyboardOpen ->
                if (keyboardOpen && jumpTargetId == null) {
                    listState.animateScrollToItem(0)
                }
            }
    }
    LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }.collect { atBottom -> if (atBottom) jumpTargetId = null }
    }

    // Group nicknames for the sender label on group bubbles.
    var groupNicknames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(contact.chatId) {
        if (contact.kind == "group") {
            runCatching { groupNicknames = repository.groupDetails(contact.chatId.removePrefix("group-")).nicknames }
        }
    }
    val typingLabel = when {
        typingNames.isEmpty() -> null
        contact.kind != "group" -> "typing…"
        typingNames.size == 1 -> {
            val who = typingNames.first()
            "${groupNicknames[who.lowercase()] ?: who} is typing…"
        }
        else -> "typing…"
    }

    // Opening the chat marks it read: badge cleared, seen
    // receipts sent. Keyed on the live unread count as well
    // as the messages, so a badge left stuck by older builds
    // (incoming stored as READ, mark-read never ran) heals
    // the first time the chat opens.
    // Only mark read while the app is actually on screen
    // (v4.3.4): this effect kept running with the app
    // minimized (composition retained, socket delivering),
    // so a message arriving in the still-open chat was
    // marked read and its notification cancelled before the
    // user ever saw it. Returning to the foreground re-runs
    // the effect (lifecycleState key) and onAppForeground
    // marks the chat read then.
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(messages, contact.unread, lifecycleState) {
        if (!lifecycleState.isAtLeast(Lifecycle.State.STARTED)) return@LaunchedEffect
        val needsRead = contact.unread > 0 ||
            messages.any { !it.mine && it.status != DeliveryStatus.READ && it.id !in readIds }
        if (needsRead) {
            repository.markChatRead(contact.chatId)
            readIds.addAll(messages.filter { !it.mine }.map { it.id })
        }
    }

    // Messages that arrived undecryptable get another chance
    // now that keys may have settled; anything still stuck
    // asks the sender for a resend. Keep asking every 30s
    // while this chat is open (v4.4.1): one lost request, or
    // a sender who was offline when it was sent, must not
    // leave the bubble stuck until the chat is reopened.
    // The repository throttles requests per message to the
    // same 30s, so this never spams the sender.
    LaunchedEffect(contact.chatId) {
        while (true) {
            repository.retryDecryptFailed(contact.chatId)
            delay(30_000)
        }
    }

    // Media arrives ready to open: anything whose file is not
    // on this phone yet (arrived while the app was closed, or
    // an earlier download dropped) downloads now, in the
    // background, so a tap always opens it.
    LaunchedEffect(messages) {
        messages.forEach { message ->
            if (message.mediaId != null && message.deletedBy == null && !message.mediaUnavailable &&
                (message.mediaPath == null || !java.io.File(message.mediaPath).exists())
            ) {
                scope.launch { repository.ensureMedia(message) }
            }
        }
    }

    var attachOpen by remember { mutableStateOf(false) }
    var stickerOpen by remember { mutableStateOf(false) }
    var drawingOpen by remember { mutableStateOf(false) }

    // Tabut's own camera (CameraScreen) — never the phone's
    // default camera app. Shots go through the photo editor.
    var cameraOpen by remember { mutableStateOf(false) }

    // Any full-screen page or sheet opened from the chat
    // (camera, photo/video/contacts managers, drawing,
    // editor, media viewer, attach/sticker sheets) closes
    // the keyboard first — it must never sit over the page
    // that just opened (v4.2.3).
    val focusManager = LocalFocusManager.current
    val rootView = LocalView.current
    val overlayOpen = cameraOpen || photoManagerOpen || videoManagerOpen ||
        contactsManagerOpen || drawingOpen || editorUri != null ||
        viewingMedia != null || attachOpen || stickerOpen
    LaunchedEffect(overlayOpen) {
        if (overlayOpen) {
            focusManager.clearFocus()
            androidx.core.view.ViewCompat.getWindowInsetsController(rootView)
                ?.hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
    }

    // System back closes one layer at a time, topmost first:
    // media viewer, editor, pickers, camera, panels, selection,
    // then the reply quote — only then does back leave the chat.
    androidx.activity.compose.BackHandler(
        enabled = viewingMedia != null || cameraOpen || drawingOpen || stickerOpen || attachOpen || groupInfoOpen || photoManagerOpen || videoManagerOpen || contactsManagerOpen || editorUri != null || selectedMessage != null || reply != null || forwardTarget != null,
    ) {
        when {
            viewingMedia != null -> viewingMedia = null
            editorUri != null -> editorUri = null
            photoManagerOpen -> photoManagerOpen = false
            videoManagerOpen -> videoManagerOpen = false
            contactsManagerOpen -> contactsManagerOpen = false
            cameraOpen -> cameraOpen = false
            drawingOpen -> drawingOpen = false
            stickerOpen -> stickerOpen = false
            attachOpen -> attachOpen = false
            forwardTarget != null -> forwardTarget = null
            groupInfoOpen -> groupInfoOpen = false
            selectedMessage != null -> selectedMessage = null
            reply != null -> reply = null
        }
    }

    fun sendBytes(bytes: ByteArray, mime: String, name: String, kind: MessageKind) {
        scope.launch {
            sending = true
            error = null
            runCatching {
                repository.sendMedia(contact.username, contact.chatId, bytes, mime, name, kind) { uploadProgress = it }
            }.onFailure { error = it.message }
            uploadProgress = -1
            sending = false
        }
    }

    suspend fun sendUriNow(uri: Uri) {
            sending = true
            error = null
            runCatching {
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not read file.")
                val name = queryFileName(context, uri) ?: "attachment"
                // Clipboard and keyboard content often arrives
                // with no useful MIME type — sniff the bytes so
                // a copied GIF still sends as an animated image.
                val kind = when {
                    mime.startsWith("image/") -> MessageKind.IMAGE
                    com.example.app.data.media.MediaConverter.isAnimatedImage(bytes) -> MessageKind.IMAGE
                    mime.startsWith("video/") -> MessageKind.VIDEO
                    mime.startsWith("audio/") -> MessageKind.VOICE
                    else -> MessageKind.DOCUMENT
                }
                repository.sendMedia(contact.username, contact.chatId, bytes, mime, name, kind) { uploadProgress = it }
            }.onFailure { error = it.message }
            uploadProgress = -1
            sending = false
    }


    fun sendUri(uri: Uri) {
        scope.launch { sendUriNow(uri) }
    }

    /**
     * A picked, pasted or keyboard-inserted image: animated
     * images (GIF, animated WebP) send as-is — the photo
     * editor would flatten them to a still — while ordinary
     * photos go through the editor like every photo flow.
     */
    fun handlePhotoPick(uri: Uri) {
        // First bytes of the file, for animation sniffing
        // (readNBytes needs API 33; the phone may be older).
        fun readHead(): ByteArray? = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(8192)
                var total = 0
                while (total < buffer.size) {
                    val read = input.read(buffer, total, buffer.size - total)
                    if (read < 0) break
                    total += read
                }
                buffer.copyOf(total)
            }
        }.getOrNull()
        scope.launch {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val animated = when {
                mime == "image/gif" -> true
                mime == "image/webp" -> {
                    val head = readHead()
                    head != null && com.example.app.data.media.MediaConverter.isAnimatedWebP(head)
                }
                mime.startsWith("image/") -> false
                else -> {
                    // Unknown type (some clipboard sources):
                    // sniff the header bytes.
                    val head = readHead()
                    head != null && com.example.app.data.media.MediaConverter.isAnimatedImage(head)
                }
            }
            if (animated) sendUri(uri) else editorUri = uri
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) sendUri(uri) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) sendUri(uri) }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) sendUri(uri) }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) sendUri(uri) }
    fun launchCamera() { cameraOpen = true }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else error = "Camera permission is required."
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingRecord = true else error = "Microphone permission is required."
    }

    fun startVoiceRecording() {
        runCatching {
            val file = java.io.File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            val instance = MediaRecorder()
            instance.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = instance
            recordingFile = file
            recording = true
            recordingPaused = false
            recordingSeconds = 0
            amplitudes = emptyList()
        }.onFailure { error = it.message }
    }

    LaunchedEffect(pendingRecord) {
        if (pendingRecord) {
            pendingRecord = false
            startVoiceRecording()
        }
    }

    fun stopVoiceRecording(send: Boolean) {
        val instance = recorder
        val file = recordingFile
        // Capture the wave + length before the recording state
        // resets — the bubble draws the real waveform from these.
        val capturedAmplitudes = amplitudes
        val capturedSeconds = recordingSeconds
        runCatching { instance?.stop() }
        runCatching { instance?.release() }
        recorder = null
        recordingFile = null
        recording = false
        recordingPaused = false
        recordingSeconds = 0
        amplitudes = emptyList()
        val voice = file
        if (send && voice != null) {
            // Downsample the sampled amplitudes to at most 60
            // bars, keeping each bucket's peak so the wave
            // keeps the recording's real shape.
            val bars = if (capturedAmplitudes.size <= 60) {
                capturedAmplitudes
            } else {
                (0 until 60).map { bucket ->
                    val from = bucket * capturedAmplitudes.size / 60
                    val to = ((bucket + 1) * capturedAmplitudes.size / 60).coerceAtLeast(from + 1)
                    capturedAmplitudes.subList(from, to.coerceAtMost(capturedAmplitudes.size)).maxOrNull() ?: 0.1f
                }
            }
            val sampledWave = bars.map { it.toDouble().coerceIn(0.05, 1.0) }
            val duration = maxOf(capturedSeconds, (capturedAmplitudes.size * 0.05).toInt(), 1)
            scope.launch {
                sending = true
                runCatching {
                    // The real waveform comes from the recorded
                    // audio itself (decoded PCM levels); the
                    // live-sampled levels are only a fallback —
                    // sampled peaks saturate and made every
                    // bar the same height.
                    val wave = decodeVoiceWaveform(voice) ?: sampledWave
                    val bytes = voice.readBytes()
                    repository.sendMedia(
                        contact.username, contact.chatId, bytes, "audio/mp4", voice.name, MessageKind.VOICE,
                        durationSec = duration, waveform = wave,
                    ) { uploadProgress = it }
                }.onFailure { error = it.message }
                voice.delete()
                sending = false
            }
        } else {
            voice?.delete()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            recordingFile?.delete()
        }
    }

    fun toggleVoice() {
        if (!recording) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (granted) startVoiceRecording() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun togglePauseVoice() {
        val instance = recorder ?: return
        runCatching {
            if (recordingPaused) instance.resume() else instance.pause()
            recordingPaused = !recordingPaused
        }
    }

    LaunchedEffect(recording, recordingPaused) {
        while (recording && !recordingPaused) {
            delay(50)
            val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            // Keep the whole recording's levels as the wave
            // fallback (the recording bar shows only the last
            // few itself); the sent wave is decoded from the
            // audio file, these samples only cover a decode
            // failure.
            amplitudes = (amplitudes + (amp / 32767f).coerceIn(0.02f, 1f)).takeLast(2000)
        }
    }
    LaunchedEffect(recording, recordingPaused) {
        while (recording && !recordingPaused) {
            delay(1000)
            recordingSeconds++
        }
    }

    // Text sends queue in order but never block the composer
    // (v3.14.6): the bubble appears instantly (repository
    // stores it before encrypting) and the send button never
    // turns into a spinner — encryption/network finish in
    // the background, like WhatsApp.
    var sendQueue by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun send(text: String) {
        if (text.isBlank()) return
        val quoted = reply
        reply = null
        val previous = sendQueue
        sendQueue = scope.launch {
            previous?.join()
            runCatching { repository.sendText(contact.username, text, contact.chatId, quoted) }
                .onFailure { error = it.message; restoreDraft = text }
        }
    }

    if (showEditDialog) {
        val target = selectedMessage
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { showEditDialog = false }) {
            com.example.app.ui.components.SheetTitle("Edit message")
            TextField(value = editText, onValueChange = { editText = it }, modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)), shape = RoundedCornerShape(16.dp), colors = tabutFilledInputColors())
            Spacer(Modifier.height(16.dp))
            com.example.app.ui.components.PillButton("Save", {
                val id = target?.id
                showEditDialog = false
                selectedMessage = null
                if (id != null) scope.launch { repository.editMessage(contact.username, contact.chatId, id, editText) }
            }, Modifier.fillMaxWidth())
            TextButton(onClick = { showEditDialog = false }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }
    if (showDeleteDialog) {
        val target = selectedMessage
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { showDeleteDialog = false; selectedMessage = null }) {
            com.example.app.ui.components.SheetTitle("Delete message?")
            Text("Delete it for everyone in this chat, or only on this phone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            // 1) Delete for everyone — red button, white text.
            // Works in groups too: the delete travels over the
            // group-encrypted control channel.
            if (target?.mine == true) {
                Surface(
                    color = destructiveRed(),
                    shape = RoundedCornerShape(com.example.app.ui.theme.AppDimens.RadiusPill),
                    modifier = Modifier.fillMaxWidth().clickableScale(0.97f) {
                        val id = target?.id
                        showDeleteDialog = false
                        selectedMessage = null
                        if (id != null) scope.launch {
                            val done = repository.deleteForBoth(contact.username, contact.chatId, id)
                            com.example.app.ui.components.TabutToast.show(if (done) "Deleted for everyone" else "Could not delete this message")
                        }
                    },
                ) {
                    Row(
                        Modifier.padding(vertical = 15.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Delete, null, tint = Color.White, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Delete for everyone", color = Color.White, fontWeight = FontWeight.W700, fontSize = 16.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            // 2) Delete for me.
            com.example.app.ui.components.PillButton("Delete for me", {
                val id = target?.id
                showDeleteDialog = false
                selectedMessage = null
                if (id != null) scope.launch {
                    val done = repository.deleteForMe(contact.chatId, id)
                    com.example.app.ui.components.TabutToast.show(if (done) "Message deleted" else "Could not delete this message")
                }
            }, Modifier.fillMaxWidth())
            TextButton(onClick = { showDeleteDialog = false; selectedMessage = null }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) { Text("Cancel") }
        }
    }

    // While a message is selected, everything except that
    // message blurs and dims; the selected bubble stays sharp
    // exactly where it is in the inbox. The blur animates in
    // and out with the selection.
    val blurRadius by animateFloatAsState(
        targetValue = if (selectedMessage != null) 16f else 0f,
        animationSpec = tween(240),
        label = "selectionBlur",
    )
    val dimAlpha by animateFloatAsState(
        targetValue = if (selectedMessage != null) 0.55f else 1f,
        animationSpec = tween(240),
        label = "selectionDim",
    )
    val selectionBlur = if (blurRadius > 0.5f || dimAlpha < 0.99f) {
        Modifier.blur(blurRadius.dp).graphicsLayer { alpha = dimAlpha }
    } else {
        Modifier
    }

    Scaffold(
        topBar = {
            Column(Modifier.then(selectionBlur)) {
            // A custom header row instead of the stock
            // TopAppBar: the stock bar's fixed height kept
            // the avatar and name cramped against its edges
            // and hugging the status bar. This bar is a full
            // 80dp tall with a small top inset, so the
            // content sits a little lower and breathes, and
            // the tight side buttons leave the name column
            // enough width for the whole last-seen line.
            Row(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
                    .height(80.dp)
                    .padding(start = 2.dp, end = 2.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // A tighter back button: the arrow sits close
                // to the avatar instead of floating a wide
                // gap away from it.
                IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).clickableScale(0.97f) {
                        if (contact.kind == "group") groupInfoOpen = true else onOpenProfile()
                    },
                ) {
                    AvatarImage(contact.username, contact.name, size = 46.dp, kind = contact.kind, online = if (contact.kind == "chat") peerOnline else null)
                    // The name column takes every spare dp
                    // between the avatar and the call buttons.
                    // The last-seen line stays small so
                    // "Last seen yesterday, 2:44 PM" fits on
                    // one line instead of cutting off.
                    Column(Modifier.weight(1f).padding(start = 7.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(contact.name, fontSize = 17.sp, fontWeight = FontWeight.W700, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            // This chat is end-to-end encrypted:
                            // a small lock beside the name says so.
                            if (contact.kind == "chat" || contact.kind == "group") {
                                Icon(
                                    Icons.Outlined.Lock,
                                    "End-to-end encrypted",
                                    Modifier.size(13.dp).padding(start = 5.dp),
                                    tint = TabutColors.Success,
                                )
                            }
                        }
                        val online = peerOnline
                        Text(
                            when {
                                typingLabel != null -> typingLabel
                                online -> "Online"
                                contact.kind == "group" -> {
                                    val memberCount = contact.members.size.coerceAtLeast(1)
                                    "$memberCount member${if (memberCount == 1) "" else "s"}"
                                }
                                contact.kind == "note" -> "On this phone only"
                                else -> formatLastSeen(peerLastSeen ?: contact.lastTime.takeIf { it > 0 })
                            },
                            fontSize = 11.5.sp,
                            color = if (online || peerTyping) TabutColors.Success else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // Auto-delete on: a small round badge with
                // just the timer number ("1h", "30m", "7d")
                // sits before the call buttons — no banner
                // over the messages. Tapping it opens the
                // profile, where the timer is changed.
                if (disappearingSeconds > 0) {
                    val timerText = com.example.app.ui.components.disappearingShortLabel(disappearingSeconds)
                    // Small dashed-ring badge: the ring reads
                    // as a timer at a glance without taking
                    // header space from the call buttons. The
                    // touch area stays comfortable (36dp)
                    // while the visible ring is 24dp.
                    Box(
                        Modifier.size(36.dp).clickableScale(0.92f) {
                            if (contact.kind == "group") groupInfoOpen = true else onOpenProfile()
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(24.dp).clip(CircleShape)
                                .background(TabutColors.Blue.copy(alpha = 0.14f))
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
                                color = TabutColors.Blue,
                                fontSize = if (timerText.length > 3) 8.5.sp else 10.sp,
                                fontWeight = FontWeight.W700,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                // Calls exist for people and groups only — a
                // note or a pending request has nobody to ring.
                if (contact.kind == "chat" || contact.kind == "group" || contact.kind == "outgoing") {
                    IconButton(onClick = { onCall(false) }, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Phone, "Voice call", Modifier.size(27.dp)) }
                    IconButton(onClick = { onCall(true) }, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Videocam, "Video call", Modifier.size(27.dp)) }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            }
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding()) {
                // Selecting a message swaps the composer row for
                // the action bar with a slide: the input, camera
                // and mic buttons sink away and Pin/Delete/Edit/
                // Copy rise into the same space; deselecting
                // reverses it.
                AnimatedContent(
                    targetState = selectedMessage,
                    transitionSpec = {
                        (slideInVertically(tween(260)) { it } + fadeIn(tween(200))) togetherWith
                            (slideOutVertically(tween(200)) { it } + fadeOut(tween(140)))
                    },
                    label = "composerSwap",
                ) { selectedForBar ->
                if (selectedForBar != null) {
                    Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Order: Pin, Delete, Edit, Copy — the
                        // order set for this bar. No Forward
                        // here: forwarding lives on the small
                        // button beside every message, in the
                        // empty space next to the bubble.
                        // A pinned message offers Unpin here —
                        // the label follows the message's real
                        // pin state, never a fixed "Pin".
                        val selectedPinned = selectedForBar.id in pinnedIds
                        SelectionAction(
                            if (selectedPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            if (selectedPinned) "Unpin" else "Pin",
                            destructive = false,
                            enabled = true,
                        ) {
                            // No bottom text for this: the pin
                            // badge springs onto the bubble and
                            // the pinned bar slides in under
                            // the header — that is the feedback.
                            val added = repository.togglePin(contact.chatId, selectedForBar)
                            pins = repository.pinned(contact.chatId)
                            if (added) pinCycle = 0
                            selectedMessage = null
                        }
                        SelectionAction(Icons.Outlined.Delete, "Delete", destructive = true, enabled = true) {
                            showDeleteDialog = true
                        }
                        SelectionAction(
                            Icons.Outlined.Edit,
                            "Edit",
                            destructive = false,
                            enabled = selectedForBar.mine && selectedForBar.kind == MessageKind.TEXT && selectedForBar.deletedBy == null,
                        ) {
                            editText = selectedForBar.text
                            showEditDialog = true
                        }
                        SelectionAction(Icons.Outlined.ContentCopy, "Copy", destructive = false, enabled = true) {
                            // Photos and GIFs copy as images (the
                            // GIF keeps its animation); everything
                            // else copies its text.
                            val mediaPath = selectedForBar.mediaPath
                            if (screenProtected && (selectedForBar.kind == MessageKind.IMAGE || selectedForBar.kind == MessageKind.DRAWING)) {
                                // Screen protect: copying the image
                                // out would defeat the save block.
                                error = "Screen protect is on — copying is blocked in this chat."
                            } else if ((selectedForBar.kind == MessageKind.IMAGE || selectedForBar.kind == MessageKind.DRAWING) && mediaPath != null) {
                                error = if (copyMediaToClipboard(context, selectedForBar)) {
                                    if (isGifMessage(selectedForBar)) "GIF copied." else "Image copied."
                                } else {
                                    "Could not copy this image."
                                }
                            } else if (selectedForBar.kind == MessageKind.CONTACT) {
                                val (contactName, contactPhones) =
                                    com.example.app.data.model.parseContactCard(selectedForBar.text)
                                clipboard.setText(
                                    AnnotatedString((listOf(contactName) + contactPhones).joinToString("\n")),
                                )
                            } else {
                                clipboard.setText(AnnotatedString(selectedForBar.text.ifBlank { selectedForBar.fileName ?: "" }))
                            }
                            selectedMessage = null
                        }
                    }
                    }
                } else {
                ChatComposer(
                    kind = currentKind,
                    contactName = contact.name,
                    username = contact.username,
                    uploadProgress = uploadProgress,
                    reply = reply,
                    replySenderLabel = reply?.let { quoted ->
                        if (quoted.mine) null
                        else if (contact.kind == "group") {
                            groupNicknames[quoted.senderUsername?.lowercase()] ?: quoted.senderUsername ?: contact.name
                        } else {
                            contact.name
                        }
                    },
                    error = error,
                    sending = sending,
                    restoreDraft = restoreDraft,
                    onDraftRestored = { restoreDraft = null },
                    insertDraft = insertDraft,
                    onDraftInserted = { insertDraft = null },
                    onInputActivity = {
                        if (jumpTargetId == null &&
                            (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
                        ) {
                            scope.launch { listState.animateScrollToItem(0) }
                        }
                        // Tell the other side I am typing (at
                        // most every two seconds; their side
                        // keeps the dots up for 3.5s per frame).
                        val now = System.currentTimeMillis()
                        if (now - lastTypingSentAt > 2_000) {
                            lastTypingSentAt = now
                            scope.launch {
                                if (contact.kind == "group") {
                                    contact.members.filter { it != session.username }
                                        .forEach { repository.sendTyping(it) }
                                } else if (contact.kind == "chat") {
                                    repository.sendTyping(contact.username)
                                }
                            }
                        }
                    },
                    onAttach = { attachOpen = true },
                    onPasteImage = { uri -> handlePhotoPick(uri) },
                    onCamera = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
                        else cameraPermission.launch(Manifest.permission.CAMERA)
                    },
                    onSend = { text -> send(text) },
                    recording = recording,
                    onVoice = { toggleVoice() },
                    recordingSeconds = recordingSeconds,
                    recordingPaused = recordingPaused,
                    amplitudes = amplitudes,
                    onPauseToggle = { togglePauseVoice() },
                    onCancelVoice = { stopVoiceRecording(false) },
                    onSendVoice = { stopVoiceRecording(true) },
                    onCancelReply = { reply = null },
                    onAccept = { scope.launch { repository.acceptRequest(contact.username); currentKind = "chat" } },
                    onDecline = { scope.launch { repository.declineRequest(contact.username); onBack() } },
                )
                }
                }
            }
        },
        containerColor = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) TabutColors.ChatBackgroundDark else TabutColors.ChatBackgroundLight,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // The pinned-message bar sits right under the
            // header: it shows the newest pin, a tap glides
            // to that message and the bar moves on to the
            // previous pin, so repeated taps walk through
            // every pin from newest to oldest.
            androidx.compose.animation.AnimatedVisibility(
                visible = displayPins.isNotEmpty(),
                enter = expandVertically(tween(260)) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(220)) + fadeOut(tween(160)),
            ) {
                val currentPin = displayPins.getOrNull(
                    pinCycle.coerceIn(0, displayPins.lastIndex.coerceAtLeast(0)),
                ) ?: lastBarPin
                if (currentPin != null) {
                    PinnedMessageBar(
                        pin = currentPin,
                        pinIndex = pinCycle.coerceIn(0, displayPins.lastIndex.coerceAtLeast(0)),
                        pinCount = displayPins.size,
                        contact = contact,
                        nicknames = groupNicknames,
                        modifier = Modifier.then(selectionBlur),
                        onTap = {
                            jumpToMessage(currentPin.id)
                            pinCycle = if (pinCycle + 1 < displayPins.size) pinCycle + 1 else 0
                        },
                    )
                }
            }
            if (contact.kind == "outgoing") {
                Box(
                    Modifier.then(selectionBlur).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)).padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Request sent — waiting for a reply", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // No full-width banner for the auto-delete timer:
            // the header carries a small round badge with just
            // the timer number instead (see the header
            // actions), so the chat itself stays clean.
            // Screen protect holds silently inside the inbox:
            // no warning strip over the chat — enforcement
            // (FLAG_SECURE, save/copy/forward blocks) is
            // unchanged, it just never announces itself.
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp),
            // Bottom alignment is what anchors a short chat
            // above the composer in a reversed list; plain
            // spacedBy defaults to Top and left a lone message
            // stuck under the header.
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.Bottom),
        ) {
            // First in this reversed list = visually at the very
            // bottom, right above the composer.
            item {
                androidx.compose.animation.AnimatedVisibility(
                    visible = peerTyping,
                    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
                    exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 },
                ) {
                    Row(Modifier.then(selectionBlur).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (contact.kind == "group" && typingNames.size == 1) {
                                    val who = typingNames.first()
                                    Text(
                                        groupNicknames[who.lowercase()] ?: who,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.W600,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                com.example.app.ui.components.TypingDots()
                            }
                        }
                    }
                }
            }
            items(reversedMessages, key = { it.id }, contentType = { it.kind }) { message ->
                val isSelectedItem = selectedMessage?.id == message.id
                val bubbleScale by animateFloatAsState(
                    targetValue = if (isSelectedItem) 1.03f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "selectedBubbleScale",
                )
                Box(
                    Modifier
                        .then(if (!isSelectedItem) selectionBlur else Modifier)
                        .graphicsLayer { scaleX = bubbleScale; scaleY = bubbleScale }
                        .onGloballyPositioned { if (isSelectedItem) selectedRect = it.boundsInRoot() },
                ) {
                    MessageBubble(
                        message = message,
                        contact = contact,
                        nicknames = groupNicknames,
                        quotedSenderLabel = quotedSenderLabel(message, messagesById, contact, groupNicknames, session.username),
                        token = session.token,
                        onReply = { reply = it },
                        selected = isSelectedItem,
                        pinned = message.id in pinnedIds,
                        highlighted = message.id == highlightedId,
                        onSelect = { selectedMessage = it },
                        myReaction = message.reactions[session.username] ?: message.reactions["me"],
                        onDoubleTapReact = { target ->
                            scope.launch { repository.react(contact.username, contact.chatId, target.id, "❤️") }
                        },
                        onJumpToMessage = { jumpToMessage(it) },
                        screenProtect = screenProtected,
                        onToggleChecklist = { target, lineIndex ->
                            // Ticking a checklist item on my own
                            // message flips its []/[x] marker
                            // through the normal edit path, so
                            // the other side sees the tick too.
                            val newText = com.example.app.ui.components.ListMarkdown.toggleChecklistLine(target.text, lineIndex)
                            if (newText != null) {
                                scope.launch { repository.editMessage(contact.username, contact.chatId, target.id, newText) }
                            }
                        },
                        onOpenMedia = { viewingMedia = it },
                        onOpenDocument = { doc ->
                            // Make sure the file is really on
                            // this phone first (it may have
                            // been purged or never finished
                            // downloading), then hand it to
                            // whichever app opens its type.
                            scope.launch {
                                val ready = repository.ensureMedia(doc)
                                val file = ready.mediaPath?.let { java.io.File(it) }?.takeIf { it.exists() }
                                if (file != null) openDocument(context, file)
                                else com.example.app.ui.components.TabutToast.show("This file is not available on this phone yet.")
                            }
                        },
                        onJoinShareLink = onJoinShareLink,
                        onForward = { target ->
                            // Screen protect: nothing forwards
                            // out of a protected chat. The
                            // button is hidden while it is on;
                            // this guard covers any other path
                            // (the repository enforces the
                            // same rule).
                            if (screenProtected) {
                                com.example.app.ui.components.TabutToast.show("Screen protect is on — forwarding is blocked in this chat.")
                            } else {
                                forwardTarget = target
                            }
                        },
                    )
                }
            }
        }
        }
    }
    if (attachOpen) AttachmentMenu(onDismiss = { attachOpen = false }, onChoice = { choice ->
        attachOpen = false
        when (choice) {
            AttachmentChoice.PHOTO -> photoManagerOpen = true
            AttachmentChoice.VIDEO -> videoManagerOpen = true
            AttachmentChoice.DOCUMENT -> onOpenDocuments()
            AttachmentChoice.DRAWING -> drawingOpen = true
            AttachmentChoice.STICKER -> stickerOpen = true
            AttachmentChoice.CONTACTS -> contactsManagerOpen = true
            AttachmentChoice.TEXT_REPEATER -> repeaterOpen = true
        }
    })
    if (stickerOpen) StickerPicker(onDismiss = { stickerOpen = false }, onPick = { pack, name ->
        stickerOpen = false
        scope.launch { runCatching { repository.sendSticker(contact.username, contact.chatId, com.example.app.ui.components.StickerCatalog.reference(pack, name)) }.onFailure { error = it.message } }
    })

    // Forward: pick a chat and the message goes there,
    // re-encrypted for that chat. One tap sends.
    forwardTarget?.let { message ->
        val query = forwardSearch.trim().lowercase()
        val targets = allContacts
            .filter { (it.kind == "chat" || it.kind == "group") && !it.hidden }
            .filter {
                query.isBlank() || it.name.lowercase().contains(query) ||
                    it.username.lowercase().contains(query)
            }
            .sortedByDescending { it.lastTime }
        com.example.app.ui.components.TabutBottomSheet(
            onDismiss = { forwardTarget = null; forwardSearch = "" },
        ) {
            com.example.app.ui.components.SheetTitle("Forward to")
            SearchPill(
                value = forwardSearch,
                onValueChange = { forwardSearch = it },
                placeholder = "Search chats",
            )
            Spacer(Modifier.height(10.dp))
            if (targets.isEmpty()) {
                Text(
                    "No chats found.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 14.dp),
                )
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(targets, key = { it.chatId }) { target ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .clickableScale(0.98f) {
                                    forwardTarget = null
                                    forwardSearch = ""
                                    scope.launch {
                                        val ok = repository.forwardMessage(message, target)
                                        com.example.app.ui.components.TabutToast.show(
                                            if (ok) "Forwarded to ${target.name}" else "Could not forward this message",
                                        )
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AvatarImage(
                                username = target.username,
                                name = target.name,
                                size = 52.dp,
                                kind = target.kind,
                            )
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(
                                    target.name,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.W600,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    if (target.kind == "group") {
                                        "${target.members.size} members"
                                    } else {
                                        "@${target.username}"
                                    },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                com.example.app.ui.components.ForwardIcon,
                                null,
                                Modifier.size(20.dp),
                                tint = TabutColors.Blue,
                            )
                        }
                    }
                }
            }
        }
    }

    // Message selection: the selected bubble stays sharp in
    // its place while everything else blurs (see selectionBlur
    // above). No copied preview in the centre. The reaction
    // bar floats right next to the selected bubble, and the
    // Pin/Delete/Edit/Copy actions replace the composer row
    // at the very bottom (see bottomBar). Tapping the blurred
    // area closes the selection.
    val selectedForOverlay = selectedMessage
    androidx.compose.animation.AnimatedVisibility(
        visible = selectedForOverlay != null && !showDeleteDialog && !showEditDialog,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)),
    ) {
        if (selectedForOverlay != null) {
            val selected = selectedForOverlay
            Box(Modifier.fillMaxSize()) {
                // Tap-to-close layer; the bottom strip stays
                // uncovered so the action bar keeps its taps.
                Box(
                    Modifier.fillMaxSize().padding(bottom = 118.dp)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { selectedMessage = null },
                )
                // Reaction bar beside the selected bubble: above
                // it normally, below it when the bubble sits too
                // close to the top bar.
                val rect = selectedRect
                androidx.compose.animation.AnimatedVisibility(
                    visible = rect != null,
                    enter = scaleIn(
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                        initialScale = 0.7f,
                    ) + fadeIn(tween(160)),
                    exit = scaleOut(tween(140), targetScale = 0.8f) + fadeOut(tween(120)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                if (rect != null) {
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val pillHeightPx = with(density) { 62.dp.toPx() }
                    val gapPx = with(density) { 10.dp.toPx() }
                    val topLimitPx = with(density) { 132.dp.toPx() }
                    val aboveY = rect.top - pillHeightPx - gapPx
                    val pillY = if (aboveY >= topLimitPx) aboveY else rect.bottom + gapPx
                    Box(Modifier.fillMaxSize()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(50),
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .align(if (selected.mine) Alignment.TopEnd else Alignment.TopStart)
                            .padding(horizontal = 14.dp)
                            .offset { IntOffset(0, pillY.toInt()) },
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            listOf("❤️", "😂", "👍", "😮", "😢", "🙏").forEach { emoji ->
                                val mine = selected.reactions[session.username] == emoji || selected.reactions["me"] == emoji
                                Box(
                                    Modifier.size(46.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(if (mine) TabutColors.Blue.copy(alpha = 0.18f) else Color.Transparent)
                                        .clickableScale(0.82f) {
                                            scope.launch { repository.react(contact.username, contact.chatId, selected.id, emoji) }
                                            selectedMessage = null
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(emoji, fontSize = 24.sp)
                                }
                            }
                        }
                    }
                    }
                }
                }
            }
        }
    }
    if (groupInfoOpen) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            GroupInfoScreen(
                contact = contact,
                session = session,
                repository = repository,
                onBack = { groupInfoOpen = false },
                onLeft = { groupInfoOpen = false; onBack() },
                onCall = onCall,
                onOpenMedia = onOpenMedia,
                onJumpToMessage = { id -> groupInfoOpen = false; jumpTargetId = id },
            )
        }
    }
    viewingMedia?.let { media ->
        val mediaMessages = messages.filter {
            it.kind in setOf(MessageKind.IMAGE, MessageKind.VIDEO, MessageKind.DRAWING) && it.deletedBy == null &&
                !it.mediaUnavailable && !(it.encrypted && it.mediaPath == null)
        }.ifEmpty { listOf(media) }
        MediaViewer(
            mediaMessages = mediaMessages,
            initialMessageId = media.id,
            token = session.token,
            screenProtect = screenProtected,
            titleFor = { item ->
                if (item.mine) "You" else item.senderUsername?.takeIf { it.isNotBlank() } ?: contact.name
            },
            onClose = { viewingMedia = null },
            onForward = { viewingMedia = null; forwardTarget = it },
        )
    }
    if (cameraOpen) {
        CameraScreen(
            onBack = { cameraOpen = false },
            onCaptured = { file ->
                cameraOpen = false
                editorUri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            },
            onOpenGallery = { cameraOpen = false; photoManagerOpen = true },
        )
    }
    if (photoManagerOpen) {
        PhotoManagerScreen(
            topInset = true,
            onBack = { photoManagerOpen = false },
            onPick = { uri -> photoManagerOpen = false; handlePhotoPick(uri) },
            onSendSelected = { uris ->
                photoManagerOpen = false
                // Selected photos send in selection order,
                // one after another (v3.14.6 multi-select).
                scope.launch { uris.forEach { uri -> sendUriNow(uri) } }
            },
        )
    }
    if (videoManagerOpen) {
        VideoManagerScreen(
            topInset = true,
            onBack = { videoManagerOpen = false },
            onSend = { uri -> videoManagerOpen = false; sendUri(uri) },
        )
    }
    if (contactsManagerOpen) {
        ContactsManagerScreen(
            onBack = { contactsManagerOpen = false },
            onPick = { picked ->
                contactsManagerOpen = false
                scope.launch {
                    runCatching {
                        repository.sendContact(contact.username, contact.chatId, picked.name, picked.phones, reply)
                    }.onSuccess { reply = null }
                        .onFailure { error = it.message ?: "Could not send this contact." }
                }
            },
        )
    }
    if (repeaterOpen) {
        TextRepeaterSheet(
            onDismiss = { repeaterOpen = false },
            onInsert = { repeated ->
                repeaterOpen = false
                insertDraft = repeated
            },
        )
    }
    editorUri?.let { uri ->
        PhotoEditorScreen(
            uri = uri,
            onBack = { editorUri = null },
            onSend = { bytes, name -> editorUri = null; sendBytes(bytes, "image/jpeg", name, MessageKind.IMAGE) },
            topInset = true,
        )
    }
    if (drawingOpen) DrawingScreen(onBack = { drawingOpen = false }, onSend = { bytes ->
        drawingOpen = false
        sendBytes(bytes, "image/png", "drawing_${System.currentTimeMillis()}.png", MessageKind.DRAWING)
    })
}

/** One round action under the centred reaction bar. Delete is
 * red with a white icon; the label sits under the circle. */
@Composable
private fun SelectionAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    destructive: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            color = when {
                destructive -> destructiveRed()
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            },
            shape = androidx.compose.foundation.shape.CircleShape,
            shadowElevation = 8.dp,
            modifier = Modifier.size(58.dp)
                .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
                .clickableScale(0.9f) { if (enabled) onClick() },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    label,
                    Modifier.size(25.dp),
                    tint = if (destructive) Color.White else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Text(
            label,
            color = if (destructive) TabutColors.DeleteRed else MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.W600,
            modifier = Modifier.padding(top = 6.dp).graphicsLayer { alpha = if (enabled) 1f else 0.5f },
        )
    }
}

/**
 * One call-history entry in the chat (missed call, call
 * duration, declined, no answer) — a centred pill with a call
 * icon and the time, accumulating in the history like messages.
 * Missed calls are red so they stand out.
 */
@Composable
private fun CallRecordPill(message: ChatMessage) {
    // Every call that did not connect — missed, cancelled,
    // declined, no answer — wears the light red treatment.
    val negative = listOf("Missed", "Cancelled", "Declined", "No answer").any { message.text.contains(it, ignoreCase = true) }
    val video = message.text.startsWith("📹")
    val label = message.text.removePrefix("📞").removePrefix("📹").trim()
    val accent = if (negative) TabutColors.DeleteRed else MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.fillMaxWidth().padding(vertical = 3.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (negative) TabutColors.DeleteRed.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (video) Icons.Outlined.Videocam else Icons.Outlined.Phone,
                    null,
                    Modifier.size(15.dp),
                    tint = accent,
                )
                Spacer(Modifier.width(6.dp))
                Text(label, color = accent, fontSize = 13.sp, fontWeight = FontWeight.W600)
                Spacer(Modifier.width(8.dp))
                Text(formatTime(message.timestamp), color = accent.copy(alpha = 0.75f), fontSize = 11.sp)
            }
        }
    }
}

/**
 * The pinned-message bar under the chat header. It wears
 * the off-colour surface tone (surfaceContainerHigh) so
 * it stands apart from the chat background, with a blue
 * accent bar and pin glyph. Tapping it glides to the
 * shown pin and the bar cycles to the previous pin with
 * a slide; the close button unpins the shown pin.
 */
@Composable
private fun PinnedMessageBar(
    pin: ChatMessage,
    pinIndex: Int,
    pinCount: Int,
    contact: Contact,
    nicknames: Map<String, String>,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
) {
    // Compact bar: small height, small icon, small text.
    // No close button — unpinning lives on the message's
    // long-press menu (Unpin), so the bar stays clean.
    Column(
        modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            Modifier.fillMaxWidth().clickableScale(0.99f) { onTap() }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.width(3.dp).height(26.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(TabutColors.Blue),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(26.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.PushPin, "Pinned", Modifier.size(14.dp), tint = TabutColors.Blue)
            }
            Spacer(Modifier.width(8.dp))
            AnimatedContent(
                targetState = pin,
                transitionSpec = {
                    (slideInVertically(tween(240)) { it / 2 } + fadeIn(tween(200))) togetherWith
                        (slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(140)))
                },
                label = "pinnedBarCycle",
                modifier = Modifier.weight(1f),
            ) { shown ->
                Column {
                    Text(
                        if (pinCount > 1) "Pinned message · ${pinIndex + 1} of $pinCount" else "Pinned message",
                        color = TabutColors.Blue,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.W700,
                        maxLines = 1,
                    )
                    val senderLabel = when {
                        shown.mine -> "You"
                        contact.kind == "group" ->
                            nicknames[shown.senderUsername?.lowercase()] ?: shown.senderUsername ?: contact.name
                        else -> null
                    }
                    Text(
                        (senderLabel?.let { "$it: " } ?: "") + pinPreviewText(shown),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
    }
}

/** One-line text for a pinned message in the top bar. */
private fun pinPreviewText(message: ChatMessage): String = when {
    message.kind == MessageKind.DOCUMENT -> message.fileName ?: message.preview
    else -> message.preview.ifBlank { "Message" }
}

/**
 * Who a reply quote is attributed to. The original message
 * (found by replyId) decides: mine reads "You", a group
 * member reads their nickname, the 1:1 peer reads their
 * name. When the original is gone, the stored replySender
 * username decides the same way — it is a username, so
 * comparing it with my own username is sound from either
 * side. The stored replyMine flag is never read: it is
 * relative to the reply's sender and inverted on receipt.
 */
private fun quotedSenderLabel(
    message: ChatMessage,
    messagesById: Map<String, ChatMessage>,
    contact: Contact,
    nicknames: Map<String, String>,
    myUsername: String,
): String? {
    if (message.replyTo == null && message.replyId == null) return null
    val original = message.replyId?.let { messagesById[it] }
    if (original != null) {
        return when {
            original.mine -> "You"
            contact.kind == "group" ->
                nicknames[original.senderUsername?.lowercase()] ?: original.senderUsername ?: contact.name
            else -> contact.name
        }
    }
    val stored = message.replySender
    return when {
        stored != null && stored.equals(myUsername, ignoreCase = true) -> "You"
        contact.kind == "group" -> nicknames[stored?.lowercase()] ?: stored ?: contact.name
        else -> contact.name
    }
}

/**
 * The words a quote card shows. New replies store the
 * quoted preview, but older ones stored raw text: empty
 * for caption-less media, the sticker reference for
 * stickers, the card JSON for contacts. Those heal here
 * into the same labels the chat list uses.
 */
private fun quoteDisplayText(quote: String, replyKind: String?): String {
    if (quote.startsWith("sticker:")) return "Sticker"
    return when (MessageKind.fromWire(replyKind)) {
        MessageKind.STICKER -> "Sticker"
        MessageKind.CONTACT ->
            if (quote.startsWith("👤")) quote
            else "👤 ${com.example.app.data.model.contactCardName(quote)}"
        MessageKind.IMAGE -> quote.ifBlank { "📷 Photo" }
        MessageKind.VIDEO -> quote.ifBlank { "📥 Video" }
        MessageKind.VOICE -> quote.ifBlank { "🎤 Voice message" }
        MessageKind.DOCUMENT -> quote.ifBlank { "📄 Document" }
        MessageKind.DRAWING -> quote.ifBlank { "✏️ Drawing" }
        else -> quote
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    contact: Contact,
    nicknames: Map<String, String> = emptyMap(),
    quotedSenderLabel: String? = null,
    token: String,
    selected: Boolean,
    pinned: Boolean = false,
    highlighted: Boolean = false,
    onReply: (ChatMessage) -> Unit,
    onSelect: (ChatMessage) -> Unit,
    onOpenMedia: (ChatMessage) -> Unit,
    onOpenDocument: (ChatMessage) -> Unit,
    onForward: (ChatMessage) -> Unit,
    onToggleChecklist: (ChatMessage, Int) -> Unit = { _, _ -> },
    myReaction: String? = null,
    onDoubleTapReact: (ChatMessage) -> Unit = {},
    onJumpToMessage: (String) -> Unit = {},
    onJoinShareLink: (String) -> Unit = {},
    screenProtect: Boolean = false,
) {
    if (message.kind == MessageKind.SYSTEM) {
        if (message.text.startsWith("📞") || message.text.startsWith("📹")) {
            CallRecordPill(message)
        } else {
            SystemPill(message.text.ifBlank { message.preview })
        }
        return
    }
    val mine = message.mine
    // Bubbles hug their content: a short message stays narrow,
    // a long one grows up to two-thirds of the screen width.
    // Voice bubbles stay inside the same 2/3 cap — the whole
    // voice area (play button + wave) fits within it; wider
    // than that looked bad.
    val maxBubbleWidth =
        (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * 2 / 3).dp
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // A deleted message keeps only a thin, quiet background —
    // never the full bright bubble it had while alive.
    val deleted = message.deletedBy != null
    // A contact renders as its own surface-coloured card,
    // so the bubble behind it stays transparent and the
    // meta row reads on the page background.
    val contactCard = message.kind == MessageKind.CONTACT && !deleted && !message.decryptFailed
    // An emoji-only message (one to three emoji, nothing
    // else) renders as big bare emoji — no bubble behind
    // them, the way WhatsApp shows a lone emoji.
    val emojiCount = if (message.kind == MessageKind.TEXT && !deleted && !message.decryptFailed) {
        emojiOnlyCount(message.text)
    } else {
        0
    }
    val emojiOnly = emojiCount in 1..3
    // A sticker goes background-free too: just the sticker
    // art on the page, no bubble behind it.
    val stickerOnly = message.kind == MessageKind.STICKER && !deleted && !message.decryptFailed
    val bubbleColor = when {
        contactCard || emojiOnly || stickerOnly -> Color.Transparent
        deleted -> MaterialTheme.colorScheme.surfaceContainerHigh
        mine -> TabutColors.Blue
        dark -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.White
    }
    val textColor = when {
        contactCard || emojiOnly || stickerOnly -> MaterialTheme.colorScheme.onSurfaceVariant
        deleted -> MaterialTheme.colorScheme.onSurfaceVariant
        mine -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val shape = if (mine) RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp) else RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
    // Swipe-to-reply: drag the bubble toward the centre
    // (right for theirs, left for mine); past the threshold
    // the reply opens and the bubble springs back. A plain
    // tap does nothing — double-tap reacts instead.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val maxDragPx = with(density) { 76.dp.toPx() }
    val replyThresholdPx = with(density) { 44.dp.toPx() }
    var swiping by remember(message.id) { mutableStateOf(false) }
    var dragX by remember(message.id) { mutableFloatStateOf(0f) }
    var thresholdTicked by remember(message.id) { mutableStateOf(false) }
    // Double-tap heart burst: a nonce restarts the pop.
    var heartBurst by remember(message.id) { mutableIntStateOf(0) }
    // One double-tap reaction path for every surface of
    // the bubble — body, media, document, voice wave,
    // contact rows and the quote card — so a double-tap
    // anywhere on the message reacts ❤️ (again to take
    // it back) instead of repeating that surface's tap.
    val reactWithHeart: () -> Unit = {
        if (message.deletedBy == null && !message.decryptFailed) {
            if (myReaction != "❤️") heartBurst++
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onDoubleTapReact(message)
        }
    }
    val animatedDragX by animateFloatAsState(
        targetValue = if (swiping) dragX else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "swipeReply",
    )
    val swipeProgress = (kotlin.math.abs(animatedDragX) / replyThresholdPx).coerceIn(0f, 1f)
    // Every message carries its own forward button beside the
    // bubble — except deleted, undecryptable and view-once
    // messages, which must never travel further. Only real
    // message kinds forward; system and control kinds do not.
    // Screen protect removes the button entirely: while it is
    // on, nothing in this chat forwards out; turning it off
    // brings the button back.
    val canForward = !screenProtect && message.deletedBy == null && !message.decryptFailed && !message.viewOnce &&
        message.kind in setOf(
            MessageKind.TEXT, MessageKind.STICKER, MessageKind.CONTACT, MessageKind.IMAGE, MessageKind.VIDEO,
            MessageKind.VOICE, MessageKind.DOCUMENT, MessageKind.DRAWING,
        )
    // A pin jump flashes the bubble: a soft overlay fades
    // in over the bubble colour and back out, so the eye
    // lands on the message the bar sent it to.
    val highlightColor by animateColorAsState(
        targetValue = if (highlighted) {
            if (mine) Color.White.copy(alpha = 0.32f) else TabutColors.Blue.copy(alpha = 0.20f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(280),
        label = "pinJumpHighlight",
    )
    Row(
        Modifier.fillMaxWidth().padding(
            top = if (pinned) 10.dp else 2.dp,
            bottom = if (message.reactions.isNotEmpty() && message.deletedBy == null) 25.dp else 2.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        if (mine && canForward) ForwardButton { onForward(message) }
        Box(
            Modifier.pointerInput(message.id, message.deletedBy) {
                if (message.deletedBy != null) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { swiping = true; dragX = 0f; thresholdTicked = false },
                    onHorizontalDrag = { change, dragAmount ->
                        dragX = if (mine) (dragX + dragAmount).coerceIn(-maxDragPx, 0f) else (dragX + dragAmount).coerceIn(0f, maxDragPx)
                        // A small tick the moment the swipe is
                        // far enough to reply, so the finger
                        // feels the threshold before letting go.
                        if (!thresholdTicked && kotlin.math.abs(dragX) >= replyThresholdPx) {
                            thresholdTicked = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        change.consume()
                    },
                    onDragEnd = {
                        if (kotlin.math.abs(dragX) >= replyThresholdPx) onReply(message)
                        swiping = false
                    },
                    onDragCancel = { swiping = false },
                )
            },
        ) {
            // The reply arrow revealed behind the bubble; it
            // pops a little larger once the swipe passes the
            // reply threshold.
            if (swipeProgress > 0f) {
                val badgeScale by animateFloatAsState(
                    targetValue = if (swipeProgress >= 1f) 1.18f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "swipeReplyBadge",
                )
                Box(
                    Modifier.align(if (mine) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 8.dp)
                        .size((26 + 10 * swipeProgress).dp)
                        .graphicsLayer { scaleX = badgeScale; scaleY = badgeScale }
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = swipeProgress)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Reply,
                        "Reply",
                        Modifier.size(17.dp).graphicsLayer { if (mine) scaleX = -1f },
                        tint = TabutColors.Blue.copy(alpha = swipeProgress),
                    )
                }
            }
            Box(Modifier.offset(x = with(density) { animatedDragX.toDp() })) {
        Column(
            modifier = Modifier
                .widthIn(max = maxBubbleWidth)
                .clip(shape)
                .background(bubbleColor)
                .background(highlightColor)
                .then(if (selected || highlighted) Modifier.border(1.dp, TabutColors.Blue, shape) else Modifier)
                // A plain tap does nothing. Double-tap reacts
                // with the first reaction (❤️) — again to take
                // it back — and long-press selects, as before.
                .combinedClickable(
                    onClick = {},
                    onDoubleClick = reactWithHeart,
                    onLongClick = { onSelect(message) },
                )
                .padding(
                    horizontal = if (contactCard || emojiOnly || stickerOnly) 0.dp else 12.dp,
                    vertical = if (contactCard || emojiOnly || stickerOnly) 0.dp else 8.dp,
                ),
        ) {
            if (!mine && contact.kind == "group") {
                Text(
                    nicknames[message.senderUsername?.lowercase()] ?: message.senderUsername ?: contact.username,
                    color = TabutColors.Blue, fontSize = 12.sp, fontWeight = FontWeight.W700,
                )
            }
            // The quote shows whenever this message answers
            // another — including older replies whose quote
            // text never arrived (a caption-less photo's
            // empty quote was dropped in encryption), where
            // the kind label stands in for the words.
            val quoteText = if (message.deletedBy == null && (message.replyTo != null || message.replyId != null)) {
                quoteDisplayText(message.replyTo.orEmpty(), message.replyKind)
            } else {
                ""
            }
            if (quoteText.isNotBlank()) {
                // Signal-style quote block: its own card
                // inside the bubble — a shade apart from the
                // bubble, a bright accent bar down its left
                // edge, the quoted sender's name in bold,
                // then the quoted words. Tapping it jumps to
                // the original message; double-tap and
                // long-press behave like the rest of the
                // bubble (react, select) instead of being
                // swallowed by the card.
                val quoteShape = RoundedCornerShape(12.dp)
                Row(
                    Modifier.padding(bottom = 7.dp)
                        .clip(quoteShape)
                        .background(replyQuoteBackground(mine))
                        .combinedClickable(
                            onClick = { message.replyId?.let { onJumpToMessage(it) } },
                            onDoubleClick = reactWithHeart,
                            onLongClick = { onSelect(message) },
                        )
                        .height(IntrinsicSize.Min),
                ) {
                    Box(
                        Modifier.width(3.5.dp).fillMaxHeight()
                            .background(if (mine) Color.White else TabutColors.Blue),
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 7.dp)) {
                        Text(
                            quotedSenderLabel ?: contact.name,
                            color = if (mine) Color.White else TabutColors.Blue,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.W700,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            quoteText,
                            color = if (mine) Color.White.copy(alpha = 0.92f) else textColor.copy(alpha = 0.88f),
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            val sticker = com.example.app.ui.components.StickerCatalog.parse(message.text)
            when {
                // Deleted for everyone: only the tombstone line
                // remains — never the photo, video, voice note
                // or document itself.
                message.deletedBy != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Block, null, Modifier.size(16.dp), tint = textColor.copy(alpha = 0.75f))
                    Text(
                        message.text.ifBlank { "Message deleted" },
                        color = textColor.copy(alpha = 0.85f),
                        fontSize = 15.sp,
                        fontStyle = FontStyle.Italic,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                message.decryptFailed -> Text("This message could not be decrypted.", color = textColor, fontSize = 14.sp)
                message.kind == MessageKind.STICKER && sticker != null -> AsyncImage(
                    model = com.example.app.ui.components.StickerCatalog.asset(sticker.first, sticker.second),
                    contentDescription = "Sticker",
                    modifier = Modifier.size(150.dp),
                    contentScale = ContentScale.Fit,
                )
                message.kind == MessageKind.VOICE -> VoiceBubble(
                    message, token, mine, textColor,
                    onDoubleTap = reactWithHeart,
                    onLongPress = { onSelect(message) },
                )
                message.kind in setOf(MessageKind.IMAGE, MessageKind.VIDEO, MessageKind.DRAWING) -> MediaBubble(
                    message, token, mine, textColor,
                    onOpen = { onOpenMedia(message) },
                    onLongPress = { onSelect(message) },
                    onDoubleTap = reactWithHeart,
                )
                message.kind == MessageKind.DOCUMENT -> DocumentRow(
                    message, mine, textColor,
                    onTap = { onOpenDocument(message) },
                    onDoubleTap = reactWithHeart,
                    onLongPress = { onSelect(message) },
                )
                message.kind == MessageKind.CONTACT -> ContactBubble(
                    message, mine, textColor,
                    onDoubleTap = reactWithHeart,
                    onLongPress = { onSelect(message) },
                )
                emojiOnly -> Text(
                    message.text.trim(),
                    fontSize = when (emojiCount) {
                        1 -> 54.sp
                        2 -> 46.sp
                        else -> 40.sp
                    },
                    lineHeight = when (emojiCount) {
                        1 -> 62.sp
                        2 -> 54.sp
                        else -> 48.sp
                    },
                )
                else -> if (message.text.isNotBlank()) MessageBodyText(
                    message.text,
                    textColor,
                    mine = mine,
                    onToggleCheck = if (mine && message.kind == MessageKind.TEXT && message.deletedBy == null && !message.decryptFailed) {
                        { lineIndex -> onToggleChecklist(message, lineIndex) }
                    } else {
                        null
                    },
                )
            }
            // Link buttons (v3.15.1): a message holding a link
            // gets one-tap actions under the text — Join share
            // for a Tabut share link, Open link for any other,
            // and Copy either way.
            if (message.kind == MessageKind.TEXT && message.deletedBy == null && !message.decryptFailed) {
                LinkActions(message.text, mine, textColor, onJoinShareLink)
            }
            // A voice bubble carries its lock, time and ticks in
            // its own single row, so no second meta row under it.
            val voiceRendered = message.kind == MessageKind.VOICE && message.deletedBy == null && !message.decryptFailed
            if (!voiceRendered) {
                BubbleMeta(message, mine, textColor, Modifier.align(Alignment.End))
            }
        }
        // The double-tap heart: pops over the bubble centre
        // with a spring, rests a beat, then fades away.
        if (heartBurst > 0) {
            key(heartBurst) {
                val heartScale = remember { Animatable(0.3f) }
                val heartAlpha = remember { Animatable(1f) }
                LaunchedEffect(Unit) {
                    heartScale.animateTo(1.15f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
                    heartScale.animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow))
                    delay(320)
                    heartAlpha.animateTo(0f, tween(260))
                }
                Text(
                    "❤️",
                    fontSize = 46.sp,
                    modifier = Modifier.align(Alignment.Center)
                        .graphicsLayer { scaleX = heartScale.value; scaleY = heartScale.value; alpha = heartAlpha.value },
                )
            }
        }
        // Reaction badge attached right below the bubble's
        // bottom corner, outside the bubble background
        // (bottom-right on my messages, bottom-left on
        // theirs) — never inside the message.
        if (message.reactions.isNotEmpty() && message.deletedBy == null) {
            val emojis = message.reactions.values.distinct()
            val single = emojis.size == 1 && message.reactions.size == 1
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(50),
                shadowElevation = 4.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier
                    .align(if (mine) Alignment.BottomEnd else Alignment.BottomStart)
                    .offset(x = if (mine) 2.dp else (-2).dp, y = 21.dp),
            ) {
                if (single) {
                    Box(Modifier.size(27.dp), contentAlignment = Alignment.Center) {
                        Text(emojis.first(), fontSize = 15.sp)
                    }
                } else {
                    Row(
                        Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(emojis.take(3).joinToString(" "), fontSize = 13.sp)
                        if (message.reactions.size > 3) {
                            Text(
                                " ${message.reactions.size}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.W700,
                            )
                        }
                    }
                }
            }
        }
        // Pin badge on the bubble's top corner, mirroring
        // the reaction badge at the bottom: a pinned
        // message always carries its pin beside it. It
        // springs in when the pin lands and shrinks away
        // on unpin.
        androidx.compose.animation.AnimatedVisibility(
            visible = pinned && message.deletedBy == null,
            enter = scaleIn(
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                initialScale = 0.5f,
            ) + fadeIn(tween(160)),
            exit = scaleOut(tween(140), targetScale = 0.5f) + fadeOut(tween(120)),
            modifier = Modifier
                .align(if (mine) Alignment.TopEnd else Alignment.TopStart)
                .offset(x = if (mine) 4.dp else (-4).dp, y = (-9).dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CircleShape,
                shadowElevation = 4.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            ) {
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PushPin, "Pinned", Modifier.size(13.dp), tint = TabutColors.Blue)
                }
            }
        }
            }
        }
        if (!mine && canForward) ForwardButton { onForward(message) }
    }
}

/**
 * Text repeater: type a text and a count, and the text
 * lands in the composer repeated that many times (one per
 * line), ready to review and send.
 */
@Composable
private fun TextRepeaterSheet(onDismiss: () -> Unit, onInsert: (String) -> Unit) {
    var repeatText by remember { mutableStateOf("") }
    var repeatCount by remember { mutableStateOf("10") }
    val count = repeatCount.toIntOrNull() ?: 0
    val totalChars = if (count > 0) repeatText.length * count + (count - 1) else 0
    val valid = repeatText.isNotBlank() && count in 1..1000 && totalChars <= 10_000
    com.example.app.ui.components.TabutBottomSheet(onDismiss = onDismiss) {
        com.example.app.ui.components.SheetTitle("Text repeater")
        Text(
            "The repeated text goes into the message box — you send it when ready.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
        )
        // Every field sits in its own bordered well on the
        // plain surface tone, with a label above it, so the
        // sheet reads at a glance: what to type, how many
        // times, and what will land in the message box.
        val fieldShape = RoundedCornerShape(16.dp)
        val fieldColors = tabutFilledInputColors()
        Spacer(Modifier.height(16.dp))
        Text(
            "Text to repeat",
            fontSize = 13.sp,
            fontWeight = FontWeight.W700,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        TextField(
            value = repeatText,
            onValueChange = { repeatText = it },
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, fieldShape),
            placeholder = { Text("Type the text…") },
            shape = fieldShape,
            minLines = 2,
            maxLines = 4,
            colors = fieldColors,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "How many times",
            fontSize = 13.sp,
            fontWeight = FontWeight.W700,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { repeatCount = ((count - 1).coerceAtLeast(1)).toString() },
                modifier = Modifier.size(42.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            ) { Icon(Icons.Rounded.Remove, "One less") }
            Spacer(Modifier.width(10.dp))
            TextField(
                value = repeatCount,
                onValueChange = { repeatCount = it.filter { ch -> ch.isDigit() }.take(4) },
                modifier = Modifier.weight(1f).border(1.dp, MaterialTheme.colorScheme.outline, fieldShape),
                placeholder = { Text("10") },
                shape = fieldShape,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W700,
                ),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                ),
                colors = fieldColors,
            )
            Spacer(Modifier.width(10.dp))
            IconButton(
                onClick = { repeatCount = ((count + 1).coerceAtMost(1000)).toString() },
                modifier = Modifier.size(42.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            ) { Icon(Icons.Rounded.Add, "One more") }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 10, 20, 50, 100).forEach { preset ->
                com.example.app.ui.components.FilterPill(
                    label = preset.toString(),
                    selected = count == preset,
                    onClick = { repeatCount = preset.toString() },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Preview",
            fontSize = 13.sp,
            fontWeight = FontWeight.W700,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier.fillMaxWidth().clip(fieldShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, fieldShape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (repeatText.isBlank()) {
                Text(
                    "Your repeated text will preview here.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                )
            } else {
                Column {
                    val shown = minOf(count.coerceAtLeast(1), 3)
                    repeat(shown) {
                        Text(repeatText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (count > shown) {
                        Text(
                            "… and ${count - shown} more lines",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
        Text(
            when {
                repeatText.isBlank() -> "Write the text first."
                count !in 1..1000 -> "Count must be between 1 and 1000."
                totalChars > 10_000 -> "That is over 10,000 characters — lower the count."
                else -> "Will insert $count lines · $totalChars characters."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 10.dp),
        )
        Spacer(Modifier.height(16.dp))
        com.example.app.ui.components.PillButton(
            text = if (valid) "Insert $count lines" else "Insert",
            onClick = {
                if (valid) onInsert(List(count) { repeatText }.joinToString("\n"))
            },
            enabled = valid,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * A text message body with markdown lists: lines starting
 * `1.` / `a.` / `i.` / `*` draw as list items with a bold
 * marker and a hanging indent; every other line is plain
 * text. A message with no list lines renders exactly as
 * before.
 */
/**
 * Counts the emoji in [text] when the whole message is
 * emoji (and spaces) — 0 when any other character rides
 * along. Grapheme clusters come from BreakIterator, so
 * ZWJ sequences and skin tones count as one emoji.
 */
private fun emojiOnlyCount(text: String): Int {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return 0
    val iterator = java.text.BreakIterator.getCharacterInstance()
    iterator.setText(trimmed)
    var count = 0
    var start = iterator.first()
    var end = iterator.next()
    while (end != java.text.BreakIterator.DONE) {
        val cluster = trimmed.substring(start, end)
        if (cluster.isNotBlank()) {
            if (!cluster.codePoints().anyMatch { cp ->
                    cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF ||
                        cp in 0x2B00..0x2BFF || cp in 0x2194..0x21AA ||
                        cp == 0x2764 || cp == 0x203C || cp == 0x2049
                }
            ) {
                return 0
            }
            count++
        }
        start = end
        end = iterator.next()
    }
    return count
}

/** First link in a message, trailing sentence punctuation trimmed. */
private fun firstLink(text: String): String? =
    Regex("https?://[^\\s<>\"']+").find(text)?.value?.trimEnd('.', ',', ')', ']', '!', '?', ';', ':', '\'', '"')

/** Join/Open + Copy pills under a link message (v3.15.1). */
@Composable
private fun LinkActions(text: String, mine: Boolean, textColor: Color, onJoinShareLink: (String) -> Unit) {
    val url = remember(text) { firstLink(text) } ?: return
    val share = remember(url) { Regex("/share/[A-Za-z0-9_-]+(\\?p=|#)").containsMatchIn(url) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copied by remember(url) { mutableStateOf(false) }
    val pillBg = if (mine) Color.White.copy(alpha = 0.22f) else TabutColors.Blue.copy(alpha = 0.14f)
    val pillFg = if (mine) Color.White else TabutColors.Blue
    Row(
        Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(pillBg)
                .clickableScale(0.94f) {
                    if (share) onJoinShareLink(url)
                    else runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (share) Icons.Outlined.Monitor else Icons.Outlined.OpenInNew,
                null, Modifier.size(15.dp), tint = pillFg,
            )
            Text(
                if (share) "Join share" else "Open link",
                color = pillFg, fontSize = 13.sp, fontWeight = FontWeight.W700,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(pillBg)
                .clickableScale(0.94f) {
                    clipboard.setText(AnnotatedString(url))
                    copied = true
                    com.example.app.ui.components.TabutToast.show("Link copied")
                }
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(15.dp), tint = pillFg)
            Text(
                if (copied) "Copied" else "Copy",
                color = pillFg, fontSize = 13.sp, fontWeight = FontWeight.W700,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun MessageBodyText(
    text: String,
    textColor: Color,
    mine: Boolean = false,
    onToggleCheck: ((Int) -> Unit)? = null,
) {
    val lines = remember(text) { text.split("\n") }
    val parsed = remember(text) { com.example.app.ui.components.ListMarkdown.parseForRender(lines) }
    if (parsed.none { it != null }) {
        Text(text, color = textColor, fontSize = 16.sp, lineHeight = 21.sp)
        return
    }
    Column {
        lines.forEachIndexed { index, line ->
            val item = parsed[index]
            when {
                item != null && item.kind == com.example.app.ui.components.ListMarkdown.Kind.CHECKLIST -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = (item.indent.length * 6).dp.coerceAtMost(36.dp)),
                ) {
                    // The tick box: empty square, or filled
                    // with a check when the item is done. On
                    // my own messages it taps to flip the
                    // tick through the edit path.
                    val boxScale by animateFloatAsState(
                        targetValue = if (item.checked) 1f else 0.92f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                        label = "checklistTick",
                    )
                    Box(
                        Modifier.size(20.dp).graphicsLayer { scaleX = boxScale; scaleY = boxScale }
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    !item.checked -> Color.Transparent
                                    mine -> Color.White
                                    else -> TabutColors.Blue
                                },
                            )
                            .border(
                                1.5.dp,
                                if (item.checked) Color.Transparent else textColor.copy(alpha = 0.65f),
                                RoundedCornerShape(6.dp),
                            )
                            .then(if (onToggleCheck != null) Modifier.clickableScale(0.85f) { onToggleCheck(index) } else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (item.checked) {
                            Icon(
                                Icons.Rounded.Done,
                                "Done",
                                Modifier.size(14.dp),
                                tint = if (mine) TabutColors.Blue else Color.White,
                            )
                        }
                    }
                    Text(
                        item.content,
                        color = if (item.checked) textColor.copy(alpha = 0.65f) else textColor,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        textDecoration = if (item.checked) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }
                item != null -> Row {
                    Text(
                        item.marker,
                        color = textColor,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.W700,
                        modifier = Modifier.widthIn(min = 28.dp).padding(end = 4.dp),
                    )
                    Text(
                        item.content,
                        color = textColor,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
                line.isBlank() -> Spacer(Modifier.height(7.dp))
                else -> Text(line, color = textColor, fontSize = 16.sp, lineHeight = 21.sp)
            }
        }
    }
}

/**
 * A shared phone contact: name, numbers, and one-tap Call /
 * Save contact. Tapping a number calls it; Save opens the
 * phone's add-contact screen prefilled.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactBubble(message: ChatMessage, mine: Boolean, textColor: Color, onDoubleTap: () -> Unit = {}, onLongPress: () -> Unit = {}) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val (name, phones) = remember(message.text) {
        com.example.app.data.model.parseContactCard(message.text)
    }
    // The contact renders as its own card in the surface
    // colour variables — never on the blue bubble colour —
    // so the name and numbers stay readable on both sides.
    val cardText = MaterialTheme.colorScheme.onSurface
    val cardMuted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.widthIn(min = 230.dp, max = 290.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Person, null, Modifier.size(25.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Column(Modifier.weight(1f).padding(start = 11.dp)) {
                    Text(name, color = cardText, fontSize = 16.sp, fontWeight = FontWeight.W700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (phones.size == 1) "1 number" else "${phones.size} numbers",
                        color = cardMuted,
                        fontSize = 12.sp,
                    )
                }
            }
            phones.forEach { phone ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 9.dp).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        phone, color = cardText, fontSize = 15.sp, fontWeight = FontWeight.W600,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(phone))
                            com.example.app.ui.components.TabutToast.show("Number copied")
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Outlined.ContentCopy, "Copy number", Modifier.size(18.dp), tint = cardMuted)
                    }
                    IconButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.content.Intent.ACTION_DIAL, Uri.parse("tel:$phone")),
                                )
                            }
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Outlined.Call, "Call $name", Modifier.size(18.dp), tint = TabutColors.Blue)
                    }
                }
            }
            if (phones.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 11.dp).clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .combinedClickable(
                            onClick = {
                                runCatching {
                                    val intent = android.content.Intent(android.content.Intent.ACTION_INSERT).apply {
                                        type = android.provider.ContactsContract.Contacts.CONTENT_TYPE
                                        putExtra(android.provider.ContactsContract.Intents.Insert.NAME, name)
                                        putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, phones.first())
                                        if (phones.size > 1) {
                                            putExtra(android.provider.ContactsContract.Intents.Insert.SECONDARY_PHONE, phones[1])
                                        }
                                    }
                                    context.startActivity(intent)
                                }.onFailure {
                                    com.example.app.ui.components.TabutToast.show("Could not open the contacts app.")
                                }
                            },
                            onDoubleClick = onDoubleTap,
                            onLongClick = onLongPress,
                        )
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.PersonAdd, null, Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        "Save contact",
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.W700,
                        modifier = Modifier.padding(start = 7.dp),
                    )
                }
            }
        }
    }
}

/**
 * The small forward button beside every message, sitting
 * in the empty space next to the bubble — left of my
 * messages, right of theirs. Just the paper-plane glyph:
 * no background circle behind it, in the quiet gray from
 * [TabutColors.ForwardIconGray] (#323232). This is the
 * only forward entry point in the chat list; the
 * long-press selection bar deliberately has no Forward
 * action. The box stays a little larger than the glyph
 * so the tap still lands easily.
 */
@Composable
private fun ForwardButton(onClick: () -> Unit) {
    Box(
        Modifier.padding(horizontal = 3.dp).size(28.dp)
            .clickableScale(0.85f) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            com.example.app.ui.components.ForwardIcon,
            "Forward message",
            Modifier.size(15.dp),
            tint = TabutColors.ForwardIconGray,
        )
    }
}

/**
 * A document inside its bubble: icon tile, name, type and
 * size. The file auto-downloads, so a tap opens it in
 * whichever app handles its type.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentRow(message: ChatMessage, mine: Boolean, textColor: Color, onTap: () -> Unit, onDoubleTap: () -> Unit, onLongPress: () -> Unit) {
    val file = message.mediaPath?.let { java.io.File(it) }?.takeIf { it.exists() }
    val downloading = file == null && message.mediaId != null && !message.mediaUnavailable
    val extension = (message.fileName ?: file?.name ?: "")
        .substringAfterLast('.', "").uppercase()
    val meta = when {
        message.mediaUnavailable -> "Unavailable"
        downloading -> "Downloading…"
        file != null -> listOf(extension, formatFileSize(file.length()))
            .filter { it.isNotBlank() }.joinToString(" · ")
        else -> extension
    }
    Row(
        Modifier.clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                // Always tappable: when the file is missing
                // the tap re-downloads it first instead of
                // doing nothing. Double-tap reacts like
                // every other bubble surface — without it
                // a double-tap opened the file twice.
                onClick = onTap,
                onDoubleClick = onDoubleTap,
                onLongClick = onLongPress,
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(14.dp))
                .background(if (mine) Color.White.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (downloading) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = textColor)
            } else {
                Icon(
                    Icons.Outlined.Description,
                    null,
                    Modifier.size(24.dp),
                    tint = if (mine) Color.White else TabutColors.Blue,
                )
            }
        }
        Column(Modifier.padding(start = 10.dp)) {
            Text(
                message.fileName ?: "Document",
                color = textColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.W600,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Text(
                    meta,
                    color = textColor.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}

private fun openDocument(context: android.content.Context, file: java.io.File) {
    runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, com.example.app.ui.components.documentMimeType(file.name))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // The ClipData carries the read grant to viewer
            // apps that hand the file to another activity;
            // without it some viewers report the file as
            // missing (ENOENT) even though it exists.
            clipData = android.content.ClipData.newRawUri(file.name, uri)
        }
        context.startActivity(intent)
    }.onFailure {
        com.example.app.ui.components.TabutToast.show("No app can open this file")
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024} KB"
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

@Composable
private fun BubbleMeta(message: ChatMessage, mine: Boolean, textColor: Color, modifier: Modifier = Modifier) {
    // No fillMaxWidth here: it forced every bubble to full width,
    // even for a two-letter message. The caller aligns this row
    // to the bubble's end instead.
    Row(
        modifier.padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        if (message.edited) Text("edited ", color = textColor.copy(alpha = 0.65f), fontSize = 10.sp)
        // Every end-to-end encrypted message carries a tiny
        // lock next to its time: text, photo, video, drawing,
        // document and sticker alike. Voice notes keep their
        // lock next to the duration instead.
        if (message.encrypted && message.kind != MessageKind.VOICE) {
            Icon(
                Icons.Outlined.Lock,
                "End-to-end encrypted",
                Modifier.size(10.dp).padding(end = 2.dp),
                tint = textColor.copy(alpha = 0.75f),
            )
        }
        Text(formatTime(message.timestamp), color = textColor.copy(alpha = 0.75f), fontSize = 11.sp)
        if (mine) {
            // On a deleted message's thin background the ticks
            // go muted to match, instead of bright white.
            val deleted = message.deletedBy != null
            DeliveryTicks(
                message.status,
                Modifier.padding(start = 3.dp),
                tickColor = if (deleted) textColor.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.95f),
                discColor = if (deleted) MaterialTheme.colorScheme.surfaceContainerHigh else TabutColors.Blue,
            )
        }
    }
}

/**
 * Circled delivery ticks on my bubbles, using the circled
 * check icon itself:
 * clock = sending, single circled tick = sent, double
 * circled tick (outline) = received, double circled tick
 * (filled) = seen.
 */
@Composable
private fun DeliveryTicks(
    status: DeliveryStatus,
    modifier: Modifier = Modifier,
    tickColor: Color = Color.White.copy(alpha = 0.95f),
    discColor: Color = TabutColors.Blue,
) {
    when (status) {
        DeliveryStatus.PENDING -> Icon(
            Icons.Rounded.Schedule,
            "Sending",
            modifier.size(13.dp),
            tint = tickColor.copy(alpha = 0.85f),
        )
        DeliveryStatus.SENT -> Icon(
            Icons.Outlined.CheckCircle,
            "Sent",
            modifier.size(13.dp),
            tint = tickColor,
        )
        DeliveryStatus.DELIVERED -> Box(modifier.width(20.dp).height(13.dp)) {
            Icon(
                Icons.Outlined.CheckCircle,
                null,
                Modifier.size(13.dp).align(Alignment.CenterStart),
                tint = tickColor,
            )
            // The front circle sits on a bubble-coloured disc
            // sized to the icon's own circle, so the back
            // circle tucks cleanly behind it — its line is
            // hidden where the front circle covers it, with
            // no gap and no crossing lines.
            Box(
                Modifier.size(13.dp).align(Alignment.CenterEnd),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(11.dp).clip(CircleShape).background(discColor))
                Icon(Icons.Outlined.CheckCircle, "Received", Modifier.size(13.dp), tint = tickColor)
            }
        }
        DeliveryStatus.READ -> Box(modifier.width(20.dp).height(13.dp)) {
            Icon(
                Icons.Filled.CheckCircle,
                null,
                Modifier.size(13.dp).align(Alignment.CenterStart),
                tint = tickColor.copy(alpha = 0.55f),
            )
            Icon(
                Icons.Filled.CheckCircle,
                "Seen",
                Modifier.size(13.dp).align(Alignment.CenterEnd),
                tint = tickColor,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaBubble(
    message: ChatMessage,
    token: String,
    mine: Boolean,
    textColor: Color,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onDoubleTap: () -> Unit = {},
) {
    val model = when {
        message.mediaUnavailable -> null
        message.encrypted && message.mediaPath == null -> null
        else -> message.mediaPath
    }
    // Tapping the photo/video itself opens it full-screen;
    // double-tapping it reacts, like the rest of the bubble.
    // Media stays inside the bubble's two-thirds-screen cap.
    val maxMediaWidth = ((androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * 2 / 3) - 24).dp
    if (model == null) {
        // Still downloading (auto-download is already running)
        // or gone for good: a quiet placeholder tile, sized
        // like the media it will become.
        Box(
            Modifier.widthIn(max = maxMediaWidth).width(240.dp).height(170.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (mine) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (message.mediaUnavailable) {
                    Icon(Icons.Outlined.BrokenImage, null, Modifier.size(28.dp), tint = textColor.copy(alpha = 0.7f))
                    Text(
                        "Media unavailable",
                        color = textColor.copy(alpha = 0.8f),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                } else {
                    CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp, color = textColor)
                    Text(
                        "Downloading…",
                        color = textColor.copy(alpha = 0.8f),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
        return
    }
    Box(
        Modifier.clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onOpen, onDoubleClick = onDoubleTap, onLongClick = onLongPress),
    ) {
        if (message.kind == MessageKind.VIDEO) {
            ChatVideoThumbnail(
                model,
                Modifier.widthIn(max = maxMediaWidth).height(190.dp).clip(RoundedCornerShape(16.dp)),
            )
        } else {
            AsyncImage(
                model = model,
                contentDescription = message.fileName ?: "Media",
                contentScale = ContentScale.Crop,
                modifier = Modifier.widthIn(max = maxMediaWidth).height(190.dp).clip(RoundedCornerShape(16.dp)),
            )
        }
        if (message.kind == MessageKind.VIDEO) {
            Box(Modifier.align(Alignment.Center).size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, "Play video", tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
        if (isGifMessage(message)) {
            Surface(
                Modifier.align(Alignment.TopStart).padding(6.dp),
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.55f),
            ) {
                Text(
                    "GIF",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.W700,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
    if (message.text.isNotBlank()) {
        Text(message.text, color = textColor, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

/** First-frame thumbnail for a video bubble (Coil cannot decode video files). */
@Composable
private fun ChatVideoThumbnail(model: String, modifier: Modifier = Modifier) {
    val thumb by produceState<Bitmap?>(null, model) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                if (model.startsWith("http")) {
                    retriever.setDataSource(model, emptyMap())
                } else {
                    retriever.setDataSource(model)
                }
                val frame = retriever.getFrameAtTime(0)
                retriever.release()
                frame
            }.getOrNull()
        }
    }
    val bmp = thumb
    if (bmp != null) {
        Image(bmp.asImageBitmap(), "Video thumbnail", modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Videocam, null, Modifier.size(30.dp), tint = Color.White.copy(alpha = 0.7f))
        }
    }
}

/** True when the message carries a GIF (by name or local file). */
private fun isGifMessage(message: ChatMessage): Boolean =
    message.fileName?.lowercase()?.endsWith(".gif") == true ||
        message.mediaPath?.lowercase()?.endsWith(".gif") == true

/** MIME type for a media message, from its file extension. */
private fun mediaMimeFor(message: ChatMessage): String =
    when ((message.fileName ?: message.mediaPath ?: "").substringAfterLast('.', "").lowercase()) {
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "png" -> "image/png"
        "mp4" -> "video/mp4"
        "jpg", "jpeg" -> "image/jpeg"
        else -> if (message.kind == MessageKind.VIDEO) "video/mp4" else "image/jpeg"
    }

/**
 * Copies a photo/GIF/video to the clipboard as a file URI so
 * it can be pasted into Tabut or another app — GIFs keep
 * their animation because the original bytes are shared.
 */
private fun copyMediaToClipboard(context: android.content.Context, message: ChatMessage): Boolean {
    val file = message.mediaPath?.let { java.io.File(it) }?.takeIf { it.exists() } ?: return false
    return runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val clipboardManager = context.getSystemService(android.content.ClipboardManager::class.java) ?: return false
        clipboardManager.setPrimaryClip(
            android.content.ClipData.newUri(context.contentResolver, message.fileName ?: "Tabut media", uri),
        )
        true
    }.getOrDefault(false)
}

/**
 * Saves a media message's original bytes into the gallery
 * (Pictures/Tabut, or Movies/Tabut for video) with its real
 * MIME type, so a saved GIF stays animated.
 */
private fun saveMediaToGallery(context: android.content.Context, message: ChatMessage): Boolean {
    val file = message.mediaPath?.let { java.io.File(it) }?.takeIf { it.exists() } ?: return false
    val mime = mediaMimeFor(message)
    val isVideo = mime.startsWith("video/")
    val rawName = (message.fileName ?: file.name).substringAfterLast('/')
    val displayName = rawName.ifBlank { "Tabut_${System.currentTimeMillis()}" }
    return runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val collection = if (isVideo) {
                android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
                put(
                    android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                    if (isVideo) "Movies/Tabut" else "Pictures/Tabut",
                )
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(collection, values) ?: return false
            context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: return false
            values.clear()
            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            true
        } else {
            val dir = java.io.File(
                context.getExternalFilesDir(
                    if (isVideo) android.os.Environment.DIRECTORY_MOVIES else android.os.Environment.DIRECTORY_PICTURES,
                ),
                "Tabut",
            ).apply { mkdirs() }
            val out = java.io.File(dir, displayName)
            file.inputStream().use { input -> out.outputStream().use { input.copyTo(it) } }
            android.media.MediaScannerConnection.scanFile(context, arrayOf(out.absolutePath), arrayOf(mime), null)
            true
        }
    }.getOrDefault(false)
}

/**
 * Full-screen viewer for photos, videos and drawings from a chat.
 * Photos pinch/double-tap to zoom, videos play in place, and the
 * side arrows move between the chat's media.
 */
@Composable
private fun MediaViewer(
    mediaMessages: List<ChatMessage>,
    initialMessageId: String,
    token: String,
    screenProtect: Boolean = false,
    titleFor: (ChatMessage) -> String,
    onClose: () -> Unit,
    onForward: (ChatMessage) -> Unit,
) {
    if (mediaMessages.isEmpty()) return
    var index by remember(initialMessageId) {
        mutableIntStateOf(mediaMessages.indexOfFirst { it.id == initialMessageId }.coerceAtLeast(0))
    }
    val current = mediaMessages[index.coerceIn(mediaMessages.indices)]
    val model = current.mediaPath

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Truly full screen: the system bars hide while media
        // is open and return with an edge swipe.
        val viewerView = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect {
            val window = (viewerView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            if (window != null) {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, viewerView)
                controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior =
                    androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                // The viewer is its own dialog window, so the
                // chat's FLAG_SECURE does not reach it — set it
                // here too while screen protect is on, or a
                // screenshot of the full-screen photo would
                // slip past the chat's protection.
                if (screenProtect) {
                    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 16.dp, top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, "Close", tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(titleFor(current), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.W700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatTime(current.timestamp), color = Color(0xFF9A9AA0), fontSize = 12.sp, maxLines = 1)
                    }
                    if (mediaMessages.size > 1) {
                        Text("${index + 1} / ${mediaMessages.size}", color = Color(0xFF9A9AA0), fontSize = 13.sp)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when {
                        model == null -> Text("This media is unavailable.", color = Color.White, fontSize = 15.sp)
                        current.kind == MessageKind.VIDEO -> ViewerVideo(model)
                        else -> ZoomableImage(model, current.fileName ?: "Photo")
                    }
                    if (index > 0) {
                        Box(
                            Modifier.align(Alignment.CenterStart).padding(start = 8.dp).size(40.dp)
                                .clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                                .clickableScale(0.9f) { index -= 1 },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous", tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }
                    if (index < mediaMessages.lastIndex) {
                        Box(
                            Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).size(40.dp)
                                .clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                                .clickableScale(0.9f) { index += 1 },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next", tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }
                }
                if (current.text.isNotBlank()) {
                    Text(
                        current.text,
                        color = Color.White,
                        fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                // Copy (image/GIF to the clipboard, animation
                // intact) and Save (original bytes into the
                // gallery) for the media on screen.
                val viewerContext = androidx.compose.ui.platform.LocalContext.current
                val viewerScope = rememberCoroutineScope()
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier.clickableScale(0.95f) {
                            // Screen protect: a clipboard copy
                            // hands the file to other apps, so
                            // it is blocked like saving.
                            com.example.app.ui.components.TabutToast.show(
                                if (screenProtect) {
                                    "Screen protect is on — copying is blocked in this chat."
                                } else if (copyMediaToClipboard(viewerContext, current)) {
                                    if (isGifMessage(current)) "GIF copied" else "Copied"
                                } else {
                                    "Could not copy this media"
                                },
                            )
                        },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(17.dp), tint = Color.White)
                            Text(" Copy", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.W700)
                        }
                    }
                    // Screen protect removes the Forward
                    // button here too, same as in the chat
                    // list; turning it off brings it back.
                    if (!screenProtect) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.clickableScale(0.95f) {
                                onForward(current)
                            },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(com.example.app.ui.components.ForwardIcon, null, Modifier.size(17.dp), tint = Color.White)
                                Text(" Forward", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.W700)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = TabutColors.Blue,
                        modifier = Modifier.clickableScale(0.95f) {
                            if (screenProtect) {
                                com.example.app.ui.components.TabutToast.show("Screen protect is on — saving is blocked in this chat.")
                            } else {
                                viewerScope.launch {
                                    val saved = withContext(Dispatchers.IO) { saveMediaToGallery(viewerContext, current) }
                                    com.example.app.ui.components.TabutToast.show(
                                        if (saved) "Saved to gallery" else "Could not save this media",
                                    )
                                }
                            }
                        },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Download, null, Modifier.size(17.dp), tint = Color.White)
                            Text(" Save", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.W700)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableImage(model: String, contentDescription: String) {
    var scale by remember(model) { mutableFloatStateOf(1f) }
    var offset by remember(model) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 5f)
        offset = if (scale <= 1f) Offset.Zero else offset + panChange
    }
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            }
            .transformable(transformState)
            .pointerInput(model) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                    }
                })
            },
    )
}

@Composable
private fun ViewerVideo(model: String) {
    var playing by remember(model) { mutableStateOf(true) }
    var videoView by remember(model) { mutableStateOf<android.widget.VideoView?>(null) }
    DisposableEffect(model) {
        onDispose {
            runCatching { videoView?.stopPlayback() }
            videoView = null
        }
    }
    Box(
        Modifier.fillMaxSize().clickable {
            val vv = videoView ?: return@clickable
            if (vv.isPlaying) {
                vv.pause()
                playing = false
            } else {
                vv.start()
                playing = true
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { ctx ->
                android.widget.VideoView(ctx).apply {
                    val uri = if (model.startsWith("http")) Uri.parse(model) else Uri.fromFile(java.io.File(model))
                    setVideoURI(uri)
                    setOnPreparedListener { start() }
                    setOnCompletionListener { playing = false }
                    setOnErrorListener { _, _, _ -> playing = false; true }
                    videoView = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (!playing) {
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(38.dp), tint = Color.White)
            }
        }
    }
}

@Composable
private fun VoiceBubble(message: ChatMessage, token: String, mine: Boolean, textColor: Color, onDoubleTap: () -> Unit = {}, onLongPress: () -> Unit = {}) {
    var player by remember(message.id) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(message.id) { mutableStateOf(false) }
    var progress by remember(message.id) { mutableStateOf(0f) }
    var positionSec by remember(message.id) { mutableIntStateOf(0) }
    var scrubbing by remember(message.id) { mutableStateOf(false) }
    var scrubFraction by remember(message.id) { mutableStateOf(0f) }
    var error by remember(message.id) { mutableStateOf<String?>(null) }
    DisposableEffect(message.id) {
        onDispose {
            runCatching { player?.release() }
            player = null
        }
    }
    LaunchedEffect(playing) {
        while (playing) {
            val p = player
            if (p != null) {
                val duration = runCatching { p.duration }.getOrDefault(0)
                val position = runCatching { p.currentPosition }.getOrDefault(0)
                progress = if (duration > 0) position.toFloat() / duration else 0f
                positionSec = position / 1000
            }
            delay(120)
        }
    }
    // Auto-download keeps the file ready; until it lands the
    // play button shows progress instead of trying to stream
    // ciphertext it could never play.
    val downloading = message.encrypted && message.mediaPath == null &&
        message.mediaId != null && !message.mediaUnavailable
    fun startPlayer(seekFraction: Float = 0f) {
        val localFile = message.mediaPath?.takeIf { java.io.File(it).exists() }
        val source = localFile
            ?: if (message.encrypted) null
            else null
        if (source == null) {
            if (!downloading) error = "Voice message unavailable"
            return
        }
        runCatching {
            val created = MediaPlayer().apply {
                setDataSource(source)
                setOnPreparedListener { prepared ->
                    if (seekFraction > 0f && prepared.duration > 0) {
                        runCatching { prepared.seekTo((seekFraction * prepared.duration).toInt()) }
                        progress = seekFraction
                    }
                    prepared.start()
                    playing = true
                }
                setOnCompletionListener { playing = false; progress = 0f; positionSec = 0 }
                setOnErrorListener { _, _, _ -> error = "Could not play voice message"; playing = false; true }
                prepareAsync()
            }
            player = created
        }.onFailure { error = "Could not play voice message" }
    }
    fun toggle() {
        val current = player
        if (current != null && playing) {
            runCatching { current.pause() }
            playing = false
            return
        }
        if (current != null) {
            runCatching { current.start() }
            playing = true
            return
        }
        startPlayer()
    }
    // Dragging the wave's knob (or tapping the wave) seeks:
    // with a live player it seeks in place, before first play
    // it starts playback from the dragged position.
    fun seekToFraction(fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        val p = player
        if (p != null) {
            val duration = runCatching { p.duration }.getOrDefault(0)
            if (duration > 0) {
                runCatching { p.seekTo((f * duration).toInt()) }
                progress = f
                positionSec = (f * duration / 1000).toInt()
            }
        } else {
            startPlayer(f)
        }
    }
    // The whole voice area — play button, wave and the
    // time row under it — spans 2/3 of the screen width
    // (minus the bubble's own side padding). The wave
    // takes what is left after the play button; a wider
    // voice bubble looked bad.
    val voiceWidthDp = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * 2 / 3 - 24).coerceAtLeast(210)
    val waveWidthDp = (voiceWidthDp - 50).coerceAtLeast(140)
    val voiceWidth = voiceWidthDp.dp
    Column(Modifier.width(voiceWidth)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape)
                    .background(if (mine) Color.White.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primaryContainer)
                    .clickableScale(0.88f) { toggle() },
                contentAlignment = Alignment.Center,
            ) {
                if (downloading) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = textColor)
                } else {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (playing) "Pause voice message" else "Play voice message",
                        tint = textColor,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
            // A real waveform: every bar is the peak level of
            // its slice of the recording, so loud parts stand
            // tall, quiet parts stay short and silence drops
            // to a dot — sharp bar-to-bar changes, like the
            // sound itself. (Interpolating between levels and
            // lifting the quiet parts made it look flat.)
            val rawLevels = if (message.waveform.isNotEmpty()) {
                message.waveform.map { it.toFloat().coerceIn(0f, 1f) }
            } else {
                // Older notes without a stored wave: a varied
                // stand-in with quiet gaps, never a flat row.
                List(48) { i ->
                    val h = Math.floorMod(message.id.hashCode() + i * 53, 100) / 100f
                    if (h < 0.18f) 0.06f else 0.25f + h * 0.7f
                }
            }
            val peak = rawLevels.maxOrNull()?.takeIf { it > 0.02f } ?: 1f
            // 3dp bars with ~2dp gaps across the wave width.
            val barCount = (waveWidthDp / 5).coerceIn(40, 64)
            val levels = List(barCount) { i ->
                val from = i * rawLevels.size / barCount
                val to = ((i + 1) * rawLevels.size / barCount).coerceAtLeast(from + 1)
                val bucketPeak = rawLevels.subList(from, to.coerceAtMost(rawLevels.size)).maxOrNull() ?: 0f
                val normalized = (bucketPeak / peak).coerceIn(0f, 1f)
                Math.pow(normalized.toDouble(), 0.8).toFloat()
            }
            // The wave carries a round knob at the play
            // position; dragging it (or tapping the wave)
            // seeks freely, like the reference design.
            val displayProgress = if (scrubbing) scrubFraction else progress
            BoxWithConstraints(
                Modifier.fillMaxWidth().height(38.dp)
                    .pointerInput(message.id) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                scrubbing = true
                                scrubFraction = if (size.width > 0) (offset.x / size.width).coerceIn(0f, 1f) else 0f
                                seekToFraction(scrubFraction)
                            },
                            onHorizontalDrag = { change, _ ->
                                scrubFraction = if (size.width > 0) (change.position.x / size.width).coerceIn(0f, 1f) else 0f
                                seekToFraction(scrubFraction)
                                change.consume()
                            },
                            onDragEnd = { scrubbing = false },
                            onDragCancel = { scrubbing = false },
                        )
                    }
                    .pointerInput(message.id) {
                        // Tap seeks, double-tap reacts and
                        // long-press selects — the wave covers
                        // most of the voice bubble, so without
                        // these the bubble's own gestures
                        // never reached it.
                        detectTapGestures(
                            onTap = { offset ->
                                if (size.width > 0) seekToFraction((offset.x / size.width).coerceIn(0f, 1f))
                            },
                            onDoubleTap = { onDoubleTap() },
                            onLongPress = { onLongPress() },
                        )
                    },
            ) {
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    levels.forEachIndexed { index, level ->
                        val played = index.toFloat() / levels.size.coerceAtLeast(1) <= displayProgress
                        Box(
                            Modifier.width(3.dp).height((3 + level * 29).dp).clip(RoundedCornerShape(2.dp))
                                .background(textColor.copy(alpha = if (played) 1f else 0.4f)),
                        )
                    }
                }
                val knobSize = if (scrubbing) 17.dp else 13.dp
                val knobX = (maxWidth * displayProgress - knobSize / 2).coerceIn(0.dp, maxWidth - knobSize)
                Surface(
                    color = if (mine) Color.White else TabutColors.Blue,
                    shape = CircleShape,
                    shadowElevation = 3.dp,
                    modifier = Modifier.align(Alignment.CenterStart).offset(x = knobX).size(knobSize),
                ) {}
            }
        // Time only, under the wave — the file size never
        // belongs in a chat. While dragging, the time follows
        // the knob.
        val duration = if (message.durationSec > 0) "%d:%02d".format(message.durationSec / 60, message.durationSec % 60) else ""
        val shownSec = if (scrubbing && message.durationSec > 0) (scrubFraction * message.durationSec).toInt() else positionSec
        val timeLabel = when {
            duration.isBlank() -> ""
            scrubbing || playing || progress > 0f -> "%d:%02d".format(shownSec / 60, shownSec % 60)
            else -> duration
        }
        // One single row under the wave: lock and voice length
        // on the left, the message's clock time and delivery
        // ticks on the right — never two stacked rows.
        Row(
            Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // End-to-end encrypted voice notes carry the lock.
            if (message.encrypted) {
                Icon(Icons.Outlined.Lock, "End-to-end encrypted", Modifier.size(12.dp), tint = textColor.copy(alpha = 0.85f))
                Spacer(Modifier.width(4.dp))
            }
            if (timeLabel.isNotBlank()) {
                Text(timeLabel, color = textColor.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.W600)
            }
            Spacer(Modifier.weight(1f))
            Text(formatTime(message.timestamp), color = textColor.copy(alpha = 0.75f), fontSize = 11.sp)
            if (mine) {
                DeliveryTicks(
                    message.status,
                    Modifier.padding(start = 3.dp),
                    tickColor = Color.White.copy(alpha = 0.95f),
                    discColor = TabutColors.Blue,
                )
            }
        }
        error?.let { Text(it, color = textColor, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)) }
            }
        }
    }
}

/**
 * The real waveform of a recorded voice note: the audio file
 * is decoded to PCM and each bar is the RMS level of its
 * slice, mapped on a decibel scale so loud speech stands
 * tall, quiet speech stays short and silence drops away.
 * Returns 60 bars (0.03–1.0), or null when decoding fails.
 */
private suspend fun decodeVoiceWaveform(file: java.io.File): List<Double>? = withContext(Dispatchers.IO) {
    runCatching {
        val extractor = android.media.MediaExtractor()
        extractor.setDataSource(file.absolutePath)
        var trackIndex = -1
        var format: android.media.MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val candidate = extractor.getTrackFormat(i)
            if (candidate.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                trackIndex = i
                format = candidate
                break
            }
        }
        val audioFormat = format
        if (trackIndex < 0 || audioFormat == null) {
            extractor.release()
            return@runCatching null
        }
        extractor.selectTrack(trackIndex)
        val mime = audioFormat.getString(android.media.MediaFormat.KEY_MIME) ?: return@runCatching null
        val sampleRate = audioFormat.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)
        val channels = audioFormat.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        val codec = android.media.MediaCodec.createDecoderByType(mime)
        codec.configure(audioFormat, null, null, 0)
        codec.start()
        // RMS level per 25ms window of PCM samples.
        val windowSamples = (sampleRate / 40).coerceAtLeast(1) * channels
        val windows = mutableListOf<Double>()
        var sumSquares = 0.0
        var sampleCount = 0
        val info = android.media.MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var guard = 0
        while (!outputDone && guard++ < 20000) {
            if (!inputDone) {
                val inputIndex = codec.dequeueInputBuffer(10_000)
                if (inputIndex >= 0) {
                    val buffer = codec.getInputBuffer(inputIndex)
                    val size = if (buffer != null) extractor.readSampleData(buffer, 0) else -1
                    if (size < 0) {
                        codec.queueInputBuffer(inputIndex, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val outputIndex = codec.dequeueOutputBuffer(info, 10_000)
            if (outputIndex >= 0) {
                val buffer = codec.getOutputBuffer(outputIndex)
                if (buffer != null && info.size > 0) {
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val shorts = buffer.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                    while (shorts.hasRemaining()) {
                        val value = shorts.get().toDouble() / 32768.0
                        sumSquares += value * value
                        sampleCount++
                        if (sampleCount >= windowSamples) {
                            windows += kotlin.math.sqrt(sumSquares / sampleCount)
                            sumSquares = 0.0
                            sampleCount = 0
                        }
                    }
                }
                codec.releaseOutputBuffer(outputIndex, false)
                if (info.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
        }
        if (sampleCount > 0) windows += kotlin.math.sqrt(sumSquares / sampleCount)
        runCatching { codec.stop() }
        codec.release()
        extractor.release()
        if (windows.isEmpty()) return@runCatching null
        // 60 bars, each the RMS of its slice of windows.
        val bars = (0 until 60).map { bucket ->
            val from = bucket * windows.size / 60
            val to = ((bucket + 1) * windows.size / 60).coerceAtLeast(from + 1).coerceAtMost(windows.size)
            val slice = windows.subList(from, to)
            kotlin.math.sqrt(slice.sumOf { it * it } / slice.size.coerceAtLeast(1))
        }
        // Scale against the 98th percentile (one loud click
        // must not flatten the rest), then map on a 36dB
        // range so the shape reads like the sound.
        val sorted = bars.sorted()
        val scale = sorted[(sorted.size * 0.98).toInt().coerceIn(0, sorted.size - 1)].takeIf { it > 0.001 }
            ?: return@runCatching null
        bars.map { value ->
            if (value <= 0.0001) 0.03 else ((20 * kotlin.math.log10(value / scale) + 36) / 36).coerceIn(0.03, 1.0)
        }
    }.getOrNull()
}

private fun queryFileName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()
}

private fun Color.luminance(): Float = 0.299f * red + 0.587f * green + 0.114f * blue
