package dev.bri.polarbear.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val AppColorScheme = lightColorScheme(
    primary = BtnDark,
    onPrimary = Paper,
    primaryContainer = CardBg,
    onPrimaryContainer = Ink,
    secondary = ZoneGreenDark,
    onSecondary = Paper,
    tertiary = ZoneBlueDark,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = CardBg,
    onSurfaceVariant = Ink2,
    outline = HairlineStrong,
    outlineVariant = Hairline,
    error = ZoneRedDark,
    onError = Paper,
    errorContainer = ZoneRedBg,
    onErrorContainer = ZoneRedText,
)

/** The app uses a single light paper-like palette that matches the UI mockups. */
@Composable
fun PolarBearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColorScheme,
        typography = Typography,
        content = content,
    )
}
