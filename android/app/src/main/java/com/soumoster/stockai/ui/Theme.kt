package com.soumoster.stockai.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Same palette as the web app (ui/theme.py), which is dark only.
val Gain = Color(0xFF36B37E)
val Loss = Color(0xFFF07178)
val Amber = Color(0xFFE6B450)
val Benchmark = Color(0xFF6CB6FF)

private val Background = Color(0xFF0B0F14)
private val Surface = Color(0xFF161D27)
private val SurfaceHigh = Color(0xFF1F2834)
private val Text = Color(0xFFE8ECF1)
private val MutedText = Color(0xFFA3ADBA)

private val Colors = darkColorScheme(
    primary = Gain,
    onPrimary = Color(0xFF00210F),
    primaryContainer = Color(0xFF1B4534),
    onPrimaryContainer = Color(0xFFB9F2D4),
    secondary = Color(0xFFB9F2D4),
    secondaryContainer = Color(0xFF1B4534),
    onSecondaryContainer = Color(0xFFB9F2D4),
    background = Background,
    onBackground = Text,
    surface = Background,
    onSurface = Text,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = MutedText,
    surfaceContainerLowest = Background,
    surfaceContainerLow = Surface,
    surfaceContainer = Surface,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = SurfaceHigh,
    outline = Color(0xFF5A6675),
    outlineVariant = Color(0xFF27313D),
    error = Loss,
)

@Composable
fun StockAiTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
