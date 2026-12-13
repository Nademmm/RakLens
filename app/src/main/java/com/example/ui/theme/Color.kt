package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Light Swiss-grid precision palette (WCAG AA verified >= 4.5:1)
val SurfaceCanvas = Color(0xFFFAFAFA)
val SurfaceCard = Color(0xFFFFFFFF)
val SurfaceMuted = Color(0xFFF1F5F9)
val SurfaceSubtle = Color(0xFFF8FAFC)

val InkPrimary = Color(0xFF0F172A)
val InkSecondary = Color(0xFF475569)
val InkMuted = Color(0xFF526071)

val BorderHairline = Color(0xFFE2E8F0)
val BorderStrong = Color(0xFFCBD5E1)

// Semantic status accents strictly for retail data meaning
val Emerald500 = Color(0xFF10B981)
val Emerald600 = Color(0xFF059669)
val Emerald700 = Color(0xFF047857)
val Emerald50 = Color(0xFFECFDF5)
val Emerald100 = Color(0xFFD1FAE5)

val Amber500 = Color(0xFFF59E0B)
val Amber700 = Color(0xFF92400E)
val Amber50 = Color(0xFFFFFBEB)
val Amber100 = Color(0xFFFEF3C7)

val Red500 = Color(0xFFEF4444)
val Red600 = Color(0xFFDC2626)
val Red700 = Color(0xFFB91C1C)
val Red50 = Color(0xFFFEF2F2)
val Red100 = Color(0xFFFEE2E2)

val Cobalt600 = Color(0xFF2563EB)
val Cobalt700 = Color(0xFF1D4ED8)
val Cobalt50 = Color(0xFFEFF6FF)
val Cobalt100 = Color(0xFFDBEAFE)

// Dark mode counterparts preserving Swiss-grid contrast (>= 4.5:1)
val DarkCanvas = Color(0xFF0B1120)
val DarkCard = Color(0xFF111827)
val DarkMuted = Color(0xFF1E293B)
val DarkSubtle = Color(0xFF162033)
val DarkInk = Color(0xFFF8FAFC)
val DarkInkSecondary = Color(0xFFCBD5E1)
val DarkInkMuted = Color(0xFF94A3B8)
val DarkBorder = Color(0xFF263449)
val DarkBorderStrong = Color(0xFF334155)

@Immutable
data class RakLensColors(
    val isDark: Boolean,
    val surfaceCanvas: Color,
    val surfaceCard: Color,
    val surfaceMuted: Color,
    val surfaceSubtle: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val borderHairline: Color,
    val borderStrong: Color,
    val ctaContainer: Color,
    val ctaContent: Color,
    val emeraldAccent: Color,
    val emeraldText: Color,
    val emeraldBg: Color,
    val emeraldDivider: Color,
    val amberAccent: Color,
    val amberText: Color,
    val amberBg: Color,
    val redAccent: Color,
    val redText: Color,
    val redBg: Color,
    val cobaltAccent: Color,
    val cobaltText: Color,
    val cobaltBg: Color
)

val LightRakLensColors = RakLensColors(
    isDark = false,
    surfaceCanvas = SurfaceCanvas,
    surfaceCard = SurfaceCard,
    surfaceMuted = SurfaceMuted,
    surfaceSubtle = SurfaceSubtle,
    inkPrimary = InkPrimary,
    inkSecondary = InkSecondary,
    inkMuted = InkMuted,
    borderHairline = BorderHairline,
    borderStrong = BorderStrong,
    ctaContainer = InkPrimary,
    ctaContent = Color.White,
    emeraldAccent = Emerald500,
    emeraldText = Emerald700,
    emeraldBg = Emerald50,
    emeraldDivider = Emerald100,
    amberAccent = Amber500,
    amberText = Amber700,
    amberBg = Amber50,
    redAccent = Red500,
    redText = Red700,
    redBg = Red50,
    cobaltAccent = Cobalt600,
    cobaltText = Cobalt700,
    cobaltBg = Cobalt50
)

val DarkRakLensColors = RakLensColors(
    isDark = true,
    surfaceCanvas = DarkCanvas,
    surfaceCard = DarkCard,
    surfaceMuted = DarkMuted,
    surfaceSubtle = DarkSubtle,
    inkPrimary = DarkInk,
    inkSecondary = DarkInkSecondary,
    inkMuted = DarkInkMuted,
    borderHairline = DarkBorder,
    borderStrong = DarkBorderStrong,
    ctaContainer = DarkInk,
    ctaContent = InkPrimary,
    emeraldAccent = Color(0xFF34D399),
    emeraldText = Color(0xFF6EE7B7),
    emeraldBg = Color(0xFF064E3B),
    emeraldDivider = Color(0xFF065F46),
    amberAccent = Color(0xFFFBBF24),
    amberText = Color(0xFFFCD34D),
    amberBg = Color(0xFF451A03),
    redAccent = Color(0xFFF87171),
    redText = Color(0xFFFCA5A5),
    redBg = Color(0xFF450A0A),
    cobaltAccent = Color(0xFF60A5FA),
    cobaltText = Color(0xFF93C5FD),
    cobaltBg = Color(0xFF172554)
)
