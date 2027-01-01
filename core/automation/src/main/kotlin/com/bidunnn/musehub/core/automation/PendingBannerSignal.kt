package com.bidunnn.musehub.core.automation

enum class PendingBannerSignal(val wire: String) {
    BACKGROUND_SURFACE("background_surface"),
    NEEDS_REVIEW("needs_review"),
    NEEDS_APPROVAL("needs_approval"),
    WAITING_FOR_APPROVAL("waiting_for_approval"),
    PASSING_REVIEW_REQUEST("passing_review_request"),
    ;

    companion object {
        private val exact = mapOf(
            "background_surface" to BACKGROUND_SURFACE,
            "needs_review" to NEEDS_REVIEW,
            "needs approval" to NEEDS_APPROVAL,
            "needs_approval" to NEEDS_APPROVAL,
            "waiting_for_approval" to WAITING_FOR_APPROVAL,
            "waiting for approval" to WAITING_FOR_APPROVAL,
            "passing_review_request" to PASSING_REVIEW_REQUEST,
            "passing review request" to PASSING_REVIEW_REQUEST,
            "needs review" to NEEDS_REVIEW,
            "review needed" to NEEDS_REVIEW,
            "perlu ditinjau" to NEEDS_REVIEW,
        )

        fun parse(raw: String?): PendingBannerSignal? {
            val normalized = raw?.trim()?.lowercase()?.replace(Regex("\\s+"), " ") ?: return null
            if (normalized.isEmpty() || normalized.length > 80) return null
            return exact[normalized]
        }
    }
}

class PendingApprovalOpenerGate(
    private val blockMs: Long = DEFAULT_EMPTY_PANEL_BLOCK_MS,
) {
    private data class State(
        var activeSignal: PendingBannerSignal? = null,
        var blockedSignal: PendingBannerSignal? = null,
        var blockedUntilMs: Long = 0L,
    )

    private val states = mutableMapOf<String, State>()

    @Synchronized
    fun isAllowed(accountId: String, signal: PendingBannerSignal, nowMs: Long): Boolean {
        val state = states[accountId] ?: return true
        val blocked = state.blockedSignal ?: return true
        if (nowMs >= state.blockedUntilMs) {
            state.blockedSignal = null
            state.blockedUntilMs = 0L
            return true
        }
        if (blocked != signal) {
            state.blockedSignal = null
            state.blockedUntilMs = 0L
            return true
        }
        return false
    }

    @Synchronized
    fun markOpened(accountId: String, signal: PendingBannerSignal) {
        val state = states.getOrPut(accountId) { State() }
        state.activeSignal = signal
    }

    @Synchronized
    fun onPanelResult(accountId: String, signal: PendingBannerSignal, pendingCount: Int, nowMs: Long) {
        val state = states.getOrPut(accountId) { State() }
        state.activeSignal = signal
        if (pendingCount <= 0) {
            state.blockedSignal = signal
            state.blockedUntilMs = nowMs + blockMs
        } else if (state.blockedSignal == signal) {
            state.blockedSignal = null
            state.blockedUntilMs = 0L
        }
    }

    @Synchronized
    fun clear(accountId: String) {
        states.remove(accountId)
    }

    companion object {
        const val DEFAULT_EMPTY_PANEL_BLOCK_MS = 10 * 60 * 1_000L
    }
}
