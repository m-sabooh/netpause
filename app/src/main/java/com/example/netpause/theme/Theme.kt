package com.example.netpause.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SwitchboardColors = lightColorScheme(
    primary = Forest,
    onPrimary = Color.White,
    primaryContainer = Soft,
    onPrimaryContainer = Ink,
    secondary = Dim,
    onSecondary = Color.White,
    secondaryContainer = Soft,
    onSecondaryContainer = Ink,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Soft,
    onSurfaceVariant = Dim,
    surfaceContainer = Soft,
    surfaceContainerLow = Soft,
    surfaceContainerHigh = Soft,
    surfaceContainerHighest = Soft,
    outline = FieldBorder,
    outlineVariant = Rule,
    error = ErrorRed,
    onError = Color.White,
    scrim = ScrimDark,
)

@Composable
fun NetPauseTheme(content: @Composable () -> Unit) {
    // Fixed light Switchboard palette, independent of wallpaper colors.
    MaterialTheme(colorScheme = SwitchboardColors, typography = Typography, content = content)
}
