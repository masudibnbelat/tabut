package com.example.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import java.text.SimpleDateFormat
import java.util.Date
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
 * The About card: app logo, name and version on top, and the
 * whole update system inside the same card — live percentage,
 * downloaded/total size and Cancel while downloading, the
 * install offer when verified, and the auto-download toggle.
 */
@Composable
fun AboutUpdateCard(manager: UpdateManager) {
    val state by manager.state.collectAsState()
    val canInstall = rememberCanInstall(manager)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
        shape = RoundedCornerShape(AppDimens.RadiusLg),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                        updateSubtitle(state),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppDimens.TextCaption,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                when (state.phase) {
                    UpdatePhase.READY -> Icon(
                        Icons.Outlined.CheckCircle,
                        null,
                        Modifier.size(26.dp),
                        tint = TabutColors.Success,
                    )
                    UpdatePhase.CHECKING, UpdatePhase.VERIFYING -> CircularProgressIndicator(
                        Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                    )
                    UpdatePhase.UP_TO_DATE -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp), tint = TabutColors.Success)
                        Text(" Latest", color = TabutColors.Success, fontSize = 13.sp, fontWeight = FontWeight.W600)
                    }
                    else -> Text(
                        "v${state.currentVersion}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.W600,
                    )
                }
            }

            when (state.phase) {
                UpdatePhase.DOWNLOADING -> {
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "${state.progressPercent}%",
                            fontSize = 34.sp,
                            fontWeight = FontWeight.W800,
                            color = TabutColors.Blue,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "v${state.latestVersion ?: ""}",
                            fontSize = AppDimens.TextBodyLg,
                            fontWeight = FontWeight.W600,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    val animated by animateFloatAsState(
                        targetValue = state.progressPercent / 100f,
                        label = "updateProgress",
                    )
                    LinearProgressIndicator(
                        progress = { animated },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(AppDimens.RadiusPill)),
                        color = TabutColors.Blue,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${formatBytes(state.downloadedBytes)} of ${formatBytes(state.totalBytes)}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = AppDimens.TextCaption,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton({ manager.cancelDownload() }) {
                            Text("Cancel", color = TabutColors.DeleteRed, fontWeight = FontWeight.W600)
                        }
                    }
                }

                UpdatePhase.VERIFYING -> {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Download finished. Verifying the file before install…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppDimens.TextCaption,
                    )
                }

                UpdatePhase.AVAILABLE -> {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (state.downloadedBytes > 0L) {
                            "Version ${state.latestVersion} is partly downloaded (${state.progressPercent}%). Resume it anytime."
                        } else {
                            "Version ${state.latestVersion} is available (${formatBytes(state.totalBytes)})."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppDimens.TextCaption,
                    )
                    Spacer(Modifier.height(12.dp))
                    PillButton(
                        if (state.downloadedBytes > 0L) "Resume download" else "Download update",
                        { manager.downloadNow() },
                        Modifier.fillMaxWidth(),
                    )
                }

                UpdatePhase.READY -> {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Version ${state.latestVersion} is downloaded and verified. Your chats and settings stay on this phone.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppDimens.TextCaption,
                    )
                    if (!canInstall) {
                        Spacer(Modifier.height(10.dp))
                        InstallPermissionHint()
                    }
                    Spacer(Modifier.height(12.dp))
                    PillButton(
                        if (canInstall) "Install update" else "Allow install permission",
                        { manager.launchInstaller() },
                        Modifier.fillMaxWidth(),
                    )
                }

                UpdatePhase.FAILED -> {
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.Outlined.Info,
                            null,
                            Modifier.size(18.dp).padding(top = 1.dp),
                            tint = TabutColors.DeleteRed,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            state.errorMessage ?: "Something went wrong. Try again.",
                            color = TabutColors.DeleteRed,
                            fontSize = AppDimens.TextCaption,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    PillButton(
                        "Try again",
                        {
                            if (state.latestVersion != null &&
                                state.latestVersion != state.currentVersion
                            ) manager.downloadNow() else manager.checkNow()
                        },
                        Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        { manager.openReleasePage() },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) { Text("Open GitHub releases") }
                }

                UpdatePhase.CHECKING -> {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Checking GitHub for a newer version…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppDimens.TextCaption,
                    )
                }

                UpdatePhase.UP_TO_DATE, UpdatePhase.IDLE -> {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (state.lastCheckedAt > 0L) {
                            "Last checked ${formatCheckedAt(state.lastCheckedAt)}."
                        } else {
                            "New versions download in the background when Tabut opens."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppDimens.TextCaption,
                    )
                    Spacer(Modifier.height(12.dp))
                    PillButton(
                        "Check for updates",
                        { manager.checkNow() },
                        Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Download automatically",
                        fontSize = AppDimens.TextBody,
                        fontWeight = FontWeight.W600,
                    )
                    Text(
                        "New versions download in the background when Tabut opens",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppDimens.TextCaption,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                TabutSwitch(state.autoDownload) { manager.setAutoDownload(it) }
            }
        }
    }
}

/**
 * Install sheet shown as soon as a downloaded update is ready,
 * wherever the user is in the app.
 */
@Composable
fun UpdateInstallSheet(manager: UpdateManager, onDismiss: () -> Unit) {
    val state by manager.state.collectAsState()
    val canInstall = rememberCanInstall(manager)
    TabutBottomSheet(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Outlined.Download, size = 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                SheetTitle("Update ready")
                Text(
                    "Tabut v${state.currentVersion} → v${state.latestVersion ?: ""}",
                    color = TabutColors.Blue,
                    fontSize = AppDimens.TextBodyLg,
                    fontWeight = FontWeight.W700,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "The new version is downloaded and verified. Install it now — your chats, settings and keys stay on this phone.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = AppDimens.TextBody,
        )
        if (state.totalBytes > 0L) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Download size: ${formatBytes(state.totalBytes)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = AppDimens.TextCaption,
            )
        }
        val notes = state.releaseNotes.trim()
        if (notes.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(AppDimens.RadiusMd),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "What's new",
                        fontSize = AppDimens.TextBody,
                        fontWeight = FontWeight.W700,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        notes.take(900),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppDimens.TextCaption,
                        maxLines = 10,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (!canInstall) {
            Spacer(Modifier.height(14.dp))
            InstallPermissionHint()
        }
        Spacer(Modifier.height(18.dp))
        PillButton(
            if (canInstall) "Install update" else "Allow install permission",
            { manager.launchInstaller() },
            Modifier.fillMaxWidth(),
        )
        TextButton(
            onDismiss,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp),
        ) { Text("Later") }
    }
}

@Composable
private fun InstallPermissionHint() {
    Surface(
        shape = RoundedCornerShape(AppDimens.RadiusMd),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            "Android needs your permission first: allow Tabut to install apps, then come back and tap Install update.",
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontSize = AppDimens.TextCaption,
            modifier = Modifier.padding(12.dp),
        )
    }
}

private fun updateSubtitle(state: UpdateState): String {
    return when (state.phase) {
        UpdatePhase.DOWNLOADING -> "Downloading v${state.latestVersion ?: ""} · ${state.progressPercent}%"
        UpdatePhase.VERIFYING -> "Verifying v${state.latestVersion ?: ""}…"
        UpdatePhase.READY -> "v${state.latestVersion ?: ""} ready to install"
        UpdatePhase.AVAILABLE -> "v${state.latestVersion ?: ""} available"
        UpdatePhase.CHECKING -> "Checking for updates…"
        UpdatePhase.FAILED -> "Update needs attention"
        UpdatePhase.UP_TO_DATE -> "You're on the latest version · v${state.currentVersion}"
        UpdatePhase.IDLE -> "Current version · v${state.currentVersion}"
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

private fun formatCheckedAt(timestamp: Long): String {
    val format = SimpleDateFormat("d MMM, HH:mm", Locale.US)
    return format.format(Date(timestamp))
}
