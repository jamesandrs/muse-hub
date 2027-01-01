package com.bidunnn.musehub.core.automation

data class AutoOpenClickDiagnostic(
    val controlTag: String,
    val role: String,
    val matchedRule: String,
    val pendingSignal: String,
    val insideDrawerOrNav: Boolean,
    val cooldownState: String,
) {
    fun toDetail(): String =
        "controlTag=${sanitize(controlTag)}" +
            " role=${sanitize(role)}" +
            " matchedRule=${sanitize(matchedRule)}" +
            " pendingSignal=${sanitizePendingSignal(pendingSignal)}" +
            " insideDrawerOrNav=$insideDrawerOrNav" +
            " cooldownState=${sanitize(cooldownState)}"

    private fun sanitize(raw: String): String {
        val cleaned = raw.trim().lowercase()
        return if (cleaned in SAFE_TOKENS) cleaned else "none"
    }

    private fun sanitizePendingSignal(raw: String): String {
        val signal = PendingBannerSignal.parse(raw) ?: return "none"
        return signal.wire
    }

    companion object {
        private val SAFE_TOKENS = setOf(
            "button", "div", "span", "a", "li", "summary", "input",
            "tab", "menuitem", "link",
            "background_surface_button", "pending_banner_control",
            "approvals_tab_pending_signal", "avatar_pending_signal",
            "allowed", "blocked", "cooldown", "none",
        )
    }
}
