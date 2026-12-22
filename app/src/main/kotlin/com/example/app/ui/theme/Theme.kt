package com.example.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.app.data.local.AppThemeMode

/**
 * Colour aliases kept for existing call sites. The real values live in
 * [AppColors] (Tokens.kt) — edit them there and the whole app follows.
 */
object TabutColors {
    val Blue = AppColors.Primary
    val ForwardIconGray = AppColors.ForwardIconGray
    val TextDark = AppColors.TextPrimaryLight
    val TextLight = AppColors.TextPrimaryDark
    val SecondaryLight = AppColors.TextSecondaryLight
    val CardLight = AppColors.CardLight
    val SurfaceLight = AppColors.CardLight
    val SurfaceLightHigh = Color(0xFFE9E9EB)
    val IconTileLight = AppColors.IconTileLight
    val SelectedPillLight = AppColors.PrimaryContainerLight
    val HairlineLight = AppColors.OutlineLight
    val PageDark = AppColors.BackgroundDark
    val SurfaceDark = AppColors.CardDark
    val SurfaceDarkHigh = AppColors.DarkHover
    val IconTileDark = AppColors.IconTileDark
    val ChatBackgroundLight = AppColors.ChatBackgroundLight
    val ChatBackgroundDark = AppColors.ChatBackgroundDark
    val Success = AppColors.PresenceOnline
    val Online = AppColors.PresenceOnline
    val PresenceGray = AppColors.PresenceOffline
    val ErrorLight = Color(0xFFD32F2F)
    val ErrorDark = Color(0xFFFF453A)
    val RequestAmber = Color(0xFFB45309)
    val DeleteRed = Color(0xFFD32F2F)
    // Filled destructive buttons (Log out, Delete account,
    // Delete message) carry white text on red, and the red
    // follows the theme: deep dark red in dark mode, light
    // red in light mode — see [destructiveRed]. DeleteRed
    // stays for small text/icon accents, where the dark red
    // would be hard to read on a dark background.
    val DeleteRedDark = Color(0xFF8B1E1E)
    val DeleteRedLight = Color(0xFFE53935)
    // Plain normal red, same in light and dark — the share
    // Leave/Stop circle (user asked for normal red, not the
    // theme-following destructive red above).
    val NormalRed = Color(0xFFE5484D)
    val DeleteTileLight = AppColors.DangerContainerLight
    val StoryTeal = Color(0xFF00897B)
    val CallRed = AppColors.Danger
    val RecordGreen = AppColors.RecordGreen
    // Toast colours — the real values live in AppColors;
    // [toastBackground], [toastText] and [toastBorder] pick
    // the light-page or dark-page set for the theme on screen.
    val ToastBackgroundLight = AppColors.ToastBackgroundLight
    val ToastBackgroundDark = AppColors.ToastBackgroundDark
    val ToastTextLight = AppColors.ToastTextLight
    val ToastTextDark = AppColors.ToastTextDark
    val ToastBorderLight = AppColors.ToastBorderLight
    val ToastBorderDark = AppColors.ToastBorderDark
    val ToastAccent = AppColors.ToastAccent
    // Reply quote block colours — see [replyQuoteBackground].
    val QuoteMineBackground = AppColors.QuoteMineBackground
    val QuoteTheirsLight = AppColors.QuoteTheirsLight
    val QuoteTheirsDark = AppColors.QuoteTheirsDark
}

/**
 * The filled destructive-button red for the current theme:
 * dark red on dark/AMOLED backgrounds, light red on light
 * backgrounds. Read from the scheme background so it always
 * matches the theme actually on screen.
 */
@Composable
fun destructiveRed(): Color {
    val background = MaterialTheme.colorScheme.background
    val luminance = 0.299f * background.red + 0.587f * background.green + 0.114f * background.blue
    return if (luminance < 0.5f) TabutColors.DeleteRedDark else TabutColors.DeleteRedLight
}

/**
 * Whether the page behind the UI is dark, read from the
 * scheme background so it always matches the theme actually
 * on screen (light, dark or AMOLED).
 */
@Composable
private fun isDarkPage(): Boolean {
    val background = MaterialTheme.colorScheme.background
    val luminance = 0.299f * background.red + 0.587f * background.green + 0.114f * background.blue
    return luminance < 0.5f
}

/** Toast card colour for the current theme: light card on dark pages, dark card on light pages. */
@Composable
fun toastBackground(): Color =
    if (isDarkPage()) TabutColors.ToastBackgroundDark else TabutColors.ToastBackgroundLight

/** Toast text colour for the current theme, paired with [toastBackground]. */
@Composable
fun toastText(): Color =
    if (isDarkPage()) TabutColors.ToastTextDark else TabutColors.ToastTextLight

/**
 * Background of the quoted-message block inside a reply
 * bubble: deep blue on my blue bubbles, a quiet grey
 * panel on theirs (darker than the bubble on dark pages,
 * soft blue-grey on light ones).
 */
@Composable
fun replyQuoteBackground(mine: Boolean): Color = when {
    mine -> TabutColors.QuoteMineBackground
    isDarkPage() -> TabutColors.QuoteTheirsDark
    else -> TabutColors.QuoteTheirsLight
}

/** Toast border colour for the current theme, so the card edge stays visible over any page. */
@Composable
fun toastBorder(): Color =
    if (isDarkPage()) TabutColors.ToastBorderDark else TabutColors.ToastBorderLight

private val LightScheme = lightColorScheme(
    primary = AppColors.Primary,
    onPrimary = AppColors.OnPrimary,
    primaryContainer = AppColors.IconTileLight,
    onPrimaryContainer = AppColors.Primary,
    secondary = AppColors.Primary,
    onSecondary = AppColors.OnPrimary,
    secondaryContainer = AppColors.PrimaryContainerLight,
    onSecondaryContainer = AppColors.Primary,
    tertiary = AppColors.Primary,
    onTertiary = AppColors.OnPrimary,
    error = TabutColors.ErrorLight,
    onError = Color.White,
    background = AppColors.BackgroundLight,
    onBackground = AppColors.TextPrimaryLight,
    surface = AppColors.SurfaceLight,
    onSurface = AppColors.TextPrimaryLight,
    surfaceVariant = AppColors.CardLight,
    onSurfaceVariant = AppColors.TextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = AppColors.CardLight,
    surfaceContainer = Color(0xFFF2F2F4),
    surfaceContainerHigh = Color(0xFFE9E9EB),
    surfaceContainerHighest = Color(0xFFDEDEE2),
    outline = Color(0xFFC7C7CC),
    outlineVariant = AppColors.OutlineLight,
)

private val DarkScheme = darkColorScheme(
    primary = AppColors.PrimaryDark,
    onPrimary = Color.White,
    primaryContainer = AppColors.IconTileDark,
    onPrimaryContainer = Color(0xFF9DBBF8),
    secondary = AppColors.PrimaryDark,
    onSecondary = Color.White,
    secondaryContainer = AppColors.IconTileDark,
    onSecondaryContainer = Color(0xFF9DBBF8),
    tertiary = AppColors.PrimaryDark,
    onTertiary = Color.White,
    error = TabutColors.ErrorDark,
    onError = Color.White,
    // Tonal ladder around the user's anchors (#181819 page,
    // #323232 raised): bars sit one step above the page, cards
    // above bars, inputs at the raised tone, borders lighter
    // than every fill so edges stay readable.
    background = AppColors.DarkBackground,
    onBackground = AppColors.TextPrimaryDark,
    surface = AppColors.DarkBar,
    onSurface = AppColors.TextPrimaryDark,
    surfaceVariant = AppColors.DarkSurface,
    onSurfaceVariant = AppColors.TextSecondaryDark,
    surfaceContainerLowest = AppColors.DarkBackground,
    surfaceContainerLow = AppColors.DarkCard,
    surfaceContainer = AppColors.DarkCardHigh,
    surfaceContainerHigh = AppColors.DarkSurface,
    surfaceContainerHighest = AppColors.DarkHover,
    outline = Color(0xFF4A4A4B),
    outlineVariant = AppColors.DarkBorder,
)

private val AmoledScheme = DarkScheme.copy(
    background = AppColors.BackgroundAmoled,
    surface = Color(0xFF101011),
    surfaceVariant = AppColors.DarkCardHigh,
    surfaceContainerLowest = AppColors.BackgroundAmoled,
    surfaceContainerLow = AppColors.CardAmoled,
    surfaceContainer = Color(0xFF212122),
    surfaceContainerHigh = AppColors.DarkCardHigh,
    surfaceContainerHighest = AppColors.DarkSurface,
)

private fun tabutShapes(scale: Float) = Shapes(
    extraSmall = RoundedCornerShape(AppDimens.RadiusSm * scale),
    small = RoundedCornerShape(AppDimens.RadiusMd * scale),
    medium = RoundedCornerShape(AppDimens.RadiusLg * scale),
    large = RoundedCornerShape(AppDimens.RadiusXl * scale),
    extraLarge = RoundedCornerShape(AppDimens.Radius2xl * scale),
)

private fun tabutTypography(scale: Float) = Typography(
    displaySmall = TextStyle(fontSize = AppDimens.TextDisplay * scale, fontWeight = FontWeight.W800),
    headlineSmall = TextStyle(fontSize = AppDimens.TextTitle * scale, fontWeight = FontWeight.W800),
    titleLarge = TextStyle(fontSize = AppDimens.TextTitle * scale, fontWeight = FontWeight.W800),
    titleMedium = TextStyle(fontSize = AppDimens.TextRowTitle * scale, fontWeight = FontWeight.W700),
    titleSmall = TextStyle(fontSize = 16.sp * scale, fontWeight = FontWeight.W700),
    bodyLarge = TextStyle(fontSize = AppDimens.TextBodyLg * scale),
    bodyMedium = TextStyle(fontSize = AppDimens.TextBody * scale),
    bodySmall = TextStyle(fontSize = AppDimens.TextCaption * scale),
    labelLarge = TextStyle(fontSize = 15.sp * scale, fontWeight = FontWeight.W700),
    labelMedium = TextStyle(fontSize = 13.sp * scale, fontWeight = FontWeight.W600),
    labelSmall = TextStyle(fontSize = 12.sp * scale, fontWeight = FontWeight.W600),
)

@Composable
fun TabutTheme(
    mode: AppThemeMode,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val scheme = when {
        mode == AppThemeMode.AMOLED -> AmoledScheme
        dark -> DarkScheme
        else -> LightScheme
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !dark
        }
    }
    // Sizes follow the screen: 400dp wide = scale 1.0, narrower
    // phones shrink a little, wider ones grow a little.
    val scale = (LocalConfiguration.current.screenWidthDp / 400f).coerceIn(0.85f, 1.1f)
    CompositionLocalProvider(LocalAppScale provides scale) {
        MaterialTheme(
            colorScheme = scheme,
            typography = tabutTypography(scale),
            shapes = tabutShapes(scale),
            content = content,
        )
    }
}
