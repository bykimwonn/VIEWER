package com.btcompany.btdocuments.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = BtBlue,
    onPrimary = Color.White,
    secondary = BtNavy,
    background = Color(0xFFFAFAFC),
    surface = Color.White,
    onBackground = Color(0xFF1B1B1F),
    onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFE8EAF0),
    outlineVariant = Color(0xFFE0E2E8),
)

private val DarkColors = darkColorScheme(
    primary = BtBlueDark,
    onPrimary = Color(0xFF001433),
    secondary = BtBlueDark,
    background = Color(0xFF111318),
    surface = Color(0xFF1A1C22),
    onBackground = Color(0xFFE2E2E6),
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF2A2D35),
    outlineVariant = Color(0xFF3A3D45),
)

@Composable
fun BtDocumentsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = BtTypography,
        content = content,
    )
}
