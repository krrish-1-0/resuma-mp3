package com.resuma.mp3player.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * WCAG AA Audio Dark Theme — Material 3 Tonal Dark Color Token System
 */
object ResumaColors {
    val Surface = Color(0xFF110E14)
    val Low = Color(0xFF18141D)
    val Container = Color(0xFF211B28)
    val High = Color(0xFF2B2434)
    val Primary = Color(0xFFD8B4FE)
    val OnPrimary = Color(0xFF1F0D33)
    val TextHigh = Color(0xFFEFEAF4)
    val TextMuted = Color(0xFFA399AD)
    val Outline = Color(0xFF352C40)
    val WaveformInactive = Color(0xFF473D54)
}

private val TonalDarkPalette = darkColorScheme(
    primary = ResumaColors.Primary,
    onPrimary = ResumaColors.OnPrimary,
    primaryContainer = ResumaColors.High,
    onPrimaryContainer = ResumaColors.Primary,
    secondary = Color(0xFFC4A1F7),
    onSecondary = ResumaColors.OnPrimary,
    secondaryContainer = ResumaColors.Container,
    onSecondaryContainer = ResumaColors.TextHigh,
    tertiary = Color(0xFFE9D5FF),
    onTertiary = ResumaColors.OnPrimary,
    background = ResumaColors.Surface,
    onBackground = ResumaColors.TextHigh,
    surface = ResumaColors.Surface,
    onSurface = ResumaColors.TextHigh,
    surfaceVariant = ResumaColors.High,
    onSurfaceVariant = ResumaColors.TextMuted,
    surfaceContainerLowest = ResumaColors.Surface,
    surfaceContainerLow = ResumaColors.Low,
    surfaceContainer = ResumaColors.Container,
    surfaceContainerHigh = ResumaColors.High,
    surfaceContainerHighest = Color(0xFF352D40),
    outline = ResumaColors.Outline,
    outlineVariant = ResumaColors.High
)

private val TonalLightPalette = lightColorScheme(
    primary = Color(0xFF6B3FA0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF2E6FF),
    onPrimaryContainer = Color(0xFF250B47),
    secondary = Color(0xFF7B57A8),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEFE5FA),
    onSecondaryContainer = Color(0xFF26143D),
    background = Color(0xFFFAF8FC),
    onBackground = Color(0xFF1A1520),
    surface = Color(0xFFFAF8FC),
    onSurface = Color(0xFF1A1520),
    surfaceVariant = Color(0xFFEDE7F3),
    onSurfaceVariant = Color(0xFF5D5368),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F1F9),
    surfaceContainer = Color(0xFFEEE8F5),
    surfaceContainerHigh = Color(0xFFE6DDF0),
    outline = Color(0xFFD4C9E0),
    outlineVariant = Color(0xFFE6DDF0)
)

@Composable
fun ResumaTheme(
    themeMode: String = "DARK",
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    }

    val colorScheme = if (darkTheme) TonalDarkPalette else TonalLightPalette

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.Transparent.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.Transparent.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
