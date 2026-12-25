package de.ki.videogenerator.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8B7CFF),
    secondary = Color(0xFF4DD0E1),
    tertiary = Color(0xFFFF8A65),
    background = Color(0xFF0E1116),
    surface = Color(0xFF171B22),
    surfaceVariant = Color(0xFF1F242E),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF5B4FD8),
    secondary = Color(0xFF00838F),
    tertiary = Color(0xFFE64A19),
)

@Composable
fun KIVideoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
