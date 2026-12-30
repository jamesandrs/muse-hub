package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.database.AuthState

data class PageSignals(
    val hasLoginPane: Boolean,
    val hasChatComposer: Boolean,
)

object AuthSignal {
    fun evaluate(cookie: AuthState, signals: PageSignals?): AuthState {
        if (signals != null) {
            if (signals.hasLoginPane) return AuthState.LOGGED_OUT
            if (signals.hasChatComposer) return AuthState.LOGGED_IN
        }
        return if (cookie == AuthState.LOGGED_IN) AuthState.LOGGED_IN else AuthState.UNKNOWN
    }
}
