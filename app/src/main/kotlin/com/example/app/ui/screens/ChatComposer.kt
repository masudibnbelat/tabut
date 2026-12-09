package com.example.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.data.model.ChatMessage
import com.example.app.ui.components.clickableScale
import com.example.app.ui.theme.TabutColors

@Composable
fun ChatComposer(
    kind: String,
    contactName: String,
    username: String,
    uploadProgress: Int,
    reply: ChatMessage?,
    error: String?,
    sending: Boolean,
    /** Text to restore after a failed send (null = nothing to restore). */
    restoreDraft: String? = null,
    onDraftRestored: () -> Unit = {},
    /** Fired on every keystroke so the chat can stay pinned to the bottom. */
    onInputActivity: () -> Unit = {},
    onAttach: () -> Unit,
    onCamera: () -> Unit,
    onSend: (String) -> Unit,
    recording: Boolean,
    onVoice: () -> Unit,
    onCancelReply: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    recordingSeconds: Int = 0,
    recordingPaused: Boolean = false,
    amplitudes: List<Float> = emptyList(),
    onPauseToggle: () -> Unit = {},
    onCancelVoice: () -> Unit = {},
    onSendVoice: () -> Unit = onVoice,
) {
    // The draft lives here, not in ChatScreen: typing then recomposes
    // only the composer, never the message list above it.
    // Saveable so the draft survives the composer being swapped
    // out for the selection action bar and back.
    var input by androidx.compose.runtime.saveable.rememberSaveable(username) { androidx.compose.runtime.mutableStateOf("") }
    androidx.compose.runtime.LaunchedEffect(restoreDraft) {
        if (restoreDraft != null) {
            input = restoreDraft
            onDraftRestored()
        }
    }
    // The bar itself stays the screen background so the input
    // pill below reads as a pill — same-colour bar + pill made
    // the whole composer look like one flat strip.
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Column(Modifier.imePadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            if (uploadProgress in 0..99) {
                LinearProgressIndicator(
                    progress = { uploadProgress / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = TabutColors.Blue,
                )
            }
            if (kind == "request") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onDecline,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(23.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                    ) { Text("Decline", fontWeight = FontWeight.W700) }
                    Button(
                        onClick = onAccept,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(23.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TabutColors.Blue, contentColor = Color.White),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                    ) { Text("Accept", fontWeight = FontWeight.W700) }
                }
            }
            if (reply != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(3.dp).height(38.dp).background(TabutColors.Blue))
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text(if (reply.mine) "You" else contactName, color = TabutColors.Blue, fontSize = 12.sp, fontWeight = FontWeight.W700)
                            Text(reply.text.ifBlank { reply.preview }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                        }
                    }
                    IconButton(onClick = onCancelReply) { Icon(Icons.Rounded.Close, "Cancel reply") }
                }
            }
            if (error != null) {
                Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            }
            if (recording) {
                RecordingBar(
                    seconds = recordingSeconds,
                    paused = recordingPaused,
                    amplitudes = amplitudes,
                    onCancel = onCancelVoice,
                    onPauseToggle = onPauseToggle,
                    onSend = onSendVoice,
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicTextField(
                                value = input,
                                onValueChange = { input = it; onInputActivity() },
                                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                                maxLines = 5,
                                decorationBox = { inner ->
                                    if (input.isEmpty()) {
                                        Text(
                                            if (kind == "note") "Private note" else "Message",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 16.sp,
                                        )
                                    }
                                    inner()
                                },
                            )
                            if (kind != "note") {
                                IconButton(onClick = onCamera, enabled = !sending, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Rounded.PhotoCamera, "Take a photo", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(23.dp))
                                }
                                if (input.isBlank()) {
                                    IconButton(onClick = onVoice, enabled = !sending, modifier = Modifier.size(40.dp)) {
                                        Icon(Icons.Rounded.Mic, "Record voice message", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(23.dp))
                                    }
                                }
                            }
                        }
                    }
                    if (sending) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    } else {
                        val hasText = input.isNotBlank()
                        val showSend = hasText || kind == "note"
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).background(TabutColors.Blue)
                                .clickableScale(0.9f) {
                                    if (showSend) {
                                        val text = input.trim()
                                        if (text.isNotEmpty()) {
                                            input = ""
                                            onSend(text)
                                        }
                                    } else onAttach()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            AnimatedContent(
                                targetState = showSend,
                                transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
                                label = "sendAttachSwap",
                            ) { sending ->
                                Icon(
                                    if (sending) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.Add,
                                    if (sending) "Send" else "Attach",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordingBar(
    seconds: Int,
    paused: Boolean,
    amplitudes: List<Float>,
    onCancel: () -> Unit,
    onPauseToggle: () -> Unit,
    onSend: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val pulse = rememberInfiniteTransition(label = "recordPulse")
            val dotAlpha by pulse.animateFloat(
                initialValue = 1f, targetValue = 0.35f,
                animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
                label = "recordDot",
            )
            Box(Modifier.size(11.dp).clip(CircleShape).background(TabutColors.CallRed.copy(alpha = dotAlpha)))
            Text(
                "%02d:%02d".format(seconds / 60, seconds % 60),
                fontSize = 15.sp,
                fontWeight = FontWeight.W600,
                modifier = Modifier.padding(start = 8.dp),
            )
            Row(
                Modifier.weight(1f).padding(horizontal = 14.dp).height(28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val bars = if (amplitudes.isEmpty()) List(24) { 0.25f } else amplitudes.takeLast(36)
                bars.forEach { level ->
                    Box(
                        Modifier
                            .width(3.dp)
                            .height((4 + level.coerceIn(0f, 1f) * 22).dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(TabutColors.Blue),
                    )
                }
            }
            Box(
                Modifier.size(26.dp).clip(CircleShape).border(0.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("1", fontSize = 12.sp) }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier.size(46.dp).clip(CircleShape).background(TabutColors.DeleteTileLight),
            ) { Icon(Icons.Rounded.Delete, "Discard recording", tint = TabutColors.DeleteRed, modifier = Modifier.size(21.dp)) }
            Button(
                onClick = onPauseToggle,
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(23.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
            ) {
                Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null, Modifier.size(19.dp))
                Text(if (paused) " Resume" else " Pause", fontWeight = FontWeight.W700, fontSize = 15.sp)
            }
            IconButton(
                onClick = onSend,
                modifier = Modifier.size(52.dp).clip(CircleShape).background(TabutColors.RecordGreen),
            ) { Icon(Icons.AutoMirrored.Rounded.Send, "Send voice message", tint = Color.White, modifier = Modifier.size(24.dp)) }
        }
    }
}
