package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TeleMDarkColorScheme = darkColorScheme(
    primary = TeleMColors.AmberPrimary,
    onPrimary = TeleMColors.OnAmberDark,
    primaryContainer = TeleMColors.AmberPrimary.copy(alpha = 0.16f),
    onPrimaryContainer = TeleMColors.AmberBright,
    secondary = TeleMColors.AmberBright,
    onSecondary = TeleMColors.OnAmberDark,
    tertiary = TeleMColors.TelegramBlue,
    background = TeleMColors.ObsidianBg,
    onBackground = TeleMColors.TextPrimary,
    surface = TeleMColors.CardSurface,
    onSurface = TeleMColors.TextPrimary,
    surfaceVariant = TeleMColors.CardSurfaceElevated,
    onSurfaceVariant = TeleMColors.TextSecondary,
    outline = TeleMColors.CardBorder,
    outlineVariant = TeleMColors.CardBorderWarm,
    error = TeleMColors.ErrorRed,
    onError = TeleMColors.TextPrimary
)

private val TeleMShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TeleMHostTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TeleMDarkColorScheme,
        typography = Typography,
        shapes = TeleMShapes,
        content = content
    )
}
