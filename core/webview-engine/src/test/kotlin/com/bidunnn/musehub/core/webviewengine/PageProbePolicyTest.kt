package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.database.AuthState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageProbePolicyTest {
    @Test fun retriesWhileAuthUnknownOrAvatarMissingAndStopsAtCap() {
        assertTrue(PageProbePolicy.shouldRetry(0, AuthState.UNKNOWN, avatarCaptured = true))
        assertTrue(PageProbePolicy.shouldRetry(0, AuthState.LOGGED_IN, avatarCaptured = false))
        assertFalse(PageProbePolicy.shouldRetry(0, AuthState.LOGGED_IN, avatarCaptured = true))
        assertFalse(PageProbePolicy.shouldRetry(PageProbePolicy.MAX_ATTEMPTS, AuthState.UNKNOWN, avatarCaptured = false))
    }

    @Test fun stopsRetryingForAvatarWhenPolicySaysSkip() {
        assertFalse(PageProbePolicy.shouldRetry(0, AuthState.LOGGED_IN, avatarCaptured = false, shouldProbeAvatar = false))
        assertFalse(PageProbePolicy.shouldRetry(0, AuthState.LOGGED_OUT, avatarCaptured = false, shouldProbeAvatar = false))
        assertTrue(PageProbePolicy.shouldRetry(0, AuthState.UNKNOWN, avatarCaptured = false, shouldProbeAvatar = false))
    }
}
