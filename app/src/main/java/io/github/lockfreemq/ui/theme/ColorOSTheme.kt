package io.github.lockfreemq.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class ColorOSPalette(
    val background: Color,
    val card: Color,
    val cardBorder: Color,
    val secondarySurface: Color,
    val primary: Color,
    val primarySoft: Color,
    val success: Color,
    val successSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val divider: Color,
    val navBarSurface: Color,
)

private val LightColorOSPalette = ColorOSPalette(
    background = Color(0xFFF5F6F8),
    card = Color(0xFFFFFFFF),
    cardBorder = Color(0x0D000000),
    secondarySurface = Color(0xFFEDF0F5),
    primary = Color(0xFF0066FF),
    primarySoft = Color(0x1A0066FF),
    success = Color(0xFF00B578),
    successSoft = Color(0x1A00B578),
    warning = Color(0xFFFA8C16),
    warningSoft = Color(0x1AFA8C16),
    danger = Color(0xFFFF4D4F),
    textPrimary = Color(0xFF11141A),
    textSecondary = Color(0xFF5C6270),
    textTertiary = Color(0xFF8C93A3),
    divider = Color(0xFFECEEF2),
    navBarSurface = Color(0xF5FFFFFF),
)

private val DarkColorOSPalette = ColorOSPalette(
    background = Color(0xFF000000),
    card = Color(0xFF16171C),
    cardBorder = Color(0x14FFFFFF),
    secondarySurface = Color(0xFF23252E),
    primary = Color(0xFF3B82F6),
    primarySoft = Color(0x263B82F6),
    success = Color(0xFF10B981),
    successSoft = Color(0x2610B981),
    warning = Color(0xFFF59E0B),
    warningSoft = Color(0x26F59E0B),
    danger = Color(0xFFEF4444),
    textPrimary = Color(0xFFF4F6FA),
    textSecondary = Color(0xFFA0A7B5),
    textTertiary = Color(0xFF6B7280),
    divider = Color(0xFF262832),
    navBarSurface = Color(0xF21B1D24),
)

val LocalColorOSPalette = staticCompositionLocalOf { LightColorOSPalette }

object ColorOSTheme {
    val palette: ColorOSPalette
        @Composable get() = LocalColorOSPalette.current
}

@Composable
fun LockFreeMQTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkColorOSPalette else LightColorOSPalette
    val materialScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.primary,
            background = palette.background,
            surface = palette.card,
            onPrimary = Color.White,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            background = palette.background,
            surface = palette.card,
            onPrimary = Color.White,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
        )
    }

    CompositionLocalProvider(LocalColorOSPalette provides palette) {
        MaterialTheme(
            colorScheme = materialScheme,
            content = content,
        )
    }
}
