package com.example.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.app.call.AudioRoute
import com.example.app.call.CallPhase
import com.example.app.call.CallState
import com.example.app.call.WebRtcCallManager
import com.example.app.ui.components.AvatarImage
import com.example.app.ui.components.KeepScreenOn
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.AppColors
import com.example.app.ui.theme.scaled
import com.example.app.ui.theme.TabutColors
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.VideoSink
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableIntStateOf

private val CallControlBg = AppColors.DarkSurface
private val CallControlBgVideo = AppColors.DarkSurface

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallScreen(state: CallState, manager: WebRtcCallManager, onMinimize: () -> Unit = {}, pipMode: Boolean = false, showTimer: Boolean = true, autoAnswer: Boolean = false) {
    val context = LocalContext.current
    val incoming = state.phase == CallPhase.INCOMING
    // Video call on screen (ringing, connecting or connected,
    // PiP included): the display must not time out mid-call.
    // Gated on the call being a video call, so an audio call
    // at the ear is untouched — proximity still blanks it.
    // A video call with both cameras off still holds it:
    // the user is watching this screen either way.
    KeepScreenOn(
        state.video &&
            state.phase != CallPhase.IDLE &&
            state.phase != CallPhase.ENDED,
    )
    var audioSheetOpen by remember { mutableStateOf(false) }
    val requestPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) {
            if (incoming) manager.accept() else manager.hangUp()
        }
    }
    fun withPermissions(action: () -> Unit) {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (state.video) needed += Manifest.permission.CAMERA
        val missing = needed.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) action() else requestPermissions.launch(missing.toTypedArray())
    }

    // Opening the call screen closes the keyboard: it used to
    // stay up over the Mute/End buttons when a call was started
    // from a chat with the composer focused (v4.3.9, same rule
    // as the camera and other chat overlays).
    val focusManager = LocalFocusManager.current
    val rootView = LocalView.current
    LaunchedEffect(Unit) {
        focusManager.clearFocus()
        androidx.core.view.ViewCompat.getWindowInsetsController(rootView)
            ?.hide(androidx.core.view.WindowInsetsCompat.Type.ime())
    }

    // Answer tapped on the incoming-call notification: accept as
    // soon as the call screen is up, through the same permission
    // flow as the on-screen Answer button.
    LaunchedEffect(autoAnswer, incoming) {
        if (autoAnswer && incoming) withPermissions { manager.accept() }
    }

    // Back leaves the call screen but keeps the call running in
    // the background (mini bar + foreground service). Only the
    // End button or the notification ends the call.
    androidx.activity.compose.BackHandler { if (incoming) manager.decline() else onMinimize() }
    // The call screen is black; keep the status-bar clock and icons
    // white so they stay visible, and restore the app theme after.
    DisposableEffect(Unit) {
        val window = (context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView) }
        val previousLightStatus = controller?.isAppearanceLightStatusBars
        val previousLightNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (previousLightStatus != null) controller?.isAppearanceLightStatusBars = previousLightStatus
            if (previousLightNav != null) controller?.isAppearanceLightNavigationBars = previousLightNav
        }
    }
    // Call background from the colour variables, not flat
    // black: a soft vertical wash from the bar tone down to
    // the page tone, so the call screen belongs to the app.
    Box(
        Modifier.fillMaxSize().background(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(AppColors.DarkCardHigh, AppColors.DarkBar, AppColors.DarkBackground),
            ),
        ),
    ) {
        if (pipMode) {
            // Picture-in-picture window: video only, no controls.
            when {
                state.remoteVideo != null -> WebRtcVideo(state.remoteVideo!!, manager, Modifier.fillMaxSize(), mirror = false)
                state.localVideo != null && state.cameraOn -> WebRtcVideo(state.localVideo!!, manager, Modifier.fillMaxSize(), mirror = true)
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AvatarImage(state.peer, state.peerName, size = 72.dp)
                }
            }
            return@Box
        }
        if (state.phase == CallPhase.ENDED) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    state.error.ifBlank { "Call ended" },
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W600,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                Surface(
                    color = CallControlBg,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.clickableScale(0.96f) { manager.dismissEnded() },
                ) {
                    Text(
                        "Close",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.W700,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
                    )
                }
            }
            return@Box
        }
        val showVideo = state.video && !incoming
        // Video-call gestures: single tap hides/shows every
        // button, double tap switches the camera, tapping the
        // mini preview swaps it with the full-screen video.
        var controlsVisible by remember { mutableStateOf(true) }
        var swapped by remember { mutableStateOf(false) }
        var flipPulse by remember { mutableIntStateOf(0) }
        val bothVideos = state.remoteVideo != null && state.localVideo != null && state.cameraOn
        LaunchedEffect(bothVideos) { if (!bothVideos) swapped = false }
        if (showVideo) {
            // Video call: the peer fills the screen once they join; until
            // then our own camera fills it, so a video call always looks
            // like one. Avatar only while the camera is still starting.
            // Group calls show every remote camera in a grid.
            when {
                state.remoteVideos.size > 1 -> RemoteVideoGrid(state.remoteVideos, manager, Modifier.fillMaxSize())
                bothVideos -> AnimatedContent(
                    targetState = swapped,
                    transitionSpec = {
                        (fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 0.96f)) togetherWith
                            (fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 1.04f))
                    },
                    label = "mainVideoSwap",
                ) { localMain ->
                    if (localMain) {
                        WebRtcVideo(state.localVideo!!, manager, Modifier.fillMaxSize(), mirror = true)
                    } else {
                        WebRtcVideo(state.remoteVideo!!, manager, Modifier.fillMaxSize(), mirror = false)
                    }
                }
                state.remoteVideo != null -> WebRtcVideo(state.remoteVideo!!, manager, Modifier.fillMaxSize(), mirror = false)
                state.localVideo != null && state.cameraOn -> WebRtcVideo(state.localVideo!!, manager, Modifier.fillMaxSize(), mirror = true)
                else -> Box(
                    Modifier.fillMaxSize().statusBarsPadding().padding(top = 120.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // No fixed-size wrapper: AvatarImage scales
                        // itself, and an unscaled 148dp box behind it
                        // showed as a dark ring around the avatar.
                        AvatarImage(state.peer, state.peerName, size = 148.dp)
                        if (state.cameraOn) {
                            // The camera track is still on its
                            // way (the manager polls for it):
                            // say so instead of leaving a black
                            // screen that looks broken.
                            Spacer(Modifier.height(18.dp))
                            Surface(color = CallControlBg, shape = RoundedCornerShape(50)) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(Modifier.size(14.dp), color = Color.White, strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Starting camera…", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.W600)
                                }
                            }
                        }
                    }
                }
            }
            // Gesture layer over the video: tap toggles the
            // buttons, double tap flips the camera. The mini
            // preview and the buttons sit above this layer, so
            // their own taps win.
            // The bottom strip is excluded: taps there belong
            // to the call buttons, never to the show/hide
            // gesture — an End tap must end the call, not
            // toggle the controls.
            Box(
                Modifier.fillMaxSize().padding(bottom = 150.dp).pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = {
                            manager.switchCamera()
                            flipPulse++
                        },
                    )
                },
            )
            if (bothVideos) {
                val pipScale = remember { androidx.compose.animation.core.Animatable(1f) }
                LaunchedEffect(flipPulse) {
                    if (flipPulse > 0) {
                        pipScale.animateTo(0.86f, tween(110))
                        pipScale.animateTo(1f, tween(180))
                    }
                }
                Box(
                    Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 64.dp, end = 14.dp)
                        .size(104.dp, 150.dp)
                        .graphicsLayer { scaleX = pipScale.value; scaleY = pipScale.value }
                        .clip(RoundedCornerShape(14.dp)).background(AppColors.DarkCard)
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                        .clickableScale(0.96f) { swapped = !swapped },
                ) {
                    AnimatedContent(
                        targetState = swapped,
                        transitionSpec = { fadeIn(tween(280)) togetherWith fadeOut(tween(200)) },
                        label = "pipVideoSwap",
                    ) { localMain ->
                        if (localMain) {
                            WebRtcVideo(state.remoteVideo!!, manager, Modifier.fillMaxSize(), mirror = false, overlay = true)
                        } else {
                            WebRtcVideo(state.localVideo!!, manager, Modifier.fillMaxSize(), mirror = true, overlay = true)
                        }
                    }
                }
            }
            // Group calls: the grid shows everyone else; our own
            // camera still gets its mini screen in the corner.
            if (state.remoteVideos.size > 1 && state.localVideo != null && state.cameraOn) {
                Box(
                    Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 64.dp, end = 14.dp)
                        .size(104.dp, 150.dp)
                        .clip(RoundedCornerShape(14.dp)).background(AppColors.DarkCard)
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp)),
                ) {
                    WebRtcVideo(state.localVideo!!, manager, Modifier.fillMaxSize(), mirror = true, overlay = true)
                }
            }
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { -it / 2 },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
            Column(
                Modifier.fillMaxWidth().statusBarsPadding().padding(top = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(state.peerName, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.W700)
                if (state.groupSize > 0) {
                    Text("Group call · ${state.groupSize} people", color = Color(0xFFC7C7CC), fontSize = 13.sp)
                }
                CallStatusText(state, showTimer)
                if (state.e2ee) E2eeBadge()
            }
            }
        } else {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().padding(top = 72.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    // Soft blue glow behind the avatar.
                    Box(
                        Modifier.size(300.dp).clip(CircleShape).background(
                            androidx.compose.ui.graphics.Brush.radialGradient(
                                listOf(TabutColors.Blue.copy(alpha = 0.22f), Color.Transparent),
                            ),
                        ),
                    )
                    if (state.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING, CallPhase.INCOMING)) {
                        val pulse = rememberInfiniteTransition(label = "ringPulse")
                        val ringScale by pulse.animateFloat(
                            initialValue = 1f, targetValue = 1.45f,
                            animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Restart),
                            label = "ringScale",
                        )
                        val ringAlpha by pulse.animateFloat(
                            initialValue = 0.45f, targetValue = 0f,
                            animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Restart),
                            label = "ringAlpha",
                        )
                        Box(
                            Modifier.size(148.dp.scaled())
                                .graphicsLayer { scaleX = ringScale; scaleY = ringScale }
                                .clip(CircleShape)
                                .border(1.dp, TabutColors.Blue.copy(alpha = ringAlpha), CircleShape),
                        )
                    }
                    AvatarImage(state.peer, state.peerName, size = 148.dp)
                }
                Text(state.peerName, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.W700, modifier = Modifier.padding(top = 22.dp))
                if (state.groupSize > 0) {
                    Text("Group call · ${state.groupSize} people", color = Color(0xFFC7C7CC), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
                if (incoming) StatusPill("Incoming ${if (state.video) "video" else "voice"} call") else CallStatusText(state, showTimer)
                if (state.e2ee && !incoming) E2eeBadge()
            }
        }

        if (!incoming) {
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.align(Alignment.TopStart),
            ) {
            Box(
                Modifier.statusBarsPadding().padding(top = 10.dp, start = 14.dp)
                    .size(40.dp).clip(CircleShape).background(CallControlBg)
                    .clickableScale(0.9f) { onMinimize() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimize call", Modifier.size(24.dp), tint = Color.White) }
            }
        }

        // Controls always sit at the bottom of the screen. (They were
        // wrapped in AnimatedVisibility before, which swallowed the
        // Box alignment and left them stuck at the top.)
        when {
            incoming -> Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 36.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                CallRoundButton(Icons.Rounded.CallEnd, "Decline", TabutColors.CallRed, 68.dp) { manager.decline() }
                CallRoundButton(Icons.Rounded.Phone, "Answer", TabutColors.RecordGreen, 68.dp) { withPermissions { manager.accept() } }
            }
            showVideo -> AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 2 },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 30.dp, start = 10.dp, end = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                CallRoundButton(if (state.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, "Mute", CallControlBgVideo, 56.dp, Modifier.weight(1f)) { manager.toggleMute() }
                CallRoundButton(if (state.cameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff, "Video", CallControlBgVideo, 56.dp, Modifier.weight(1f)) { manager.toggleCamera() }
                CallRoundButton(Icons.Rounded.CallEnd, "End", TabutColors.CallRed, 64.dp, Modifier.weight(1f)) { manager.hangUp() }
                CallRoundButton(Icons.Rounded.Cameraswitch, "Switch", CallControlBgVideo, 56.dp, Modifier.weight(1f)) { manager.switchCamera(); flipPulse++ }
                CallRoundButton(routeIcon(state.audioRoute), routeLabel(state.audioRoute), CallControlBgVideo, 56.dp, Modifier.weight(1f)) { audioSheetOpen = true }
            }
            }
            else -> Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 36.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                CallRoundButton(if (state.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, "Mute", CallControlBg, 64.dp, Modifier.weight(1f)) { manager.toggleMute() }
                CallRoundButton(Icons.Rounded.CallEnd, "End", TabutColors.CallRed, 72.dp, Modifier.weight(1f)) { manager.hangUp() }
                CallRoundButton(routeIcon(state.audioRoute), routeLabel(state.audioRoute), CallControlBg, 64.dp, Modifier.weight(1f)) { audioSheetOpen = true }
            }
        }
    }

    if (audioSheetOpen && !pipMode) {
        ModalBottomSheet(
            onDismissRequest = { audioSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = AppColors.DarkSurface,
            tonalElevation = 6.dp,
            scrimColor = Color.Black.copy(alpha = 0.55f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = null,
            contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) },
        ) {
            Column(Modifier.fillMaxWidth().border(1.dp, AppColors.DarkBorder, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).navigationBarsPadding().padding(bottom = 24.dp)) {
                Box(
                    Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally).size(width = 36.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp)).background(AppColors.DarkSurface),
                )
                Text(
                    "Audio output",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W700,
                    modifier = Modifier.padding(top = 14.dp, bottom = 10.dp).align(Alignment.CenterHorizontally),
                )
                AudioRouteRow(Icons.Rounded.PhoneInTalk, "Earpiece", "Phone earpiece", state.audioRoute == AudioRoute.EARPIECE) {
                    manager.selectAudioRoute(AudioRoute.EARPIECE)
                    audioSheetOpen = false
                }
                AudioRouteRow(Icons.Rounded.VolumeUp, "Speaker", "Loudspeaker", state.audioRoute == AudioRoute.SPEAKER) {
                    manager.selectAudioRoute(AudioRoute.SPEAKER)
                    audioSheetOpen = false
                }
                AudioRouteRow(
                    Icons.Rounded.Bluetooth,
                    "Bluetooth",
                    if (state.bluetoothAvailable) state.bluetoothName.ifBlank { "Bluetooth headset connected" } else "No Bluetooth headset connected",
                    state.audioRoute == AudioRoute.BLUETOOTH,
                    enabled = state.bluetoothAvailable,
                ) {
                    manager.selectAudioRoute(AudioRoute.BLUETOOTH)
                    audioSheetOpen = false
                }
                if (state.wiredAvailable) {
                    AudioRouteRow(Icons.Rounded.Headset, "Headset", "Wired headset", state.audioRoute == AudioRoute.WIRED) {
                        manager.selectAudioRoute(AudioRoute.WIRED)
                        audioSheetOpen = false
                    }
                }
            }
        }
    }
}

/** While connected, the elapsed time is plain small text with no
 * background (and can be hidden from Settings), with the
 * network-quality dot beside it — green HD-clear, yellow slow,
 * red very bad. While the call rejoins after a network drop
 * the dot pulses red and the text says so; the call itself
 * never ends over a weak link. Ringing states keep the pill. */
@Composable
private fun CallStatusText(state: CallState, showTimer: Boolean) {
    if (state.phase == CallPhase.CONNECTED) {
        Row(
            Modifier.padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            com.example.app.ui.components.NetworkQualityDot(state.networkQuality, state.reconnecting)
            val label = when {
                state.reconnecting -> "Reconnecting…"
                showTimer -> com.example.app.call.formatCallDuration(state.elapsedSeconds)
                else -> ""
            }
            if (label.isNotEmpty()) {
                Text(
                    label,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.W600,
                    modifier = Modifier.padding(start = 7.dp),
                )
            }
        }
    } else {
        StatusPill(callSubtitle(state))
    }
}

/** E2EE is shown as a small lock only — no text. */
@Composable
private fun E2eeBadge() {
    Box(
        Modifier.padding(top = 8.dp).size(26.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Lock, "End-to-end encrypted", Modifier.size(14.dp), tint = AppColors.Success)
    }
}

@Composable
private fun StatusPill(text: String) {
    if (text.isBlank()) return
    Surface(
        Modifier.padding(top = 12.dp),
        shape = RoundedCornerShape(18.dp),
        color = CallControlBg,
    ) {
        AnimatedContent(
            targetState = text,
            transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith fadeOut() },
            label = "callStatus",
        ) { current ->
            Text(current, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp))
        }
    }
}

@Composable
private fun CallRoundButton(icon: ImageVector, label: String, bg: Color, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // The whole column (circle + label + padding) is the tap
    // target, with a plain clickable: no press animation in
    // the way, so End/Decline/Answer respond on the first tap.
    // Callers give each button an equal weight slot: without
    // it, five buttons overflow the row and the last one
    // ("Bluetooth") gets squeezed to a sliver with its label
    // wrapping one letter per line.
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.clip(RoundedCornerShape(20.dp)).clickable { onClick() }
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Box(
            Modifier.size(size).clip(CircleShape).background(bg),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, Modifier.size(26.dp), tint = Color.White) }
        Text(
            label,
            color = Color.White,
            fontSize = 13.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun AudioRouteRow(icon: ImageVector, title: String, subtitle: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickableScale(0.98f) { if (enabled) onClick() }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(AppColors.DarkSurface),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(21.dp), tint = if (selected) TabutColors.Blue else Color.White.copy(alpha = if (enabled) 1f else 0.4f)) }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, color = Color.White.copy(alpha = if (enabled) 1f else 0.4f), fontSize = 16.sp, fontWeight = FontWeight.W600)
            Text(subtitle, color = Color(0xFF9A9AA0), fontSize = 13.sp)
        }
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(22.dp), tint = TabutColors.Blue)
    }
}

private fun routeIcon(route: AudioRoute): ImageVector = when (route) {
    AudioRoute.SPEAKER -> Icons.Rounded.VolumeUp
    AudioRoute.BLUETOOTH -> Icons.Rounded.Bluetooth
    AudioRoute.WIRED -> Icons.Rounded.Headset
    AudioRoute.EARPIECE -> Icons.Rounded.PhoneInTalk
}

private fun routeLabel(route: AudioRoute): String = when (route) {
    AudioRoute.SPEAKER -> "Speaker"
    AudioRoute.BLUETOOTH -> "Bluetooth"
    AudioRoute.WIRED -> "Headset"
    AudioRoute.EARPIECE -> "Earpiece"
}

private fun callSubtitle(state: CallState): String = when {
    state.reconnecting -> "Reconnecting…"
    else -> when (state.phase) {
    CallPhase.DIALING -> "Ringing..."
    CallPhase.INCOMING -> "Ringing..."
    CallPhase.CONNECTING -> "Connecting..."
    CallPhase.CONNECTED -> com.example.app.call.formatCallDuration(state.elapsedSeconds)
    CallPhase.ENDED -> state.error
    CallPhase.IDLE -> ""
    }
}

/** Group video: two cameras split the screen, more form a grid. */
@Composable
private fun RemoteVideoGrid(tracks: List<VideoTrack>, manager: WebRtcCallManager, modifier: Modifier) {
    Column(modifier) {
        tracks.chunked(2).forEach { rowTracks ->
            Row(Modifier.weight(1f).fillMaxWidth()) {
                rowTracks.forEach { track ->
                    Box(Modifier.weight(1f).fillMaxSize()) {
                        WebRtcVideo(track, manager, Modifier.fillMaxSize(), mirror = false)
                    }
                }
                if (rowTracks.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WebRtcVideo(track: VideoTrack, manager: WebRtcCallManager, modifier: Modifier, mirror: Boolean, overlay: Boolean = false) {
    val context = LocalContext.current
    val sink = remember(track) { SurfaceViewRenderer(context) }
    DisposableEffect(track, sink) {
        // Camera frames live in the call manager's shared EGL
        // context. A renderer initialised with its own EglBase
        // receives them as black.
        var fallbackEgl: EglBase? = null
        if (!manager.initVideoRenderer(sink)) {
            val egl = EglBase.create()
            fallbackEgl = egl
            sink.init(egl.eglBaseContext, null)
        }
        // The mini self-view is a SurfaceView stacked over the
        // full-screen SurfaceView. Without the media-overlay
        // z-order the full-screen surface composites on top of
        // it and the mini preview is never seen.
        if (overlay) sink.setZOrderMediaOverlay(true)
        sink.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
        sink.setMirror(mirror)
        track.addSink(sink)
        onDispose {
            runCatching { track.removeSink(sink) }
            runCatching { sink.release() }
            runCatching { fallbackEgl?.release() }
        }
    }
    AndroidView(factory = { sink }, modifier = modifier)
}
