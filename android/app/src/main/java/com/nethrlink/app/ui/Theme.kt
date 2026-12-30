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
import androidx.compose.ui.unit.dp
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

/**
 * Unified 4dp / 8dp spacing & shape rhythm aligned with Material 3 and Desktop Fluent 2 tokens.
 * Ant Design web 24-column CSS grids are intentionally omitted for native Compose adaptive layout.
 */
object NethrSpace {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp

    val radiusSm = 8.dp
    val radiusMd = 12.dp
    val radiusLg = 16.dp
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
    val accentBtn: Color,
    val accentHover: Color,
    val successEmerald: Color,
    val successBtn: Color,
    val warningAmber: Color,
    val errorCrimson: Color,
    val dangerBtn: Color,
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
    accentPrimary = Color(0xFF60A5FA),
    accentBtn = Color(0xFF2563EB),
    accentHover = Color(0xFF3B82F6),
    successEmerald = Color(0xFF34D399),
    successBtn = Color(0xFF047857),
    warningAmber = Color(0xFFFBBF24),
    errorCrimson = Color(0xFFF87171),
    dangerBtn = Color(0xFFB91C1C),
    textPrimary = Color(0xFFF4F4F6),
    textSecondary = Color(0xFFA1A1AA),
    textMuted = Color(0xFF858594)
)

val LightNethrPalette = NethrPalette(
    isDark = false,
    canvasBg = Color(0xFFF4F5F7),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFECEEF2),
    surface3 = Color(0xFFE1E4EA),
    borderSubtle = Color(0xFFD0D4DC),
    borderActive = Color(0xFF9CA3B0),
    accentPrimary = Color(0xFF2563EB),
    accentBtn = Color(0xFF2563EB),
    accentHover = Color(0xFF1D4ED8),
    successEmerald = Color(0xFF047857),
    successBtn = Color(0xFF047857),
    warningAmber = Color(0xFFB45309),
    errorCrimson = Color(0xFFDC2626),
    dangerBtn = Color(0xFFDC2626),
    textPrimary = Color(0xFF111318),
    textSecondary = Color(0xFF4A4F5A),
    textMuted = Color(0xFF646975)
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
    val AccentBtn: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.accentBtn
    val AccentHover: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.accentHover
    val SuccessEmerald: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.successEmerald
    val SuccessBtn: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.successBtn
    val WarningAmber: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.warningAmber
    val ErrorCrimson: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.errorCrimson
    val DangerBtn: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.dangerBtn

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

object NethrTypography {
    val mono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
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
        fontSize = 20.sp,
        lineHeight = 26.sp,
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
        fontFamily = FontFamily.SansSerif,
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
            primary = animatedPalette.accentBtn,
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
            primary = animatedPalette.accentBtn,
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
