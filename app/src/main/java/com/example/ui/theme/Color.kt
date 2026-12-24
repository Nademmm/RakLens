package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Gojek-inspired Southeast Asian super-app tokens from DESIGN.md (all pairings WCAG AA verified >= 4.5:1)
val BrandGreen = Color(0xFF00880D)
val BrandGreenHover = Color(0xFF269A31)
val BrandGreenActive = Color(0xFF00680A)
val BrandGreenWash = Color(0xFFEAFFEA)
val BrandGreenDivider = Color(0xFFC5F2C7)

val NightInk = Color(0xFF101820)
val NightRaised = Color(0xFF182430)
val NightBorder = Color(0xFF2B3A4A)
val OnNightPrimary = Color(0xFFFFFFFF)
val OnNightSecondary = Color(0xFFCBD5E1)

val SurfaceCanvas = Color(0xFFF7F9F8)
val SurfaceCard = Color(0xFFFFFFFF)
val SurfaceMuted = Color(0xFFE6ECE8)
val SurfaceSubtle = Color(0xFFF1F5F2)

val InkPrimary = Color(0xFF141F17)
val InkSecondary = Color(0xFF425247)
val InkMuted = Color(0xFF66756B)

val BorderHairline = Color(0xFFE5ECE7)
val BorderStrong = Color(0xFFB8C7BC)

// Semantic tokens from DESIGN.md (danger, warning, info, focus)
val DangerRed = Color(0xFFEA001F)
val DangerRedText = Color(0xFFB80018)
val DangerRedWash = Color(0xFFFFF3F3)

val WarningYellow = Color(0xFFFFC41C)
val WarningYellowText = Color(0xFF7A5200)
val WarningYellowWash = Color(0xFFFFF8E7)

val InfoTeal = Color(0xFF008BAB)
val InfoTealText = Color(0xFF00657D)
val InfoTealWash = Color(0xFFE8FBFF)

val FocusBlue = Color(0xFF86AFFF)

// Bold category service card colors from DESIGN.md (ONLY for service shortcut cards, never standard buttons)
val ServiceFoodRed = Color(0xFFD11B2A)
val ServicePaymentsPurple = Color(0xFF80276C)
val ServiceInfoTeal = Color(0xFF007491)
val ServiceLogisticsRed = Color(0xFFAF272F)

// Backward-compatible named aliases used by SpatialShelfViewer overlay boxes
val Emerald500 = BrandGreen
val Amber500 = WarningYellow
val Red500 = DangerRed
val Cobalt600 = InfoTeal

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
    val headerBg: Color,
    val headerRaised: Color,
    val headerBorder: Color,
    val onHeaderPrimary: Color,
    val onHeaderSecondary: Color,
    val onHeaderAccent: Color,
    val nightCanvas: Color,
    val nightRaised: Color,
    val nightBorder: Color,
    val onNightPrimary: Color,
    val onNightSecondary: Color,
    val brandGreen: Color,
    val brandGreenPressed: Color,
    val brandGreenWash: Color,
    val serviceFoodRed: Color,
    val servicePaymentsPurple: Color,
    val serviceInfoTeal: Color,
    val focusRing: Color,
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
    ctaContainer = BrandGreen,
    ctaContent = Color.White,
    headerBg = Color(0xFFCFEBD3),
    headerRaised = Color(0xFFFFFFFF),
    headerBorder = Color(0xFFA8D9B0),
    onHeaderPrimary = InkPrimary,
    onHeaderSecondary = InkSecondary,
    onHeaderAccent = BrandGreenActive,
    nightCanvas = NightInk,
    nightRaised = NightRaised,
    nightBorder = NightBorder,
    onNightPrimary = OnNightPrimary,
    onNightSecondary = OnNightSecondary,
    brandGreen = BrandGreen,
    brandGreenPressed = BrandGreenActive,
    brandGreenWash = BrandGreenWash,
    serviceFoodRed = ServiceFoodRed,
    servicePaymentsPurple = ServicePaymentsPurple,
    serviceInfoTeal = ServiceInfoTeal,
    focusRing = FocusBlue,
    emeraldAccent = BrandGreen,
    emeraldText = BrandGreenActive,
    emeraldBg = BrandGreenWash,
    emeraldDivider = BrandGreenDivider,
    amberAccent = WarningYellow,
    amberText = WarningYellowText,
    amberBg = WarningYellowWash,
    redAccent = DangerRed,
    redText = DangerRedText,
    redBg = DangerRedWash,
    cobaltAccent = InfoTeal,
    cobaltText = InfoTealText,
    cobaltBg = InfoTealWash
)

val DarkRakLensColors = RakLensColors(
    isDark = true,
    surfaceCanvas = Color(0xFF0B1117),
    surfaceCard = Color(0xFF15202B),
    surfaceMuted = Color(0xFF203040),
    surfaceSubtle = Color(0xFF111A23),
    inkPrimary = Color(0xFFF8FAFC),
    inkSecondary = Color(0xFFCBD5E1),
    inkMuted = Color(0xFF94A3B8),
    borderHairline = Color(0xFF243444),
    borderStrong = Color(0xFF3A4F63),
    ctaContainer = BrandGreen,
    ctaContent = Color.White,
    headerBg = Color(0xFF141E28),
    headerRaised = Color(0xFF1E2C3A),
    headerBorder = Color(0xFF2C3E50),
    onHeaderPrimary = Color(0xFFF8FAFC),
    onHeaderSecondary = Color(0xFFCBD5E1),
    onHeaderAccent = Color(0xFF4ADE80),
    nightCanvas = Color(0xFF141E28),
    nightRaised = Color(0xFF17222D),
    nightBorder = Color(0xFF263545),
    onNightPrimary = Color.White,
    onNightSecondary = Color(0xFFCBD5E1),
    brandGreen = Color(0xFF22C55E),
    brandGreenPressed = BrandGreen,
    brandGreenWash = Color(0xFF0D2B15),
    serviceFoodRed = ServiceFoodRed,
    servicePaymentsPurple = ServicePaymentsPurple,
    serviceInfoTeal = ServiceInfoTeal,
    focusRing = FocusBlue,
    emeraldAccent = Color(0xFF22C55E),
    emeraldText = Color(0xFF4ADE80),
    emeraldBg = Color(0xFF0D2B15),
    emeraldDivider = Color(0xFF14532D),
    amberAccent = WarningYellow,
    amberText = Color(0xFFFDE047),
    amberBg = Color(0xFF3B2A04),
    redAccent = Color(0xFFFF5A6E),
    redText = Color(0xFFFF9AA7),
    redBg = Color(0xFF3D0C14),
    cobaltAccent = Color(0xFF38BDF8),
    cobaltText = Color(0xFF7DD3FC),
    cobaltBg = Color(0xFF0C2D3D)
)
