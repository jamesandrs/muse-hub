package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertEquals
import org.junit.Test

class WebViewThemeTest {
    @Test fun algorithmicDarkeningFollowsAppDarkMode() {
        assertEquals(true, WebViewTheme.algorithmicDarkeningAllowed(true))
        assertEquals(false, WebViewTheme.algorithmicDarkeningAllowed(false))
    }
}
