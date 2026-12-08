package com.example.app.share

import android.Manifest
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.app.ui.components.FilterPill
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
                Spacer(Modifier.height(16.dp))
            }
            if (joining && !inSession) {
                Text("Paste the share link you received, including its password.", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    link, { link = it },
                    label = { Text("Share link") },
                    singleLine = false,
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                    shape = RoundedCornerShape(16.dp),
                )
                PillButton(
                    "Join share",
                    { scope.launch { engine.join(link) } },
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    enabled = link.isNotBlank() && state != ShareEngine.State.STARTING,
                    loading = state == ShareEngine.State.STARTING,
                )
            } else {
                if (!inSession) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterPill("Screen", kind == "screen") { kind = "screen" }
                        FilterPill("Camera", kind == "camera") { kind = "camera" }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                // The host watches their own outgoing picture; the
                // viewer's camera rides along as a small preview.
                val frame = if (isHost) (local ?: viewer) else remote
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1.02f).clip(RoundedCornerShape(AppDimens.Radius2xl.scaled())).background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        frame != null -> {
                            // Convert once per frame, not per recomposition.
                            val frameBitmap = remember(frame) { frame.asImageBitmap() }
                            Image(frameBitmap, "Live share", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                        state == ShareEngine.State.ENDED -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(if (kind == "camera") Icons.Rounded.Videocam else Icons.Rounded.Monitor, null, Modifier.size(52.dp), tint = Color(0xFF8E8E93))
                            Text("Share ended. The link no longer works.", color = Color(0xFFC7C7CC), fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
                        }
                        starting || state == ShareEngine.State.STARTING -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(30.dp))
                            Text("Connecting…", color = Color(0xFFC7C7CC), fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
                        }
                        inSession -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(if (kind == "camera") Icons.Rounded.Videocam else Icons.Rounded.Monitor, null, Modifier.size(52.dp), tint = Color(0xFF8E8E93))
                            Text(
                                if (isHost) "Waiting for the other person to join…" else "Connecting to the share…",
                                color = Color(0xFFC7C7CC),
                                fontSize = 14.sp,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(if (kind == "camera") Icons.Rounded.Videocam else Icons.Rounded.Monitor, null, Modifier.size(56.dp), tint = Color(0xFF8E8E93))
                            Text("Preview appears here once sharing starts.", color = Color(0xFFC7C7CC), fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
                        }
                    }
                    val viewerFrame = viewer
                    if (isHost && viewerFrame != null && local != null) {
                        Box(
                            Modifier.align(Alignment.BottomEnd).padding(12.dp).size(84.dp, 112.dp)
                                .clip(RoundedCornerShape(12.dp)).background(Color.DarkGray),
                        ) {
                            Image(viewerFrame.asImageBitmap(), "Viewer camera", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                    if (live) {
                        val livePulse = rememberInfiniteTransition(label = "livePulse")
                        val dotAlpha by livePulse.animateFloat(
                            initialValue = 1f, targetValue = 0.4f,
                            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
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
                        Icon(
                            Icons.Rounded.Fullscreen,
                            null,
                            Modifier.align(Alignment.TopEnd).padding(12.dp).size(22.dp),
                            tint = Color.White,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                // Encryption status: media is AES-256-GCM encrypted with a
                // key derived on-device; the server only relays ciphertext.
                Row(verticalAlignment = Alignment.Top) {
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
                        fontSize = AppDimens.TextBody.scaled(),
                        modifier = Modifier.weight(1f).padding(start = 6.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                when {
                    state == ShareEngine.State.ENDED -> {
                        TextButton(onClick = { startSharing() }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text("Start again", color = TabutColors.Blue, fontSize = 16.sp, fontWeight = FontWeight.W700)
                        }
                    }
                    starting || state == ShareEngine.State.STARTING -> {
                        Text("Starting…", fontSize = 17.sp, fontWeight = FontWeight.W600)
                        Text("Starting… Android asks for permission first.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    live -> {
                        Text(
                            if (isHost) "Sharing to anyone with the link · %02d:%02d".format(elapsed / 60, elapsed % 60)
                            else "Watching ${share?.kind ?: kind} share · %02d:%02d".format(elapsed / 60, elapsed % 60),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.W600,
                        )
                        if (isHost) {
                            Text(
                                hostViewerLine(viewerName, webViewerCount, viewerCount),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (kind == "camera" || !isHost) {
                                TogglePill(
                                    icon = if (videoOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                    label = if (videoOn) "Camera on" else "Camera off",
                                ) { engine.setVideo(!videoOn) }
                            }
                            TogglePill(
                                icon = if (micOn) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                                label = if (micOn) "Mic on" else "Mic off",
                            ) { engine.setMic(!micOn) }
                        }
                        if (kind == "camera") {
                            TextButton(onClick = { engine.switchCamera() }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)) {
                                Icon(Icons.Rounded.Cameraswitch, null, Modifier.size(18.dp), tint = TabutColors.Blue)
                                Text(" Switch camera", color = TabutColors.Blue, fontSize = 15.sp, fontWeight = FontWeight.W600)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { engine.stop() },
                            modifier = Modifier.fillMaxWidth().height(AppDimens.ButtonHeight.scaled()).pressScale(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, 0.97f),
                            shape = RoundedCornerShape(AppDimens.RadiusPill),
                            colors = ButtonDefaults.buttonColors(containerColor = AppColors.RecordRed, contentColor = Color.White),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                        ) { Text(if (isHost) "Stop sharing" else "Leave share", fontWeight = FontWeight.W700, fontSize = AppDimens.TextBodyLg.scaled()) }
                        if (isHost) {
                            share?.let { sessionInfo ->
                                Spacer(Modifier.height(16.dp))
                                Surface(
                                    Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(AppDimens.RadiusXl.scaled()),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Column(Modifier.padding(14.dp)) {
                                        Text("Share link — opens in any browser, no app needed.", fontSize = 14.sp, fontWeight = FontWeight.W600)
                                        Text(sessionInfo.link, color = TabutColors.Blue, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Button(
                                                onClick = { clipboard.setText(AnnotatedString(sessionInfo.link)); message = "Share link copied." },
                                                modifier = Modifier.weight(1f).height(46.dp),
                                                shape = RoundedCornerShape(23.dp),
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
                                                modifier = Modifier.weight(1f).height(46.dp),
                                                shape = RoundedCornerShape(23.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = TabutColors.Blue, contentColor = Color.White),
                                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                                            ) { Icon(Icons.Rounded.Share, null, Modifier.size(16.dp)); Text(" Share…", fontWeight = FontWeight.W700) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Text("Live · anyone with the link can watch — in the app or any browser.", fontSize = 15.sp)
                        Spacer(Modifier.height(16.dp))
                        PillButton(
                            if (kind == "camera") "Start camera sharing" else "Start screen sharing",
                            { startSharing() },
                            Modifier.fillMaxWidth(),
                        )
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

private fun hostViewerLine(viewerName: String, webCount: Int, totalCount: Int): String = when {
    viewerName.isNotBlank() && webCount > 0 -> "@$viewerName is watching · $webCount on browser"
    viewerName.isNotBlank() -> "@$viewerName is watching"
    webCount == 1 -> "1 viewer watching on browser"
    webCount > 1 -> "$webCount viewers watching on browser"
    totalCount > 0 -> "1 viewer watching"
    else -> "Waiting for a viewer…"
}

@Composable
private fun SegmentedShareJoin(joining: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(26.dp))
            .padding(4.dp),
    ) {
        Segment("Share", Icons.Rounded.Check, !joining, Modifier.weight(1f)) { onChange(false) }
        Segment("Join", Icons.Rounded.Visibility, joining, Modifier.weight(1f)) { onChange(true) }
    }
}

@Composable
private fun Segment(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
    ) {
        Row(
            Modifier.padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(icon, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(5.dp))
            }
            Text(
                label,
                fontSize = 15.sp,
                fontWeight = FontWeight.W600,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TogglePill(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurface)
            Text(" $label", fontSize = 14.sp, fontWeight = FontWeight.W600)
        }
    }
}
