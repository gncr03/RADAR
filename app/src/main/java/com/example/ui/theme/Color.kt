package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Obsidian Dark Cockpit Tokens
val ObsidianBg = Color(0xFF060A12)
val ObsidianSurface = Color(0xFF0D1422)
val ObsidianSurfaceHigh = Color(0xFF141E30)
val ObsidianSurfaceHighest = Color(0xFF1C2940)
val ObsidianBorder = Color(0xFF24344F)
val ObsidianTextPrimary = Color(0xFFF1F5FB)
val ObsidianTextSecondary = Color(0xFF94A7C4)

val CyanElectric = Color(0xFF22D3EE)
val CyanDeep = Color(0xFF0891B2)
val CyanGlowContainer = Color(0xFF0B2F3D)

val EmeraldSafe = Color(0xFF10B981)
val EmeraldContainer = Color(0xFF092E24)

val AmberRadar = Color(0xFFF59E0B)
val AmberContainer = Color(0xFF332104)

val CrimsonAlert = Color(0xFFEF4444)
val CrimsonContainer = Color(0xFF3B0E14)

// Daylight Mode Cockpit Tokens
val DayBg = Color(0xFFEEF3F8)
val DaySurface = Color(0xFFFFFFFF)
val DaySurfaceHigh = Color(0xFFE4ECF5)
val DaySurfaceHighest = Color(0xFFD6E2F0)
val DayBorder = Color(0xFFCBD8E8)
val DayTextPrimary = Color(0xFF0D1726)
val DayTextSecondary = Color(0xFF475C78)

val SkyPrimary = Color(0xFF0284C7)
val SkyContainer = Color(0xFFDDF1FC)
val DayEmerald = Color(0xFF059669)
val DayEmeraldContainer = Color(0xFFD1FAE5)
val DayAmber = Color(0xFFD97706)
val DayAmberContainer = Color(0xFFFEF3C7)
val DayCrimson = Color(0xFFDC2626)
val DayCrimsonContainer = Color(0xFFFEE2E2)

@Immutable
data class CockpitPalette(
    val isDark: Boolean,
    val glassSurface: Color,
    val glassBorder: Color,
    val safeAccent: Color,
    val safeContainer: Color,
    val cautionAccent: Color,
    val cautionContainer: Color,
    val alertAccent: Color,
    val alertContainer: Color,
    val navRibbon: Color,
    val skyTop: Color,
    val skyHorizon: Color,
    val groundFar: Color,
    val groundNear: Color,
    val roadAsphalt: Color,
    val roadShoulder: Color,
    val laneMarking: Color,
    val buildingFace: Color,
    val buildingSide: Color,
    val buildingWindow: Color,
    val buildingEdge: Color,
)

val DarkCockpitPalette = CockpitPalette(
    isDark = true,
    glassSurface = Color(0xCC0D1422),
    glassBorder = Color(0x5538BDF8),
    safeAccent = EmeraldSafe,
    safeContainer = EmeraldContainer,
    cautionAccent = AmberRadar,
    cautionContainer = AmberContainer,
    alertAccent = CrimsonAlert,
    alertContainer = CrimsonContainer,
    navRibbon = CyanElectric,
    skyTop = Color(0xFF04070E),
    skyHorizon = Color(0xFF0D2036),
    groundFar = Color(0xFF081220),
    groundNear = Color(0xFF0B1422),
    roadAsphalt = Color(0xFF151C28),
    roadShoulder = Color(0xFF212D40),
    laneMarking = Color(0x88E2EEFF),
    buildingFace = Color(0xFF0E1A2B),
    buildingSide = Color(0xFF091220),
    buildingWindow = Color(0x6638BDF8),
    buildingEdge = Color(0x4022D3EE),
)

val LightCockpitPalette = CockpitPalette(
    isDark = false,
    glassSurface = Color(0xE6FFFFFF),
    glassBorder = Color(0x660284C7),
    safeAccent = DayEmerald,
    safeContainer = DayEmeraldContainer,
    cautionAccent = DayAmber,
    cautionContainer = DayAmberContainer,
    alertAccent = DayCrimson,
    alertContainer = DayCrimsonContainer,
    navRibbon = SkyPrimary,
    skyTop = Color(0xFF60A5FA),
    skyHorizon = Color(0xFFDBEAFE),
    groundFar = Color(0xFFC9DBEC),
    groundNear = Color(0xFFD9E5F0),
    roadAsphalt = Color(0xFF475569),
    roadShoulder = Color(0xFF94A3B8),
    laneMarking = Color(0xE6FFFFFF),
    buildingFace = Color(0xFFE2E8F0),
    buildingSide = Color(0xFFCBD5E1),
    buildingWindow = Color(0x8838BDF8),
    buildingEdge = Color(0x550284C7),
)

val LocalCockpitPalette = staticCompositionLocalOf { DarkCockpitPalette }
