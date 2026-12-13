package com.example.app.share

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.data.model.Contact
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.repository.ChatRepository
import com.example.app.call.AudioRoute
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.KeepScreenOn
import com.example.app.ui.components.SheetTitle
import com.example.app.ui.components.TabutBottomSheet
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.TabutColors
import com.example.app.ui.theme.destructiveRed
import androidx.compose.material.icons.outlined.Lock
import com.example.app.ui.components.pressScale
import com.example.app.ui.components.PillButton
import com.example.app.ui.theme.scaled
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.AppColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareScreen(
    session: Session,
    repository: ChatRepository,
    api: ApiClient,
    engine: ShareEngine,
    initialLink: String = "",
    /** "screen" or "camera" from the chat-list eye menu: sharing
     * starts right away, like the reference build. */
    autoStart: String? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val state by engine.state.collectAsState()
    val share by engine.session.collectAsState()
    val remote by engine.remoteFrame.collectAsState()
    val viewer by engine.viewerFrame.collectAsState()
    val local by engine.localFrame.collectAsState()
    val elapsed by engine.elapsed.collectAsState()
    val videoOn by engine.videoOn.collectAsState()
    val micOn by engine.micOn.collectAsState()
    val speakerOn by engine.speakerOn.collectAsState()
    val audioRoute by engine.audioRoute.collectAsState()
    var audioSheetOpen by remember { mutableStateOf(false) }
    var shareSheetOpen by remember { mutableStateOf(false) }
    var sendingToBuddy by remember { mutableStateOf<String?>(null) }
    // Accepted buddies for the share sheet's first row —
    // same filter as the Buddies tab's Buddies list.
    val allContacts by repository.contacts().collectAsState(initial = emptyList())
    val buddies = remember(allContacts, session.username) {
        allContacts.filter {
            it.kind == "chat" && !it.hidden && it.username.isNotBlank() &&
                !it.username.equals(session.username, true)
        }.sortedBy { it.name.lowercase() }
    }
    val remoteVideoOn by engine.remoteVideoOn.collectAsState()
    val error by engine.error.collectAsState()
    val networkQuality by engine.networkQuality.collectAsState()
    val reconnecting by engine.reconnecting.collectAsState()
    // Reopening Share during a live session shows that
    // session's kind (camera controls for a camera share).
    var kind by remember(autoStart) { mutableStateOf(autoStart ?: share?.kind ?: "screen") }
    var pendingScreenStart by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(initialLink.isNotBlank()) }
    var link by remember { mutableStateOf(initialLink) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingCameraStart by remember { mutableStateOf(false) }
    var pendingCameraOn by remember { mutableStateOf(false) }
    var pendingMicOn by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }

    val projection = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        ScreenShareActivity.pendingConsent = if (result.resultCode == android.app.Activity.RESULT_OK && result.data != null) result.resultCode to result.data!! else null
        if (ScreenShareActivity.pendingConsent != null) scope.launch { engine.start("", "Screen", "screen") }
        else {
            message = "Screen capture was not allowed."
            starting = false
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        when {
            pendingCameraOn -> {
                // Viewer (or host) turning Camera on mid-share:
                // publish only with the permission, otherwise
                // the capture service errors and kills the share.
                pendingCameraOn = false
                if (grants[Manifest.permission.CAMERA] == true) engine.setVideo(true)
                else message = "Camera permission is required to show your camera."
            }
            pendingMicOn -> {
                pendingMicOn = false
                if (grants[Manifest.permission.RECORD_AUDIO] == true) engine.setMic(true)
                else message = "Microphone permission is required to talk."
            }
            pendingScreenStart -> {
                // Mic decided (granted or not) — now ask for the screen.
                pendingScreenStart = false
                val manager = context.getSystemService(MediaProjectionManager::class.java)
                projection.launch(manager.createScreenCaptureIntent())
            }
            pendingCameraStart && grants[Manifest.permission.CAMERA] == true -> {
                pendingCameraStart = false
                scope.launch { engine.start("", "Camera", "camera") }
            }
            pendingCameraStart -> {
                pendingCameraStart = false
                starting = false
                message = "Camera permission is required for Camera Share."
            }
            else -> starting = false
        }
    }

    fun startSharing() {
        if (starting) return
        starting = true
        if (kind == "screen") {
            // One system dialog at a time: mic first, then the screen
            // consent from the permission callback.
            pendingScreenStart = true
            permissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        } else {
            pendingCameraStart = true
            permissions.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    LaunchedEffect(initialLink) { if (initialLink.isNotBlank()) engine.join(initialLink) }
    // Eye-menu quick launch starts sharing immediately.
    // The eye menu only preselects the kind; sharing starts when the
    // user taps Start (they may want to Join instead).
    LaunchedEffect(state) {
        if (state == ShareEngine.State.LIVE || state == ShareEngine.State.ENDED || state == ShareEngine.State.ERROR) starting = false
    }
    // No dispose-stop: the engine belongs to the app, so Back
    // leaves this screen but the share keeps running. The
    // Stop button (and logout) ends it.

    val isHost = share?.host == true
    val live = state == ShareEngine.State.LIVE
    val inSession = share != null && (live || state == ShareEngine.State.STARTING)
    // Watching (or hosting) a camera/screen share: the screen
    // must not time out and go dark mid-share. Held only
    // while this screen is visible and the session is
    // starting/live — Back, Stop, end or error releases it.
    // Keyed on the engine state, not inSession: the session
    // object lands a moment after STARTING begins.
    KeepScreenOn(state == ShareEngine.State.STARTING || live)
    // The live session's kind wins: joining a camera share
    // by link must lay out as camera even though the local
    // kind picker still says screen.
    val sessionKind = share?.kind ?: kind
    val title = when {
        joining && !inSession -> "Join a share"
        sessionKind == "camera" -> "Camera Share"
        else -> "Screen Share"
    }

    var expanded by remember { mutableStateOf(false) }

    Scaffold(topBar = {
        TopAppBar(
            title = {
                Text(
                    title,
                    fontSize = AppDimens.TextTitle.scaled(),
                    fontWeight = FontWeight.W700,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            // Status pill in the header row, top right
            // beside the title: just dot + Watching
            // (host: Sharing) + lock — no viewer
            // name/count, no eye pill. The dot is the
            // network health dot. Off the preview, so
            // the picture keeps that height.
            actions = {
                if (live || state == ShareEngine.State.ENDED) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (state == ShareEngine.State.ENDED) {
                                Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = AppColors.Success)
                                Text(
                                    " Ended",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.W700,
                                    maxLines = 1,
                                )
                            } else {
                                com.example.app.ui.components.NetworkQualityDot(networkQuality, reconnecting)
                                Text(
                                    when {
                                        reconnecting -> " Reconnecting…"
                                        isHost -> " Sharing"
                                        else -> " Watching"
                                    },
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.W700,
                                    maxLines = 1,
                                )
                                Icon(
                                    Icons.Outlined.Lock,
                                    "End-to-end encrypted",
                                    Modifier.padding(start = 5.dp).size(12.dp),
                                    tint = AppColors.Success,
                                )
                            }
                        }
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding)
                // In a live session the preview weights into
                // all leftover height — a scrolling column
                // cannot weight, and the old half-screen cap
                // left the bottom half of the phone empty.
                .then(if (inSession) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            if (!inSession) {
                SegmentedShareJoin(joining) { joining = it }
                Spacer(Modifier.height(18.dp))
            }
            AnimatedContent(
                modifier = if (inSession) Modifier.weight(1f) else Modifier,
                targetState = joining && !inSession,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "shareJoin",
            ) { showJoin ->
                if (showJoin) {
                    Column {
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(AppDimens.RadiusMd.scaled()),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(40.dp).clip(CircleShape).background(TabutColors.Blue.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(Icons.Rounded.Link, null, Modifier.size(20.dp), tint = TabutColors.Blue) }
                                    Text("Join with a link", fontSize = 16.sp, fontWeight = FontWeight.W700, modifier = Modifier.padding(start = 12.dp))
                                }
                                OutlinedTextField(
                                    link, { link = it },
                                    label = { Text("Share link") },
                                    singleLine = false,
                                    minLines = 3,
                                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                                    shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant),
)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        PillButton(
                            "Join share",
                            { scope.launch { engine.join(link) } },
                            Modifier.fillMaxWidth(),
                            enabled = link.isNotBlank() && state != ShareEngine.State.STARTING,
                            loading = state == ShareEngine.State.STARTING,
                        )
                    }
                } else {
                    Column(if (inSession) Modifier.fillMaxSize() else Modifier) {
                        if (!inSession) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                KindCard(
                                    icon = Icons.Rounded.Monitor,
                                    title = "Screen",
                                    selected = kind == "screen",
                                    modifier = Modifier.weight(1f),
                                ) { kind = "screen" }
                                KindCard(
                                    icon = Icons.Rounded.Videocam,
                                    title = "Camera",
                                    selected = kind == "camera",
                                    modifier = Modifier.weight(1f),
                                ) { kind = "camera" }
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                        // The host watches their own outgoing
                        // picture — screen shares included: the
                        // preview shows exactly what viewers
                        // see, instead of a blank status card.
                        // (While this very screen is front, the
                        // preview mirrors it; in any other app
                        // it shows that app.)
                        // Camera share: while the opposite
                        // camera is on, they fill the preview
                        // BIG and there is no self view at all.
                        // Until then you see yourself (host),
                        // or the host (viewer). Screen share
                        // keeps its old layout exactly.
                        val oppositeFrame = if (isHost) viewer else remote
                        val frame = when {
                            sessionKind == "camera" && remoteVideoOn && oppositeFrame != null -> oppositeFrame
                            sessionKind == "camera" && isHost -> local
                            sessionKind == "camera" -> if (videoOn) local else remote
                            isHost -> local ?: viewer
                            else -> remote
                        }
                        // In a session the preview takes ALL
                        // the height the controls/status/link
                        // leave over (the old half-screen cap
                        // wasted the bottom half of the
                        // phone). The picture keeps its own
                        // shape inside (Fit, centred, no crop
                        // distortion). Before a session it is
                        // a fixed-shape placeholder card.
                        val previewMaxHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.5f).dp
                        val previewModifier = if (inSession) {
                            Modifier.fillMaxWidth().weight(1f)
                        } else {
                            Modifier.fillMaxWidth().animateContentSize(tween(300)).then(
                                if (expanded) {
                                    Modifier.aspectRatio(0.58f)
                                } else if (frame != null) {
                                    Modifier.height(previewMaxHeight)
                                } else {
                                    Modifier.aspectRatio(if (isHost && sessionKind == "screen") 1.35f else 1.02f)
                                },
                            )
                        }
                        Box(
                            previewModifier
                                .clip(RoundedCornerShape(AppDimens.RadiusMd.scaled()))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                frame != null -> {
                                    // Convert once per frame, not per recomposition.
                                    val frameBitmap = remember(frame) { frame.asImageBitmap() }
                                    Image(frameBitmap, "Live share", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                }
                                state == ShareEngine.State.ENDED -> PreviewPlaceholder(
                                    icon = if (sessionKind == "camera") Icons.Rounded.VideocamOff else Icons.Rounded.Monitor,
                                    title = "Share ended",
                                )
                                starting || state == ShareEngine.State.STARTING -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp))
                                    Text("Connecting…", color = Color(0xFFC7C7CC), fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
                                }
                                live && isHost && sessionKind == "screen" -> PreviewPlaceholder(
                                    icon = Icons.Rounded.Monitor,
                                    title = "Sharing your screen",
                                    subtitle = "Viewers see your screen. Switch to any app — the share keeps running.",
                                )
                                inSession -> PreviewPlaceholder(
                                    icon = if (sessionKind == "camera") Icons.Rounded.Videocam else Icons.Rounded.Monitor,
                                    title = if (isHost) "Waiting for a viewer" else "Connecting",
                                    // Joined the room but no frame yet:
                                    // the host created a link without
                                    // starting the broadcast (v3.15.1
                                    // says so instead of spinning).
                                    subtitle = if (!isHost && elapsed > 12) {
                                        "The host has not started broadcasting yet. Ask them to start sharing — this connects by itself."
                                    } else {
                                        null
                                    },
                                )
                                else -> PreviewPlaceholder(
                                    icon = if (sessionKind == "camera") Icons.Rounded.Videocam else Icons.Rounded.Monitor,
                                    title = if (sessionKind == "camera") "Camera preview" else "Screen preview",
                                )
                            }
                            val viewerFrame = viewer
                            if (sessionKind != "camera" && isHost && viewerFrame != null) {
                                Box(
                                    Modifier.align(Alignment.BottomEnd).padding(12.dp).size(84.dp, 112.dp)
                                        .clip(RoundedCornerShape(14.dp)).border(0.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(14.dp)).background(Color.DarkGray),
                                ) {
                                    Image(viewerFrame.asImageBitmap(), "Viewer camera", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                            }
                            if (live) {
                                // Top scrim + LIVE badge + viewer chip.
                                Box(
                                    Modifier.fillMaxWidth().height(72.dp).align(Alignment.TopCenter)
                                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent))),
                                )
                                val livePulse = rememberInfiniteTransition(label = "livePulse")
                                val dotAlpha by livePulse.animateFloat(
                                    initialValue = 1f, targetValue = 0.35f,
                                    animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
                                    label = "liveDot",
                                )
                                Row(
                                    Modifier.align(Alignment.TopStart).padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color(0xFFE5484D),
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White.copy(alpha = dotAlpha)))
                                            Text(
                                                " LIVE · %02d:%02d".format(elapsed / 60, elapsed % 60),
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.W700,
                                            )
                                        }
                                    }
                                }
                                if (reconnecting) {
                                    Surface(
                                        Modifier.align(Alignment.Center),
                                        shape = RoundedCornerShape(18.dp),
                                        color = Color.Black.copy(alpha = 0.55f),
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            com.example.app.ui.components.NetworkQualityDot(networkQuality, true)
                                            Text(
                                                if (isHost) "  Reconnecting…" else "  Host reconnecting…",
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.W600,
                                            )
                                        }
                                    }
                                }
                                // Fullscreen alone at the
                                // preview's top right — the
                                // status pill moved up into
                                // the header row.
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.5f),
                                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                                        .clickable { expanded = !expanded },
                                ) {
                                    Icon(
                                        if (expanded) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                        if (expanded) "Shrink preview" else "Expand preview",
                                        Modifier.padding(7.dp).size(19.dp),
                                        tint = Color.White,
                                    )
                                }
                            }
                        }
                        // Live controls sit just below the preview, on
                        // the plain background — never on top of the
                        // picture. Overlaying them covered the shared
                        // screen (including its own Copy/Share buttons)
                        // and read as part of the preview.
                        if (live) {
                            Spacer(Modifier.height(14.dp))
                            // Leave/Stop sits in the MIDDLE of
                            // the row, like End in a call:
                            // Mic | Camera | Leave | Switch |
                            // Speaker | Route (audio output
                            // icon, tap = route sheet). Equal
                            // weight slots keep it centred;
                            // with all six present the circles
                            // shrink a little so every label
                            // stays whole at 360 dp (content
                            // 328 dp / 6.3 units ≈ 52 dp a
                            // slot, 42 dp circles, 10 sp
                            // labels; Leave gets a wider slot
                            // for its pill + word).
                            val controlCount = 3 +
                                (if (sessionKind == "camera" || !isHost) 1 else 0) +
                                (if (sessionKind == "camera" && videoOn) 1 else 0) + 1
                            val compactControls = controlCount >= 6
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                            ) {
                                ControlCircle(
                                    icon = if (micOn) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                                    label = if (micOn) "Mute mic" else "Unmute mic",
                                    shortLabel = "Mic",
                                    active = micOn,
                                    modifier = Modifier.weight(1f),
                                    compact = compactControls,
                                ) {
                                    if (!micOn && context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                        pendingMicOn = true
                                        permissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                    } else {
                                        engine.setMic(!micOn)
                                    }
                                }
                                if (sessionKind == "camera" || !isHost) {
                                    ControlCircle(
                                        icon = if (videoOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                        label = if (videoOn) "Camera off" else "Camera on",
                                        shortLabel = "Camera",
                                        active = videoOn,
                                        modifier = Modifier.weight(1f),
                                        compact = compactControls,
                                    ) {
                                        if (!videoOn && context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                                            pendingCameraOn = true
                                            permissions.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                                        } else {
                                            engine.setVideo(!videoOn)
                                        }
                                    }
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.weight(1.3f),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(AppDimens.RadiusPill),
                                        color = destructiveRed(),
                                        modifier = Modifier.height(if (compactControls) 42.dp else 50.dp).clickable { engine.stop() },
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 12.dp).fillMaxSize(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                        ) {
                                            Icon(Icons.Rounded.Stop, null, Modifier.size(18.dp), tint = Color.White)
                                            Text(
                                                if (isHost) " Stop" else " Leave",
                                                color = Color.White,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.W700,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                    }
                                    // Blank label line so the pill
                                    // aligns with the circles and
                                    // their labels underneath.
                                    Text(" ", fontSize = if (compactControls) 10.sp else 11.sp, modifier = Modifier.padding(top = 5.dp))
                                }
                                if (sessionKind == "camera" && videoOn) {
                                    ControlCircle(
                                        icon = Icons.Rounded.Cameraswitch,
                                        label = "Switch camera",
                                        shortLabel = "Switch",
                                        active = true,
                                        modifier = Modifier.weight(1f),
                                        compact = compactControls,
                                    ) { engine.switchCamera() }
                                }
                                ControlCircle(
                                    icon = if (speakerOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                                    label = if (speakerOn) "Speaker off" else "Speaker on",
                                    shortLabel = "Speaker",
                                    active = speakerOn,
                                    modifier = Modifier.weight(1f),
                                    compact = compactControls,
                                ) { engine.setSpeaker(!speakerOn) }
                                // Audio output as a row button
                                // (was a pill below): icon =
                                // current route, blue while
                                // Bluetooth is the route, tap
                                // opens the route sheet where
                                // the device name shows.
                                ControlCircle(
                                    icon = shareRouteIcon(audioRoute.route),
                                    label = "Audio output",
                                    shortLabel = shareRouteShortLabel(audioRoute.route),
                                    active = audioRoute.route == AudioRoute.BLUETOOTH,
                                    modifier = Modifier.weight(1f),
                                    compact = compactControls,
                                ) { audioSheetOpen = true }
                            }
                        }
                        if (!(expanded && live) && (isHost || !live)) Spacer(Modifier.height(14.dp))
                        if (!(expanded && live) && (isHost || !live)) AnimatedContent(
                            targetState = when {
                                live -> "live"
                                starting || state == ShareEngine.State.STARTING -> "starting"
                                state == ShareEngine.State.ENDED -> "ended"
                                else -> "idle"
                            },
                            transitionSpec = {
                                (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 3 }) togetherWith fadeOut(tween(140))
                            },
                            label = "shareActions",
                        ) { phase ->
                            Column {
                                when (phase) {
                                    "ended" -> PrimaryShareButton(
                                        icon = Icons.Rounded.PlayArrow,
                                        text = "Start again",
                                    ) { startSharing() }
                                    "starting" -> PrimaryShareButton(
                                        icon = Icons.Rounded.PlayArrow,
                                        text = "Starting…",
                                        enabled = false,
                                        loading = true,
                                    ) {}
                                    "live" -> {
                                        if (isHost) {
                                            share?.let { sessionInfo ->
                                                Surface(
                                                    Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(AppDimens.RadiusMd.scaled()),
                                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                ) {
                                                    Column(Modifier.padding(16.dp)) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(Icons.Rounded.Link, null, Modifier.size(18.dp), tint = TabutColors.Blue)
                                                            Text(
                                                                " Share link",
                                                                fontSize = 15.sp,
                                                                fontWeight = FontWeight.W700,
                                                            )
                                                            Spacer(Modifier.weight(1f))
                                                            Icon(Icons.Outlined.Lock, "End-to-end encrypted", Modifier.size(15.dp), tint = AppColors.Success)
                                                        }
                                                        Surface(
                                                            Modifier.fillMaxWidth().padding(top = 12.dp),
                                                            shape = RoundedCornerShape(14.dp),
                                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        ) {
                                                            Text(
                                                                sessionInfo.link,
                                                                color = TabutColors.Blue,
                                                                fontSize = 13.sp,
                                                                maxLines = 2,
                                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                            )
                                                        }
                                                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                            Button(
                                                                onClick = { clipboard.setText(AnnotatedString(sessionInfo.link)); message = "Share link copied." },
                                                                modifier = Modifier.weight(1f).height(48.dp),
                                                                shape = RoundedCornerShape(16.dp),
                                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
                                                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                                                            ) { Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp)); Text(" Copy link", fontWeight = FontWeight.W700) }
                                                            Button(
                                                                onClick = { shareSheetOpen = true },
                                                                modifier = Modifier.weight(1f).height(48.dp),
                                                                shape = RoundedCornerShape(16.dp),
                                                                colors = ButtonDefaults.buttonColors(containerColor = TabutColors.Blue, contentColor = Color.White),
                                                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                                                            ) { Icon(Icons.Rounded.Share, null, Modifier.size(16.dp)); Text(" Share…", fontWeight = FontWeight.W700) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    else -> PrimaryShareButton(
                                        icon = if (kind == "camera") Icons.Rounded.Videocam else Icons.Rounded.Monitor,
                                        text = if (kind == "camera") "Start camera sharing" else "Start screen sharing",
                                        ready = true,
                                    ) { startSharing() }
                                }
                            }
                        }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp)) }
            if (!inSession) Spacer(Modifier.height(20.dp))
        }
    }
    if (shareSheetOpen && live && isHost) {
        share?.let { sessionInfo ->
            ShareLinkSheet(
                link = sessionInfo.link,
                kind = sessionInfo.kind,
                buddies = buddies,
                sendingTo = sendingToBuddy,
                onDismiss = { shareSheetOpen = false },
                onSendToBuddy = { buddy ->
                    if (sendingToBuddy == null) {
                        sendingToBuddy = buddy.username
                        scope.launch {
                            // Normal E2EE chat message carrying
                            // the link, same path the chat
                            // composer uses; the buddy's chat
                            // shows the Join share button.
                            val sent = runCatching {
                                repository.sendText(
                                    buddy.username,
                                    "Watch my ${sessionInfo.kind} share on Tabut: ${sessionInfo.link}",
                                    buddy.chatId,
                                )
                            }.isSuccess
                            sendingToBuddy = null
                            if (sent) {
                                shareSheetOpen = false
                                message = "Link sent to @${buddy.username}"
                            } else {
                                message = "Could not send the link to @${buddy.username}. Try again."
                            }
                        }
                    }
                },
                onError = { message = it },
            )
        }
    }
    if (audioSheetOpen && live) {
        TabutBottomSheet(onDismiss = { audioSheetOpen = false }) {
            SheetTitle("Audio output")
            ShareAudioRouteRow(
                Icons.Rounded.PhoneInTalk, "Earpiece", "Phone earpiece",
                audioRoute.route == AudioRoute.EARPIECE,
            ) { engine.selectAudioRoute(AudioRoute.EARPIECE); audioSheetOpen = false }
            ShareAudioRouteRow(
                Icons.Rounded.VolumeUp, "Speaker", "Loudspeaker",
                audioRoute.route == AudioRoute.SPEAKER,
            ) { engine.selectAudioRoute(AudioRoute.SPEAKER); audioSheetOpen = false }
            ShareAudioRouteRow(
                Icons.Rounded.Bluetooth, "Bluetooth",
                if (audioRoute.bluetoothAvailable) {
                    audioRoute.bluetoothName.ifBlank { "Bluetooth headset connected" }
                } else {
                    "No Bluetooth headset connected"
                },
                audioRoute.route == AudioRoute.BLUETOOTH,
                enabled = audioRoute.bluetoothAvailable,
            ) { engine.selectAudioRoute(AudioRoute.BLUETOOTH); audioSheetOpen = false }
            if (audioRoute.wiredAvailable) {
                ShareAudioRouteRow(
                    Icons.Rounded.Headset, "Headset", "Wired headset",
                    audioRoute.route == AudioRoute.WIRED,
                ) { engine.selectAudioRoute(AudioRoute.WIRED); audioSheetOpen = false }
            }
        }
    }
    LaunchedEffect(message) {
        message?.let { com.example.app.ui.components.TabutToast.show(it); message = null }
    }
}

private fun shareRouteIcon(route: AudioRoute): ImageVector = when (route) {
    AudioRoute.SPEAKER -> Icons.Rounded.VolumeUp
    AudioRoute.BLUETOOTH -> Icons.Rounded.Bluetooth
    AudioRoute.WIRED -> Icons.Rounded.Headset
    AudioRoute.EARPIECE -> Icons.Rounded.PhoneInTalk
}

/** Short label under the route button; the device name
 * itself shows in the route sheet. */
private fun shareRouteShortLabel(route: AudioRoute): String = when (route) {
    AudioRoute.SPEAKER -> "Speaker"
    AudioRoute.BLUETOOTH -> "Bluetooth"
    AudioRoute.WIRED -> "Wired"
    AudioRoute.EARPIECE -> "Earpiece"
}

/** One audio-output choice in the share sheet, same shape
 * as the call screen's rows but in share theme colours. */
@Composable
private fun ShareAudioRouteRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickableScale(0.98f) { if (enabled) onClick() }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, null, Modifier.size(21.dp),
                tint = when {
                    selected -> TabutColors.Blue
                    enabled -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                },
            )
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.4f),
                fontSize = 16.sp,
                fontWeight = FontWeight.W600,
            )
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(22.dp), tint = TabutColors.Blue)
    }
}

@Composable
private fun PrimaryShareButton(
    icon: ImageVector,
    text: String,
    enabled: Boolean = true,
    loading: Boolean = false,
    ready: Boolean = false,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = Modifier.fillMaxWidth().height(AppDimens.ButtonHeight.scaled())
            .pressScale(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, 0.97f),
        shape = RoundedCornerShape(AppDimens.RadiusMd.scaled()),
        colors = ButtonDefaults.buttonColors(containerColor = TabutColors.Blue, contentColor = Color.White),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
        } else if (ready) {
            // The ready tick lives inside the button now —
            // a small white circle with the tick, and the
            // encryption lock at the other end — instead of
            // a separate pill floating above it.
            Box(
                Modifier.size(21.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, "Ready", Modifier.size(13.dp), tint = Color.White)
            }
        } else {
            Icon(icon, null, Modifier.size(20.dp))
        }
        Text("  $text", fontWeight = FontWeight.W700, fontSize = AppDimens.TextBodyLg.scaled())
        if (ready && !loading) {
            Icon(
                Icons.Outlined.Lock,
                "End-to-end encrypted",
                Modifier.size(15.dp).padding(start = 2.dp),
                tint = Color.White.copy(alpha = 0.9f),
            )
        }
    }
}

@Composable
private fun KindCard(
    icon: ImageVector,
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) TabutColors.Blue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = tween(220),
        label = "kindBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) TabutColors.Blue else Color.Transparent,
        animationSpec = tween(220),
        label = "kindBorder",
    )
    Surface(
        modifier = modifier.clickableScale(0.97f) { onClick() },
        shape = RoundedCornerShape(AppDimens.RadiusMd.scaled()),
        color = bg,
    ) {
        Box(
            Modifier.border(0.5.dp, borderColor, RoundedCornerShape(AppDimens.RadiusMd.scaled())).padding(16.dp),
        ) {
            Column {
                Box(
                    Modifier.size(46.dp).clip(CircleShape)
                        .background(if (selected) TabutColors.Blue else MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon, null,
                        Modifier.size(23.dp),
                        tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.W700, modifier = Modifier.padding(top = 12.dp))
            }
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(TabutColors.Blue),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun PreviewPlaceholder(icon: ImageVector, title: String, subtitle: String? = null) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 28.dp),
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(34.dp), tint = Color(0xFFC7C7CC))
        }
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.W700, modifier = Modifier.padding(top = 16.dp))
        subtitle?.let {
            Text(
                it,
                color = Color(0xFFC7C7CC),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * A live-share control on the plain background below the
 * preview: a clear filled circle (blue while on, raised gray
 * with a border while off) plus a small label underneath, so
 * each button reads at a glance.
 */
@Composable
private fun ControlCircle(icon: ImageVector, label: String, shortLabel: String, active: Boolean, modifier: Modifier = Modifier, compact: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Surface(
            shape = CircleShape,
            color = if (active) TabutColors.Blue else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .then(
                    if (active) Modifier
                    else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                )
                .clickableScale(0.9f) { onClick() },
        ) {
            Icon(
                icon, label,
                Modifier.padding(if (compact) 10.dp else 13.dp).size(if (compact) 22.dp else 24.dp),
                tint = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            shortLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = if (compact) 10.sp else 11.sp,
            maxLines = 1,
            softWrap = false,
            fontWeight = FontWeight.W600,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

/** Share / Join switch with a sliding blue indicator. */
@Composable
private fun SegmentedShareJoin(joining: Boolean, onSelect: (Boolean) -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(AppDimens.RadiusPill))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(4.dp),
    ) {
        val segmentWidth = maxWidth / 2
        val indicatorOffset by animateDpAsState(
            targetValue = if (joining) segmentWidth else 0.dp,
            animationSpec = tween(240),
            label = "segment",
        )
        Box(
            Modifier.offset(x = indicatorOffset).width(segmentWidth).height(44.dp)
                .clip(RoundedCornerShape(AppDimens.RadiusPill))
                .background(TabutColors.Blue),
        )
        Row(Modifier.fillMaxWidth()) {
            listOf(false to "Share", true to "Join").forEach { (isJoin, label) ->
                Box(
                    Modifier.weight(1f).height(44.dp).clickableScale(0.97f) { onSelect(isJoin) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontWeight = FontWeight.W700,
                        fontSize = AppDimens.TextBody.scaled(),
                        color = if (joining == isJoin) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** One external chat app in the share sheet's second row. */
private data class ShareAppTarget(val name: String, val pkg: String)

/** The apps the user asked for first, then a few common
 * ones. Only installed apps show; the "…" button opens the
 * system chooser with everything else. */
private val shareAppTargets = listOf(
    ShareAppTarget("WhatsApp", "com.whatsapp"),
    ShareAppTarget("Messenger", "com.facebook.orca"),
    ShareAppTarget("Signal", "org.thoughtcrime.securesms"),
    ShareAppTarget("imo", "com.imo.android.imoim"),
    ShareAppTarget("Telegram", "org.telegram.messenger"),
    ShareAppTarget("Discord", "com.discord"),
    ShareAppTarget("Facebook", "com.facebook.katana"),
    ShareAppTarget("Instagram", "com.instagram.android"),
    ShareAppTarget("Viber", "com.viber.voip"),
    ShareAppTarget("Skype", "com.skype.raider"),
)

/**
 * Share sheet for the live link: row 1 sends the link as a
 * Tabut message to an accepted buddy, row 2 hands it to an
 * installed chat app (that app opens its own inbox/share
 * picker), and "…" is the old system chooser.
 */
@Composable
private fun ShareLinkSheet(
    link: String,
    kind: String,
    buddies: List<Contact>,
    sendingTo: String?,
    onDismiss: () -> Unit,
    onSendToBuddy: (Contact) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val shareText = "Watch my $kind share on Tabut: $link"
    // Installed check + real app icons, once per sheet open.
    // Package visibility for these comes from the manifest
    // <queries> block.
    val installedApps = remember {
        val pm = context.packageManager
        shareAppTargets.mapNotNull { target ->
            val icon = runCatching { pm.getApplicationIcon(target.pkg) }.getOrNull()
                ?: return@mapNotNull null
            val bitmap = runCatching {
                val bmp = android.graphics.Bitmap.createBitmap(
                    144, 144, android.graphics.Bitmap.Config.ARGB_8888,
                )
                val canvas = android.graphics.Canvas(bmp)
                icon.setBounds(0, 0, canvas.width, canvas.height)
                icon.draw(canvas)
                bmp
            }.getOrNull() ?: return@mapNotNull null
            target to bitmap
        }
    }
    TabutBottomSheet(onDismiss = onDismiss) {
        SheetTitle("Share link")
        Text(
            "Send to buddy",
            fontSize = 13.sp,
            fontWeight = FontWeight.W700,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
        )
        if (buddies.isEmpty()) {
            Text(
                "No buddies yet",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(buddies, key = { it.chatId }) { buddy ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(64.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = sendingTo == null) { onSendToBuddy(buddy) }
                            .padding(vertical = 6.dp),
                    ) {
                        if (sendingTo == buddy.username) {
                            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                            }
                        } else {
                            AvatarImage(buddy.username, buddy.name, size = 52.dp)
                        }
                        Text(
                            buddy.name.ifBlank { buddy.username },
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
        Text(
            "Share via app",
            fontSize = 13.sp,
            fontWeight = FontWeight.W700,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 18.dp, bottom = 10.dp),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(installedApps, key = { it.first.pkg }) { (target, icon) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                                setPackage(target.pkg)
                            }
                            runCatching { context.startActivity(intent) }
                                .onSuccess { onDismiss() }
                                .onFailure { onError("Could not open ${target.name}.") }
                        }
                        .padding(vertical = 6.dp),
                ) {
                    Image(
                        icon.asImageBitmap(),
                        contentDescription = target.name,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)),
                    )
                    Text(
                        target.name,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            item(key = "more") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            val chooser = Intent.createChooser(
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                },
                                "Share link",
                            )
                            runCatching { context.startActivity(chooser) }
                                .onSuccess { onDismiss() }
                                .onFailure { onError("No app found to share with.") }
                        }
                        .padding(vertical = 6.dp),
                ) {
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.MoreHoriz, "More apps", Modifier.size(26.dp))
                    }
                    Text(
                        "More",
                        fontSize = 12.sp,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
