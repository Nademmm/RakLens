package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = InkPrimary,
    onPrimary = Color.White,
    primaryContainer = Cobalt50,
    onPrimaryContainer = Cobalt700,
    secondary = Cobalt600,
    onSecondary = Color.White,
    secondaryContainer = SurfaceMuted,
    onSecondaryContainer = InkPrimary,
    tertiary = Emerald500,
    onTertiary = Color.White,
    tertiaryContainer = Emerald50,
    onTertiaryContainer = Emerald700,
    background = SurfaceCanvas,
    onBackground = InkPrimary,
    surface = SurfaceCard,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = InkSecondary,
    outline = BorderHairline,
    outlineVariant = BorderStrong,
    error = Red500,
    onError = Color.White,
    errorContainer = Red50,
    onErrorContainer = Red700
)

private val DarkColorScheme = darkColorScheme(
    primary = Color.White,
    onPrimary = DarkCanvas,
    primaryContainer = Cobalt700,
    onPrimaryContainer = Color.White,
    secondary = Cobalt600,
    onSecondary = Color.White,
    secondaryContainer = DarkMuted,
    onSecondaryContainer = DarkInk,
    tertiary = Emerald500,
    onTertiary = DarkCanvas,
    tertiaryContainer = Emerald700,
    onTertiaryContainer = Emerald50,
    background = DarkCanvas,
    onBackground = DarkInk,
    surface = DarkCard,
    onSurface = DarkInk,
    surfaceVariant = DarkMuted,
    onSurfaceVariant = DarkInkSecondary,
    outline = DarkBorder,
    outlineVariant = Color(0xFF334155),
    error = Red500,
    onError = Color.White,
    errorContainer = Red700,
    onErrorContainer = Red50
)

val RakLensShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun RakLensTheme(
    darkTheme: Boolean = false, // Swiss-grid light canvas by default per design spec; supports explicit dark if toggled
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = RakLensTypography,
        shapes = RakLensShapes,
        content = content
    )
}
