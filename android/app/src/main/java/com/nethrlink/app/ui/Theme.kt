package com.nethrlink.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Shared Obsidian Desk design tokens aligned across Android (Material 3) and Desktop (SDL2/ImGui).
 */
object NethrColors {
    val CanvasBg = Color(0xFF09090B)
    val Surface1 = Color(0xFF111114)
    val Surface2 = Color(0xFF18181C)
    val Surface3 = Color(0xFF222228)
    val BorderSubtle = Color(0xFF27272D)
    val BorderActive = Color(0xFF3F3F48)

    val AccentPrimary = Color(0xFF3B82F6)
    val AccentHover = Color(0xFF5293F8)
    val SuccessEmerald = Color(0xFF34D399)
    val WarningAmber = Color(0xFFEAB308)
    val ErrorCrimson = Color(0xFFEF4444)

    val TextPrimary = Color(0xFFEDEDEF)
    val TextSecondary = Color(0xFF9A9AA4)
    val TextMuted = Color(0xFF63636E)
}

object NethrLinks {
    const val GITHUB_RELEASES_URL = "https://github.com/ajaycarlos/NethrLink/releases"
    const val GITHUB_RELEASES_DISPLAY = "github.com/ajaycarlos/NethrLink/releases"
}

private val NethrColorScheme = darkColorScheme(
    primary = NethrColors.AccentPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF182438),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = NethrColors.Surface3,
    onSecondary = NethrColors.TextPrimary,
    tertiary = NethrColors.SuccessEmerald,
    onTertiary = Color(0xFF072318),
    background = NethrColors.CanvasBg,
    onBackground = NethrColors.TextPrimary,
    surface = NethrColors.Surface1,
    onSurface = NethrColors.TextPrimary,
    surfaceVariant = NethrColors.Surface2,
    onSurfaceVariant = NethrColors.TextSecondary,
    outline = NethrColors.BorderSubtle,
    error = NethrColors.ErrorCrimson,
    onError = Color.White
)

private val NethrTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
        color = NethrColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        color = NethrColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = NethrColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = NethrColors.TextSecondary
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = NethrColors.TextMuted
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun NethrLinkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NethrColorScheme,
        typography = NethrTypography,
        content = content
    )
}
