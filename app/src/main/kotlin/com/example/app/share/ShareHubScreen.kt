package com.example.app.share

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.app.ui.components.PillButton
import com.example.app.ui.components.clickableScale
import com.example.app.ui.components.pressScale
import com.example.app.ui.theme.AppColors
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.scaled

/**
 * Share hub: pick Screen share or Camera share, or join with a link.
 * Opened from the eye icon on the chat list.
 */
@Composable
fun ShareHubScreen(
    onBack: () -> Unit,
    onPickKind: (String) -> Unit,
    onJoin: (String) -> Unit,
) {
    var link by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    Scaffold(
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = 6.dp, end = 18.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(46.dp).pressScale(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, 0.9f),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", Modifier.size(AppDimens.IconLg.scaled()))
                }
                Text("Share", fontSize = AppDimens.TextTitle.scaled(), fontWeight = FontWeight.W700)
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).navigationBarsPadding(),
        ) {
            Spacer(Modifier.height(10.dp))
            AnimatedVisibility(visible = shown, enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 4 }) {
                ShareKindCard(
                    icon = Icons.Outlined.ScreenShare,
                    title = "Screen share",
                    subtitle = "Live screen · with mic",
                ) { onPickKind("screen") }
            }
            Spacer(Modifier.height(14.dp))
            AnimatedVisibility(visible = shown, enter = fadeIn(tween(220, delayMillis = 70)) + slideInVertically(tween(220, delayMillis = 70)) { it / 4 }) {
                ShareKindCard(
                    icon = Icons.Outlined.Videocam,
                    title = "Camera share",
                    subtitle = "Live camera · with mic",
                ) { onPickKind("camera") }
            }
            Spacer(Modifier.height(18.dp))
            AnimatedVisibility(visible = shown, enter = fadeIn(tween(220, delayMillis = 140)) + slideInVertically(tween(220, delayMillis = 140)) { it / 4 }) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Outlined.Lock, null, Modifier.size(AppDimens.IconSm.scaled()).padding(top = 1.dp), tint = AppColors.Success)
                    Text(
                        "End-to-end encrypted — only people with your link can watch. Not even the server can see it.",
                        fontSize = AppDimens.TextCaption.scaled(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(start = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(26.dp))
            AnimatedVisibility(visible = shown, enter = fadeIn(tween(220, delayMillis = 200)) + slideInVertically(tween(220, delayMillis = 200)) { it / 4 }) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Link, null, Modifier.size(AppDimens.IconSm.scaled()), tint = AppColors.Primary)
                        Text(
                            "Join with a link",
                            fontSize = AppDimens.TextBodyLg.scaled(),
                            fontWeight = FontWeight.W700,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                    OutlinedTextField(
                        value = link,
                        onValueChange = { link = it },
                        label = { Text("Share link") },
                        singleLine = false,
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        shape = RoundedCornerShape(AppDimens.RadiusMd.scaled()),
                    )
                    PillButton("Join share", { onJoin(link.trim()) }, Modifier.fillMaxWidth().padding(top = 14.dp), enabled = link.isNotBlank())
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ShareKindCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(AppDimens.Radius2xl.scaled()),
        modifier = Modifier.fillMaxWidth().clickableScale(0.97f, onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(58.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, title, Modifier.size(28.dp), tint = AppColors.Primary)
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(title, fontSize = AppDimens.TextHeadline.scaled(), fontWeight = FontWeight.W700, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Text(
                    subtitle,
                    fontSize = AppDimens.TextBody.scaled(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                    maxLines = 1,
                )
            }
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(AppDimens.IconLg.scaled()), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
