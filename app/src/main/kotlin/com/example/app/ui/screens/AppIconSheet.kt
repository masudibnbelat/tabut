package com.example.app.ui.screens

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.R
import com.example.app.ui.components.TabutBottomSheet
import com.example.app.ui.theme.TabutColors

/**
 * App icon choices (v3.15.8), the same system Signal uses:
 * one activity-alias per icon in the manifest, exactly one
 * enabled. Picking another enables it, disables the rest,
 * and Tabut restarts — the home screen and app drawer then
 * show the new icon and name. Notifications keep the
 * default Tabut icon, like Signal.
 */
data class AppIconChoice(val alias: String, val label: String, val iconRes: Int)

val APP_ICON_CHOICES = listOf(
    AppIconChoice("MainActivityDefault", "Tabut", R.drawable.ic_icon_default_full),
    AppIconChoice("MainActivityBlack", "Tabut", R.drawable.ic_icon_black_full),
<<<<<<< HEAD
    AppIconChoice("MainActivityNewBlue", "Tabut", R.drawable.ic_icon_new_blue_full),
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    AppIconChoice("MainActivityClassic", "Tabut", R.drawable.ic_icon_classic_full),
    AppIconChoice("MainActivityBlue", "Tabut", R.drawable.ic_icon_blue_full),
    AppIconChoice("MainActivityDark", "Tabut", R.drawable.ic_icon_dark_full),
    AppIconChoice("MainActivityNews", "News", R.drawable.ic_icon_news_full),
    AppIconChoice("MainActivityNotes", "Notes", R.drawable.ic_icon_notes_full),
    AppIconChoice("MainActivityWeather", "Weather", R.drawable.ic_icon_weather_full),
    AppIconChoice("MainActivityWaves", "Waves", R.drawable.ic_icon_waves_full),
    AppIconChoice("MainActivityGoogleAdmin", "Google Admin", R.drawable.ic_icon_gadmin_full),
    AppIconChoice("MainActivityEmergency", "Emergency", R.drawable.ic_icon_emergencias_full),
    AppIconChoice("MainActivityAutomotive", "Google Automotive App Host", R.drawable.ic_icon_automotive_full),
    AppIconChoice("MainActivityGoogleOne", "Google One", R.drawable.ic_icon_gone_full),
    AppIconChoice("MainActivityServicios", "Carrier Services", R.drawable.ic_icon_servicios_full),
    AppIconChoice("MainActivityAccesibilidad", "Android Accessibility Suite", R.drawable.ic_icon_accesibilidad_full),
    AppIconChoice("MainActivitySim", "SIM", R.drawable.ic_icon_sim_full),
    AppIconChoice("MainActivityAuthenticator", "Google Authenticator", R.drawable.ic_icon_authenticator_full),
)

fun currentAppIcon(context: Context): AppIconChoice {
    val pm = context.packageManager
    return APP_ICON_CHOICES.firstOrNull { choice ->
        pm.getComponentEnabledSetting(ComponentName(context, "com.example.app.${choice.alias}")) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } ?: APP_ICON_CHOICES.first()
}

/**
 * Safety net for removed icons (v4.1.2): the green, purple,
 * orange, sunset and teal Tabut icons are gone. If the phone
 * was using one of them when the update landed, every alias
 * left in the manifest is disabled and Tabut would vanish
 * from the home screen and app list with no way to open it.
 * When no remaining alias is effectively enabled, turn the
 * default Tabut icon back on. Runs on every app start and
 * right after an update (see AppIconMigrationReceiver), so
 * the icon comes back by itself.
 */
fun ensureLauncherIconExists(context: Context) {
    runCatching {
        val pm = context.packageManager
        val anyEnabled = APP_ICON_CHOICES.any { choice ->
            when (
                pm.getComponentEnabledSetting(
                    ComponentName(context, "com.example.app.${choice.alias}"),
                )
            ) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                // No explicit setting: the manifest value rules,
                // and only the default alias is enabled there.
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ->
                    choice.alias == "MainActivityDefault"
                else -> false
            }
        }
        if (!anyEnabled) {
            pm.setComponentEnabledSetting(
                ComponentName(context, "com.example.app.MainActivityDefault"),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}

/** Fires right after Tabut is updated, before anyone opens it. */
class AppIconMigrationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ensureLauncherIconExists(context)
    }
}

private fun applyAppIcon(context: Context, choice: AppIconChoice) {
    val pm = context.packageManager
    // Enable the new one first so the launcher never sees
    // zero Tabut icons, then disable the rest.
    pm.setComponentEnabledSetting(
        ComponentName(context, "com.example.app.${choice.alias}"),
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
        PackageManager.DONT_KILL_APP,
    )
    APP_ICON_CHOICES.filter { it.alias != choice.alias }.forEach { other ->
        pm.setComponentEnabledSetting(
            ComponentName(context, "com.example.app.${other.alias}"),
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
    // Restart into the new alias, like Signal closing to
    // change its icon.
    val intent = Intent(Intent.ACTION_MAIN).apply {
        component = ComponentName(context, "com.example.app.${choice.alias}")
        addCategory(Intent.CATEGORY_LAUNCHER)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
    context.startActivity(intent)
    (context as? Activity)?.finishAffinity()
}

@Composable
fun AppIconSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val current = remember { currentAppIcon(context) }
    var pending by remember { mutableStateOf<AppIconChoice?>(null) }

    TabutBottomSheet(onDismiss = onDismiss) {
        // No horizontal padding here: TabutBottomSheet already pads
        // 20dp. Padding again left only 280dp for four 74dp columns,
        // so the last icon in every row was squeezed square, and the
        // long-label rows pushed Google One / Authenticator off the
        // edge and crushed SIM to a dot.
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp),
        ) {
            Text("App icon", fontSize = 20.sp, fontWeight = FontWeight.W800)
<<<<<<< HEAD
            Spacer(Modifier.height(16.dp))
=======
            Spacer(Modifier.height(6.dp))
            Text(
                "Choose an icon and name for the app. This is what shows on your home screen and in the app list. Notifications always show the default Tabut icon and name.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(18.dp))
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            APP_ICON_CHOICES.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { choice ->
                        // Equal quarters whatever the label length, so a
                        // long name can never squeeze a neighbour's icon.
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { if (choice.alias != current.alias) pending = choice }
                                .padding(vertical = 6.dp, horizontal = 2.dp),
                        ) {
                            Image(
                                painter = painterResource(choice.iconRes),
                                contentDescription = choice.label,
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (choice.alias == current.alias) {
                                            Modifier.border(3.dp, TabutColors.Blue, CircleShape)
                                        } else {
                                            Modifier
                                        },
                                    ),
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                choice.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.W600,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    pending?.let { choice ->
        AlertDialog(
            onDismissRequest = { pending = null },
            icon = {
                Image(
                    painter = painterResource(choice.iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(56.dp).clip(CircleShape),
                )
            },
            title = { Text("Change the app icon and name to \"${choice.label}\"?") },
            text = {
                Text("Tabut will close to change the icon and name. Notifications will always show the default Tabut icon and name.")
            },
            confirmButton = {
                TextButton(onClick = { applyAppIcon(context, choice) }) {
                    Text("Change", fontWeight = FontWeight.W700)
                }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text("Cancel") }
            },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
    }
}
