package com.bidunnn.musehub.core.backup

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.ApprovalCategory
import com.bidunnn.musehub.core.database.ApprovalDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMergePlannerTest {

    private fun acc(id: String, name: String, key: String) =
        BackupAccount(id = id, displayName = name, profileKey = key, createdAtMs = 1L)

    private fun rule(id: String, accId: String, cat: ApprovalCategory, host: String) =
        BackupApprovalRule(id = id, accountId = accId, category = cat, hostPattern = host, decision = ApprovalDecision.ALWAYS_ALLOW.name, createdAtMs = 1L)

    @Test fun mergeIsIdempotentAndDropsHardBlockedRules() {
        val existingAccounts = listOf(acc("a1", "Main", "mh_1"))
        val existingRules = listOf(rule("r1", "a1", ApprovalCategory.UPLOAD, "docs.google.com"))
        val incoming = BackupPayload(
            accounts = listOf(acc("a1", "Main", "mh_1"), acc("a2", "Work", "mh_2")),
            approvalRules = listOf(
                rule("r_dup", "a1", ApprovalCategory.UPLOAD, "DOCS.GOOGLE.COM"),
                rule("r_ok", "a2", ApprovalCategory.BROWSE, "github.com"),
                rule("r_bad", "a2", ApprovalCategory.CHECKOUT, "stripe.com"),
            ),
        )
        val plan = (BackupMergePlanner.plan(incoming, existingAccounts, existingRules, RestoreMode.MERGE) as AppResult.Success).value
        assertEquals(listOf("a2"), plan.accountsToUpsert.map { it.id })
        assertEquals(listOf("github.com"), plan.rulesToUpsert.map { it.hostPattern })
        assertEquals(1, plan.droppedBlockedRules)
    }

    @Test fun replaceRejectsDuplicateProfileKeyOrHardBlockedRule() {
        val badKey = BackupPayload(accounts = listOf(acc("a1", "One", "mh_same"), acc("a2", "Two", "mh_same")))
        assertTrue(BackupMergePlanner.plan(badKey, emptyList(), emptyList(), RestoreMode.REPLACE) is AppResult.Failure)

        val badRule = BackupPayload(accounts = listOf(acc("a1", "One", "mh_1")), approvalRules = listOf(rule("r1", "a1", ApprovalCategory.PAYMENT, "paypal.com")))
        assertTrue(BackupMergePlanner.plan(badRule, emptyList(), emptyList(), RestoreMode.REPLACE) is AppResult.Failure)
    }
}
