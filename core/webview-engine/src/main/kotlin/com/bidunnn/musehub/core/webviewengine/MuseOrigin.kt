package com.bidunnn.musehub.core.webviewengine

object MuseOrigin {
    fun isMuseUrl(raw: String): Boolean {
        val host = WebDiagRedactor.hostOf(raw)
        if (host == "unknown") return false
        return host == "muse.ai" || host.endsWith(".muse.ai")
    }
}
