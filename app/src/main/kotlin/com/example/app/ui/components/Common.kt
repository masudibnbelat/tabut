package com.example.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.example.app.ui.theme.screenHeightPercent
import com.example.app.ui.theme.screenWidthPercent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import com.example.app.R
import com.example.app.data.remote.ApiClient
import com.example.app.ui.theme.AppDimens
import com.example.app.ui.theme.scaled
import com.example.app.ui.theme.AppColors
import com.example.app.ui.theme.TabutColors
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import com.example.app.ui.theme.destructiveRed
import com.example.app.ui.theme.toastBackground
import com.example.app.ui.theme.toastBorder
import com.example.app.ui.theme.toastText
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share

/**
 * Press feedback used across the app: the element gently scales down
 * while pressed, then springs back. Pair with [clickableScale] for the
 * common case, or drive it from your own interaction source.
 */
@Composable
fun Modifier.pressScale(interactionSource: MutableInteractionSource, pressedScale: Float = 0.96f): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        // Fast, snappy press feedback (90ms) — response speed first.
        animationSpec = androidx.compose.animation.core.tween(90),
        label = "pressScale",
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Clickable with the app-wide press-scale animation built in. */
@Composable
fun Modifier.clickableScale(
    pressedScale: Float = 0.96f,
    onClick: () -> Unit,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return this
        .pressScale(interactionSource, pressedScale)
        .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
}

/**
 * The one reusable card. Every list row, setting row and panel in the
 * app is built on this so radius, colour and press feedback stay
 * consistent — restyle here and every card follows.
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: Dp = AppDimens.SpaceLg,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.pressScale(interactionSource)
                        .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                } else Modifier,
            ),
        shape = RoundedCornerShape(AppDimens.RadiusLg),
        color = containerColor,
    ) {
        Box(Modifier.padding(contentPadding)) { content() }
    }
}

/** Reusable list row: leading slot, title + optional subtitle, trailing slot. */
@Composable
fun ListRowCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    AppCard(modifier = modifier, onClick = onClick, contentPadding = AppDimens.SpaceLg) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(AppDimens.SpaceMd))
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = AppDimens.TextRowTitle, fontWeight = FontWeight.W600, color = MaterialTheme.colorScheme.onSurface)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, fontSize = AppDimens.TextCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (trailing != null) trailing()
        }
    }
}

/** Round icon action with a label under it (profile/call actions). */
@Composable
fun ActionCircleButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = TabutColors.Blue,
    size: Dp = 60.dp,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(size).clip(CircleShape).background(containerColor).clickableScale(0.92f, onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, Modifier.size(AppDimens.IconLg), tint = contentColor)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = AppDimens.TextMicro, fontWeight = FontWeight.W600, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The app's one modal: a bottom sheet that slides up with a small
 * rise, 28dp top corners and a drag handle. Every edit/confirm popup
 * uses this instead of a centre dialog.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TabutBottomSheet(
    onDismiss: () -> Unit,
    containerColor: Color = Color.Unspecified,
    padded: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Fully expanded from the start: the half-expanded anchor left
        // tall sheets (e.g. recovery words) with their bottom button
        // clipped under the gesture bar.
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // A sheet must read as a sheet, never as more background:
        // a raised container tone, a clear top border, a strong
        // drag handle and a darker scrim separate it at a glance.
        containerColor = if (containerColor == Color.Unspecified) MaterialTheme.colorScheme.surfaceContainerHigh else containerColor,
        tonalElevation = 6.dp,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        shape = RoundedCornerShape(topStart = AppDimens.Radius2xl, topEnd = AppDimens.Radius2xl),
        dragHandle = {
            Box(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(width = 38.dp, height = 4.5.dp).clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)),
                )
            }
        },
        // Insets are handled by the content below, so the sheet itself
        // must not consume them first.
        contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) },
    ) {
        // Cap the sheet below the status bar: a very tall sheet
        // (e.g. the timer picker) otherwise expands to the full
        // screen height and its title slides under the status
        // bar icons. Short sheets are unaffected.
        val maxSheetHeight = (LocalConfiguration.current.screenHeightDp - 56).dp
        Column(
            Modifier.fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    RoundedCornerShape(topStart = AppDimens.Radius2xl, topEnd = AppDimens.Radius2xl),
                )
                // Scrollable so a tall sheet (or one shrunk by the
                // keyboard) can always reach its bottom button.
                .verticalScroll(rememberScrollState())
                .then(if (padded) Modifier.padding(horizontal = 20.dp) else Modifier)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = if (padded) 24.dp else 0.dp)
        ) {
            content()
        }
    }
}

/** Title row inside a [TabutBottomSheet]. */
@Composable
fun SheetTitle(text: String) {
    Text(
        text,
        fontSize = AppDimens.TextHeadline.scaled(),
        fontWeight = FontWeight.W700,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

/**
 * Colours for every text input that sits in a sheet, dialog
 * or card. The container is a recessed well
 * (surfaceContainerLowest: page tone in dark, white in
 * light) with a visible outline border, so the field always
 * reads as a box of its own against the raised sheet tone
 * (surfaceContainerHigh) behind it. The old surfaceVariant
 * container was the exact same colour as the sheet in dark
 * and AMOLED, so inputs blended in and only the text showed.
 * Use this instead of hand-rolled field colours everywhere.
 */
@Composable
fun tabutInputColors(): androidx.compose.material3.TextFieldColors {
    val scheme = MaterialTheme.colorScheme
    return androidx.compose.material3.OutlinedTextFieldDefaults.colors(
        focusedContainerColor = scheme.surfaceContainerLowest,
        unfocusedContainerColor = scheme.surfaceContainerLowest,
        disabledContainerColor = scheme.surfaceContainerLowest,
        focusedBorderColor = scheme.primary,
        unfocusedBorderColor = scheme.outline,
        cursorColor = scheme.primary,
        focusedTextColor = scheme.onSurface,
        unfocusedTextColor = scheme.onSurface,
        focusedLabelColor = scheme.primary,
        unfocusedLabelColor = scheme.onSurfaceVariant,
        focusedPlaceholderColor = scheme.onSurfaceVariant,
        unfocusedPlaceholderColor = scheme.onSurfaceVariant,
        focusedSupportingTextColor = scheme.onSurfaceVariant,
        unfocusedSupportingTextColor = scheme.onSurfaceVariant,
        focusedPrefixColor = scheme.onSurfaceVariant,
        unfocusedPrefixColor = scheme.onSurfaceVariant,
        focusedSuffixColor = scheme.onSurfaceVariant,
        unfocusedSuffixColor = scheme.onSurfaceVariant,
    )
}

/** Same recessed well for filled [androidx.compose.material3.TextField]s. */
@Composable
fun tabutFilledInputColors(): androidx.compose.material3.TextFieldColors {
    val scheme = MaterialTheme.colorScheme
    return androidx.compose.material3.TextFieldDefaults.colors(
        focusedContainerColor = scheme.surfaceContainerLowest,
        unfocusedContainerColor = scheme.surfaceContainerLowest,
        disabledContainerColor = scheme.surfaceContainerLowest,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        cursorColor = scheme.primary,
        focusedTextColor = scheme.onSurface,
        unfocusedTextColor = scheme.onSurface,
        focusedLabelColor = scheme.primary,
        unfocusedLabelColor = scheme.onSurfaceVariant,
        focusedPlaceholderColor = scheme.onSurfaceVariant,
        unfocusedPlaceholderColor = scheme.onSurfaceVariant,
        focusedSupportingTextColor = scheme.onSurfaceVariant,
        unfocusedSupportingTextColor = scheme.onSurfaceVariant,
        focusedPrefixColor = scheme.onSurfaceVariant,
        unfocusedPrefixColor = scheme.onSurfaceVariant,
        focusedSuffixColor = scheme.onSurfaceVariant,
        unfocusedSuffixColor = scheme.onSurfaceVariant,
    )
}

/** "Off", "5 seconds", "1 minute", "2 hours", "90 days", "6 months", "1 year". */
fun disappearingLabel(seconds: Int): String = when {
    seconds <= 0 -> "Off"
    seconds == 180 * 86400 -> "6 months"
    seconds == 365 * 86400 -> "1 year"
    seconds % 86400 == 0 -> "${seconds / 86400} ${if (seconds == 86400) "day" else "days"}"
    seconds % 3600 == 0 -> "${seconds / 3600} ${if (seconds == 3600) "hour" else "hours"}"
    seconds % 60 == 0 -> "${seconds / 60} ${if (seconds == 60) "minute" else "minutes"}"
    else -> "$seconds seconds"
}

/** Short form for the small timer pill: "5s", "5m", "2h", "7d", "6mo", "1y". */
fun disappearingShortLabel(seconds: Int): String = when {
    seconds <= 0 -> "Off"
    seconds == 180 * 86400 -> "6mo"
    seconds == 365 * 86400 -> "1y"
    seconds % 86400 == 0 -> "${seconds / 86400}d"
    seconds % 3600 == 0 -> "${seconds / 3600}h"
    seconds % 60 == 0 -> "${seconds / 60}m"
    else -> "${seconds}s"
}

/**
 * Small pill marking an active auto-delete timer, shown on the
 * profile (under the name and on the Delete message row) so a
 * set timer is visible at a glance. Render only when the timer
 * is on; tapping it can open the timer picker.
 */
@Composable
fun DisappearingTimerPill(
    seconds: Int,
    modifier: Modifier = Modifier,
    label: String = disappearingShortLabel(seconds),
    onClick: (() -> Unit)? = null,
) {
    val pillShape = RoundedCornerShape(AppDimens.RadiusPill)
    Row(
        modifier
            .clip(pillShape)
            .background(TabutColors.Blue.copy(alpha = 0.14f))
            .border(1.dp, TabutColors.Blue.copy(alpha = 0.4f), pillShape)
            .then(if (onClick != null) Modifier.clickableScale(0.95f) { onClick() } else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Timer,
            "Auto-delete timer",
            Modifier.size(13.dp),
            tint = TabutColors.Blue,
        )
        Text(
            " $label",
            color = TabutColors.Blue,
            fontSize = 12.sp,
            fontWeight = FontWeight.W700,
            maxLines = 1,
        )
    }
}

/**
 * The disappearing-messages timer picker, built on the app's
 * reusable modal ([TabutBottomSheet]) and its shared card,
 * row, pill and button components. Presets cover hours, days
 * and longer spans; seconds and minutes live under Custom
 * time. Tapping a preset applies it at once through
 * [onPick]; the caller stores and syncs it.
 */
@Composable
fun DisappearingTimerSheet(currentSeconds: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val hourPresets = listOf(3600, 3 * 3600, 6 * 3600, 12 * 3600)
    val dayPresets = listOf(86400, 7 * 86400, 15 * 86400, 30 * 86400, 90 * 86400)
    val longPresets = listOf(180 * 86400, 365 * 86400)
    val presets = listOf(0) + hourPresets + dayPresets + longPresets
    val isCustom = currentSeconds > 0 && currentSeconds !in presets
    var customOpen by remember { mutableStateOf(isCustom) }
    var amount by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("Minutes") }
    var customError by remember { mutableStateOf<String?>(null) }
    TabutBottomSheet(onDismiss = onDismiss) {
        SheetTitle("Delete message")
        Text(
            "Messages in this chat disappear after the time you pick.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(14.dp))
        // Current state at a glance, on the shared row card.
        ListRowCard(
            title = "Auto-delete",
            subtitle = if (currentSeconds > 0) {
                "Messages disappear after ${disappearingLabel(currentSeconds)}"
            } else {
                "Messages are kept"
            },
            leading = { IconTile(Icons.Outlined.Timer) },
            trailing = {
                if (currentSeconds > 0) DisappearingTimerPill(seconds = currentSeconds)
            },
        )
        AnimatedVisibility(visible = !customOpen) {
            Column {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimerPresetCell(
                        label = "Off",
                        selected = currentSeconds == 0,
                        modifier = Modifier.weight(1f),
                    ) { onPick(0) }
                    TimerPresetCell(
                        label = "Custom time",
                        subtitle = if (isCustom) disappearingLabel(currentSeconds) else "Seconds, minutes…",
                        selected = isCustom,
                        modifier = Modifier.weight(1f),
                    ) { customOpen = true }
                }
                TimerSectionLabel("Hours")
                TimerPresetGrid(hourPresets, currentSeconds, onPick)
                TimerSectionLabel("Days")
                TimerPresetGrid(dayPresets, currentSeconds, onPick)
                TimerSectionLabel("Longer")
                TimerPresetGrid(longPresets, currentSeconds, onPick)
            }
        }
        AnimatedVisibility(visible = customOpen) {
            Column {
                Spacer(Modifier.height(12.dp))
                AppCard {
                    Column {
                        Text(
                            "Custom time",
                            fontSize = AppDimens.TextRowTitle,
                            fontWeight = FontWeight.W700,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "Seconds and minutes can be set here.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                        )
                        androidx.compose.material3.OutlinedTextField(
                            value = amount,
                            onValueChange = { amount = it.filter { c -> c.isDigit() }.take(6); customError = null },
                            label = { Text("Amount") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = tabutInputColors(),
                        )
                        Spacer(Modifier.height(10.dp))
                        // Equal quarters so every unit fits on
                        // one line at any width.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Seconds", "Minutes", "Hours", "Days").forEach { option ->
                                val active = unit == option
                                Surface(
                                    color = if (active) TabutColors.Blue else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(AppDimens.RadiusPill),
                                    modifier = Modifier.weight(1f).clickableScale(0.95f) { unit = option },
                                ) {
                                    Text(
                                        option,
                                        color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.W600,
                                        maxLines = 1,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                    )
                                }
                            }
                        }
                        customError?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                        }
                        Spacer(Modifier.height(14.dp))
                        PillButton("Set timer", {
                            val multiplier = when (unit) {
                                "Seconds" -> 1
                                "Hours" -> 3600
                                "Days" -> 86400
                                else -> 60
                            }
                            val total = (amount.toIntOrNull() ?: 0) * multiplier
                            when {
                                total <= 0 -> customError = "Enter a time first."
                                total > 365 * 86400 -> customError = "Pick at most 1 year."
                                else -> onPick(total)
                            }
                        }, Modifier.fillMaxWidth())
                    }
                }
                TextButton(
                    onClick = { customOpen = false },
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp),
                ) { Text("Back to presets") }
            }
        }
    }
}

/** Small caps section label inside the timer sheet. */
@Composable
private fun TimerSectionLabel(text: String) {
    Text(
        text.uppercase(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp,
        fontWeight = FontWeight.W700,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(top = 14.dp, bottom = 7.dp),
    )
}

/** Three-column grid of preset cells for one timer section. */
@Composable
private fun TimerPresetGrid(presets: List<Int>, currentSeconds: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.chunked(3).forEach { rowPresets ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowPresets.forEach { preset ->
                    TimerPresetCell(
                        label = disappearingLabel(preset),
                        selected = currentSeconds == preset,
                        modifier = Modifier.weight(1f),
                    ) { onPick(preset) }
                }
                repeat(3 - rowPresets.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * One preset cell in the timer grid: blue with a check while
 * selected, a quiet bordered cell otherwise. Big enough to
 * tap comfortably, short enough that the whole grid fits.
 */
@Composable
private fun TimerPresetCell(
    label: String,
    subtitle: String? = null,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cellShape = RoundedCornerShape(AppDimens.RadiusLg)
    Surface(
        color = if (selected) TabutColors.Blue else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = cellShape,
        modifier = modifier
            .then(
                if (selected) Modifier
                else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, cellShape),
            )
            .clickableScale(0.97f, onClick),
    ) {
        // Fixed comfortable height with centred content: three
        // cells share a row, so each one is a proper tap target
        // instead of a wide, flat strip.
        Box(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (selected) {
                    Icon(Icons.Filled.Check, null, Modifier.size(17.dp), tint = Color.White)
                    Spacer(Modifier.width(5.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        label,
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.W700 else FontWeight.W600,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    subtitle?.let {
                        Text(
                            it,
                            color = if (selected) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            maxLines = 1,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The network-quality dot shown in calls and shares: green
 * when the link is HD-clear, yellow when it is slow, red
 * when it is very bad or gone. The red state pulses softly
 * so a reconnect in progress reads at a glance. Colours come
 * from the Network* variables in Tokens.kt.
 */
/**
 * The classic three-dot typing wave: each dot rises and
 * fades in turn, left to right, so "someone is typing"
 * reads at a glance in the chat and in the chat list.
 */
@Composable
fun TypingDots(dotSize: androidx.compose.ui.unit.Dp = 7.dp, color: Color = TabutColors.Blue) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "typingDots")
    Row(horizontalArrangement = Arrangement.spacedBy(3.5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            val wave by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                    animation = tween(480),
                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                    initialStartOffset = androidx.compose.animation.core.StartOffset(index * 160),
                ),
                label = "typingDot$index",
            )
            Box(
                Modifier.size(dotSize)
                    .offset(y = (-3.5f * wave).dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.35f + 0.65f * wave)),
            )
        }
    }
}

@Composable
fun NetworkQualityDot(
    quality: com.example.app.data.model.NetworkQuality,
    reconnecting: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val target = when {
        reconnecting || quality == com.example.app.data.model.NetworkQuality.BAD -> AppColors.NetworkBad
        quality == com.example.app.data.model.NetworkQuality.SLOW -> AppColors.NetworkSlow
        else -> AppColors.NetworkGood
    }
    val color by androidx.compose.animation.animateColorAsState(target, tween(300), label = "networkDotColor")
    val pulsing = reconnecting || quality == com.example.app.data.model.NetworkQuality.BAD
    val alpha = if (pulsing) {
        val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "networkDotPulse")
        val value by pulse.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                tween(650),
                androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "networkDotAlpha",
        )
        value
    } else {
        1f
    }
    Box(
        modifier.size(10.dp).clip(CircleShape)
            .background(color.copy(alpha = alpha))
            .border(0.5.dp, Color.White.copy(alpha = 0.35f), CircleShape),
    )
}

/**
 * Tabut toast: a small floating card that drops in from above
 * and rests at the top third of the screen, then disappears by
 * itself. Every toast in the app goes through here — call
 * [TabutToast.show] from anywhere; TabutRoot renders
 * [TopToastHost] once. Colours come from the toast variables
 * in Tokens.kt (see toastBackground/toastText/toastBorder),
 * never from hard-coded values at the call site.
 */
object TabutToast {
    private val _message = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val message: kotlinx.coroutines.flow.StateFlow<String?> = _message
    @Volatile private var lastText: String? = null
    @Volatile private var lastAt = 0L
    fun show(text: String) {
        val now = System.currentTimeMillis()
        // The same warning fired in a burst (several background
        // retries at once) shows once, not back-to-back.
        if (text == lastText && now - lastAt < 8_000L) return
        lastText = text
        lastAt = now
        _message.value = text
    }
    fun clear() { _message.value = null }
}

@Composable
fun TopToastHost() {
    val text by TabutToast.message.collectAsState()
    LaunchedEffect(text) {
        if (text != null) {
            kotlinx.coroutines.delay(2600)
            TabutToast.clear()
        }
    }
    // The card drops in from the top and rests just under
    // the header zone (AppDimens.ToastTopPercent), then
    // breaks away — shrinking, fading and rising out of
    // sight. The host box itself takes no touches, so the
    // screen underneath stays fully usable while the
    // toast shows.
    Box(
        Modifier.fillMaxSize().padding(
            top = screenHeightPercent(AppDimens.ToastTopPercent),
            start = 24.dp,
            end = 24.dp,
        ),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = text != null,
            enter = slideInVertically(androidx.compose.animation.core.tween(300)) { -it } +
                fadeIn(androidx.compose.animation.core.tween(200)) + scaleIn(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                initialScale = 0.92f,
            ),
            exit = slideOutVertically(androidx.compose.animation.core.tween(280)) { -it / 2 } +
                fadeOut(androidx.compose.animation.core.tween(260)) +
                scaleOut(
                    animationSpec = androidx.compose.animation.core.tween(280),
                    targetScale = 0.76f,
                ),
        ) {
            Surface(
                color = toastBackground(),
                contentColor = toastText(),
                shape = RoundedCornerShape(AppDimens.RadiusXl.scaled()),
                shadowElevation = 12.dp,
                border = BorderStroke(1.dp, toastBorder()),
            ) {
                Row(
                    Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.size(8.dp)
                            .clip(CircleShape)
                            .background(TabutColors.ToastAccent),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text.orEmpty(),
                        fontSize = AppDimens.TextBody.scaled(),
                        fontWeight = FontWeight.W600,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}

/**
 * QR display modal: a bottom sheet that slides up from the bottom,
 * with the QR, a label and Copy/Share actions.
 */
@Composable
fun QrModal(
    title: String,
    qrContent: String,
    label: String,
    copyText: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val bitmap = remember(qrContent) { QrCodes.encode(qrContent) }
    // Bottom sheet like every other modal — it slides up from the
    // bottom instead of popping into the centre of the screen.
    TabutBottomSheet(onDismiss = onDismiss) {
        // A person's QR is headed by their @username above the
        // code (no "My QR code" text); other QRs keep their title.
        val heading = if (label.startsWith("@")) label else title
        Box(Modifier.fillMaxWidth()) {
            Text(
                heading,
                fontSize = AppDimens.TextHeadline.scaled(),
                fontWeight = FontWeight.W800,
                modifier = Modifier.align(Alignment.Center),
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.align(Alignment.CenterEnd).clickableScale(0.9f) { onDismiss() },
            ) {
                Icon(Icons.Outlined.Close, "Close", Modifier.padding(8.dp).size(20.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        var qrShown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { qrShown = true }
        AnimatedVisibility(
            visible = qrShown,
            enter = fadeIn(androidx.compose.animation.core.tween(280)) +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(280), initialScale = 0.92f),
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(AppDimens.Radius2xl.scaled()),
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap.asImageBitmap(),
                        "QR code",
                        Modifier.padding(16.dp).size(screenWidthPercent(56f).coerceAtMost(240.dp)),
                    )
                } else {
                    Text(
                        "Could not make the QR code.",
                        color = Color(0xFF8A8A8E),
                        modifier = Modifier.padding(28.dp),
                    )
                }
            }
        }
        if (!label.startsWith("@")) {
            Spacer(Modifier.height(14.dp))
            Text(
                label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = AppDimens.TextBody.scaled(),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                modifier = Modifier.weight(1f).clickableScale(0.97f) {
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Tabut", copyText))
                    TabutToast.show("Copied")
                },
            ) {
                Row(
                    Modifier.padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(17.dp))
                    Text(" Copy link", fontWeight = FontWeight.W700)
                }
            }
            Surface(
                color = TabutColors.Blue,
                shape = RoundedCornerShape(AppDimens.RadiusPill),
                modifier = Modifier.weight(1f).clickableScale(0.97f) {
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, copyText)
                    }
                    context.startActivity(android.content.Intent.createChooser(intent, "Share"))
                },
            ) {
                Row(
                    Modifier.padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(17.dp), tint = Color.White)
                    Text(" Share…", color = Color.White, fontWeight = FontWeight.W700)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
fun TabutLogo(
    modifier: Modifier = Modifier,
    size: Dp = 108.dp,
    forceWhite: Boolean? = null,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val white = forceWhite ?: dark
    Image(
        painter = painterResource(if (white) R.drawable.app_logo_white else R.drawable.app_logo),
        contentDescription = "Tabut",
        modifier = modifier.size(size),
        contentScale = ContentScale.Fit,
    )
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.height(AppDimens.ButtonHeight.scaled()).pressScale(remember { MutableInteractionSource() }),
        shape = RoundedCornerShape(AppDimens.RadiusPill),
        colors = ButtonDefaults.buttonColors(
            containerColor = TabutColors.Blue,
            contentColor = Color.White,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = Color.White,
                strokeWidth = 2.dp,
            )
        } else {
            Text(text, fontWeight = FontWeight.W700, fontSize = AppDimens.TextBodyLg)
        }
    }
}

/** Built-in illustration avatars (assets/avatars_webp), picked
 * deterministically so a person keeps the same picture everywhere —
 * the pastel circles from the reference video. */
fun builtInAvatarIndex(key: String, kind: String? = null): Int = when (kind) {
    "note" -> 2 // house
    "group" -> (abs((key.lowercase() + "#group").hashCode()) % 12) + 1
    else -> (abs(key.lowercase().hashCode()) % 12) + 1
}

fun builtInAvatarAsset(index: Int): String =
    "file:///android_asset/avatars_webp/avatar_${index.toString().padStart(2, '0')}.webp"

/**
 * Note-to-self avatar: the lightbulb mark drawn as a
 * vector (SVG-style paths on a Canvas) in the app's own
 * black-and-white colour variables — bulb in onSurface
 * (black on light, white on dark) over the raised surface
 * tone, so it follows the theme like every other surface.
 */
@Composable
fun NoteAvatar(modifier: Modifier = Modifier, size: Dp = 52.dp) {
    val bulb = MaterialTheme.colorScheme.onSurface
    val back = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.size(size.scaled()).clip(CircleShape).background(back)) {
        // The bulb sits inside an inset box so the circle
        // keeps breathing room around it on every side.
        val w = this.size.width * 0.66f
        val h = this.size.height * 0.66f
        val x0 = (this.size.width - w) / 2f
        val y0 = (this.size.height - h) / 2f
        val cx = x0 + w * 0.5f
        val cy = y0 + h * 0.40f
        val r = w * 0.235f
        val stroke = w * 0.062f
        // Bulb glass: a stroked circle.
        drawCircle(bulb, radius = r, center = Offset(cx, cy), style = Stroke(width = stroke))
        // Neck: two uprights from the glass down to the base.
        val neckTop = cy + r * 0.82f
        val neckBottom = y0 + h * 0.695f
        drawRect(bulb, Offset(cx - w * 0.105f, neckTop), Size(stroke, neckBottom - neckTop))
        drawRect(bulb, Offset(cx + w * 0.105f - stroke, neckTop), Size(stroke, neckBottom - neckTop))
        // Screw base: two bars and the bottom contact.
        drawRect(bulb, Offset(cx - w * 0.105f, neckBottom), Size(w * 0.21f, h * 0.052f))
        drawRect(bulb, Offset(cx - w * 0.105f, y0 + h * 0.795f), Size(w * 0.21f, h * 0.052f))
        drawRect(bulb, Offset(cx - w * 0.045f, y0 + h * 0.847f), Size(w * 0.09f, h * 0.045f))
    }
}

@Composable
fun BuiltInAvatar(index: Int, modifier: Modifier = Modifier, size: Dp = 52.dp) {
    AsyncImage(
        model = builtInAvatarAsset(index),
        contentDescription = null,
        modifier = modifier.size(size.scaled()).clip(CircleShape),
        contentScale = ContentScale.Crop,
    )
}

/** Process-wide handle so [AvatarImage] can decrypt profile
 * and group photos without every call site threading the
 * repository through. Set once from the app root. */
object PhotoLoader {
    val repository = kotlinx.coroutines.flow.MutableStateFlow<com.example.app.data.repository.ChatRepository?>(null)
}

/** Avatar with the decrypted photo when one exists, otherwise
 * the built-in illustration. [online] adds the presence dot.
 * Profile and group photos are stored encrypted (TPE1), so
 * they are fetched as bytes and decrypted here; a photo whose
 * key has not arrived yet shows the illustration. */
@Composable
fun AvatarImage(
    username: String,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    kind: String? = null,
    online: Boolean? = null,
    photoVersion: Long = 0L,
) {
    val scaledSize = size.scaled()
    val repository by PhotoLoader.repository.collectAsState()
    val keyVersion by (repository?.photoKeyVersion?.collectAsState() ?: remember { mutableIntStateOf(0) })
    // Start from whatever is already cached so revisiting a
    // screen (Settings above all) shows the photo on the
    // first frame — never a flash of the built-in avatar
    // while a load runs (v3.16.2).
    var bitmap by remember(username, kind) {
        mutableStateOf(repository?.peekAvatarBitmap(username, kind))
    }
    LaunchedEffect(username, kind, photoVersion, keyVersion, repository) {
        val repo = repository
        if (username.isNotBlank() && repo != null && bitmap == null) {
            // One failed fetch (offline moment, key still on
            // its way) must not leave the built-in avatar up
            // for the whole session while the full-screen
            // viewer finds the DP fine — retry a couple of
            // times before settling (v4.2.2).
            for (attempt in 0..2) {
                if (attempt > 0) kotlinx.coroutines.delay(if (attempt == 1) 2_000L else 6_000L)
                val loaded = if (kind == "group") repo.loadGroupPhotoBitmap(username) else repo.loadAvatarBitmap(username)
                if (loaded != null) {
                    bitmap = loaded
                    break
                }
            }
        }
    }
    Box(modifier = modifier.size(scaledSize)) {
        val photo = bitmap
        if (photo != null) {
            Image(
                photo.asImageBitmap(),
                contentDescription = name,
                modifier = Modifier.size(scaledSize).clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        } else if (kind == "note") {
            // Note to self wears the lightbulb mark.
            NoteAvatar(size = size)
        } else {
            // Raw size: BuiltInAvatar applies scaled() itself.
            // Passing scaledSize here scaled the illustration
            // twice, so built-in avatars rendered smaller than
            // photos (and left a dark ring on the call screen).
            BuiltInAvatar(builtInAvatarIndex(if (username.isBlank()) name else username, kind), size = size)
        }
        if (online != null) {
            val dot = (scaledSize.value * 0.26f).dp.coerceIn(12.dp, 20.dp)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = (-1).dp, y = (-1).dp)
                    .size(dot)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(if (online) TabutColors.Online else TabutColors.PresenceGray),
            )
        }
    }
}

@Composable
fun TabutAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
) {
    BuiltInAvatar(builtInAvatarIndex(name), modifier = modifier, size = size)
}

/** Filled search pill from the video: light grey, no border.
 * With [onSearch] the pill carries its own round search button
 * inside the right edge and the keyboard's search key runs it,
 * so callers never hang a second search icon outside the pill. */
@Composable
fun SearchPill(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search chats and usernames",
    onSearch: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth().height(AppDimens.SearchHeight.scaled()),
        shape = RoundedCornerShape(AppDimens.RadiusPill),
        color = MaterialTheme.colorScheme.surfaceContainer,
        // Hairline edge so the pill still reads as an input
        // when it sits inside a sheet (forward picker), where
        // its fill is close to the sheet tone.
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                singleLine = true,
                cursorBrush = SolidColor(TabutColors.Blue),
                keyboardOptions = KeyboardOptions(imeAction = if (onSearch != null) ImeAction.Search else ImeAction.Default),
                keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp),
                decorationBox = { inner ->
                    if (value.isEmpty()) {
                        Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 17.sp)
                    }
                    inner()
                },
            )
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.Close, "Clear search", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (onSearch != null) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(TabutColors.Blue)
                        .clickableScale(0.92f) { onSearch() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Search, "Search", Modifier.size(20.dp), tint = Color.White)
                }
            }
        }
    }
}

/** Filter chip: selected = blue filled, unselected = white with hairline border. */
@Composable
fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val container by animateColorAsState(
        targetValue = if (selected) TabutColors.Blue else MaterialTheme.colorScheme.surface,
        label = "filterPillColor",
    )
    Surface(
        color = container,
        shape = RoundedCornerShape(AppDimens.RadiusPill),
        modifier = Modifier
            .then(if (selected) Modifier else Modifier.border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(AppDimens.RadiusPill)))
            .clickableScale(0.94f, onClick),
    ) {
        Text(
            label,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
            fontSize = AppDimens.TextCaption,
            fontWeight = if (selected) FontWeight.W700 else FontWeight.W500,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

/** Grey all-caps section label (APPEARANCE / CHAT / DEVICES …). */
@Composable
fun SectionLabelCaps(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        fontWeight = FontWeight.W700,
        letterSpacing = 1.2.sp,
        modifier = modifier.padding(start = 20.dp, top = 22.dp, bottom = 10.dp),
    )
}

/** Blue section label (Pinned / Chats / Chat). */
@Composable
fun BlueSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = TabutColors.Blue,
        fontSize = 17.sp,
        fontWeight = FontWeight.W700,
        modifier = modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
fun IconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    size: Dp = AppDimens.IconTileSize,
) {
    Box(
        modifier = modifier
            .size(size.scaled())
            .clip(RoundedCornerShape(AppDimens.RadiusMd))
            .background(if (destructive) Color.White.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            null,
            Modifier.size(AppDimens.IconMd.scaled()),
            tint = if (destructive) Color.White else TabutColors.Blue,
        )
    }
}

@Composable
fun TabutSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = TabutColors.Blue,
            checkedBorderColor = TabutColors.Blue,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            uncheckedBorderColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    )
}

/** One settings/sheet row as its own light card, exactly like the video. */
@Composable
fun SettingRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    destructive: Boolean = false,
    external: Boolean = false,
    showChevron: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clickableScale(0.98f, onClick),
        shape = RoundedCornerShape(AppDimens.RadiusLg),
        color = if (destructive) destructiveRed() else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) leading() else IconTile(icon, destructive = destructive)
            Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                Text(
                    title,
                    color = if (destructive) Color.White else MaterialTheme.colorScheme.onSurface,
                    fontSize = AppDimens.TextBodyLg,
                    fontWeight = FontWeight.W600,
                )
                subtitle?.let {
                    Text(it, color = if (destructive) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppDimens.TextCaption, modifier = Modifier.padding(top = 2.dp))
                }
            }
            when {
                trailing != null -> trailing()
                showChevron -> Icon(
                    if (external) Icons.Outlined.OpenInNew else Icons.Outlined.ChevronRight,
                    null,
                    Modifier.size(AppDimens.IconMd),
                    tint = if (destructive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun EmptyIllustration(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    buttonText: String? = null,
    onButton: () -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f))
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
        Text(
            subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (buttonText != null) {
            Button(
                onClick = onButton,
                modifier = Modifier.padding(top = 18.dp).height(46.dp),
                shape = RoundedCornerShape(23.dp),
                colors = ButtonDefaults.buttonColors(containerColor = TabutColors.Blue, contentColor = Color.White),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
            ) {
                Text(buttonText, fontWeight = FontWeight.W700, fontSize = AppDimens.TextBody)
            }
        }
    }
}

@Composable
fun EmptyState(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Centred system pill inside a chat ("Outgoing voice call • No answer"). */
@Composable
fun SystemPill(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 3.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)) {
            Text(
                text,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

/** Four PIN boxes from the video (App lock / Black Hole set screens). */
@Composable
fun PinBoxes(pin: String, showPin: Boolean, modifier: Modifier = Modifier, length: Int = 4) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(length) { index ->
            val filled = index < pin.length
            val active = index == pin.length
            Box(
                Modifier
                    .size(width = if (length > 4) 46.dp else 62.dp, height = 70.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(
                        width = if (active) 1.dp else 0.5.dp,
                        color = animateColorAsState(
                            targetValue = if (active) TabutColors.Blue else MaterialTheme.colorScheme.outlineVariant,
                            label = "pinBoxBorder",
                        ).value,
                        shape = RoundedCornerShape(14.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    filled && showPin -> Text(pin[index].toString(), fontSize = 24.sp, fontWeight = FontWeight.W700)
                    filled -> {
                        val pop = remember(index) { androidx.compose.animation.core.Animatable(0f) }
                        LaunchedEffect(index) {
                            pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
                        }
                        Box(
                            Modifier.size(12.dp)
                                .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                                .clip(CircleShape).background(MaterialTheme.colorScheme.onSurface),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Full-screen PIN setup matching the video: pale-blue gradient,
 * icon in a soft circle, NEW PIN + CONFIRM PIN boxes, Show PIN.
 * Saves as soon as the confirmation matches.
 */
@Composable
fun PinSetupContent(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onComplete: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pin by remember { mutableStateOf(TextFieldValue("")) }
    var confirm by remember { mutableStateOf(TextFieldValue("")) }
    var confirming by remember { mutableStateOf(false) }
    var showPin by remember { mutableStateOf(false) }
    var mismatch by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val gradient = if (dark) {
        Brush.verticalGradient(listOf(Color(0xFF12233A), MaterialTheme.colorScheme.background))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFEAF4FF), Color.White))
    }
    Column(
        modifier.fillMaxSize().background(gradient).padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(56.dp))
        Box(
            Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(34.dp), tint = TabutColors.Blue) }
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.W800, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp))
        Text(
            subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(30.dp))
        Text("NEW PIN", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.W700, letterSpacing = 1.sp, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        Box(Modifier.clickable { runCatching { focus.requestFocus() } }) { PinBoxes(pin.text, showPin) }
        Spacer(Modifier.height(22.dp))
        Text("CONFIRM PIN", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.W700, letterSpacing = 1.sp, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        Box(Modifier.clickable { runCatching { focus.requestFocus() } }) { PinBoxes(confirm.text, showPin) }
        if (mismatch) {
            Text("PINs do not match. Try again.", color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
        }
        Row(
            Modifier.padding(top = 18.dp).clip(RoundedCornerShape(16.dp)).clickable { showPin = !showPin }.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (showPin) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Show PIN", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp))
        }
        // Hidden field that owns the keyboard.
        BasicTextField(
            value = if (confirming) confirm else pin,
            onValueChange = { value ->
                val digits = value.text.filter { it.isDigit() }.take(4)
                val next = TextFieldValue(digits, selection = androidx.compose.ui.text.TextRange(digits.length))
                if (!confirming) {
                    pin = next
                    mismatch = false
                    if (digits.length == 4) confirming = true
                } else {
                    confirm = next
                    if (digits.length == 4) {
                        if (digits == pin.text) onComplete(digits)
                        else {
                            mismatch = true
                            confirm = TextFieldValue("")
                        }
                    }
                }
            },
            modifier = Modifier.size(1.dp).focusRequester(focus),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            textStyle = TextStyle(color = Color.Transparent),
            cursorBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)),
        )
        Spacer(Modifier.weight(1f))
        Text(
            "Type your PIN, then confirm it — it saves as soon as the confirmation matches.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onCancel,
            shape = RoundedCornerShape(23.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        ) { Text("Cancel", fontWeight = FontWeight.W700) }
        Spacer(Modifier.height(28.dp))
    }
}

/** Single-entry PIN unlock in the same visual language. */
@Composable
fun PinUnlockContent(
    title: String,
    subtitle: String,
    icon: ImageVector,
    error: String?,
    lockoutSeconds: Int,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    length: Int = 4,
    footer: (@Composable () -> Unit)? = null,
) {
    var pin by remember { mutableStateOf(TextFieldValue("")) }
    var showPin by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(error) { if (error != null) pin = TextFieldValue("") }

    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val gradient = if (dark) {
        Brush.verticalGradient(listOf(Color(0xFF12233A), MaterialTheme.colorScheme.background))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFEAF4FF), Color.White))
    }
    Column(
        modifier.fillMaxSize().background(gradient).padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(72.dp))
        Box(
            Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(34.dp), tint = TabutColors.Blue) }
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.W800, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp))
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(32.dp))
        Box(Modifier.clickable { runCatching { focus.requestFocus() } }) { PinBoxes(pin.text, showPin, length = length) }
        when {
            lockoutSeconds > 0 -> Text("Try again in ${lockoutSeconds}s", color = MaterialTheme.colorScheme.error, fontSize = 14.sp, fontWeight = FontWeight.W600, modifier = Modifier.padding(top = 16.dp))
            error != null -> Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp))
        }
        Row(
            Modifier.padding(top = 18.dp).clip(RoundedCornerShape(16.dp)).clickable { showPin = !showPin }.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (showPin) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Show PIN", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp))
        }
        BasicTextField(
            value = pin,
            onValueChange = { value ->
                val digits = value.text.filter { it.isDigit() }.take(length)
                pin = TextFieldValue(digits, selection = androidx.compose.ui.text.TextRange(digits.length))
                if (digits.length == length && lockoutSeconds == 0) onSubmit(digits)
            },
            modifier = Modifier.size(1.dp).focusRequester(focus),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            textStyle = TextStyle(color = Color.Transparent),
            cursorBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)),
            enabled = lockoutSeconds == 0,
        )
        Spacer(Modifier.weight(1f))
        footer?.invoke()
        Spacer(Modifier.height(28.dp))
    }
}

fun normalizeMillis(timestamp: Long): Long =
    if (timestamp in 1 until 10_000_000_000L) timestamp * 1000 else timestamp

fun formatTime(timestamp: Long): String =
    TIME_24H_FORMAT.format(Date(normalizeMillis(timestamp)))

/** Chat-list time from the video: 0m, 4m, 6m, 1d, 5d. */
// Cached formatters: creating SimpleDateFormat per row per
// recomposition was measurable jank in long lists.
private val TIME_24H_FORMAT = SimpleDateFormat("HH:mm", Locale.getDefault())
private val TIME_12H_FORMAT = SimpleDateFormat("h:mm a", Locale.getDefault())
private val DATE_FORMAT = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

fun formatChatTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val diff = System.currentTimeMillis() - normalizeMillis(timestamp)
    val minutes = diff / 60_000
    return when {
        minutes < 1 -> "0m"
        minutes < 60 -> "${minutes}m"
        minutes < 60 * 24 -> "${minutes / 60}h"
        minutes < 60 * 24 * 7 -> "${minutes / (60 * 24)}d"
        else -> DATE_FORMAT.format(Date(normalizeMillis(timestamp)))
    }
}

fun formatLastSeen(timestamp: Long?): String {
    if (timestamp == null || timestamp <= 0L) return "Last seen recently"
    val value = if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp
    val time = TIME_12H_FORMAT.format(Date(value))
    val cal = Calendar.getInstance()
    val day = Calendar.getInstance().apply { timeInMillis = value }
    val sameDay = cal.get(Calendar.YEAR) == day.get(Calendar.YEAR) && cal.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR)
    cal.add(Calendar.DAY_OF_YEAR, -1)
    val yesterday = cal.get(Calendar.YEAR) == day.get(Calendar.YEAR) && cal.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR)
    return when {
        sameDay -> "Last seen today, $time"
        yesterday -> "Last seen yesterday, $time"
        else -> "Last seen ${DATE_FORMAT.format(Date(value))}, $time"
    }
}

private fun Color.luminance(): Float = (0.299f * red + 0.587f * green + 0.114f * blue)

/**
 * The app's main bottom navigation (Chats / Buddies / Story /
 * Settings), shared by Home and Black Hole so both show the
 * same bar. [selectedTab] is 0..3; pass -1 where no tab is
 * current (Black Hole), and tapping a tab there leaves Black
 * Hole for that tab.
 */
@Composable
fun MainBottomNav(selectedTab: Int, buddiesBadge: Int = 0, onSelect: (Int) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            Row(
                // Extra bottom padding lifts the tabs a little
                // above the gesture bar instead of sitting on it.
                // Each tab owns an equal quarter of the bar, so a
                // tap anywhere in a tab's quarter hits that tab
                // and the icons never shift when the selected
                // pill grows its label.
                modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainBottomTab("Chats", ChatRoundIcon, ChatRoundIconFilled, selectedTab == 0, Modifier.weight(1f)) { onSelect(0) }
                MainBottomTab(
                    "Buddies",
                    Icons.Outlined.People,
                    Icons.Rounded.People,
                    selectedTab == 1,
                    Modifier.weight(1f),
                    badge = buddiesBadge,
                ) { onSelect(1) }
                MainBottomTab("Story", AlbumIcon, AlbumIcon, selectedTab == 2, Modifier.weight(1f)) { onSelect(2) }
                MainBottomTab(
                    "Settings",
                    Icons.Outlined.Settings,
                    Icons.Rounded.Settings,
                    selectedTab == 3,
                    Modifier.weight(1f),
                ) { onSelect(3) }
            }
        }
    }
}

@Composable
private fun MainBottomTab(label: String, icon: ImageVector, selectedIcon: ImageVector, selected: Boolean, modifier: Modifier = Modifier, badge: Int = 0, onClick: () -> Unit) {
    // Icon only — no text anywhere in the navbar. The selected
    // tab gets a soft pill behind a filled icon that springs
    // up with a little bounce; the others stay quiet outlines.
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        label = "bottomTabColor",
    )
    val iconScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selected) 1.14f else 1f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
        ),
        label = "bottomTabIconScale",
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) TabutColors.Blue else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        label = "bottomTabIconTint",
    )
    val pillWidth by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (selected) 64.dp else 48.dp,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
        ),
        label = "bottomTabPillWidth",
    )
    // The whole slot is the tap target, not just the pill:
    // taps beside an icon still hit its tab.
    Box(
        modifier = modifier.height(56.dp).clickableScale(0.92f, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = container,
            shape = RoundedCornerShape(AppDimens.RadiusPill),
            modifier = Modifier.width(pillWidth).height(42.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (selected) selectedIcon else icon,
                    label,
                    Modifier.size(AppDimens.IconLg.scaled()).graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    },
                    tint = iconTint,
                )
            }
        }
        // A waiting count (buddy requests) rides the icon's
        // top corner, so it is visible from every tab.
        if (badge > 0) {
            Box(
                Modifier.align(Alignment.TopCenter).offset(x = 20.dp, y = 2.dp)
                    .heightIn(min = 19.dp).widthIn(min = 19.dp)
                    .clip(CircleShape).background(TabutColors.Blue)
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (badge > 99) "99+" else badge.toString(),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.W700,
                )
            }
        }
    }
}

/**
 * The MIME type for opening a document file. MimeTypeMap
 * covers most extensions, but some Android builds return
 * nothing for the Office formats, which left PDF/Word/
 * Excel/PowerPoint files unopenable — so those are mapped
 * explicitly here and MimeTypeMap is only the fallback.
 */
fun documentMimeType(fileName: String): String {
    val extension = fileName.substringAfterLast('.', "").lowercase()
    return when (extension) {
        "pdf" -> "application/pdf"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "txt" -> "text/plain"
        "csv" -> "text/csv"
        "rtf" -> "application/rtf"
        "zip" -> "application/zip"
        "epub" -> "application/epub+zip"
        "odt" -> "application/vnd.oasis.opendocument.text"
        "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
        "odp" -> "application/vnd.oasis.opendocument.presentation"
        else -> android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
    }
}
