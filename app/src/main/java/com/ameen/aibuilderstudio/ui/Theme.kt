package com.ameen.aibuilderstudio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Green = Color(0xFF22C55E)
val Purple = Color(0xFF8B5CF6)

private val scheme = darkColorScheme(
    primary = Green, onPrimary = Color(0xFF04210F),
    secondary = Purple, onSecondary = Color.White,
    tertiary = Purple,
    background = Color(0xFF0B0B12), onBackground = Color(0xFFEDEDF5),
    surface = Color(0xFF0B0B12), onSurface = Color(0xFFEDEDF5),
    surfaceVariant = Color(0xFF191926), onSurfaceVariant = Color(0xFFB9B9CC),
    surfaceContainerHighest = Color(0xFF191926),
    primaryContainer = Color(0xFF0F3D24), onPrimaryContainer = Color(0xFFBBF7D0),
    secondaryContainer = Color(0xFF2E1F5E), onSecondaryContainer = Color(0xFFDDD6FE),
    outline = Color(0xFF3A3A50),
)

@Composable
fun StudioTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, content = content)
