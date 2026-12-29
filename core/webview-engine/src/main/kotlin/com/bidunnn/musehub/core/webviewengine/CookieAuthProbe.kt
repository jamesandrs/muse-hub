package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.database.AuthState

object CookieAuthProbe {
    private const val PRIMARY_AUTH_COOKIE = "hatch_sess"
    private val secondaryCookies = setOf("hatch_native_auth_device", "hatch_gw", "hatch_vml")

    fun evaluateCookieHeader(cookieHeader: String?): AuthState {
        if (cookieHeader.isNullOrBlank()) return AuthState.LOGGED_OUT
        val parsed = cookieHeader
            .split(";")
            .mapNotNull { part ->
                val eq = part.indexOf("=")
                if (eq <= 0) null else part.substring(0, eq).trim() to part.substring(eq + 1).trim()
            }
            .toMap()
        val primary = parsed[PRIMARY_AUTH_COOKIE]
        if (!primary.isNullOrBlank() && primary != "deleted" && primary != "null") {
            return AuthState.LOGGED_IN
        }
        return if (secondaryCookies.any { !parsed[it].isNullOrBlank() }) AuthState.UNKNOWN else AuthState.LOGGED_OUT
    }
}
