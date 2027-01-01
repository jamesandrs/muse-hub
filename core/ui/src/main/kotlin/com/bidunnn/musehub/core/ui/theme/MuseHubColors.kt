package com.bidunnn.musehub.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeMode { SYSTEM, LIGHT, DARK, OLED }

fun ThemeMode.isDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.OLED -> true
}

fun ThemeMode.appearanceLabel(): String = when (this) {
    ThemeMode.SYSTEM -> "System default"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
    ThemeMode.OLED -> "OLED"
}

@Immutable
data class MuseHubColors(
    val isDark: Boolean,
    val bgCanvas: Color,
    val bgSurface: Color,
    val bgWell: Color,
    val borderSubtle: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val ctaContainer: Color,
    val ctaOnContainer: Color,
    val navIndicator: Color,
    val statusOk: Color,
    val statusOkContainer: Color,
    val statusReview: Color,
    val statusReviewContainer: Color,
    val statusReviewBorder: Color,
    val statusDanger: Color,
    val statusDangerContainer: Color,
    val statusStreamAlt: Color,
)

val LightMuseHubColors = MuseHubColors(
    isDark = false,
    bgCanvas = Color(0xFFF2F3F5),
    bgSurface = Color(0xFFFFFFFF),
    bgWell = Color(0xFFF5F6F8),
    borderSubtle = Color(0xFFE4E6EB),
    borderStrong = Color(0xFFCFD3DC),
    textPrimary = Color(0xFF14161A),
    textSecondary = Color(0xFF525763),
    textTertiary = Color(0xFF636976),
    ctaContainer = Color(0xFF14161A),
    ctaOnContainer = Color(0xFFFFFFFF),
    navIndicator = Color(0xFFE6E9EE),
    statusOk = Color(0xFF147A53),
    statusOkContainer = Color(0xFFE6F4EE),
    statusReview = Color(0xFF9E5900),
    statusReviewContainer = Color(0xFFFEF4E2),
    statusReviewBorder = Color(0xFFF2D29B),
    statusDanger = Color(0xFFB82824),
    statusDangerContainer = Color(0xFFFDECEB),
    statusStreamAlt = Color(0xFF2563EB),
)

val DarkMuseHubColors = MuseHubColors(
    isDark = true,
    bgCanvas = Color(0xFF111214),
    bgSurface = Color(0xFF1A1C20),
    bgWell = Color(0xFF23262C),
    borderSubtle = Color(0xFF282B32),
    borderStrong = Color(0xFF393D47),
    textPrimary = Color(0xFFF1F2F5),
    textSecondary = Color(0xFFA5AAB5),
    textTertiary = Color(0xFF838996),
    ctaContainer = Color(0xFFF1F2F5),
    ctaOnContainer = Color(0xFF111214),
    navIndicator = Color(0xFF2A2D35),
    statusOk = Color(0xFF45BC8A),
    statusOkContainer = Color(0xFF162922),
    statusReview = Color(0xFFF0AA43),
    statusReviewContainer = Color(0xFF292114),
    statusReviewBorder = Color(0xFF52401E),
    statusDanger = Color(0xFFEE6B67),
    statusDangerContainer = Color(0xFF2B1817),
    statusStreamAlt = Color(0xFF6DA7FF),
)

val OledMuseHubColors = DarkMuseHubColors.copy(
    bgCanvas = Color(0xFF000000),
    bgSurface = Color(0xFF0D0E10),
    bgWell = Color(0xFF16181C),
    borderSubtle = Color(0xFF1F2228),
    borderStrong = Color(0xFF2E323B),
    ctaContainer = Color(0xFFFFFFFF),
    ctaOnContainer = Color(0xFF000000),
    navIndicator = Color(0xFF23262C),
    statusOkContainer = Color(0xFF12231C),
    statusReviewContainer = Color(0xFF231C10),
    statusReviewBorder = Color(0xFF4A3A1B),
    statusDangerContainer = Color(0xFF241413),
)

val LocalMuseHubColors = staticCompositionLocalOf { LightMuseHubColors }
