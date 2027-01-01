package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDiagnosticsTest {
    @Test fun hostOfKeepsHostOnlyNeverQueryPathOrToken() {
        assertEquals("muse.ai", WebDiagRedactor.hostOf("https://muse.ai/space/9router?token=SECRET#x"))
        assertEquals("space.muse.ai", WebDiagRedactor.hostOf("HTTPS://Space.Muse.AI:8443/path?q=1#frag"))
        assertEquals("muse.ai", WebDiagRedactor.hostOf("https://user:pass@muse.ai/x"))
        assertEquals("2001:db8::1", WebDiagRedactor.hostOf("https://[2001:DB8::1]:443/x"))
    }

    @Test fun hostOfMapsInvalidToUnknown() {
        assertEquals("unknown", WebDiagRedactor.hostOf(null))
        assertEquals("unknown", WebDiagRedactor.hostOf(""))
        assertEquals("unknown", WebDiagRedactor.hostOf("   "))
        assertEquals("unknown", WebDiagRedactor.hostOf("not a url at all"))
        assertEquals("unknown", WebDiagRedactor.hostOf("ftp://muse.ai/x"))
    }

    @Test fun consoleCategoryAllowlistsErrorNames() {
        assertEquals("TypeError", WebDiagRedactor.consoleCategory("Uncaught TypeError: x is not a function"))
        assertEquals("ReferenceError", WebDiagRedactor.consoleCategory("ReferenceError: foo is not defined"))
        assertEquals("SyntaxError", WebDiagRedactor.consoleCategory("Uncaught SyntaxError: unexpected token"))
        assertEquals("RangeError", WebDiagRedactor.consoleCategory("RangeError: invalid length"))
        assertEquals("NetworkError", WebDiagRedactor.consoleCategory("Failed to fetch"))
        assertEquals("SecurityError", WebDiagRedactor.consoleCategory("SecurityError: blocked"))
        assertEquals("NotAllowedError", WebDiagRedactor.consoleCategory("NotAllowedError: denied"))
        assertEquals("AbortError", WebDiagRedactor.consoleCategory("AbortError: aborted"))
        assertEquals("QuotaExceededError", WebDiagRedactor.consoleCategory("QuotaExceededError: storage full"))
        assertEquals("CSP", WebDiagRedactor.consoleCategory("Refused to connect (CSP)"))
        assertEquals("CORS", WebDiagRedactor.consoleCategory("blocked by CORS policy"))
        assertEquals("MixedContent", WebDiagRedactor.consoleCategory("Mixed Content: upgrade required"))
        assertEquals("WebSocket", WebDiagRedactor.consoleCategory("WebSocket is already in CONNECTING state"))
        assertEquals("WebRTC", WebDiagRedactor.consoleCategory("WebRTC error ice failed"))
    }

    @Test fun consoleCategoryNeverLeaksRawPromptText() {
        val cat = WebDiagRedactor.consoleCategory("Please paste prompt: hello world")
        assertEquals("Other", cat)
        assertFalse(cat.contains("hello"))
        assertFalse(cat.contains("paste"))
    }

    @Test fun consoleCategoryBlankMapsToOther() {
        assertEquals("Other", WebDiagRedactor.consoleCategory(null))
        assertEquals("Other", WebDiagRedactor.consoleCategory(""))
    }

    @Test fun netErrorDetailOnlyPassesWellFormedTokens() {
        assertEquals("net::ERR_CONNECTION_REFUSED", WebDiagRedactor.netErrorDetail(404, "net::ERR_CONNECTION_REFUSED"))
        assertEquals("net::ERR_NAME_NOT_RESOLVED", WebDiagRedactor.netErrorDetail(-105, "net::ERR_NAME_NOT_RESOLVED"))
        assertEquals("code 404", WebDiagRedactor.netErrorDetail(404, "some description text"))
        assertEquals("code -2", WebDiagRedactor.netErrorDetail(-2, null))
        assertEquals("code 404", WebDiagRedactor.netErrorDetail(404, "net::err_lowercase"))
        assertEquals("code 404", WebDiagRedactor.netErrorDetail(404, "net::ERR_BAD (paren)"))
    }

    @Test fun wsDetailKeepsCodeOnly() {
        assertEquals("close 1006", WebDiagRedactor.wsDetail(1006))
        assertEquals("close 1000 clean", WebDiagRedactor.wsDetail(1000, true))
        assertEquals("close 1006 abnormal", WebDiagRedactor.wsDetail(1006, false))
        assertEquals("close 0", WebDiagRedactor.wsDetail(0))
        assertEquals("close -1", WebDiagRedactor.wsDetail(-1))
    }

    @Test fun webRtcDetailAllowlistsStatesOnly() {
        assertEquals("new", WebDiagRedactor.webRtcDetail("new"))
        assertEquals("connecting", WebDiagRedactor.webRtcDetail("connecting"))
        assertEquals("connected", WebDiagRedactor.webRtcDetail("connected"))
        assertEquals("disconnected", WebDiagRedactor.webRtcDetail("disconnected"))
        assertEquals("failed", WebDiagRedactor.webRtcDetail("failed"))
        assertEquals("closed", WebDiagRedactor.webRtcDetail("closed"))
        assertEquals("unknown", WebDiagRedactor.webRtcDetail("weird-state"))
        assertEquals("unknown", WebDiagRedactor.webRtcDetail(null))
        assertEquals("unknown", WebDiagRedactor.webRtcDetail("FAILED"))
    }

    @Test fun storeDedupesIdenticalEventWithinWindow() {
        val store = WebDiagnosticsStore()
        val acct = "acct-a"
        store.record(acct, WebDiagEvent(WebDiagKind.WS_CLOSE, 1_000L, "muse.ai", "close 1006"))
        store.record(acct, WebDiagEvent(WebDiagKind.WS_CLOSE, 2_500L, "muse.ai", "close 1006"))
        assertEquals(1, store.events.value[acct]?.size)
        store.record(acct, WebDiagEvent(WebDiagKind.WS_CLOSE, 5_000L, "muse.ai", "close 1006"))
        assertEquals(2, store.events.value[acct]?.size)
        store.record(acct, WebDiagEvent(WebDiagKind.WS_ERROR, 5_100L, "muse.ai", "error"))
        assertEquals(3, store.events.value[acct]?.size)
    }

    @Test fun storeCapsAtFiftyPerAccount() {
        val store = WebDiagnosticsStore()
        val acct = "acct-cap"
        repeat(60) { i ->
            store.record(acct, WebDiagEvent(WebDiagKind.HTTP_ERROR, i * 10_000L, "host$i", "HTTP 500"))
        }
        val got = store.events.value[acct].orEmpty()
        assertTrue(got.size <= 50)
        assertTrue(got.any { it.host == "host59" })
        assertFalse(got.any { it.host == "host0" })
    }

    @Test fun storeClearRemovesOnlyThatAccount() {
        val store = WebDiagnosticsStore()
        store.record("acct-a", WebDiagEvent(WebDiagKind.SSL_ERROR, 1L, "muse.ai", "ssl"))
        store.record("acct-b", WebDiagEvent(WebDiagKind.SSL_ERROR, 2L, "muse.ai", "ssl"))
        store.clear("acct-a")
        assertTrue((store.events.value["acct-a"] ?: emptyList()).isEmpty())
        assertEquals(1, store.events.value["acct-b"]?.size)
        store.clear("acct-nope")
        assertEquals(1, store.events.value["acct-b"]?.size)
    }

    @Test fun diagScriptDefinesBridgeAndWebSocketWrapWithoutLeaks() {
        val js = WebDiagnosticsScript.build()
        assertTrue(js.contains("MuseDiagBridge"))
        assertTrue(js.contains("WebSocket"))
        assertTrue(js.contains("ws_close"))
        assertTrue(js.contains("ws_error"))
        assertTrue(js.contains("unhandledrejection"))
        assertTrue(js.contains("CONNECTING"))
        assertTrue(js.contains("prototype"))
        assertFalse(js.contains("document.cookie"))
        assertFalse(js.contains("localStorage"))
        assertFalse(js.contains("message"))
    }
}
