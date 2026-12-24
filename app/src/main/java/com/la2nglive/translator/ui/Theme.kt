package com.la2nglive.translator.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.la2nglive.translator.model.AppThemeMode

data class La2ngPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val border: Color,
    val accent: Color,
    val accentAlt: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val onAccent: Color,
    val liveGreen: Color = Color(0xFF34D399)
)

val MidnightCyanPalette = La2ngPalette(
    bgTop = Color(0xFF102036),
    bgBottom = Color(0xFF070E1A),
    surface = Color(0xFF0F1C2E),
    surfaceHigh = Color(0xFF162840),
    border = Color(0xFF213754),
    accent = Color(0xFF5CE1F5),
    accentAlt = Color(0xFFF2D28B),
    textPrimary = Color(0xFFF1F5F9),
    textMuted = Color(0xFF8FA3BA),
    onAccent = Color(0xFF06131F)
)

val EspressoGoldPalette = La2ngPalette(
    bgTop = Color(0xFF1D140E),
    bgBottom = Color(0xFF0E0A08),
    surface = Color(0xFF1A130F),
    surfaceHigh = Color(0xFF261C16),
    border = Color(0xFF382A21),
    accent = Color(0xFFD4945A),
    accentAlt = Color(0xFFEBC08D),
    textPrimary = Color(0xFFF5EFEA),
    textMuted = Color(0xFFA6988D),
    onAccent = Color(0xFF140D08)
)

val CleanLightPalette = La2ngPalette(
    bgTop = Color(0xFFF1F5F9),
    bgBottom = Color(0xFFE2E8F0),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFF8FAFC),
    border = Color(0xFFCBD5E1),
    accent = Color(0xFF0284C7),
    accentAlt = Color(0xFFB45309),
    textPrimary = Color(0xFF0F172A),
    textMuted = Color(0xFF64748B),
    onAccent = Color(0xFFFFFFFF)
)

val LocalLa2ngPalette = staticCompositionLocalOf { MidnightCyanPalette }

@Composable
fun SuaraLiveTheme(
    themeMode: AppThemeMode = AppThemeMode.MIDNIGHT_CYAN,
    content: @Composable () -> Unit
) {
    val palette = when (themeMode) {
        AppThemeMode.MIDNIGHT_CYAN -> MidnightCyanPalette
        AppThemeMode.ESPRESSO_GOLD -> EspressoGoldPalette
        AppThemeMode.CLEAN_LIGHT -> CleanLightPalette
    }

    val colorScheme = if (themeMode == AppThemeMode.CLEAN_LIGHT) {
        lightColorScheme(
            primary = palette.accent,
            secondary = palette.accentAlt,
            background = palette.bgBottom,
            surface = palette.surface,
            surfaceVariant = palette.surfaceHigh,
            outline = palette.border,
            onPrimary = palette.onAccent,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textMuted
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            secondary = palette.accentAlt,
            background = palette.bgBottom,
            surface = palette.surface,
            surfaceVariant = palette.surfaceHigh,
            outline = palette.border,
            onPrimary = palette.onAccent,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textMuted
        )
    }

    CompositionLocalProvider(LocalLa2ngPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
