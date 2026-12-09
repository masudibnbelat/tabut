package com.example.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.TabutColors
import com.example.app.update.UpdateManager
import com.example.app.update.UpdatePhase
import com.example.app.update.UpdateState
import java.util.Locale

/** Refreshes the install-permission answer when the user returns. */
@Composable
private fun rememberCanInstall(manager: UpdateManager): Boolean {
    var canInstall by remember { mutableStateOf(manager.canInstall()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, manager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) canInstall = manager.canInstall()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return canInstall
}

/**
 * The About card: logo, app name, version, and whether this is
 * the latest version — nothing else. Tapping the card checks
 * for updates; new versions download automatically, and when
 * one is ready the card says so and a tap installs it.
 */
@Composable
fun AboutUpdateCard(manager: UpdateManager) {
    val state by manager.state.collectAsState()
    val canInstall = rememberCanInstall(manager)
    // Auto-download is always on now — no toggle to manage.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!state.autoDownload) manager.setAutoDownload(true)
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
        shape = RoundedCornerShape(AppDimens.RadiusLg),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = {
            when (state.phase) {
                UpdatePhase.READY -> manager.launchInstaller()
                UpdatePhase.AVAILABLE -> manager.downloadNow()
                UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING, UpdatePhase.CHECKING -> Unit
                UpdatePhase.FAILED ->
                    if (state.latestVersion != null && state.latestVersion != state.currentVersion) {
                        manager.downloadNow()
                    } else {
                        manager.checkNow()
                    }
                else -> manager.checkNow()
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { TabutLogo(size = 34.dp) }
                Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                    Text(
                        "Tabut",
                        fontSize = AppDimens.TextBodyLg,
                        fontWeight = FontWeight.W700,
                    )
                    Text(
                        aboutStatusText(state, canInstall),
                        color = if (state.phase == UpdatePhase.FAILED) {
                            TabutColors.DeleteRed
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = AppDimens.TextCaption,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                when (state.phase) {
                    UpdatePhase.READY -> Surface(
                        shape = RoundedCornerShape(AppDimens.RadiusPill),
                        color = TabutColors.Blue,
                    ) {
                        Text(
                            "Install",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.W700,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                    UpdatePhase.CHECKING, UpdatePhase.VERIFYING -> CircularProgressIndicator(
                        Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                    )
                    UpdatePhase.UP_TO_DATE -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp), tint = TabutColors.Success)
                        Text(" Latest", color = TabutColors.Success, fontSize = 13.sp, fontWeight = FontWeight.W600)
                    }
                    else -> Unit
                }
            }
            if (state.phase == UpdatePhase.DOWNLOADING) {
                Spacer(Modifier.height(12.dp))
                val animated by animateFloatAsState(
                    targetValue = state.progressPercent / 100f,
                    label = "updateProgress",
                )
                LinearProgressIndicator(
                    progress = { animated },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(AppDimens.RadiusPill)),
                    color = TabutColors.Blue,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
        }
    }
}

private fun aboutStatusText(state: UpdateState, canInstall: Boolean): String {
    val current = "v${state.currentVersion}"
    return when (state.phase) {
        UpdatePhase.DOWNLOADING -> "$current · Downloading v${state.latestVersion ?: ""} · ${state.progressPercent}%"
        UpdatePhase.VERIFYING -> "$current · Verifying v${state.latestVersion ?: ""}…"
        UpdatePhase.READY ->
            if (canInstall) "$current · v${state.latestVersion ?: ""} ready — tap to install"
            else "$current · v${state.latestVersion ?: ""} ready — tap to allow install"
        UpdatePhase.AVAILABLE -> "$current · v${state.latestVersion ?: ""} available — tap to download"
        UpdatePhase.CHECKING -> "$current · Checking for updates…"
        UpdatePhase.FAILED -> "$current · ${state.errorMessage ?: "Update check failed"} — tap to retry"
        // Up to date needs no sentence — the green "Latest" badge
        // already says it, so the line is just the version.
        UpdatePhase.UP_TO_DATE -> current
        UpdatePhase.IDLE -> "$current · Tap to check for updates"
    }
}

/**
 * Install sheet shown as soon as a downloaded update is ready,
 * wherever the user is in the app. One glance tells the whole
 * story: logo, version jump, size — no paragraphs.
 */
@Composable
fun UpdateInstallSheet(manager: UpdateManager, onDismiss: () -> Unit) {
    val state by manager.state.collectAsState()
    val canInstall = rememberCanInstall(manager)
    var notesExpanded by remember { mutableStateOf(false) }
    TabutBottomSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Logo in a soft halo, with a green tick: downloaded,
            // verified, ready.
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(92.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) { TabutLogo(size = 56.dp) }
                Box(
                    Modifier.align(Alignment.BottomEnd).size(28.dp).clip(CircleShape)
                        .background(TabutColors.Success)
                        .border(2.dp, MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(17.dp), tint = Color.White)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Update ready",
                fontSize = 23.sp,
                fontWeight = FontWeight.W800,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "v${state.currentVersion} → v${state.latestVersion ?: ""}",
                        color = TabutColors.Blue,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.W700,
                    )
                    if (state.totalBytes > 0L) {
                        Text(
                            "  ·  ${formatBytes(state.totalBytes)}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Downloaded and verified. Your chats stay on this phone.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
        }
        val notes = state.releaseNotes.trim()
        if (notes.isNotBlank()) {
            Spacer(Modifier.height(18.dp))
            Surface(
                shape = RoundedCornerShape(AppDimens.RadiusLg),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        "What's new",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.W700,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        notes.take(1200),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        maxLines = if (notesExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (notes.length > 160) {
                        Text(
                            if (notesExpanded) "Show less" else "Show more",
                            color = TabutColors.Blue,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.W700,
                            modifier = Modifier.padding(top = 6.dp)
                                .clickableScale(0.95f) { notesExpanded = !notesExpanded },
                        )
                    }
                }
            }
        }
        if (!canInstall) {
            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Lock,
                        null,
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        "  Allow Tabut to install apps to continue.",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.W600,
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.weight(1f).height(AppDimens.ButtonHeight)
                    .clickableScale(0.97f) { onDismiss() },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        "Later",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.W700,
                    )
                }
            }
            PillButton(
                if (canInstall) "Install update" else "Allow install",
                { manager.launchInstaller() },
                Modifier.weight(1.5f),
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    }
}
