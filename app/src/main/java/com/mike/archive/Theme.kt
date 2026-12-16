package com.mike.archive

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeMode(val label: String) { SYSTEM("Système"), LIGHT("Clair"), DARK("Sombre") }

data class Pal(
    val bg: Color, val card: Color, val border: Color, val text: Color, val muted: Color,
    val accent: Color, val onAccent: Color, val header: Color, val onHeader: Color,
    val delBg: Color, val delText: Color
)

val LightPal = Pal(
    Color(0xFFF6F1E7), Color.White, Color(0xFFE6DDCB), Color(0xFF14213D), Color(0xFF5B6477),
    Color(0xFFC2410C), Color.White, Color(0xFF14213D), Color.White,
    Color(0xFFFDE3DD), Color(0xFF9B1C1C)
)
val DarkPal = Pal(
    Color(0xFF0E1320), Color(0xFF1A2236), Color(0xFF2A3350), Color(0xFFF1F3F8), Color(0xFFA6B0C6),
    Color(0xFFFF8A4C), Color(0xFF1A0B02), Color(0xFF0A0F1C), Color.White,
    Color(0xFF3A1F1F), Color(0xFFFF9A94)
)
val LocalPal = staticCompositionLocalOf { LightPal }
