package com.bidunnn.musehub.core.webviewengine

object WebViewTheme {
    fun algorithmicDarkeningAllowed(isDark: Boolean): Boolean = isDark

    fun isLightTheme(isDark: Boolean): Boolean = !isDark

    fun contextThemeResId(isDark: Boolean): Int =
        if (isDark) {
            android.R.style.Theme_Material_NoActionBar
        } else {
            android.R.style.Theme_Material_Light_NoActionBar
        }
}
