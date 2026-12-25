package com.soumoster.stockai.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.soumoster.stockai.data.ThemeMode

@Immutable
internal class Palette(
    val dark: Boolean,
    val gain: Color,
    val loss: Color,
    val amber: Color,
    val benchmark: Color,
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val text: Color,
    val mutedText: Color,
    val outline: Color,
    val outlineVariant: Color,
    val onAccent: Color,
    val container: Color,
    val onContainer: Color,
)

// Same palette as the web app (ui/theme.py), which is dark only.
internal val DarkPalette = Palette(
    dark = true,
    gain = Color(0xFF36B37E),
    loss = Color(0xFFF07178),
    amber = Color(0xFFE6B450),
    benchmark = Color(0xFF6CB6FF),
    background = Color(0xFF0B0F14),
    surface = Color(0xFF161D27),
    surfaceHigh = Color(0xFF1F2834),
    text = Color(0xFFE8ECF1),
    mutedText = Color(0xFFA3ADBA),
    outline = Color(0xFF5A6675),
    outlineVariant = Color(0xFF27313D),
    onAccent = Color(0xFF0B0F14),
    container = Color(0xFF1B4534),
    onContainer = Color(0xFFB9F2D4),
)

/** ExpensePocket's light colours. The accents are darker, so text in them reads on white. */
internal val LightPalette = Palette(
    dark = false,
    gain = Color(0xFF157F55),
    loss = Color(0xFFC0392B),
    amber = Color(0xFF9A5B00),
    benchmark = Color(0xFF2563B8),
    background = Color(0xFFF4F6F9),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFE9EDF2),
    text = Color(0xFF151A23),
    mutedText = Color(0xFF5B6474),
    outline = Color(0xFF7A8494),
    outlineVariant = Color(0xFFD5DBE3),
    onAccent = Color(0xFFFFFFFF),
    container = Color(0xFFCDEBDD),
    onContainer = Color(0xFF0B4A31),
)

// Compose state, so switching the theme redraws whatever used a colour, drawings included.
private var palette by mutableStateOf(DarkPalette)

val Gain: Color get() = palette.gain
val Loss: Color get() = palette.loss
val Amber: Color get() = palette.amber
val Benchmark: Color get() = palette.benchmark
/** Text on a block of [Gain] or [Loss]. */
val OnAccent: Color get() = palette.onAccent

private fun colorsFor(p: Palette): ColorScheme = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
    primary = p.gain,
    onPrimary = p.onAccent,
    primaryContainer = p.container,
    onPrimaryContainer = p.onContainer,
    secondary = p.onContainer,
    onSecondary = p.container,
    secondaryContainer = p.container,
    onSecondaryContainer = p.onContainer,
    background = p.background,
    onBackground = p.text,
    surface = p.background,
    onSurface = p.text,
    surfaceVariant = p.surfaceHigh,
    onSurfaceVariant = p.mutedText,
    surfaceContainerLowest = p.background,
    surfaceContainerLow = p.surface,
    surfaceContainer = p.surface,
    surfaceContainerHigh = p.surfaceHigh,
    surfaceContainerHighest = p.surfaceHigh,
    outline = p.outline,
    outlineVariant = p.outlineVariant,
    error = p.loss,
)

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun StockAiTheme(dark: Boolean, content: @Composable () -> Unit) {
    val chosen = if (dark) DarkPalette else LightPalette
    // Before the content reads it, so the first frame already has the right colours.
    if (palette !== chosen) palette = chosen
    MaterialTheme(colorScheme = remember(chosen) { colorsFor(chosen) }, content = content)
}
