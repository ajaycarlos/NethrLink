package com.nethrlink.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object NethrColors {
    val ObsidianBg = Color(0xFF0A0A0C)
    val ObsidianSurface = Color(0xFF121218)
    val ObsidianBorder = Color(0xFF1E1E2A)
    val PortalViolet = Color(0xFF8B2FC9)
    val PortalMagenta = Color(0xFFC850FF)
    val ActiveEmerald = Color(0xFF2EE6A6)
    val WarningCrimson = Color(0xFFFF4D6D)
    val TextPrimary = Color(0xFFF5F5FA)
    val TextMuted = Color(0xFF9EA0B5)
}

private val NetherPortalColorScheme = darkColorScheme(
    primary = NethrColors.PortalViolet,
    secondary = NethrColors.PortalMagenta,
    tertiary = NethrColors.ActiveEmerald,
    background = NethrColors.ObsidianBg,
    surface = NethrColors.ObsidianSurface,
    surfaceVariant = NethrColors.ObsidianBorder,
    onPrimary = Color.White,
    onBackground = NethrColors.TextPrimary,
    onSurface = NethrColors.TextPrimary,
    error = NethrColors.WarningCrimson
)

@Composable
fun NethrLinkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NetherPortalColorScheme,
        content = content
    )
}
