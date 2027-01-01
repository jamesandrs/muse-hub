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

    @Test fun usesRealPointerEventsAndFiltersUnclickableButtons() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("PointerEvent"))
        assertTrue(js.contains("isElClickable"))
        assertTrue(js.contains("checkVisibility"))
        assertTrue(js.contains("aria-disabled"))
        assertTrue(js.contains("inert"))
        assertTrue(js.contains("pointerEvents"))
        assertTrue(js.contains("clientX"))
        assertTrue(js.contains("getBoundingClientRect"))
    }

    @Test fun supportsRadixMoreAllowOptionsMenu() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("aria-haspopup"))
        assertTrue(js.contains("aria-controls"))
        assertTrue(js.contains("menuitem"))
        assertTrue(js.contains("always_option_not_found"))
        assertTrue(js.contains("Escape"))
    }

    @Test fun expandsBannerWithRedrawRescansAndObservesAttributes() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("data-hatch-background-approval-surface"))
        assertTrue(js.contains("aria-pressed"))
        assertTrue(js.contains("data-hatch-avatar-interaction"))
        assertTrue(js.contains("[150,400,900,1500]"))
        assertTrue(js.contains("attributes:true"))
        assertTrue(js.contains("attributeFilter"))
        assertTrue(js.contains("aria-expanded"))
    }

    @Test fun fallbackIdsAreDeterministicWithoutDomNonce() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertFalse(js.contains("_nonceSeq"))
        assertFalse(js.contains("_nodeState"))
        assertFalse(js.contains("WeakMap"))
        assertTrue(js.contains("\"fp_\"+fnv1a(base)"))
    }

    @Test fun autoOpenerNeverMatchesChatTitlesDrawerRowsOrResolvedHistory() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("isInsideDrawerOrNav"))
        assertTrue(js.contains("a[href*=\"/thread/\"]"))
        assertTrue(js.contains("hatch-thread-row"))
        assertTrue(js.contains("nav,aside,[data-sidebar]"))
        assertTrue(js.contains("isResolvedHistory"))
        assertTrue(js.contains("RESOLVED_HISTORY_RE"))
        assertTrue(js.contains("isSafeOpener"))
        assertTrue(js.contains("Approvals history"))
        assertTrue(js.contains("1 scheduled task"))
        assertTrue(js.contains("Today"))
        assertFalse("Bare Review must not be a banner matcher", js.contains("BANNER_RE=/\\b(Review|"))
        assertFalse("Bare Review must not be an approvals tab matcher", js.contains("APPROVALS_TAB_RE=/\\b(Approvals|Approval|Review"))
        assertTrue("Genuine pending banner phrases must remain", js.contains("Needs review"))
        assertTrue(js.contains("Needs approval"))
        assertTrue(js.contains("Passing review request"))
    }

    @Test fun autoOpenerRequiresPositivePendingSignalAndEmitsRedactedClickDiagnostics() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("isPendingSignal"))
        assertTrue(js.contains("PENDING_CONTEXT_RE"))
        assertTrue(js.contains("REVIEW_CONTROL_RE"))
        assertTrue(js.contains("isSafeOpener"))
        assertTrue(js.contains("type:\"opener_click\""))
        assertTrue(js.contains("controlTag"))
        assertTrue(js.contains("matchedRule"))
        assertTrue(js.contains("pendingSignal"))
        assertTrue(js.contains("insideDrawerOrNav"))
        assertTrue(js.contains("cooldownState"))
        assertTrue(js.contains("type:\"opener_result\""))
        assertTrue(js.contains("pendingCount"))
        assertFalse("Opener diagnostics must not send raw banner text", js.contains("opener_click\",label"))
        assertFalse(js.contains("document.cookie"))
        assertFalse(js.contains("localStorage"))
    }

    @Test fun emitsSnapshotsAndVerifiesClicksBeforeReportingSuccess() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        assertTrue(js.contains("type:\"snapshot\""))
        assertTrue(js.contains("visibleIds"))
        assertTrue(js.contains("hasBanner"))
        assertTrue(js.contains("panelOpen"))
        assertTrue(js.contains("__mhExecuteApprovalAsync"))
        assertTrue(js.contains("exec_result"))
        assertTrue(js.contains("click_no_effect"))
        assertTrue(js.contains("already_gone"))
        assertTrue(js.contains("pickButtons"))
        assertTrue(js.contains("btnKind!==\"ALWAYS_ALLOW\"&&btnKind!==\"ALWAYS_RECIPIENT\""))
        assertTrue(js.contains("candidate!==el"))
    }

    @Test fun alwaysRetryNeverClicksOneShotAllowFallback() {
        val js = ApprovalWatcherScript.build(isWatched = true)
        val retryBlock = js.substringAfter("if(!retried){", "").substringBefore("replyExec(id,reqId,false,\"click_no_effect\")", "")
        assertFalse(retryBlock.contains("pickButton(c,btnKind)"))
        assertTrue(retryBlock.contains("pickButtons(c,btnKind)"))
        assertTrue(retryBlock.contains("ALWAYS_ALLOW"))
        assertTrue(js.contains("always_option_not_found"))
    }
}
