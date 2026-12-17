package com.mike.archive

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.pow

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

// ---------- Couleur personnalisable ----------
data class Look(val accent: Color, val header: Color)

val DefaultLook = Look(Color(0xFFFF6A2B), Color(0xFF14213D))
val Presets: List<Pair<String, Look>> = listOf(
    "Orange" to DefaultLook,
    "Bleu" to Look(Color(0xFF2F7DF6), Color(0xFF0B2447)),
    "Vert" to Look(Color(0xFF1FA463), Color(0xFF0F2E22)),
    "Violet" to Look(Color(0xFF8B5CF6), Color(0xFF261447)),
    "Rose" to Look(Color(0xFFE2457F), Color(0xFF3A1230)),
    "Rouge" to Look(Color(0xFFE5383B), Color(0xFF3B1114)),
    "Turquoise" to Look(Color(0xFF14B8A6), Color(0xFF0C2F2D)),
    "Or" to Look(Color(0xFFF5B301), Color(0xFF1F1A0A))
)

private fun lin(x: Float): Double {
    val v = x.toDouble()
    return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
}
fun lum(c: Color): Double = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
fun contrast(a: Color, b: Color): Double {
    val l1 = lum(a); val l2 = lum(b)
    return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
}

/** Éclaircit ou assombrit [c] jusqu'à ce qu'il soit lisible sur [bg] (contraste >= [min]). */
fun readable(c: Color, bg: Color, min: Double = 4.6): Color {
    val toward = if (lum(bg) > 0.5) Color.Black else Color.White
    var x = c
    var i = 0
    while (contrast(x, bg) < min && i < 30) { x = lerp(x, toward, 0.08f); i++ }
    return x
}

fun makePal(dark: Boolean, look: Look): Pal {
    val b = if (dark) DarkPal else LightPal
    val acc = readable(readable(look.accent, b.bg), b.card)
    val ink = Color(0xFF111111)
    val onAcc = if (contrast(acc, Color.White) >= contrast(acc, ink)) Color.White else ink
    val hdr = if (dark) lerp(look.header, Color.Black, 0.45f) else look.header
    return b.copy(accent = acc, onAccent = onAcc, header = hdr)
}

/** Thème Material aligné sur la palette : champs de texte, dialogues, interrupteurs, curseurs lisibles partout. */
@Composable
fun AppTheme(p: Pal, dark: Boolean, content: @Composable () -> Unit) {
    val base: ColorScheme = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = p.accent, onPrimary = p.onAccent,
        background = p.bg, onBackground = p.text,
        surface = p.card, onSurface = p.text,
        surfaceVariant = p.card, onSurfaceVariant = p.muted,
        outline = p.muted, outlineVariant = p.border,
        surfaceContainerLowest = p.card, surfaceContainerLow = p.card, surfaceContainer = p.card,
        surfaceContainerHigh = p.card, surfaceContainerHighest = p.card
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun fieldColors(p: Pal) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = p.text, unfocusedTextColor = p.text,
    focusedContainerColor = p.card, unfocusedContainerColor = p.card,
    cursorColor = p.accent,
    focusedBorderColor = p.accent, unfocusedBorderColor = p.muted,
    focusedLabelColor = p.accent, unfocusedLabelColor = p.muted,
    focusedPlaceholderColor = p.muted, unfocusedPlaceholderColor = p.muted
)
