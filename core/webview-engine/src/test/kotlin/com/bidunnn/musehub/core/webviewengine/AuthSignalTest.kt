package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.database.AuthState
import org.junit.Assert.assertEquals
import org.junit.Test

class AuthSignalTest {
    @Test fun chatComposerWinsOverMissingCookie() {
        assertEquals(
            AuthState.LOGGED_IN,
            AuthSignal.evaluate(AuthState.LOGGED_OUT, PageSignals(hasLoginPane = false, hasChatComposer = true)),
        )
    }

    @Test fun loginPaneWinsOverChatComposer() {
        assertEquals(
            AuthState.LOGGED_OUT,
            AuthSignal.evaluate(AuthState.LOGGED_OUT, PageSignals(hasLoginPane = true, hasChatComposer = false)),
        )
    }

    @Test fun loginPaneWinsOverValidCookie() {
        assertEquals(
            AuthState.LOGGED_OUT,
            AuthSignal.evaluate(AuthState.LOGGED_IN, PageSignals(hasLoginPane = true, hasChatComposer = true)),
        )
    }

    @Test fun unknownCookieWithoutSignalsStaysUnknown() {
        assertEquals(AuthState.UNKNOWN, AuthSignal.evaluate(AuthState.UNKNOWN, null))
    }

    @Test fun validCookieWithoutSignalsStaysLoggedIn() {
        assertEquals(AuthState.LOGGED_IN, AuthSignal.evaluate(AuthState.LOGGED_IN, null))
    }
}
