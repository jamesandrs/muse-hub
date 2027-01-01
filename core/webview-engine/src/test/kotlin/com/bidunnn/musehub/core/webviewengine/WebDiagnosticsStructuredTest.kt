package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.automation.AutoOpenClickDiagnostic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDiagnosticsStructuredTest {
    @Test fun redactedUrlStripsQueryFragmentAndUserInfo() {
        assertEquals("https://muse.ai/space/9router", WebDiagRedactor.redactedUrlOf("https://muse.ai/space/9router?token=SECRET#frag"))
        assertEquals("https://muse.ai/", WebDiagRedactor.redactedUrlOf("https://user:pass@muse.ai?x=1"))
        assertEquals("https://muse.ai/chat", WebDiagRedactor.redactedUrlOf("https://user:pass@muse.ai/chat?token=abc"))
        assertEquals("https://muse.ai/", WebDiagRedactor.redactedUrlOf("https://muse.ai"))
        assertEquals("https://[2001:db8::1]/x", WebDiagRedactor.redactedUrlOf("https://[2001:DB8::1]:8443/x?a=1"))
        assertEquals("unknown", WebDiagRedactor.redactedUrlOf(null))
        assertEquals("unknown", WebDiagRedactor.redactedUrlOf(""))
        assertEquals("unknown", WebDiagRedactor.redactedUrlOf("ftp://muse.ai/x"))
        assertEquals("unknown", WebDiagRedactor.redactedUrlOf("not a url"))
    }

    @Test fun androidErrorSymbolMapsWebViewClientCodes() {
        assertEquals("ERROR_UNKNOWN", WebDiagRedactor.androidErrorSymbol(-1))
        assertEquals("ERROR_HOST_LOOKUP", WebDiagRedactor.androidErrorSymbol(-2))
        assertEquals("ERROR_CONNECT", WebDiagRedactor.androidErrorSymbol(-6))
        assertEquals("ERROR_TIMEOUT", WebDiagRedactor.androidErrorSymbol(-8))
        assertEquals("ERROR_FAILED_SSL_HANDSHAKE", WebDiagRedactor.androidErrorSymbol(-11))
        assertEquals("ERROR_BAD_URL", WebDiagRedactor.androidErrorSymbol(-12))
        assertEquals("ERROR_CODE_-99", WebDiagRedactor.androidErrorSymbol(-99))
    }

    @Test fun sslErrorSymbolMapsPrimaryErrors() {
        assertEquals("SSL_NOTYETVALID", WebDiagRedactor.sslErrorSymbol(0))
        assertEquals("SSL_EXPIRED", WebDiagRedactor.sslErrorSymbol(1))
        assertEquals("SSL_IDMISMATCH", WebDiagRedactor.sslErrorSymbol(2))
        assertEquals("SSL_UNTRUSTED", WebDiagRedactor.sslErrorSymbol(3))
        assertEquals("SSL_DATE_INVALID", WebDiagRedactor.sslErrorSymbol(4))
        assertEquals("SSL_INVALID", WebDiagRedactor.sslErrorSymbol(5))
        assertEquals("SSL_UNKNOWN", WebDiagRedactor.sslErrorSymbol(99))
    }

    @Test fun reportFormatterIncludesEnvAndStructuredFieldsWithoutSecrets() {
        val events = listOf(
            WebDiagEvent(
                kind = WebDiagKind.NET_ERROR,
                atMs = 1_000L,
                host = "muse.ai",
                detail = "net::ERR_CONNECTION_REFUSED",
                callbackSource = "onReceivedError",
                isForMainFrame = true,
                httpMethod = "GET",
                resourceType = "document",
                errorCode = -6,
                errorSymbol = "ERROR_CONNECT",
                redactedUrl = WebDiagRedactor.redactedUrlOf("https://muse.ai/space/1?token=SECRET#x"),
            ),
        )
        val env = WebDiagEnvSnapshot(
            webViewPackage = "com.android.webview",
            webViewVersion = "138.0.0.0",
            uaSummary = "Chrome/138",
            processSlot = "shared",
            transportKind = "warp",
            verifiedLoc = "JP",
            rttMs = 42,
            failClosedBlocked = false,
            thirdPartyCookies = true,
            domStorageEnabled = true,
            serviceWorkerState = "supported",
            webRtcShieldMode = "relay_only",
            spoofPresetId = "jp-tyo",
            activeBlockRule = "fail_closed",
        )
        val report = WebDiagReportFormatter.format(events, env)
        assertTrue(report.contains("com.android.webview"))
        assertTrue(report.contains("138.0.0.0"))
        assertTrue(report.contains("Chrome/138"))
        assertTrue(report.contains("\"verifiedLoc\": \"JP\"") || report.contains("\"verifiedLoc\":\"JP\""))
        assertTrue(report.contains("fail_closed"))
        assertTrue(report.contains("onReceivedError"))
        assertTrue(report.contains("ERROR_CONNECT"))
        assertTrue(report.contains("https://muse.ai/space/1"))
        assertTrue(report.contains("\"isForMainFrame\": true") || report.contains("\"isForMainFrame\":true"))
        assertFalse("query token must never leak", report.contains("SECRET"))
        assertFalse(report.contains("token="))
    }

    @Test fun diagScriptCapturesFetchUnhandledConsoleAndWsDetails() {
        val js = WebDiagnosticsScript.build()
        assertTrue(js.contains("fetch_error"))
        assertTrue(js.contains("unhandledrejection"))
        assertTrue(js.contains("wasClean"))
        assertTrue(js.contains("console"))
        assertTrue(js.contains("resourceType"))
        assertTrue(js.contains("sourcePath"))
        assertFalse(js.contains("document.cookie"))
        assertFalse(js.contains("localStorage"))
        assertFalse(js.contains("message"))
    }

    @Test fun proxyOverrideDiagnosticsMergeIntoAccountSheetReport() {
        val accountEvent = WebDiagEvent(
            kind = WebDiagKind.NET_ERROR,
            atMs = 200L,
            host = "muse.ai",
            detail = "account event",
        )
        val proxyEvent = WebDiagEvent(
            kind = WebDiagKind.NET_ERROR,
            atMs = 100L,
            host = "local",
            detail = "proxy_override_clear_failed",
        )
        val merged = WebDiagEvents.forAccount(
            "acc_1",
            mapOf(
                "acc_1" to listOf(accountEvent),
                WebDiagnosticsStore.PROXY_OVERRIDE_KEY to listOf(proxyEvent),
            ),
        )
        assertEquals(listOf("proxy_override_clear_failed", "account event"), merged.map { it.detail })
    }

    @Test fun autoOpenerDiagnosticLogsOnlySafeControlMetadata() {
        val diag = AutoOpenClickDiagnostic(
            controlTag = "button",
            role = "button",
            matchedRule = "background_surface_button",
            pendingSignal = "needs_review",
            insideDrawerOrNav = false,
            cooldownState = "allowed",
        )
        val detail = diag.toDetail()
        assertTrue(detail.contains("controlTag=button"))
        assertTrue(detail.contains("role=button"))
        assertTrue(detail.contains("matchedRule=background_surface_button"))
        assertTrue(detail.contains("pendingSignal=needs_review"))
        assertTrue(detail.contains("insideDrawerOrNav=false"))
        assertTrue(detail.contains("cooldownState=allowed"))
        val unsafe = AutoOpenClickDiagnostic(
            controlTag = "button Review unit 3.1",
            role = "token=secret",
            matchedRule = "needs review",
            pendingSignal = "Review unit 3.1",
            insideDrawerOrNav = false,
            cooldownState = "cookie=abc",
        )
        val unsafeDetail = unsafe.toDetail()
        assertFalse(unsafeDetail.contains("Review unit 3.1"))
        assertFalse(unsafeDetail.contains("secret"))
        assertFalse(unsafeDetail.contains("abc"))
        assertTrue(unsafeDetail.contains("pendingSignal=none"))
    }

    @Test fun quotaProbeDiagnosticLogsOnlySanitizedKeyNamesAndTypes() {
        val diagnostic = QuotaProbeDiagnostic(
            accountId = "acc_1",
            sourceType = "rsc_action",
            status = "ok",
            stage = "matched_fields",
            matchedFields = listOf("planUsedPercent"),
            unmatchedFields = listOf("topupBalance"),
            unmatchedKeys = listOf(
                "additionalTokens:object",
                "bonusBalance:number",
                "secretValue:SUPERSECRET",
                "authToken:abc123",
                "usage.topupBalance:number",
            ),
            lastReadAtMs = 1_000L,
        )
        val detail = diagnostic.toDetail()
        assertTrue(detail.contains("unmatchedKeys=additionalTokens:object,bonusBalance:number,usage.topupBalance:number"))
        assertFalse(detail.contains("SUPERSECRET"))
        assertFalse(detail.contains("abc123"))
        assertFalse(detail.contains("secretValue"))
        assertFalse(detail.contains("authToken"))
    }

    @Test fun bridgeWireKindsIncludeStructuredKinds() {
        assertEquals(WebDiagKind.FETCH_ERROR, WebDiagKind.fromWire("fetch_error"))
        assertEquals(WebDiagKind.UNHANDLED_REJECTION, WebDiagKind.fromWire("unhandledrejection"))
        assertEquals(WebDiagKind.CONSOLE_ERROR, WebDiagKind.fromWire("console_error"))
        assertEquals(WebDiagKind.RENDER_PROCESS_GONE, WebDiagKind.fromWire("render_process_gone"))
        assertEquals(WebDiagKind.PERMISSION_DENIED, WebDiagKind.fromWire("permission_denied"))
        assertEquals(WebDiagKind.QUOTA_PROBE, WebDiagKind.fromWire("quota_probe"))
    }
}
