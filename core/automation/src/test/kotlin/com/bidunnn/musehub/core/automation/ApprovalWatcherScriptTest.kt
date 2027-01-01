package com.bidunnn.musehub.core.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApprovalWatcherScriptTest {
    @Test fun buildsProtocolFirstWatcherWithoutCredentialCapture() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("hatch-inline-approval-card"))
        assertTrue(js.contains("data-hatch-approval-primary-action"))
        assertTrue(js.contains("MessageChannel"))
        assertTrue(js.contains("visibilityState"))
        assertTrue(js.contains("Approvals"))
        assertTrue(js.contains("Review"))
        assertTrue(js.contains("stripe"))
        assertFalse("Must never inspect password inputs", js.contains("input[type=password]"))
        assertFalse("Must never read password values", js.contains("type===\"password\""))
    }

    @Test fun discoversModalDialogsAndFallbacks() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("[role=\"dialog\"]"))
        assertTrue(js.contains("alertdialog"))
        assertTrue(js.contains("modal_kv_dialog"))
        assertTrue(js.contains("localized_label"))
        assertTrue(js.contains("react_pill_fallback"))
    }

    @Test fun exposesRuntimeWatchAndHeartbeatApis() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("__mhSetWatched"))
        assertTrue(js.contains("__mhHeartbeat"))
        assertTrue(js.contains("__mhSetWatched(true)"))
        assertTrue("visibilityState must stay in payload", js.contains("visibilityState:document.visibilityState"))
        assertFalse("document visibility override must be gone", js.contains("Object.defineProperty(document,\"visibilityState\""))
        assertFalse("realVisibility helper must be gone", js.contains("realVisibility"))

        val unwatched = ApprovalWatcherScript.build(isWatched = false)
        assertTrue("Runtime API must still exist when unwatched", unwatched.contains("__mhSetWatched"))
        assertFalse("Unwatched must not call startup watched toggle", unwatched.contains("__mhSetWatched(true)"))
    }

    @Test fun emitsStructuredFieldsWithoutContentOrLegacyFallbackIds() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("fields"))
        assertTrue(js.contains("label === \"content\""))
        assertTrue(js.contains("card_gone"))
        assertTrue(js.contains("fp_"))
        assertTrue(js.contains("queuePosition"))
        assertTrue(js.contains("buttonLabels"))
        assertFalse("Legacy 24-char text fallback id must be gone", js.contains("slice(0,24)"))
    }

    @Test fun irreversibleDeleteRegexDoesNotMatchPlainDeleteGithubFile() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(
            js.contains(
                "DEL_RE=/(permanently delete|permanent delete|delete account|delete repository|delete s3 bucket|drop database|wipe all|irreversible|cannot be undone|destroy)/i",
            ),
        )
        assertFalse("Bare delete must never be a permanent-delete pattern", js.contains("DEL_RE=/delete"))
    }

    @Test fun fallbackApprovalIdsAreSaltedPerAccount() {
        val a = ApprovalWatcherScript.build(isWatched = true, accountId = "acc_a")
        val b = ApprovalWatcherScript.build(isWatched = true, accountId = "acc_b")
        assertFalse("Different accounts must not share fallback fingerprint input", a == b)
        assertTrue(a.contains("ACCOUNT_SALT=\"acc_a\""))
        assertTrue(b.contains("ACCOUNT_SALT=\"acc_b\""))
    }

    @Test fun recognizesActionButtonsAndExposesImmediateToggle() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("ACTION_ALLOW"))
        assertTrue(js.contains("NAV_ACTION"))
        assertTrue(js.contains("CONNECTOR_READ"))
        assertTrue(js.contains("__mhSetAutoApprove"))
        assertTrue(js.contains("允許"))
        assertTrue(js.contains("setuju"))
    }
}
