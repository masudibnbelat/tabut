package com.example.app.share

import android.Manifest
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.Visibility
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.repository.ChatRepository
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.TabutColors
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
    initialLink: String = "",
    /** "screen" or "camera" from the chat-list eye menu: sharing
     * starts right away, like the reference build. */
    autoStart: String? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val engine = remember { ShareEngine(context, session.token, api, session.username) { peer, payload -> repository.sendShareInvite(peer, payload) } }
    val state by engine.state.collectAsState()
    val share by engine.session.collectAsState()
    val remote by engine.remoteFrame.collectAsState()
    val viewer by engine.viewerFrame.collectAsState()
    val local by engine.localFrame.collectAsState()
    val elapsed by engine.elapsed.collectAsState()
    val videoOn by engine.videoOn.collectAsState()
    val micOn by engine.micOn.collectAsState()
    val viewerName by engine.viewerName.collectAsState()
    val viewerCount by engine.viewerCount.collectAsState()
    val webViewerCount by engine.webViewerCount.collectAsState()
    val error by engine.error.collectAsState()
    var kind by remember(autoStart) { mutableStateOf(autoStart ?: "screen") }
    var pendingScreenStart by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(initialLink.isNotBlank()) }
    var link by remember { mutableStateOf(initialLink) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingCameraStart by remember { mutableStateOf(false) }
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
    DisposableEffect(Unit) { onDispose { engine.stop() } }

    val isHost = share?.host == true
    val live = state == ShareEngine.State.LIVE
    val inSession = share != null && (live || state == ShareEngine.State.STARTING)
    val title = when {
        joining && !inSession -> "Join a share"
        kind == "camera" -> "Camera Share"
        else -> "Screen Share"
    }

    var expanded by remember { mutableStateOf(false) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(title, fontSize = AppDimens.TextTitle.scaled(), fontWeight = FontWeight.W700) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            if (!inSession) {
                SegmentedShareJoin(joining) { joining = it }
                Spacer(Modifier.height(18.dp))
            }
            AnimatedContent(
                targetState = joining && !inSession,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "shareJoin",
            ) { showJoin ->
                if (showJoin) {
                    Column {
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(AppDimens.RadiusXl.scaled()),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(40.dp).clip(CircleShape).background(TabutColors.Blue.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(Icons.Rounded.Link, null, Modifier.size(20.dp), tint = TabutColors.Blue) }
                                    Column(Modifier.padding(start = 12.dp)) {
                                        Text("Join with a link", fontSize = 16.sp, fontWeight = FontWeight.W700)
                                        Text(
                                            "Paste the share link you received, including its password.",
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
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
                    Column {
                        if (!inSession) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                KindCard(
                                    icon = Icons.Rounded.Monitor,
                                    title = "Screen",
                                    subtitle = "Your whole screen",
                                    selected = kind == "screen",
                                    modifier = Modifier.weight(1f),
                                ) { kind = "screen" }
                                KindCard(
                                    icon = Icons.Rounded.Videocam,
                                    title = "Camera",
                                    subtitle = "Front or back camera",
                                    selected = kind == "camera",
                                    modifier = Modifier.weight(1f),
                                ) { kind = "camera" }
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                        // The host watches their own outgoing picture; the
                        // viewer's camera rides along as a small preview.
                        val frame = if (isHost) (local ?: viewer) else remote
                        Box(
                            Modifier.fillMaxWidth()
                                .animateContentSize(tween(300))
                                .aspectRatio(if (expanded) 0.58f else 1.02f)
                                .clip(RoundedCornerShape(AppDimens.Radius2xl.scaled()))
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
                                    icon = if (kind == "camera") Icons.Rounded.VideocamOff else Icons.Rounded.Monitor,
                                    title = "Share ended",
                                    subtitle = "The link no longer works.",
                                )
                                starting || state == ShareEngine.State.STARTING -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp))
                                    Text("Connecting…", color = Color(0xFFC7C7CC), fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
                                }
                                inSession -> PreviewPlaceholder(
                                    icon = if (kind == "camera") Icons.Rounded.Videocam else Icons.Rounded.Monitor,
                                    title = if (isHost) "Waiting for a viewer" else "Connecting",
                                    subtitle = if (isHost) "Anyone with the link can join." else "Connecting to the share…",
                                )
                                else -> PreviewPlaceholder(
                                    icon = if (kind == "camera") Icons.Rounded.Videocam else Icons.Rounded.Monitor,
                                    title = if (kind == "camera") "Camera preview" else "Screen preview",
                                    subtitle = "Your picture appears here once sharing starts.",
                                )
                            }
                            val viewerFrame = viewer
                            if (isHost && viewerFrame != null && local != null) {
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
                                Surface(
                                    Modifier.align(Alignment.TopStart).padding(12.dp),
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
                                Row(
                                    Modifier.align(Alignment.TopEnd).padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (isHost) {
                                        Surface(shape = RoundedCornerShape(14.dp), color = Color.Black.copy(alpha = 0.5f)) {
                                            Row(
                                                Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(Icons.Rounded.Visibility, null, Modifier.size(15.dp), tint = Color.White)
                                                Text(" $viewerCount", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.W700)
                                            }
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.5f),
                                        modifier = Modifier.clickable { expanded = !expanded },
                                    ) {
                                        Icon(
                                            if (expanded) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                            if (expanded) "Shrink preview" else "Expand preview",
                                            Modifier.padding(7.dp).size(19.dp),
                                            tint = Color.White,
                                        )
                                    }
                                }
                                // Bottom scrim + glass controls.
                                Box(
                                    Modifier.fillMaxWidth().height(96.dp).align(Alignment.BottomCenter)
                                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))),
                                )
                                Row(
                                    Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ControlCircle(
                                        icon = if (micOn) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                                        label = if (micOn) "Mute mic" else "Unmute mic",
                                        active = micOn,
                                    ) { engine.setMic(!micOn) }
                                    if (kind == "camera" || !isHost) {
                                        ControlCircle(
                                            icon = if (videoOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                            label = if (videoOn) "Camera off" else "Camera on",
                                            active = videoOn,
                                        ) { engine.setVideo(!videoOn) }
                                    }
                                    if (kind == "camera") {
                                        ControlCircle(
                                            icon = Icons.Rounded.Cameraswitch,
                                            label = "Switch camera",
                                            active = true,
                                        ) { engine.switchCamera() }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(AppDimens.RadiusPill),
                                        color = AppColors.RecordRed,
                                        modifier = Modifier.clickable { engine.stop() },
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Rounded.Stop, null, Modifier.size(17.dp), tint = Color.White)
                                            Text(
                                                if (isHost) " Stop" else " Leave",
                                                color = Color.White,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.W700,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        // Status + encryption in one quiet card.
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(AppDimens.RadiusXl.scaled()),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                                Text(
                                    when {
                                        live && isHost -> hostViewerLine(viewerName, webViewerCount, viewerCount)
                                        live -> "Watching ${share?.kind ?: kind} share"
                                        starting || state == ShareEngine.State.STARTING -> "Starting… Android asks for permission first."
                                        state == ShareEngine.State.ENDED -> "This share has ended."
                                        else -> "Live · anyone with the link can watch — in the app or any browser."
                                    },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.W600,
                                )
                                Row(
                                    Modifier.padding(top = 8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(Icons.Outlined.Lock, null, Modifier.size(AppDimens.IconSm.scaled()).padding(top = 2.dp), tint = AppColors.Success)
                                    Text(
                                        androidx.compose.ui.text.buildAnnotatedString {
                                            withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.W600, color = MaterialTheme.colorScheme.onSurface)) {
                                                append("End-to-end encrypted")
                                            }
                                            withStyle(androidx.compose.ui.text.SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                                                append(" · only people with the link can watch")
                                            }
                                        },
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f).padding(start = 6.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        AnimatedContent(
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
                                                    shape = RoundedCornerShape(AppDimens.RadiusXl.scaled()),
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
                                                            Text(
                                                                "Any browser · no app needed",
                                                                fontSize = 12.sp,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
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
                                                                shape = RoundedCornerShape(24.dp),
                                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
                                                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                                                            ) { Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp)); Text(" Copy link", fontWeight = FontWeight.W700) }
                                                            Button(
                                                                onClick = {
                                                                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                                                        type = "text/plain"
                                                                        putExtra(Intent.EXTRA_TEXT, "Watch my ${sessionInfo.kind} share on Tabut: ${sessionInfo.link}")
                                                                    }, "Share link"))
                                                                },
                                                                modifier = Modifier.weight(1f).height(48.dp),
                                                                shape = RoundedCornerShape(24.dp),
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
                                    ) { startSharing() }
                                }
                            }
                        }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp)) }
            Spacer(Modifier.height(20.dp))
        }
    }
    LaunchedEffect(message) {
        message?.let { com.example.app.ui.components.TabutToast.show(it); message = null }
    }
}

@Composable
private fun PrimaryShareButton(
    icon: ImageVector,
    text: String,
    enabled: Boolean = true,
    loading: Boolean = false,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = Modifier.fillMaxWidth().height(AppDimens.ButtonHeight.scaled())
            .pressScale(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, 0.97f),
        shape = RoundedCornerShape(AppDimens.RadiusPill),
        colors = ButtonDefaults.buttonColors(containerColor = TabutColors.Blue, contentColor = Color.White),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
        } else {
            Icon(icon, null, Modifier.size(20.dp))
        }
        Text("  $text", fontWeight = FontWeight.W700, fontSize = AppDimens.TextBodyLg.scaled())
    }
}

@Composable
private fun KindCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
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
        shape = RoundedCornerShape(AppDimens.RadiusXl.scaled()),
        color = bg,
    ) {
        Box(
            Modifier.border(0.5.dp, borderColor, RoundedCornerShape(AppDimens.RadiusXl.scaled())).padding(16.dp),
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
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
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
private fun PreviewPlaceholder(icon: ImageVector, title: String, subtitle: String) {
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
        Text(
            subtitle,
            color = Color(0xFFC7C7CC),
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun ControlCircle(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = if (active) Color.White.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.55f),
        modifier = Modifier.clickableScale(0.9f) { onClick() },
    ) {
        Icon(
            icon, label,
            Modifier.padding(13.dp).size(22.dp),
            tint = if (active) Color(0xFF10151F) else Color.White,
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

/** One quiet line for the host: who is watching right now. */
private fun hostViewerLine(viewerName: String, webViewerCount: Int, viewerCount: Int): String {
    if (viewerCount <= 0) return "Live · no one is watching yet"
    val who = when {
        viewerName.isNotBlank() && viewerCount == 1 -> "$viewerName is watching"
        viewerCount == 1 -> "1 person is watching"
        else -> "$viewerCount people are watching"
    }
    return if (webViewerCount > 0) "$who · $webViewerCount in a browser" else who
}
