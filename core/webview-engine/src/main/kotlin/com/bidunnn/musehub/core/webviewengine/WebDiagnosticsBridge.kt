package com.bidunnn.musehub.core.webviewengine

import android.webkit.WebView
import androidx.annotation.UiThread
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

object WebDiagnosticsBridge {
    private val ALLOWED_ORIGINS = setOf("https://muse.ai", "https://*.muse.ai")
    private val json = Json

    @UiThread
    fun attachBeforeFirstLoad(webView: WebView, accountId: String, store: WebDiagnosticsStore) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        WebViewCompat.addWebMessageListener(webView, "MuseDiagBridge", ALLOWED_ORIGINS) { _, payload, _, _, _ ->
            val raw = payload.data ?: return@addWebMessageListener
            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return@addWebMessageListener
            val kind = WebDiagKind.fromWire(obj.string("kind")) ?: return@addWebMessageListener
            val host = obj.string("host").orEmpty()
            val detail = obj.string("detail").orEmpty()
            store.record(accountId, WebDiagEvent(kind, System.currentTimeMillis(), host, detail))
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, WebDiagnosticsScript.build(), ALLOWED_ORIGINS)
        }
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.content
}
