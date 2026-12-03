package pl.heroicbass.launcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Colors = darkColorScheme(
    primary = Color(0xFF7C6CF2),
    onPrimary = Color.White,
    secondary = Color(0xFF3FD0C9),
    background = Color(0xFF0F1117),
    surface = Color(0xFF171A23),
    surfaceVariant = Color(0xFF222634),
    onBackground = Color(0xFFE6E8EF),
    onSurface = Color(0xFFE6E8EF),
    error = Color(0xFFFF6B6B),
)

@Composable
fun HeroicBassTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, content = content)
