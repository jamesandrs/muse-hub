package com.bidunnn.musehub.core.webviewengine

import java.net.URI

enum class LinkTarget { INTERNAL, GOOGLE_SSO, EXTERNAL }

object PopupPolicy {
    private val internalRootDomains = setOf(
        "muse.ai",
        "meta.com",
        "meta.ai",
        "facebook.com",
        "fb.com",
        "fb.me",
        "instagram.com",
        "fbsbx.com",
        "fbcdn.net",
        "cdninstagram.com",
    )

    fun classify(rawUrl: String): LinkTarget {
        val host = runCatching { URI(rawUrl).host?.lowercase() }.getOrNull() ?: return LinkTarget.EXTERNAL
        return when {
            internalRootDomains.any { root -> host == root || host.endsWith(".$root") } -> LinkTarget.INTERNAL
            host == "accounts.google.com" -> LinkTarget.GOOGLE_SSO
            else -> LinkTarget.EXTERNAL
        }
    }
}

object GoogleSsoDetector {
    fun isDisallowedUserAgentError(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return text.lowercase().contains("disallowed_useragent")
    }
}
