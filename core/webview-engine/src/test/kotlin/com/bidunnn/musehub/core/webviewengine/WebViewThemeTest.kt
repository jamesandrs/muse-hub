package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewThemeTest {
    @Test
    fun darkThemeMapsToDarkWebViewContextAndAllowsAlgorithmicDarkening() {
        assertFalse(WebViewTheme.isLightTheme(isDark = true))
        assertTrue(WebViewTheme.algorithmicDarkeningAllowed(isDark = true))
        assertNotEquals(WebViewTheme.contextThemeResId(isDark = true), WebViewTheme.contextThemeResId(isDark = false))
    }

    @Test
    fun lightThemeMapsToLightWebViewContextAndDisablesAlgorithmicDarkening() {
        assertTrue(WebViewTheme.isLightTheme(isDark = false))
        assertFalse(WebViewTheme.algorithmicDarkeningAllowed(isDark = false))
    }

    @Test
    fun contextThemeIdsDifferAndAreStable() {
        assertEquals(WebViewTheme.contextThemeResId(isDark = true), WebViewTheme.contextThemeResId(isDark = true))
        assertEquals(WebViewTheme.contextThemeResId(isDark = false), WebViewTheme.contextThemeResId(isDark = false))
        assertNotEquals(WebViewTheme.contextThemeResId(isDark = true), WebViewTheme.contextThemeResId(isDark = false))
    }
}
