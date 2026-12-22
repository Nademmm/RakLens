package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LocalRakLensColors = staticCompositionLocalOf { LightRakLensColors }

object RakLensThemeTokens {
    val colors: RakLensColors
        @Composable
        get() = LocalRakLensColors.current
}

// Named radii directly matching DESIGN.md scale (cards 24dp, locale/section pills 32dp, buttons 96dp full pill)
object RakLensRadii {
    val Tag = RoundedCornerShape(12.dp)
    val Input = RoundedCornerShape(16.dp)
    val Card = RoundedCornerShape(24.dp)
    val Section = RoundedCornerShape(32.dp)
    val SheetTop = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    val HeroBottom = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)
    val Pill = RoundedCornerShape(96.dp)
}

private val LightColorScheme = lightColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = BrandGreenWash,
    onPrimaryContainer = BrandGreenActive,
    secondary = InfoTeal,
    onSecondary = Color.White,
    secondaryContainer = InfoTealWash,
    onSecondaryContainer = InfoTealText,
    tertiary = ServicePaymentsPurple,
    onTertiary = Color.White,
    tertiaryContainer = SurfaceSubtle,
    onTertiaryContainer = InkPrimary,
    background = SurfaceCanvas,
    onBackground = InkPrimary,
    surface = SurfaceCard,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceSubtle,
    onSurfaceVariant = InkSecondary,
    outline = BorderHairline,
    outlineVariant = BorderStrong,
    error = DangerRed,
    onError = Color.White,
    errorContainer = DangerRedWash,
    onErrorContainer = DangerRedText
)

private val DarkColorScheme = darkColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0D2B15),
    onPrimaryContainer = Color(0xFF4ADE80),
    secondary = Color(0xFF38BDF8),
    onSecondary = NightInk,
    secondaryContainer = Color(0xFF0C2D3D),
    onSecondaryContainer = Color(0xFF7DD3FC),
    tertiary = Color(0xFF22C55E),
    onTertiary = NightInk,
    tertiaryContainer = Color(0xFF0D2B15),
    onTertiaryContainer = Color(0xFF4ADE80),
    background = NightInk,
    onBackground = Color.White,
    surface = NightRaised,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF233242),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = NightBorder,
    outlineVariant = Color(0xFF3E5266),
    error = Color(0xFFFF5A6E),
    onError = NightInk,
    errorContainer = Color(0xFF3D0C14),
    onErrorContainer = Color(0xFFFF9AA7)
)

val RakLensShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(40.dp)
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun RakLensTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val rakLensColors = if (darkTheme) DarkRakLensColors else LightRakLensColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            // Match status bar icons to the adaptive light/dark top header
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalRakLensColors provides rakLensColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = RakLensTypography,
            shapes = RakLensShapes,
            content = content
        )
    }
}
