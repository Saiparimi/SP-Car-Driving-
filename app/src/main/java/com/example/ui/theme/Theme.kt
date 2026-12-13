package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val BharatDriveColorScheme = darkColorScheme(
    primary = SaffronPrimary,
    onPrimary = Color(0xFF0A0E17),
    secondary = CyanAccent,
    onSecondary = Color(0xFF07111A),
    tertiary = EmeraldOk,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextMuted,
    error = CrimsonBrake,
    onError = Color.White,
    outline = GlassBorder,
)

@Composable
fun BharatDriveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BharatDriveColorScheme,
        typography = Typography,
        content = content,
    )
}
