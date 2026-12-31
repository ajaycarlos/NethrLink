package com.nethrlink.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nethrlink.app.R

val PlusJakartaFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold)
)

/**
 * Unified 4dp / 8dp spacing & shape rhythm aligned with Material 3 and Desktop Fluent 2 tokens.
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
    val portalDeep: Color,
    val portalGlow: Color,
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
    canvasBg = Color(0xFF09090C),
    surface1 = Color(0xFF111117),
    surface2 = Color(0xFF191921),
    surface3 = Color(0xFF252233),
    borderSubtle = Color(0xFF2A2737),
    borderActive = Color(0xFF7E39CE),
    accentPrimary = Color(0xFFC084FC),
    accentBtn = Color(0xFF7E22CE),
    accentHover = Color(0xFF9333EA),
    portalDeep = Color(0xFF24084D),
    portalGlow = Color(0xFFA855F7),
    successEmerald = Color(0xFF34D399),
    successBtn = Color(0xFF047857),
    warningAmber = Color(0xFFFBBF24),
    errorCrimson = Color(0xFFF87171),
    dangerBtn = Color(0xFFB91C1C),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFE4E4E7),
    textMuted = Color(0xFFA1A1AA)
)

val LocalNethrPalette = staticCompositionLocalOf { DarkNethrPalette }

/**
 * Shared Obsidian & Nether Portal dark design tokens aligned across Android (Material 3)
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
    val PortalDeep: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.portalDeep
    val PortalGlow: Color @Composable @ReadOnlyComposable get() = LocalNethrPalette.current.portalGlow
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
    const val APP_VERSION = "11.9.1"
    const val VERSION_CODE = 26
}

object NethrTypography {
    val mono = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 18.sp
    )
    val monoBold = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp
    )
    val statusBadge = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.6.sp
    )
    val portalHeadline = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.2).sp,
        color = Color.White,
        shadow = Shadow(
            color = Color(0xEB05020A),
            offset = Offset(0f, 3f),
            blurRadius = 6f
        )
    )
    val portalOverline = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.8.sp,
        color = Color(0xFFE4E4E7),
        shadow = Shadow(
            color = Color(0xEB05020A),
            offset = Offset(0f, 2f),
            blurRadius = 4f
        )
    )
}

private fun nethrTypography(palette: NethrPalette) = Typography(
    headlineSmall = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
        color = palette.textPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        color = palette.textPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        color = palette.textPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.5.sp,
        lineHeight = 22.sp,
        color = palette.textSecondary
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp,
        lineHeight = 21.sp,
        color = palette.textSecondary
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = palette.textMuted
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.5.sp,
        lineHeight = 17.sp
    )
)

@Composable
fun NethrLinkTheme(
    content: @Composable () -> Unit
) {
    val palette = DarkNethrPalette
    val colorScheme = darkColorScheme(
        primary = palette.accentBtn,
        onPrimary = Color.White,
        primaryContainer = palette.portalDeep,
        onPrimaryContainer = Color(0xFFF3E8FF),
        secondary = palette.surface3,
        onSecondary = palette.textPrimary,
        tertiary = palette.successEmerald,
        onTertiary = Color(0xFF072318),
        background = palette.canvasBg,
        onBackground = palette.textPrimary,
        surface = palette.surface1,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surface2,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.borderSubtle,
        error = palette.errorCrimson,
        onError = Color.White
    )

    CompositionLocalProvider(LocalNethrPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = nethrTypography(palette),
            content = content
        )
    }
}
