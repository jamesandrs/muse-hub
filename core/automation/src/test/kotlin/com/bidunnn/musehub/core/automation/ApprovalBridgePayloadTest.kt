package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApprovalBridgePayloadTest {

    private val cardJson = """
        {
          "type": "card",
          "id": "fp_abc123_1",
          "strategy": "modal_kv_dialog",
          "fields": {
            "Action": "Delete a GitHub file",
            "Account": "jamesandrs",
            "Branch or ref": "main",
            "Repository owner": "jamesandrs",
            "Repository": "9router-rs",
            "File path": "docs/DEVICE-AB.md",
            "Content": "secret modal body"
          },
          "title": "Review approval",
          "summary": "Delete a GitHub file",
          "buttons": ["ALLOW_ONCE", "DENY"],
          "buttonLabels": {"ALLOW_ONCE": "Allow", "DENY": "Deny"},
          "trigger": "heartbeat",
          "visibilityState": "hidden",
          "queuePosition": 2,
          "queueTotal": 3,
          "checkout": false,
          "del": false
        }
    """.trimIndent()

    @Test fun parsesCardPayloadIntoApprovalRequest() {
        val req = ApprovalBridge.parseCardPayload(
            accountId = "acc_1",
            raw = cardJson,
            appState = AppState.BACKGROUND,
            nowMs = 5_000L,
        )
        assertNotNull(req)
        req!!
        assertEquals("fp_abc123_1", req.approvalId)
        assertEquals("acc_1", req.accountId)
        assertEquals("Delete a GitHub file", req.toolAction)
        assertEquals("github.com", req.targetHost)
        assertEquals("jamesandrs/9router-rs", req.repository)
        assertEquals("main", req.branchRef)
        assertEquals("docs/DEVICE-AB.md", req.targetPath)
        assertEquals(ApprovalCategory.ACTION, req.category)
        assertFalse(req.isPermanentDelete)
        assertFalse(req.isCheckoutOrPurchase)
        assertEquals(MatchStrategy.MODAL_KV_DIALOG, req.matchStrategy)
        assertEquals(TriggerSource.HEARTBEAT, req.triggerSource)
        assertEquals(AppState.BACKGROUND, req.appState)
        assertEquals("hidden", req.visibilityState)
        assertEquals(2, req.queuePosition)
        assertEquals(3, req.queueTotal)
        assertEquals(5_000L, req.detectedAtMs)
        assertEquals(listOf(ButtonOption.ALLOW_ONCE, ButtonOption.DENY), req.availableButtons)
        assertEquals("Allow", req.buttonLabels[ButtonOption.ALLOW_ONCE])
        assertEquals("Deny", req.buttonLabels[ButtonOption.DENY])
        assertFalse(req.summary.contains("secret modal body"))
        assertTrue(req.summary.contains("docs/DEVICE-AB.md"))
    }

    @Test fun rejectsBlankApprovalId() {
        val raw = cardJson.replace("\"id\": \"fp_abc123_1\"", "\"id\": \"\"")
        assertNull(ApprovalBridge.parseCardPayload("acc_1", raw, AppState.FOREGROUND, 1_000L))
    }

    @Test fun contentFieldIsNeverStoredOrSummarized() {
        val raw = cardJson.replace("\"Delete a GitHub file\"", "\"Delete a GitHub file\"").replace(
            "\"summary\": \"Delete a GitHub file\"",
            "\"summary\": \"Content: secret modal body\"",
        )
        val req = ApprovalBridge.parseCardPayload("acc_1", raw, AppState.FOREGROUND, 1_000L)!!
        assertFalse(req.summary.contains("secret modal body"))
    }

    @Test fun checkoutAndDeleteFlagsFromPayloadAreHonored() {
        val raw = cardJson
            .replace("\"checkout\": false", "\"checkout\": true")
            .replace("\"del\": false", "\"del\": true")
        val req = ApprovalBridge.parseCardPayload("acc_1", raw, AppState.FOREGROUND, 1_000L)!!
        assertTrue(req.isCheckoutOrPurchase)
        assertTrue(req.isPermanentDelete)
    }
}
