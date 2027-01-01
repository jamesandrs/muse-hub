package com.bidunnn.musehub.core.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {
    @Test
    fun systemFollowsOsDarkness() {
        assertTrue(ThemeMode.SYSTEM.isDark(systemDark = true))
        assertFalse(ThemeMode.SYSTEM.isDark(systemDark = false))
    }

    @Test
    fun explicitDarkAndOledAreDarkRegardlessOfOs() {
        assertTrue(ThemeMode.DARK.isDark(systemDark = false))
        assertTrue(ThemeMode.OLED.isDark(systemDark = false))
        assertFalse(ThemeMode.LIGHT.isDark(systemDark = true))
    }

    @Test
    fun appearanceLabelMatchesSelectedMode() {
        assertEquals("System default", ThemeMode.SYSTEM.appearanceLabel())
        assertEquals("Light", ThemeMode.LIGHT.appearanceLabel())
        assertEquals("Dark", ThemeMode.DARK.appearanceLabel())
        assertEquals("OLED", ThemeMode.OLED.appearanceLabel())
    }
}
