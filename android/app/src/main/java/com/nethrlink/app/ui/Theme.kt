package com.nethrlink.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class ThemeMode(val prefValue: String, val label: String) {
    DARK("dark", "Dark"),
    LIGHT("light", "Light"),
    SYSTEM("system", "System");

    companion object {
        fun fromPref(value: String?): ThemeMode =
            entries.firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: DARK
    }
}

@Immutable
data class NethrPalette(
    val isDark: Boolean,
    val canvasBg: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val borderSubtle: Color,
    val borderActive: Color,
    val accentPrimary: Color,
    val accentHover: Color,
    val successEmerald: Color,
    val warningAmber: Color,
    val errorCrimson: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

val DarkNethrPalette = NethrPalette(
    isDark = true,
    canvasBg = Color(0xFF09090B),
    surface1 = Color(0xFF111114),
    surface2 = Color(0xFF18181C),
    surface3 = Color(0xFF222228),
    borderSubtle = Color(0xFF27272D),
    borderActive = Color(0xFF3F3F48),
    accentPrimary = Color(0xFF3B82F6),
    accentHover = Color(0xFF5293F8),
    successEmerald = Color(0xFF34D399),
    warningAmber = Color(0xFFEAB308),
    errorCrimson = Color(0xFFEF4444),
    textPrimary = Color(0xFFEDEDEF),
    textSecondary = Color(0xFF9A9AA4),
    textMuted = Color(0xFF63636E)
)

val LightNethrPalette = NethrPalette(
    isDark = false,
    canvasBg = Color(0xFFF5F5F8),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEFEFF3),
    surface3 = Color(0xFFE2E2E8),
    borderSubtle = Color(0xFFD2D2DA),
    borderActive = Color(0xFFA1A1AC),
    accentPrimary = Color(0xFF2563EB),
    accentHover = Color(0xFF3B82F6),
    successEmerald = Color(0xFF059669),
    warningAmber = Color(0xFFCA8A04),
    errorCrimson = Color(0xFFDC2626),
    textPrimary = Color(0xFF111114),
    textSecondary = Color(0xFF52525B),
    textMuted = Color(0xFF71717A)
)

val LocalNethrPalette = staticCompositionLocalOf { DarkNethrPalette }

/**
 * Shared Obsidian Desk / Daylight Desk design tokens aligned across Android (Material 3)
 * and Desktop (SDL2/ImGui).
 */
object NethrColors {
    val CanvasBg: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.canvasBg
    val Surface1: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.surface1
    val Surface2: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.surface2
    val Surface3: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.surface3
    val BorderSubtle: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.borderSubtle
    val BorderActive: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.borderActive

    val AccentPrimary: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.accentPrimary
    val AccentHover: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.accentHover
    val SuccessEmerald: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.successEmerald
    val WarningAmber: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.warningAmber
    val ErrorCrimson: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.errorCrimson

    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.textMuted
}

object NethrLinks {
    const val GITHUB_RELEASES_URL = "https://github.com/ajaycarlos/NethrLink/releases"
    const val GITHUB_RELEASES_DISPLAY = "github.com/ajaycarlos/NethrLink/releases"
    const val PRIVACY_POLICY_URL = "https://github.com/ajaycarlos/NethrLink/blob/master/PRIVACY.md"
    const val REPOSITORY_URL = "https://github.com/ajaycarlos/NethrLink"
    const val MAINTAINER_EMAIL = "ajaypulikkal940@gmail.com"
    const val APP_VERSION = "10.0.0"
    const val VERSION_CODE = 21
}

@Composable
fun isThemeDark(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

private fun nethrTypography(palette: NethrPalette) = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
        color = palette.textPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        color = palette.textPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = palette.textPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = palette.textSecondary
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = palette.textMuted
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
fun NethrLinkTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = isThemeDark(themeMode)
    val target = if (useDark) DarkNethrPalette else LightNethrPalette
    val animSpec = tween<Color>(durationMillis = 180)
    val canvasBg by animateColorAsState(target.canvasBg, animSpec, label = "canvasBg")
    val surface1 by animateColorAsState(target.surface1, animSpec, label = "surface1")
    val surface2 by animateColorAsState(target.surface2, animSpec, label = "surface2")
    val surface3 by animateColorAsState(target.surface3, animSpec, label = "surface3")
    val borderSubtle by animateColorAsState(target.borderSubtle, animSpec, label = "borderSubtle")
    val borderActive by animateColorAsState(target.borderActive, animSpec, label = "borderActive")
    val textPrimary by animateColorAsState(target.textPrimary, animSpec, label = "textPrimary")
    val textSecondary by animateColorAsState(target.textSecondary, animSpec, label = "textSecondary")
    val textMuted by animateColorAsState(target.textMuted, animSpec, label = "textMuted")

    val animatedPalette = target.copy(
        canvasBg = canvasBg,
        surface1 = surface1,
        surface2 = surface2,
        surface3 = surface3,
        borderSubtle = borderSubtle,
        borderActive = borderActive,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textMuted = textMuted
    )

    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = animatedPalette.accentPrimary,
            onPrimary = Color.White,
            primaryContainer = Color(0xFF182438),
            onPrimaryContainer = Color(0xFFD6E6FF),
            secondary = animatedPalette.surface3,
            onSecondary = animatedPalette.textPrimary,
            tertiary = animatedPalette.successEmerald,
            onTertiary = Color(0xFF072318),
            background = animatedPalette.canvasBg,
            onBackground = animatedPalette.textPrimary,
            surface = animatedPalette.surface1,
            onSurface = animatedPalette.textPrimary,
            surfaceVariant = animatedPalette.surface2,
            onSurfaceVariant = animatedPalette.textSecondary,
            outline = animatedPalette.borderSubtle,
            error = animatedPalette.errorCrimson,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = animatedPalette.accentPrimary,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFDBEAFE),
            onPrimaryContainer = Color(0xFF1E3A8A),
            secondary = animatedPalette.surface3,
            onSecondary = animatedPalette.textPrimary,
            tertiary = animatedPalette.successEmerald,
            onTertiary = Color.White,
            background = animatedPalette.canvasBg,
            onBackground = animatedPalette.textPrimary,
            surface = animatedPalette.surface1,
            onSurface = animatedPalette.textPrimary,
            surfaceVariant = animatedPalette.surface2,
            onSurfaceVariant = animatedPalette.textSecondary,
            outline = animatedPalette.borderSubtle,
            error = animatedPalette.errorCrimson,
            onError = Color.White
        )
    }

    CompositionLocalProvider(LocalNethrPalette provides animatedPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = nethrTypography(animatedPalette),
            content = content
        )
    }
}
