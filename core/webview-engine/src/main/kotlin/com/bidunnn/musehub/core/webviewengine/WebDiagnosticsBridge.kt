package com.bidunnn.musehub.core.webviewengine

import android.webkit.WebView
import androidx.annotation.UiThread
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

object WebDiagnosticsBridge {
    private val ALLOWED_ORIGINS = setOf("https://muse.ai", "https://*.muse.ai")
    private val json = Json

    @UiThread
    fun attachBeforeFirstLoad(webView: WebView, accountId: String, store: WebDiagnosticsStore) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(webView, "MuseDiagBridge", ALLOWED_ORIGINS) { _, payload, _, _, _ ->
                val raw = payload.data ?: return@addWebMessageListener
                val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return@addWebMessageListener
                val kind = WebDiagKind.fromWire(obj.string("kind")) ?: return@addWebMessageListener
                val redactedUrl = obj.string("sourcePath")?.let { WebDiagRedactor.redactedUrlOf(it) }
                val host = obj.string("host")?.takeIf { it.isNotBlank() && it != "unknown" }
                    ?: redactedUrl?.let { WebDiagRedactor.hostOf(it) }
                    ?: "unknown"
                val detail = obj.string("detail").orEmpty()
                val wsCode = obj.int("wsCloseCode")
                val httpStatus = obj.int("httpStatus")
                store.record(
                    accountId,
                    WebDiagEvent(
                        kind = kind,
                        atMs = System.currentTimeMillis(),
                        host = host,
                        detail = if (kind == WebDiagKind.WS_CLOSE && wsCode != null) WebDiagRedactor.wsDetail(wsCode, obj.bool("wasClean")) else detail,
                        callbackSource = obj.string("callbackSource") ?: callbackFor(kind),
                        isForMainFrame = obj.bool("isForMainFrame"),
                        httpMethod = obj.string("httpMethod")?.uppercase(),
                        resourceType = obj.string("resourceType"),
                        errorCode = obj.int("errorCode") ?: httpStatus,
                        errorSymbol = obj.string("errorSymbol") ?: obj.string("errName"),
                        redactedUrl = redactedUrl,
                        consoleLevel = obj.string("consoleLevel"),
                        sourcePath = redactedUrl,
                        lineNumber = obj.int("lineNumber"),
                    ),
                )
            }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, WebDiagnosticsScript.build(), ALLOWED_ORIGINS)
        }
    }

    private fun callbackFor(kind: WebDiagKind): String = when (kind) {
        WebDiagKind.WS_ERROR -> "websocket_error"
        WebDiagKind.WS_CLOSE -> "websocket_close"
        WebDiagKind.WEBRTC_STATE -> "webrtc_error"
        WebDiagKind.FETCH_ERROR -> "fetch_error"
        WebDiagKind.UNHANDLED_REJECTION -> "unhandledrejection"
        WebDiagKind.JS_ERROR -> "js_error"
        WebDiagKind.CONSOLE_ERROR -> "console.error"
        else -> kind.name.lowercase()
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.content

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull
}
