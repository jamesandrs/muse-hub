package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.database.AuthState
import org.junit.Assert.assertEquals
import org.junit.Test

class CookieAuthProbeTest {
    @Test fun detectsLoggedInFromHatchSess() {
        assertEquals(AuthState.LOGGED_IN, CookieAuthProbe.evaluateCookieHeader("foo=1; hatch_sess=tok_999; bar=2"))
    }
    @Test fun detectsLoggedOutOnMissingOrClearedSession() {
        assertEquals(AuthState.LOGGED_OUT, CookieAuthProbe.evaluateCookieHeader(null))
        assertEquals(AuthState.LOGGED_OUT, CookieAuthProbe.evaluateCookieHeader("hatch_sess=deleted"))
        assertEquals(AuthState.LOGGED_OUT, CookieAuthProbe.evaluateCookieHeader("hatch_sess=null"))
    }
    @Test fun returnsUnknownWhenOnlySecondaryCookiesExist() {
        assertEquals(AuthState.UNKNOWN, CookieAuthProbe.evaluateCookieHeader("hatch_gw=edge1"))
        assertEquals(AuthState.UNKNOWN, CookieAuthProbe.evaluateCookieHeader("hatch_native_auth_device=dev"))
    }
}
