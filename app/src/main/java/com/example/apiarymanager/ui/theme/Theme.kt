package com.example.apiarymanager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF254C39),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCE9D1),
    onPrimaryContainer = Color(0xFF182F22),
    secondary = Color(0xFF725631),
    secondaryContainer = Color(0xFFF9E2B9),
    onSecondaryContainer = Color(0xFF37260B),
    tertiary = Color(0xFF916010),
    surface = Color(0xFFFBF8F0),
    surfaceContainer = Color(0xFFF2EEE3),
    surfaceContainerHigh = Color(0xFFEEEADF),
    onSurface = Color(0xFF242720),
    onSurfaceVariant = Color(0xFF52564B),
    outline = Color(0xFF797B6E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFADD4B7),
    onPrimary = Color(0xFF183925),
    primaryContainer = Color(0xFF28513A),
    onPrimaryContainer = Color(0xFFCCE9D1),
    secondary = Color(0xFFEAC68E),
    secondaryContainer = Color(0xFF594320),
    onSecondaryContainer = Color(0xFFFFE6B9),
    tertiary = Color(0xFFEAB867),
    surface = Color(0xFF171B16),
    surfaceContainer = Color(0xFF232820),
    surfaceContainerHigh = Color(0xFF2C3229),
    onSurface = Color(0xFFEBECE2),
    onSurfaceVariant = Color(0xFFCBCEC0),
    outline = Color(0xFF959A8B),
)

@Composable
fun ApiaryManagerTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = Typography,
        content = content,
    )
}
