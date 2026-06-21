package com.duong56.adbkit.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF0A0C10)
val BgCard = Color(0xFF111520)
val BgElevated = Color(0xFF1A2030)
val Accent = Color(0xFF73B6FF)
val AccentDim = Color(0xFF4F8FCE)
val AccentGlow = Color(0x3373B6FF)
val AccentWarn = Color(0xFFFFAB00)
val AccentDanger = Color(0xFFFF3D57)
val AccentSuccess = Color(0xFF00E676)
val TextPrimary = Color(0xFFE8EDF5)
val TextSecondary = Color(0xFF7A8BA0)
val TextDim = Color(0xFF3D4F63)
val Border = Color(0xFF1E2D3D)
val BorderHover = Color(0xFF2A4060)

private val DarkColorScheme = darkColorScheme(
    primary = Accent,
    secondary = AccentWarn,
    tertiary = AccentSuccess,
    background = Bg,
    surface = BgCard,
    onPrimary = Bg,
    onSecondary = Bg,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    outline = Border,
    error = AccentDanger
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
