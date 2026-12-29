package com.bidunnn.musehub.core.webviewengine

import android.webkit.WebView
import androidx.annotation.UiThread
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.bidunnn.musehub.core.database.DownloadRecordEntity
import com.bidunnn.musehub.core.database.DownloadSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject

object BlobDownloadBridge {
    private val ALLOWED_ORIGINS = setOf("https://muse.ai", "https://*.muse.ai")
    private const val JS_OBJECT = "MuseBlobBridge"

    private data class ActiveTransfer(
        val filename: String,
        val mime: String,
        val source: DownloadSource,
        val accumulator: ChunkedDownloadAccumulator,
    )

    private val BLOB_INTERCEPT_JS = """(function(){if(window.__mhBlobHook)return;window.__mhBlobHook=true;document.addEventListener("click",function(e){var a=e.target&&e.target.closest?e.target.closest("a[href]"):null;if(!a)return;var h=a.getAttribute("href")||"";if(!h.startsWith("blob:")&&!h.startsWith("data:"))return;e.preventDefault();var name=a.getAttribute("download")||"muse_download";var id="dl_"+Date.now()+"_"+Math.random().toString(16).slice(2);var src=h.startsWith("data:")?"DATA":"BLOB";fetch(h).then(function(r){var mime=r.headers.get("content-type")||"application/octet-stream";return r.arrayBuffer().then(function(buf){var bytes=new Uint8Array(buf);var chunk=65536;window.MuseBlobBridge.postMessage(JSON.stringify({type:"start",id:id,filename:name,mime:mime,source:src}));var idx=0;for(var off=0;off<bytes.length;off+=chunk){var slice=bytes.subarray(off,Math.min(off+chunk,bytes.length));var bin="";for(var i=0;i<slice.length;i++)bin+=String.fromCharCode(slice[i]);window.MuseBlobBridge.postMessage(JSON.stringify({type:"chunk",id:id,index:idx++,data:btoa(bin)}));}window.MuseBlobBridge.postMessage(JSON.stringify({type:"finish",id:id}));});}).catch(function(){window.MuseBlobBridge.postMessage(JSON.stringify({type:"abort",id:id}));});},true);})();"""

    @UiThread
    fun attachBeforeFirstLoad(
        webView: WebView,
        accountId: String,
        writer: SafDownloadWriter,
        scope: CoroutineScope,
        onCompleted: (DownloadRecordEntity) -> Unit,
        onFailed: (String) -> Unit,
        onActiveCountChanged: (Int) -> Unit,
    ) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        val active = mutableMapOf<String, ActiveTransfer>()
        WebViewCompat.addWebMessageListener(webView, JS_OBJECT, ALLOWED_ORIGINS) { _, message, _, isMainFrame, _ ->
            if (!isMainFrame) return@addWebMessageListener
            val raw = message.data ?: return@addWebMessageListener
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@addWebMessageListener
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@addWebMessageListener
            when (obj.optString("type")) {
                "start" -> {
                    val src = if (obj.optString("source") == "DATA") DownloadSource.DATA else DownloadSource.BLOB
                    active[id] = ActiveTransfer(
                        filename = obj.optString("filename", "muse_download"),
                        mime = obj.optString("mime", "application/octet-stream"),
                        source = src,
                        accumulator = ChunkedDownloadAccumulator(),
                    )
                    onActiveCountChanged(active.size)
                }
                "chunk" -> {
                    val t = active[id] ?: return@addWebMessageListener
                    val res = t.accumulator.append(obj.optInt("index", -1), obj.optString("data"))
                    if (res.isFailure) {
                        active.remove(id)
                        onActiveCountChanged(active.size)
                        onFailed("Download chunk error")
                    }
                }
                "finish" -> {
                    val t = active.remove(id) ?: return@addWebMessageListener
                    onActiveCountChanged(active.size)
                    val bytes = t.accumulator.finish()
                    scope.launch {
                        when (val saved = writer.saveBytes(accountId, t.filename, t.mime, bytes, t.source)) {
                            is com.bidunnn.musehub.core.common.AppResult.Success -> onCompleted(saved.value)
                            is com.bidunnn.musehub.core.common.AppResult.Failure -> onFailed(saved.error.message)
                        }
                    }
                }
                "abort" -> {
                    active.remove(id)
                    onActiveCountChanged(active.size)
                    onFailed("Blob download failed")
                }
            }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, BLOB_INTERCEPT_JS, ALLOWED_ORIGINS)
        }
    }
}
