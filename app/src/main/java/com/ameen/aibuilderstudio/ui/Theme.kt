package com.ameen.aibuilderstudio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Green = Color(0xFF22C55E)
val Purple = Color(0xFF8B5CF6)

private val scheme = darkColorScheme(
    primary = Color(0xFF63E4E5),
    onPrimary = Color(0xFF071B22),
    secondary = Color(0xFFB18CFF),
    onSecondary = Color.White,
    tertiary = Color(0xFFE9D49B),
    background = Color(0xFF090D1A),
    onBackground = Color(0xFFF1F2F8),
    surface = Color(0xFF101625),
    onSurface = Color(0xFFF1F2F8),
    surfaceVariant = Color(0xFF1A2233),
    onSurfaceVariant = Color(0xFFBFC5D6),
    surfaceContainerHighest = Color(0xFF20283A),
    primaryContainer = Color(0xFF12353D),
    onPrimaryContainer = Color(0xFFC8FFFF),
    secondaryContainer = Color(0xFF30234F),
    onSecondaryContainer = Color(0xFFE7D9FF),
    outline = Color(0xFF46516A)
)

@Composable
fun StudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
