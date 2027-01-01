package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.database.AuthState

object PageProbePolicy {
    const val MAX_ATTEMPTS = 4
    const val RETRY_DELAY_MS = 1_500L

    fun shouldRetry(
        attempt: Int,
        auth: AuthState,
        avatarCaptured: Boolean,
        shouldProbeAvatar: Boolean = true,
    ): Boolean =
        attempt < MAX_ATTEMPTS && (auth == AuthState.UNKNOWN || (shouldProbeAvatar && !avatarCaptured))
}
