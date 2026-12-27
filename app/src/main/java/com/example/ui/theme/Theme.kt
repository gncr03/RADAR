package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CyanElectric,
    onPrimary = Color(0xFF02161E),
    primaryContainer = CyanGlowContainer,
    onPrimaryContainer = Color(0xFFA5F3FC),
    secondary = EmeraldSafe,
    onSecondary = Color(0xFF022016),
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = Color(0xFF6EE7B7),
    tertiary = AmberRadar,
    onTertiary = Color(0xFF281700),
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = Color(0xFFFCD34D),
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = Color(0xFFFCA5A5),
    background = ObsidianBg,
    onBackground = ObsidianTextPrimary,
    surface = ObsidianSurface,
    onSurface = ObsidianTextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = ObsidianTextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1A273D),
)

private val LightColorScheme = lightColorScheme(
    primary = SkyPrimary,
    onPrimary = Color.White,
    primaryContainer = SkyContainer,
    onPrimaryContainer = Color(0xFF034366),
    secondary = DayEmerald,
    onSecondary = Color.White,
    secondaryContainer = DayEmeraldContainer,
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = DayAmber,
    onTertiary = Color.White,
    tertiaryContainer = DayAmberContainer,
    onTertiaryContainer = Color(0xFF78350F),
    error = DayCrimson,
    onError = Color.White,
    errorContainer = DayCrimsonContainer,
    onErrorContainer = Color(0xFF7F1D1D),
    background = DayBg,
    onBackground = DayTextPrimary,
    surface = DaySurface,
    onSurface = DayTextPrimary,
    surfaceVariant = DaySurfaceHigh,
    onSurfaceVariant = DayTextSecondary,
    surfaceContainerLowest = DaySurface,
    surfaceContainerLow = Color(0xFFF6F9FC),
    surfaceContainer = DaySurfaceHigh,
    surfaceContainerHigh = DaySurfaceHighest,
    outline = DayBorder,
    outlineVariant = Color(0xFFDDE6F0),
)

val CockpitShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun VeloDriveTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val palette = if (darkTheme) DarkCockpitPalette else LightCockpitPalette

    CompositionLocalProvider(LocalCockpitPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = CockpitShapes,
            content = content,
        )
    }
}

object CockpitTheme {
    val palette: CockpitPalette
        @Composable get() = LocalCockpitPalette.current
}
