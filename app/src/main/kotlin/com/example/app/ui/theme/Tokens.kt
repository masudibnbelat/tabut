package com.example.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Tabut design tokens — the single place that controls the whole app's look.
 *
 * Change a colour here and every screen follows, because Theme.kt builds the
 * Material colour schemes from [AppColors] and the shared components in
 * Common.kt read sizes from [AppDimens]. Screens should use these tokens
 * (or MaterialTheme.colorScheme / typography, which are built from them)
 * instead of hard-coded values.
 */
object AppColors {
    // Brand
    val Primary = Color(0xFF0079FF)
    val PrimaryDark = Color(0xFF4DA3FF)
    val OnPrimary = Color.White
    val PrimaryContainerLight = Color(0xFFE3EDFF)
    val PrimaryContainerDark = Color(0xFF1D3557)
    val IconTileLight = Color(0xFFEAF2FF)
    val IconTileDark = Color(0xFF24344D)

    // Dark-mode palette, built as a tonal ladder around the
    // user's two anchor colours — page #181819 and raised
    // #323232 — with steps between them so bars, cards, inputs
    // and borders each read at their own level instead of all
    // flattening into one tone:
    //   page #181819 → bar #1F1F20 → card #262627 →
    //   card-high #2B2B2C → raised/input #323232 →
    //   hover #3A3A3B, borders #3F3F40.
    val DarkBackground = Color(0xFF181819)
    val DarkBar = Color(0xFF1F1F20)
    val DarkCard = Color(0xFF262627)
    val DarkCardHigh = Color(0xFF2B2B2C)
    val DarkSurface = Color(0xFF323232)
    val DarkHover = Color(0xFF3A3A3B)
    val DarkBorder = Color(0xFF3F3F40)

    // The small forward icon beside every message bubble:
    // no background behind it, just this quiet gray glyph
    // in the empty space next to the bubble.
    val ForwardIconGray = Color(0xFF323232)

    // Reply quote blocks inside bubbles (Signal-style):
    // a shade apart from the bubble behind them — deeper
    // blue on my blue bubbles, a quiet grey panel on
    // theirs — so the quoted message reads as its own
    // card at a glance.
    val QuoteMineBackground = Color(0xFF005CBE)
    val QuoteTheirsLight = Color(0xFFEEF1F6)
    val QuoteTheirsDark = DarkBar

    // Surfaces
    val BackgroundLight = Color(0xFFFFFFFF)
    val BackgroundDark = DarkBackground
    val BackgroundAmoled = Color(0xFF000000)
    val SurfaceLight = Color(0xFFFFFFFF)
    val SurfaceDark = DarkBar
    val CardLight = Color(0xFFF6F6F7)
    val CardDark = DarkCard
    val CardAmoled = Color(0xFF1A1A1B)
    val ChatBackgroundLight = Color(0xFFEDE9F7)
    val ChatBackgroundDark = DarkBackground

    // Text and lines
    val TextPrimaryLight = Color(0xFF111111)
    val TextPrimaryDark = Color(0xFFFFFFFF)
    val TextSecondaryLight = Color(0xFF8A8A8E)
    val TextSecondaryDark = Color(0xFF9B9BA1)
    val OutlineLight = Color(0xFFE9E9EB)
    val OutlineDark = DarkBorder

    // Status
    val Success = Color(0xFF2ECC71)

    // Network-quality dot in calls and shares: green = HD
    // clear, yellow = slow link, red = very bad / no network.
    val NetworkGood = Color(0xFF34C759)
    val NetworkSlow = Color(0xFFFFC107)
    val NetworkBad = Color(0xFFE5484D)
    val Danger = Color(0xFFFF3B30)
    val DangerContainerLight = Color(0xFFFFE9E8)
    val DangerContainerDark = Color(0xFF3A1D1B)
    val PresenceOnline = Color(0xFF34C759)
    val PresenceOffline = Color(0xFFC7C7CC)
    val RecordRed = Color(0xFFFF3B30)
    val RecordGreen = Color(0xFF2ECC71)
    val CallControlDark = DarkSurface

    // Toast: the floating message that drops in and rests at
    // the top third of the screen. It has its own colour
    // variables so the toast look changes in this one place:
    // a dark card on light pages and a light card on dark
    // pages — always opposite to the page behind it, with a
    // border and a small brand accent dot, so it reads
    // instantly over any screen.
    val ToastBackgroundLight = Color(0xFF111111)
    val ToastBackgroundDark = Color(0xFFF2F2F4)
    val ToastTextLight = Color.White
    val ToastTextDark = Color(0xFF111111)
    val ToastBorderLight = Color(0xFF3A3A3C)
    val ToastBorderDark = Color(0xFFDEDEE2)
    val ToastAccent = Primary
}

/**
 * Size tokens. Spacing, radii, icon and avatar sizes, button heights and
 * text sizes all live here so one edit rescales the whole app.
 */
object AppDimens {
    // Spacing scale
    val SpaceXs = 4.dp
    val SpaceSm = 8.dp
    val SpaceMd = 12.dp
    val SpaceLg = 16.dp
    val SpaceXl = 20.dp
    val Space2xl = 24.dp
    val Space3xl = 32.dp
    val ScreenPadding = 20.dp

    // Corner radii
    val RadiusSm = 12.dp
    val RadiusMd = 16.dp
    val RadiusLg = 20.dp
    val RadiusXl = 24.dp
    val Radius2xl = 28.dp
    val RadiusPill = 999.dp

    // Icons
    val IconSm = 20.dp
    val IconMd = 24.dp
    val IconLg = 28.dp
    val IconXl = 32.dp

    // Avatars — chat-list avatars match Messenger's scale
<<<<<<< HEAD
    // (~64dp) so the Chats page reads big and clear.
    val AvatarSm = 44.dp
    val AvatarMd = 64.dp
    val AvatarLg = 64.dp
=======
    // (~66dp) so the Chats page reads big and clear.
    val AvatarSm = 44.dp
    val AvatarMd = 64.dp
    val AvatarLg = 66.dp
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    val AvatarHeader = 44.dp
    val AvatarProfile = 148.dp

    // Buttons and rows
    val ButtonHeight = 52.dp
    val ButtonHeightSm = 48.dp
    val FabSize = 64.dp
<<<<<<< HEAD
    val RowMinHeight = 78.dp
=======
    val RowMinHeight = 86.dp
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    val IconTileSize = 46.dp
    val SearchHeight = 56.dp
    val ComposerHeight = 54.dp
    val BottomNavHeight = 72.dp

    // The toast rests with its top edge this far down the
    // screen — the top third — instead of hugging the status
    // bar, so it lands where the eye already is.
    val ToastTopPercent = 13f

    // Text sizes
    val TextDisplay = 34.sp
    val TextTitle = 26.sp
    val TextHeadline = 22.sp
<<<<<<< HEAD
    val TextRowTitle = 16.sp
=======
    val TextRowTitle = 17.sp
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    val TextBody = 16.sp
    val TextBodyLg = 17.sp
    val TextCaption = 14.sp
    val TextMicro = 12.5.sp
}

/**
 * Responsive scale: 1.0 on a 400dp-wide phone, smaller on narrow
 * phones, slightly larger on wide ones. TabutTheme provides it from
 * the real screen width, so every size marked `.scaled()` follows the
 * device instead of being one fixed size for all screens.
 */
val LocalAppScale = compositionLocalOf { 1f }

/** This size scaled to the current screen width. */
@Composable
fun Dp.scaled(): Dp = this * LocalAppScale.current

/** This text size scaled to the current screen width. */
@Composable
fun TextUnit.scaled(): TextUnit = this * LocalAppScale.current

/** Width as a percentage of the screen, e.g. screenWidthPercent(50) = half the screen. */
@Composable
fun screenWidthPercent(percent: Float): Dp {
    val width = LocalConfiguration.current.screenWidthDp
    return (width * percent / 100f).dp
}

/** Height as a percentage of the screen, e.g. screenHeightPercent(25) = a quarter of the screen. */
@Composable
fun screenHeightPercent(percent: Float): Dp {
    val height = LocalConfiguration.current.screenHeightDp
    return (height * percent / 100f).dp
}
