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
 * Shared NethrLink design tokens aligned across Android (Material 3) and Desktop (SDL2/ImGui).
 */
object NethrColors {
    val CanvasBg = Color(0xFF0D0E13)
    val Surface1 = Color(0xFF151720)
    val Surface2 = Color(0xFF1C1F2B)
    val Surface3 = Color(0xFF252938)
    val BorderSubtle = Color(0xFF2A2F42)

    val AccentViolet = Color(0xFF7C4DFF)
    val AccentVioletHover = Color(0xFF946BFF)
    val AccentMagenta = Color(0xFFC06BFF)
    val SuccessEmerald = Color(0xFF2EE6A6)
    val WarningAmber = Color(0xFFF5B742)
    val ErrorCrimson = Color(0xFFF45B69)

    val TextPrimary = Color(0xFFF1F3F9)
    val TextSecondary = Color(0xFFA0A6BA)
    val TextMuted = Color(0xFF6E748B)
}

object NethrLinks {
    const val GITHUB_RELEASES_URL = "https://github.com/ajaycarlos/NethrLink/releases"
    const val GITHUB_RELEASES_DISPLAY = "github.com/ajaycarlos/NethrLink/releases"
}

private val NethrColorScheme = darkColorScheme(
    primary = NethrColors.AccentViolet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF261D45),
    onPrimaryContainer = Color(0xFFE3D7FF),
    secondary = NethrColors.AccentMagenta,
    onSecondary = Color(0xFF1A0B2E),
    tertiary = NethrColors.SuccessEmerald,
    onTertiary = Color(0xFF062118),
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
