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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.imePadding
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.ui.graphics.graphicsLayer
import android.media.MediaPlayer
import androidx.compose.material.icons.outlined.PushPin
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
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.app.ui.components.SystemPill
import com.example.app.ui.components.TabutAvatar
import com.example.app.ui.components.formatLastSeen
import com.example.app.ui.components.formatTime
import com.example.app.ui.theme.TabutColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.example.app.ui.components.clickableScale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    initialContact: Contact,
    session: Session,
    repository: ChatRepository,
    onBack: () -> Unit,
    onOpenGroupInfo: (Contact) -> Unit = {},
    onOpenShare: () -> Unit = {},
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
    var editorUri by remember { mutableStateOf<Uri?>(null) }
    val messages by remember(owner, contact.chatId) { repository.messages(contact.chatId) }
        .collectAsState(initial = emptyList())
    val reversedMessages = remember(messages) { messages.asReversed() }
    val typing by repository.typingFrom.collectAsState()
    val presence by repository.presence.collectAsState()
    var restoreDraft by remember { mutableStateOf<String?>(null) }
    var reply by remember { mutableStateOf<ChatMessage?>(null) }
    var selectedMessage by remember { mutableStateOf<ChatMessage?>(null) }
    // Where the selected bubble sits on screen, so the reaction
    // bar can float right next to it while everything else blurs.
    var selectedRect by remember { mutableStateOf<IntRect?>(null) }
    LaunchedEffect(selectedMessage?.id) { if (selectedMessage == null) selectedRect = null }
    var viewingMedia by remember { mutableStateOf<ChatMessage?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf("") }
    var showTimerMenu by remember { mutableStateOf(false) }
    val disappearing by repository.disappearing.collectAsState()
    val disappearingSeconds = disappearing[contact.chatId] ?: 0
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
    LaunchedEffect(jumpTargetId, messages.size) {
        val target = jumpTargetId
        if (target != null) {
            val index = messages.indexOfFirst { it.id == target }
            if (index >= 0) listState.animateScrollToItem(messages.size - 1 - index)
        }
    }

    // Keep the conversation pinned to the newest message: a new
    // message arriving or being sent, the other side typing,
    // me typing, or the keyboard opening all glide the list to
    // the very bottom (index 0 in this reversed list) and hold
    // it there. A pinned-message jump pauses the pinning until
    // the user scrolls back to the bottom themselves.
    val peerTyping = typing.contains(contact.username)
    val imeBottom = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(
        androidx.compose.ui.platform.LocalDensity.current,
    )
    val newestMessageId = messages.lastOrNull()?.id
    LaunchedEffect(newestMessageId, peerTyping, imeBottom > 0) {
        if (jumpTargetId == null && messages.isNotEmpty()) {
            listState.animateScrollToItem(0)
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

    LaunchedEffect(messages.size) {
        val unread = messages.filter { !it.mine && it.status != DeliveryStatus.READ && it.id !in readIds }
        if (unread.isNotEmpty()) {
            repository.markReadMessages(contact.chatId, messages)
            readIds.addAll(unread.map { it.id })
        }
    }

    var attachOpen by remember { mutableStateOf(false) }
    var stickerOpen by remember { mutableStateOf(false) }
    var drawingOpen by remember { mutableStateOf(false) }

    // Tabut's own camera (CameraScreen) — never the phone's
    // default camera app. Shots go through the photo editor.
    var cameraOpen by remember { mutableStateOf(false) }

    // System back closes one layer at a time, topmost first:
    // media viewer, editor, pickers, camera, panels, selection,
    // then the reply quote — only then does back leave the chat.
    androidx.activity.compose.BackHandler(
        enabled = viewingMedia != null || cameraOpen || drawingOpen || stickerOpen || attachOpen || groupInfoOpen || photoManagerOpen || videoManagerOpen || editorUri != null || selectedMessage != null || reply != null,
    ) {
        when {
            viewingMedia != null -> viewingMedia = null
            editorUri != null -> editorUri = null
            photoManagerOpen -> photoManagerOpen = false
            videoManagerOpen -> videoManagerOpen = false
            cameraOpen -> cameraOpen = false
            drawingOpen -> drawingOpen = false
            stickerOpen -> stickerOpen = false
            attachOpen -> attachOpen = false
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

    fun sendUri(uri: Uri) {
        scope.launch {
            sending = true
            error = null
            runCatching {
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not read file.")
                val name = queryFileName(context, uri) ?: "attachment"
                val kind = when {
                    mime.startsWith("image/") -> MessageKind.IMAGE
                    mime.startsWith("video/") -> MessageKind.VIDEO
                    mime.startsWith("audio/") -> MessageKind.VOICE
                    else -> MessageKind.DOCUMENT
                }
                repository.sendMedia(contact.username, contact.chatId, bytes, mime, name, kind) { uploadProgress = it }
            }.onFailure { error = it.message }
            uploadProgress = -1
            sending = false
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
            // Downsample the sampled amplitudes to at most 30 bars.
            val bars = if (capturedAmplitudes.size <= 30) {
                capturedAmplitudes
            } else {
                (0 until 30).map { bucket ->
                    val from = bucket * capturedAmplitudes.size / 30
                    val to = ((bucket + 1) * capturedAmplitudes.size / 30).coerceAtLeast(from + 1)
                    capturedAmplitudes.subList(from, to.coerceAtMost(capturedAmplitudes.size)).maxOrNull() ?: 0.1f
                }
            }
            val wave = bars.map { it.toDouble().coerceIn(0.05, 1.0) }
            val duration = maxOf(capturedSeconds, (capturedAmplitudes.size * 0.12).toInt(), 1)
            scope.launch {
                sending = true
                runCatching {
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
            delay(120)
            val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            amplitudes = (amplitudes + (amp / 32767f).coerceIn(0.05f, 1f)).takeLast(36)
        }
    }
    LaunchedEffect(recording, recordingPaused) {
        while (recording && !recordingPaused) {
            delay(1000)
            recordingSeconds++
        }
    }

    fun send(text: String) {
        if (text.isBlank() || sending) return
        val quoted = reply
        reply = null
        scope.launch {
            sending = true
            runCatching { repository.sendText(contact.username, text, contact.chatId, quoted) }
                .onFailure { error = it.message; restoreDraft = text }
            sending = false
        }
    }

    if (showEditDialog) {
        val target = selectedMessage
        com.example.app.ui.components.TabutBottomSheet(onDismiss = { showEditDialog = false }) {
            com.example.app.ui.components.SheetTitle("Edit message")
            TextField(value = editText, onValueChange = { editText = it }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = TextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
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
                    color = TabutColors.DeleteRedDark,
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
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickableScale(0.97f) {
                            if (contact.kind == "group") groupInfoOpen = true else onOpenProfile()
                        },
                    ) {
                        AvatarImage(contact.username, contact.name, size = 40.dp, kind = contact.kind, online = if (contact.kind == "chat") (presence[contact.username] ?: false) else null)
                        Column(Modifier.padding(start = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(contact.name, fontSize = 17.sp, fontWeight = FontWeight.W700, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                            val online = presence[contact.username] == true
                            Text(
                                when {
                                    typing.contains(contact.username) -> "typing…"
                                    online -> "Online"
                                    contact.kind == "group" -> {
                                        val memberCount = contact.members.size.coerceAtLeast(1)
                                        "$memberCount member${if (memberCount == 1) "" else "s"}"
                                    }
                                    contact.kind == "note" -> "On this phone only"
                                    else -> formatLastSeen(contact.lastTime.takeIf { it > 0 })
                                },
                                fontSize = 13.sp,
                                color = if (online || typing.contains(contact.username)) TabutColors.Success else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                },
                actions = {
                    // Calls exist for people and groups only — a
                    // note or a pending request has nobody to ring.
                    if (contact.kind == "chat" || contact.kind == "group") {
                        IconButton(onClick = { onCall(false) }) { Icon(Icons.Outlined.Phone, "Voice call") }
                        IconButton(onClick = { onCall(true) }) { Icon(Icons.Outlined.Videocam, "Video call") }
                    }
                },
                // A bar that reads as a bar: its own surface tone
                // plus a divider, so the header never blends into
                // the messages scrolling under it.
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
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
                        SelectionAction(Icons.Outlined.PushPin, "Pin", destructive = false, enabled = true) {
                            val added = repository.togglePin(contact.chatId, selectedForBar)
                            error = if (added) "Message pinned." else "Message unpinned."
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
                            clipboard.setText(AnnotatedString(selectedForBar.text.ifBlank { selectedForBar.fileName ?: "" }))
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
                    error = error,
                    sending = sending,
                    restoreDraft = restoreDraft,
                    onDraftRestored = { restoreDraft = null },
                    onInputActivity = {
                        if (jumpTargetId == null &&
                            (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
                        ) {
                            scope.launch { listState.animateScrollToItem(0) }
                        }
                    },
                    onAttach = { attachOpen = true },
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
            if (contact.kind == "outgoing") {
                Box(
                    Modifier.then(selectionBlur).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)).padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Request sent — waiting for a reply", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (disappearingSeconds > 0) {
                Box(
                    Modifier.then(selectionBlur).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)).padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Messages disappear after ${com.example.app.ui.components.disappearingLabel(disappearingSeconds)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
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
                            Text("typing…", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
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
                        token = session.token,
                        onReply = { reply = it },
                        selected = isSelectedItem,
                        onSelect = { selectedMessage = it },
                        onOpenMedia = { viewingMedia = it },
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
        }
    })
    if (stickerOpen) StickerPicker(onDismiss = { stickerOpen = false }, onPick = { pack, name ->
        stickerOpen = false
        scope.launch { runCatching { repository.sendSticker(contact.username, contact.chatId, com.example.app.ui.components.StickerCatalog.reference(pack, name)) }.onFailure { error = it.message } }
    })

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
            titleFor = { item ->
                if (item.mine) "You" else item.senderUsername?.takeIf { it.isNotBlank() } ?: contact.name
            },
            onClose = { viewingMedia = null },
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
            onBack = { photoManagerOpen = false },
            onPick = { uri -> photoManagerOpen = false; editorUri = uri },
        )
    }
    if (videoManagerOpen) {
        VideoManagerScreen(
            onBack = { videoManagerOpen = false },
            onSend = { uri -> videoManagerOpen = false; sendUri(uri) },
        )
    }
    editorUri?.let { uri ->
        PhotoEditorScreen(
            uri = uri,
            onBack = { editorUri = null },
            onSend = { bytes, name -> editorUri = null; sendBytes(bytes, "image/jpeg", name, MessageKind.IMAGE) },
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
                destructive -> TabutColors.DeleteRedDark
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    contact: Contact,
    nicknames: Map<String, String> = emptyMap(),
    token: String,
    selected: Boolean,
    onReply: (ChatMessage) -> Unit,
    onSelect: (ChatMessage) -> Unit,
    onOpenMedia: (ChatMessage) -> Unit,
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
    val maxBubbleWidth = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * 2 / 3).dp
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bubbleColor = if (mine) TabutColors.Blue else if (dark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White
    val textColor = if (mine) Color.White else MaterialTheme.colorScheme.onSurface
    val shape = if (mine) RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp) else RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
    // Swipe-to-reply: drag the bubble toward the centre
    // (right for theirs, left for mine); past the threshold
    // the reply opens and the bubble springs back. Tapping
    // the bubble still replies too.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val maxDragPx = with(density) { 76.dp.toPx() }
    val replyThresholdPx = with(density) { 52.dp.toPx() }
    var swiping by remember(message.id) { mutableStateOf(false) }
    var dragX by remember(message.id) { mutableFloatStateOf(0f) }
    val animatedDragX by animateFloatAsState(
        targetValue = if (swiping) dragX else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "swipeReply",
    )
    val swipeProgress = (kotlin.math.abs(animatedDragX) / replyThresholdPx).coerceIn(0f, 1f)
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = if (message.reactions.isNotEmpty() && message.deletedBy == null) 25.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            Modifier.pointerInput(message.id, message.deletedBy) {
                if (message.deletedBy != null) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { swiping = true; dragX = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        dragX = if (mine) (dragX + dragAmount).coerceIn(-maxDragPx, 0f) else (dragX + dragAmount).coerceIn(0f, maxDragPx)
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
            // The reply arrow revealed behind the bubble.
            if (swipeProgress > 0f) {
                Box(
                    Modifier.align(if (mine) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 8.dp)
                        .size((26 + 10 * swipeProgress).dp)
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
                .then(if (selected) Modifier.border(1.dp, TabutColors.Blue, shape) else Modifier)
                .combinedClickable(onClick = { if (message.deletedBy == null) onReply(message) }, onLongClick = { onSelect(message) })
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            if (!mine && contact.kind == "group") {
                Text(
                    nicknames[message.senderUsername?.lowercase()] ?: message.senderUsername ?: contact.username,
                    color = TabutColors.Blue, fontSize = 12.sp, fontWeight = FontWeight.W700,
                )
            }
            message.replyTo?.takeIf { message.deletedBy == null }?.let { quote ->
                Column(
                    Modifier.padding(bottom = 6.dp)
                        .background(if (mine) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
                        .padding(7.dp),
                ) {
                    Text(if (message.replyMine) "You" else message.replySender ?: contact.username, color = if (mine) Color.White else TabutColors.Blue, fontSize = 12.sp, fontWeight = FontWeight.W700)
                    Text(quote, color = textColor.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                message.kind == MessageKind.VOICE -> VoiceBubble(message, token, mine, textColor)
                message.kind in setOf(MessageKind.IMAGE, MessageKind.VIDEO, MessageKind.DRAWING) -> MediaBubble(
                    message, token, mine, textColor,
                    onOpen = { onOpenMedia(message) },
                    onLongPress = { onSelect(message) },
                )
                message.kind == MessageKind.DOCUMENT -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Description, null, Modifier.size(20.dp), tint = textColor)
                        Text(
                            message.fileName ?: "Document",
                            color = textColor,
                            fontSize = 15.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                else -> if (message.text.isNotBlank()) Text(message.text, color = textColor, fontSize = 16.sp, lineHeight = 21.sp)
            }
            BubbleMeta(message, mine, textColor, Modifier.align(Alignment.End))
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
            }
        }
    }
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
            Icon(
                when (message.status) {
                    DeliveryStatus.PENDING -> Icons.Rounded.Schedule
                    DeliveryStatus.SENT -> Icons.Rounded.Check
                    DeliveryStatus.DELIVERED, DeliveryStatus.READ -> Icons.Rounded.DoneAll
                },
                "Delivery status",
                Modifier.size(15.dp).padding(start = 2.dp),
                tint = textColor.copy(alpha = 0.9f),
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
) {
    val model = when {
        message.mediaUnavailable -> null
        message.encrypted && message.mediaPath == null -> null
        else -> message.mediaPath ?: message.mediaId?.let { "${ApiConfig.BASE_URL}/media/$it?token=${Uri.encode(token)}" }
    }
    if (model == null) {
        Text(
            when {
                message.mediaUnavailable -> "Encrypted media unavailable"
                else -> "Decrypting media…"
            },
            color = textColor,
            fontSize = 14.sp,
        )
        return
    }
    // Tapping the photo/video itself opens it full-screen; the
    // bubble's own tap (reply) only applies outside the media.
    // Media stays inside the bubble's two-thirds-screen cap.
    val maxMediaWidth = ((androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * 2 / 3) - 24).dp
    Box(
        Modifier.clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress),
    ) {
        if (message.kind == MessageKind.VIDEO) {
            ChatVideoThumbnail(
                model,
                Modifier.widthIn(max = maxMediaWidth).height(190.dp).clip(RoundedCornerShape(12.dp)),
            )
        } else {
            AsyncImage(
                model = model,
                contentDescription = message.fileName ?: "Media",
                contentScale = ContentScale.Crop,
                modifier = Modifier.widthIn(max = maxMediaWidth).height(190.dp).clip(RoundedCornerShape(12.dp)),
            )
        }
        if (message.kind == MessageKind.VIDEO) {
            Box(Modifier.align(Alignment.Center).size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, "Play video", tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
        val file = message.mediaPath?.let { java.io.File(it) }
        val size = file?.takeIf { it.exists() }?.length() ?: 0L
        if (size > 0) {
            Surface(
                Modifier.align(Alignment.BottomStart).padding(6.dp),
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.55f),
            ) {
                Text(
                    if (size >= 1024 * 1024) "%.1f MB".format(size / 1024.0 / 1024.0) else "%.1f KB".format(size / 1024.0),
                    color = Color.White,
                    fontSize = 11.sp,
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
    titleFor: (ChatMessage) -> String,
    onClose: () -> Unit,
) {
    if (mediaMessages.isEmpty()) return
    var index by remember(initialMessageId) {
        mutableIntStateOf(mediaMessages.indexOfFirst { it.id == initialMessageId }.coerceAtLeast(0))
    }
    val current = mediaMessages[index.coerceIn(mediaMessages.indices)]
    val model = current.mediaPath
        ?: current.mediaId?.let { "${ApiConfig.BASE_URL}/media/$it?token=${Uri.encode(token)}" }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 16.dp, top = 4.dp),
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
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                } else {
                    Spacer(Modifier.navigationBarsPadding().height(8.dp))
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
private fun VoiceBubble(message: ChatMessage, token: String, mine: Boolean, textColor: Color) {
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
    fun startPlayer(seekFraction: Float = 0f) {
        val source = message.mediaPath?.takeIf { java.io.File(it).exists() }
            ?: message.mediaId?.let { "${ApiConfig.BASE_URL}/media/$it?token=${Uri.encode(token)}" }
        if (source == null) {
            error = "Voice message unavailable"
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
    // Compact: a little wider for longer notes, never a
    // full-width slab.
    val screenCap = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * 2 / 3 - 24).coerceAtLeast(150)
    val voiceWidth = (150 + message.durationSec * 3).coerceIn(165, 225).coerceAtMost(screenCap).dp
    Column(Modifier.width(voiceWidth)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (playing) "Pause voice message" else "Play voice message",
                tint = textColor,
                modifier = Modifier.size(34.dp).clickableScale(0.88f) { toggle() },
            )
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
            // Dense waveform: the recorded levels are resampled
            // to many bars and normalized to their peak, so the
            // wave is always clearly visible (raw recorder
            // amplitudes are tiny and rendered almost flat).
            val rawLevels = if (message.waveform.isNotEmpty()) message.waveform.map { it.toFloat().coerceIn(0f, 1f) }
            else List(36) { i -> 0.3f + Math.floorMod(message.id.hashCode() + i * 37, 65) / 100f }
            val peak = rawLevels.maxOrNull()?.takeIf { it > 0.02f } ?: 1f
            val barCount = 36
            val levels = List(barCount) { i ->
                val pos = if (rawLevels.size <= 1) 0f else i.toFloat() / (barCount - 1) * (rawLevels.size - 1)
                val lo = pos.toInt().coerceIn(0, rawLevels.size - 1)
                val hi = (lo + 1).coerceAtMost(rawLevels.size - 1)
                val frac = pos - lo
                val level = (rawLevels[lo] * (1f - frac) + rawLevels[hi] * frac) / peak
                Math.pow(level.coerceIn(0.12f, 1f).toDouble(), 0.75).toFloat()
            }
            // The wave carries a round knob at the play
            // position; dragging it (or tapping the wave)
            // seeks freely, like the reference design.
            val displayProgress = if (scrubbing) scrubFraction else progress
            BoxWithConstraints(
                Modifier.fillMaxWidth().height(34.dp)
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
                        detectTapGestures { offset ->
                            if (size.width > 0) seekToFraction((offset.x / size.width).coerceIn(0f, 1f))
                        }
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
                            Modifier.width(2.5.dp).height((4 + level * 24).dp).clip(RoundedCornerShape(2.dp))
                                .background(textColor.copy(alpha = if (played) 1f else 0.45f)),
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
        if (timeLabel.isNotBlank() || message.encrypted) {
            Row(
                Modifier.padding(top = 1.dp),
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
            }
        }
        error?.let { Text(it, color = textColor, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)) }
            }
        }
    }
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
