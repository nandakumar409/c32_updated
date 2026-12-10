package com.classroom32.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Navy = Color(0xFF0B1F3A)
val Emerald = Color(0xFF0E8F6B)
val Gold = Color(0xFFB8860B)

private val scheme = lightColorScheme(
    primary = Navy,
    onPrimary = Color.White,
    secondary = Emerald,
    onSecondary = Color.White,
    tertiary = Gold,
    onTertiary = Color.White,
    background = Color(0xFFF6F8FB),
    surface = Color.White,
    onSurface = Color(0xFF111827),
    onSurfaceVariant = Color(0xFF3F4A5A),
    error = Color(0xFFB3261E)
)

@Composable
fun Classroom32Theme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
