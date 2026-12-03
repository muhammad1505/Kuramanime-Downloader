package com.kuramanime.downloader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = PurpleBright,
    onPrimary = Color(0xFF1B0A33),
    primaryContainer = Color(0xFF3A2060),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Lavender,
    onSecondary = Color(0xFF241532),
    secondaryContainer = Color(0xFF3B294D),
    onSecondaryContainer = Color(0xFFEADDFF),
    tertiary = Color(0xFFF0B7FF),
    onTertiary = Color(0xFF3A0A45),
    tertiaryContainer = Color(0xFF551D62),
    onTertiaryContainer = Color(0xFFFFD7FF),
    background = Midnight,
    onBackground = Mist,
    surface = DeepSurface,
    onSurface = Mist,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = MutedLavender,
    outline = OutlineDark,
    outlineVariant = Color(0xFF3A3145),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val LightColorScheme = lightColorScheme(
    primary = PurpleDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF2A0A4A),
    secondary = Color(0xFF6B5778),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF1E4F8),
    onSecondaryContainer = Color(0xFF241532),
    tertiary = Color(0xFF7D5260),
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = Ink,
    surface = LightSurface,
    onSurface = Ink,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = MutedInk,
    outline = Color(0xFF7F7489),
    outlineVariant = Color(0xFFD9CEDF),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

@Composable
fun KuramaTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = KuramaTypography,
        shapes = KuramaShapes,
        content = content
    )
}
