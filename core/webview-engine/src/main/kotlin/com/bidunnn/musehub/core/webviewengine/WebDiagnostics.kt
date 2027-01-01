package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.common.quota.QuotaSchemaKeys
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class WebDiagKind {
    CONSOLE_ERROR, HTTP_ERROR, NET_ERROR, SSL_ERROR, BLOCKED_EGRESS,
    WS_CLOSE, WS_ERROR, JS_ERROR, WEBRTC_STATE,
    RENDER_PROCESS_GONE, FETCH_ERROR, UNHANDLED_REJECTION, PERMISSION_DENIED, QUOTA_PROBE, AUTO_OPEN,
    ;
    companion object {
        fun fromWire(wire: String?): WebDiagKind? = when (wire) {
            "ws_error" -> WS_ERROR
            "ws_close" -> WS_CLOSE
            "js_error" -> JS_ERROR
            "unhandledrejection" -> UNHANDLED_REJECTION
            "webrtc_state" -> WEBRTC_STATE
            "fetch_error" -> FETCH_ERROR
            "console_error" -> CONSOLE_ERROR
            "render_process_gone" -> RENDER_PROCESS_GONE
            "permission_denied" -> PERMISSION_DENIED
            "quota_probe" -> QUOTA_PROBE
            "auto_open" -> AUTO_OPEN
            else -> null
        }
    }
}

data class WebDiagEvent(
    val kind: WebDiagKind,
    val atMs: Long,
    val host: String,
    val detail: String,
    val callbackSource: String = "",
    val isForMainFrame: Boolean? = null,
    val httpMethod: String? = null,
    val resourceType: String? = null,
    val errorCode: Int? = null,
    val errorSymbol: String? = null,
    val redactedUrl: String? = null,
    val consoleLevel: String? = null,
    val sourcePath: String? = null,
    val lineNumber: Int? = null,
)

data class QuotaProbeDiagnostic(
    val accountId: String,
    val sourceType: String,
    val status: String,
    val stage: String,
    val matchedFields: List<String> = emptyList(),
    val unmatchedFields: List<String> = emptyList(),
    val unmatchedKeys: List<String> = emptyList(),
    val httpStatus: Int? = null,
    val lastReadAtMs: Long,
)

fun QuotaProbeDiagnostic.toDetail(): String {
    val base = "source=$sourceType status=$status stage=$stage" +
        " http=${httpStatus ?: "-"}" +
        " matched=${matchedFields.joinToString(",")}" +
        " unmatched=${unmatchedFields.joinToString(",")}" +
        " lastRead=$lastReadAtMs"
    val keys = QuotaSchemaKeys.sanitize(unmatchedKeys)
    return if (keys.isEmpty()) base else "$base unmatchedKeys=${keys.joinToString(",")}"
}

data class WebDiagEnvSnapshot(
    val webViewPackage: String = "unknown",
    val webViewVersion: String = "unknown",
    val uaSummary: String = "",
    val processSlot: String = "shared",
    val transportKind: String = "direct",
    val verifiedLoc: String? = null,
    val rttMs: Int? = null,
    val failClosedBlocked: Boolean = false,
    val thirdPartyCookies: Boolean = true,
    val domStorageEnabled: Boolean = true,
    val serviceWorkerState: String = "unknown",
    val webRtcShieldMode: String = "relay_only",
    val spoofPresetId: String = "",
    val activeBlockRule: String? = null,
)

@Singleton
class WebDiagnosticsStore @Inject constructor() {
    companion object {
        const val PROXY_OVERRIDE_KEY = "__proxy__"
    }

    private val _events = MutableStateFlow<Map<String, List<WebDiagEvent>>>(emptyMap())
    val events: StateFlow<Map<String, List<WebDiagEvent>>> = _events.asStateFlow()

    fun record(accountId: String, event: WebDiagEvent) {
        val list = (_events.value[accountId] ?: emptyList()).toMutableList()
        val duplicate = list.any {
            kotlin.math.abs(it.atMs - event.atMs) <= 2_000L &&
                it.kind == event.kind && it.host == event.host && it.detail == event.detail &&
                it.callbackSource == event.callbackSource && it.redactedUrl == event.redactedUrl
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

object WebDiagEvents {
    fun forAccount(accountId: String, all: Map<String, List<WebDiagEvent>>): List<WebDiagEvent> =
        (all[WebDiagnosticsStore.PROXY_OVERRIDE_KEY].orEmpty() + all[accountId].orEmpty())
            .sortedBy { it.atMs }
            .takeLast(50)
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

    fun redactedUrlOf(raw: String?): String {
        val text = raw?.trim() ?: return "unknown"
        if (text.isBlank()) return "unknown"
        val schemeEnd = text.indexOf("://")
        if (schemeEnd <= 0) return "unknown"
        val scheme = text.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return "unknown"
        val rest = text.substring(schemeEnd + 3)
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val afterUser = if (authority.contains('@')) authority.substringAfterLast('@') else authority
        val hostRaw = when {
            afterUser.startsWith("[") -> {
                val close = afterUser.indexOf(']')
                if (close < 0) return "unknown"
                afterUser.substring(1, close)
            }
            else -> afterUser.substringBefore(':')
        }.lowercase()
        if (hostRaw.isBlank()) return "unknown"
        val hostPart = if (hostRaw.contains(':')) "[$hostRaw]" else hostRaw
        val afterAuthority = rest.substring(authority.length)
        val pathRaw = afterAuthority.substringBefore('?').substringBefore('#')
        val path = when {
            pathRaw.startsWith("/") -> pathRaw
            pathRaw.isEmpty() -> "/"
            else -> "/"
        }
        return "$scheme://$hostPart$path"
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

    fun androidErrorSymbol(code: Int): String = when (code) {
        -1 -> "ERROR_UNKNOWN"
        -2 -> "ERROR_HOST_LOOKUP"
        -3 -> "ERROR_UNSUPPORTED_AUTH_SCHEME"
        -4 -> "ERROR_AUTHENTICATION"
        -5 -> "ERROR_PROXY_AUTHENTICATION"
        -6 -> "ERROR_CONNECT"
        -7 -> "ERROR_IO"
        -8 -> "ERROR_TIMEOUT"
        -9 -> "ERROR_REDIRECT_LOOP"
        -10 -> "ERROR_UNSUPPORTED_SCHEME"
        -11 -> "ERROR_FAILED_SSL_HANDSHAKE"
        -12 -> "ERROR_BAD_URL"
        -13 -> "ERROR_FILE"
        -14 -> "ERROR_FILE_NOT_FOUND"
        -15 -> "ERROR_TOO_MANY_REQUESTS"
        -16 -> "ERROR_UNSAFE_RESOURCE"
        else -> "ERROR_CODE_$code"
    }

    fun sslErrorSymbol(primaryError: Int): String = when (primaryError) {
        0 -> "SSL_NOTYETVALID"
        1 -> "SSL_EXPIRED"
        2 -> "SSL_IDMISMATCH"
        3 -> "SSL_UNTRUSTED"
        4 -> "SSL_DATE_INVALID"
        5 -> "SSL_INVALID"
        else -> "SSL_UNKNOWN"
    }

    fun wsDetail(code: Int, wasClean: Boolean? = null): String =
        if (wasClean == null) "close $code" else "close $code ${if (wasClean) "clean" else "abnormal"}"

    fun webRtcDetail(state: String?): String = when (state) {
        "new", "connecting", "connected", "disconnected", "failed", "closed" -> state
        else -> "unknown"
    }
}

object WebDiagReportFormatter {
    private val json = Json { prettyPrint = true }

    fun format(events: List<WebDiagEvent>, env: WebDiagEnvSnapshot): String {
        val root: JsonObject = buildJsonObject {
            put("env", buildJsonObject {
                put("webViewPackage", env.webViewPackage)
                put("webViewVersion", env.webViewVersion)
                put("uaSummary", env.uaSummary)
                put("processSlot", env.processSlot)
                put("transportKind", env.transportKind)
                env.verifiedLoc?.let { put("verifiedLoc", it) }
                env.rttMs?.let { put("rttMs", it) }
                put("failClosedBlocked", env.failClosedBlocked)
                put("thirdPartyCookies", env.thirdPartyCookies)
                put("domStorageEnabled", env.domStorageEnabled)
                put("serviceWorkerState", env.serviceWorkerState)
                put("webRtcShieldMode", env.webRtcShieldMode)
                put("spoofPresetId", env.spoofPresetId)
                env.activeBlockRule?.let { put("activeBlockRule", it) }
            })
            put("events", buildJsonArray {
                events.forEach { e ->
                    add(buildJsonObject {
                        put("kind", e.kind.name)
                        put("atMs", e.atMs)
                        put("host", e.host)
                        put("detail", e.detail)
                        if (e.callbackSource.isNotBlank()) put("callbackSource", e.callbackSource)
                        e.isForMainFrame?.let { put("isForMainFrame", it) }
                        e.httpMethod?.let { put("httpMethod", it) }
                        e.resourceType?.let { put("resourceType", it) }
                        e.errorCode?.let { put("errorCode", it) }
                        e.errorSymbol?.let { put("errorSymbol", it) }
                        e.redactedUrl?.let { put("redactedUrl", it) }
                        e.consoleLevel?.let { put("consoleLevel", it) }
                        e.sourcePath?.let { put("sourcePath", it) }
                        e.lineNumber?.let { put("lineNumber", it) }
                    })
                }
            })
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }
}
