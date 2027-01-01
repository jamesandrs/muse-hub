package com.bidunnn.musehub.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

object MuseHubTheme {
    val colors: MuseHubColors
        @Composable
        @ReadOnlyComposable
        get() = LocalMuseHubColors.current
}

@Composable
fun MuseHubTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val palette = if (!themeMode.isDark(systemDark)) {
        LightMuseHubColors
    } else if (themeMode == ThemeMode.OLED) {
        OledMuseHubColors
    } else {
        DarkMuseHubColors
    }
    val m3Scheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.ctaContainer,
            onPrimary = palette.ctaOnContainer,
            secondary = palette.statusOk,
            background = palette.bgCanvas,
            onBackground = palette.textPrimary,
            surface = palette.bgSurface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.bgWell,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.borderStrong,
            outlineVariant = palette.borderSubtle,
            error = palette.statusDanger,
            errorContainer = palette.statusDangerContainer,
        )
    } else {
        lightColorScheme(
            primary = palette.ctaContainer,
            onPrimary = palette.ctaOnContainer,
            secondary = palette.statusOk,
            background = palette.bgCanvas,
            onBackground = palette.textPrimary,
            surface = palette.bgSurface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.bgWell,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.borderStrong,
            outlineVariant = palette.borderSubtle,
            error = palette.statusDanger,
            errorContainer = palette.statusDangerContainer,
        )
    }
    CompositionLocalProvider(LocalMuseHubColors provides palette) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = MuseHubM3Typography,
            content = content,
        )
    }
}
