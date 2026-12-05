package com.pagescan.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PageScanColors = darkColorScheme(
    primary = Color(0xFF6EA8FE),
    secondary = Color(0xFF65D6A1),
    background = Color(0xFF0B1220),
    surface = Color(0xFF111C2D),
    onPrimary = Color(0xFF06234C),
    onSecondary = Color(0xFF062A1C),
    onBackground = Color(0xFFEAF1FA),
    onSurface = Color(0xFFEAF1FA)
)

@Composable
fun PageScanAITheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PageScanColors,
        content = content
    )
}
