package com.bidunnn.musehub.core.webviewengine

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WebDiagKind {
    CONSOLE_ERROR, HTTP_ERROR, NET_ERROR, SSL_ERROR, BLOCKED_EGRESS,
    WS_CLOSE, WS_ERROR, JS_ERROR, WEBRTC_STATE,
    ;
    companion object {
        fun fromWire(wire: String?): WebDiagKind? = when (wire) {
            "ws_error" -> WS_ERROR
            "ws_close" -> WS_CLOSE
            "js_error" -> JS_ERROR
            "webrtc_state" -> WEBRTC_STATE
            else -> null
        }
    }
}

data class WebDiagEvent(
    val kind: WebDiagKind,
    val atMs: Long,
    val host: String,
    val detail: String,
)

@Singleton
class WebDiagnosticsStore @Inject constructor() {
    private val _events = MutableStateFlow<Map<String, List<WebDiagEvent>>>(emptyMap())
    val events: StateFlow<Map<String, List<WebDiagEvent>>> = _events.asStateFlow()

    fun record(accountId: String, event: WebDiagEvent) {
        val list = (_events.value[accountId] ?: emptyList()).toMutableList()
        val duplicate = list.any {
            kotlin.math.abs(it.atMs - event.atMs) <= 2_000L &&
                it.kind == event.kind && it.host == event.host && it.detail == event.detail
        }
        if (duplicate) return
        list.add(event)
        while (list.size > 50) list.removeAt(0)
        _events.value = _events.value.toMutableMap().apply { put(accountId, list) }
    }

    fun clear(accountId: String) {
        _events.value = _events.value.toMutableMap().apply { remove(accountId) }
    }
}

object WebDiagRedactor {
    fun hostOf(url: String?): String {
        val raw = url?.trim() ?: return "unknown"
        if (raw.isBlank()) return "unknown"
        val schemeEnd = raw.indexOf("://")
        if (schemeEnd <= 0) return "unknown"
        val scheme = raw.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return "unknown"
        val rest = raw.substring(schemeEnd + 3)
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val afterUser = if (authority.contains('@')) authority.substringAfterLast('@') else authority
        val hostRaw = when {
            afterUser.startsWith("[") -> {
                val close = afterUser.indexOf(']')
                if (close < 0) return "unknown"
                afterUser.substring(1, close)
            }
            else -> afterUser.substringBefore(':')
        }
        val host = hostRaw.lowercase()
        if (host.isBlank()) return "unknown"
        return host
    }

    fun consoleCategory(message: String?): String {
        val m = message ?: return "Other"
        if (m.isBlank()) return "Other"
        val names = listOf(
            "TypeError", "ReferenceError", "SyntaxError", "RangeError", "NetworkError",
            "SecurityError", "NotAllowedError", "AbortError", "QuotaExceededError",
        )
        for (name in names) if (m.contains(name)) return name
        val lower = m.lowercase()
        if ("failed to fetch" in lower) return "NetworkError"
        if (m.contains("CSP")) return "CSP"
        if (m.contains("CORS")) return "CORS"
        if ("mixed content" in lower) return "MixedContent"
        if (m.contains("WebSocket")) return "WebSocket"
        if (m.contains("WebRTC")) return "WebRTC"
        return "Other"
    }

    fun netErrorDetail(code: Int, description: String?): String {
        val token = description ?: return "code $code"
        if (Regex("^net::ERR_[A-Z0-9_]+\$").matches(token)) return token
        return "code $code"
    }

    fun wsDetail(code: Int): String = "close $code"

    fun webRtcDetail(state: String?): String = when (state) {
        "new", "connecting", "connected", "disconnected", "failed", "closed" -> state
        else -> "unknown"
    }
}
