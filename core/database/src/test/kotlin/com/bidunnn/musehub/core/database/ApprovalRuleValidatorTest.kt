package com.bidunnn.musehub.core.database

import com.bidunnn.musehub.core.common.AppResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApprovalRuleValidatorTest {

    @Test
    fun rejectsEveryHardBlockedCategory() {
        listOf(
            ApprovalCategory.CHECKOUT,
            ApprovalCategory.PURCHASE,
            ApprovalCategory.PAYMENT,
            ApprovalCategory.BILLING,
            ApprovalCategory.PERMANENT_DELETE,
        ).forEach { cat ->
            assertTrue("Expected $cat hard-blocked", ApprovalRuleValidator.isHardBlocked(cat))
            val res = ApprovalRuleValidator.normalizeAndValidate(cat, "stripe.com")
            assertTrue("Rule must fail for $cat", res is AppResult.Failure)
        }
    }

    @Test
    fun allowsConnectorReadRulesWhileHardBlockingSensitiveCategories() {
        assertFalse(ApprovalRuleValidator.isHardBlocked(ApprovalCategory.CONNECTOR_READ))
        val res = ApprovalRuleValidator.normalizeAndValidate(ApprovalCategory.CONNECTOR_READ, "GitHub.com")
        assertEquals("github.com", (res as AppResult.Success).value)
    }

    @Test
    fun normalizesValidHostAndRejectsWildcardsOrSchemes() {
        val ok = ApprovalRuleValidator.normalizeAndValidate(ApprovalCategory.UPLOAD, "  DOCS.Google.Com  ")
        assertEquals("docs.google.com", (ok as AppResult.Success).value)
        assertFalse(ApprovalRuleValidator.isHardBlocked(ApprovalCategory.UPLOAD))

        listOf("", "*", "*.google.com", "https://google.com", "google.com/path", "user@google.com", "localhost").forEach { bad ->
            assertTrue("Expected rejection for [$bad]", ApprovalRuleValidator.normalizeAndValidate(ApprovalCategory.BROWSE, bad) is AppResult.Failure)
        }
    }
}
