package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApprovalTextRulesTest {
    @Test fun allowsReadSearchAndActionLabelledButtons() {
        listOf(
            "Read", "Search", "List", "Fetch", "Open", "Run", "Execute",
            "Get file", "Get list commit", "Get github latest release",
        ).forEach { label ->
            assertTrue("Expected $label allowed, got ${ApprovalTextRules.allowRank(label)}", ApprovalTextRules.allowRank(label) in 0..4)
        }
    }

    @Test fun allowsLegacyLocalizedAllowLabels() {
        listOf("允許", "允许", "發送", "发送", "許可", "허용", "setuju", "kirim").forEach { label ->
            assertTrue("Expected $label allowed, got ${ApprovalTextRules.allowRank(label)}", ApprovalTextRules.allowRank(label) in 0..4)
        }
    }

    @Test fun rejectsPureDetailsAndMoreLabels() {
        listOf("View details", "Read more", "Show all").forEach { label ->
            assertEquals("Expected $label rejected", -1, ApprovalTextRules.allowRank(label))
        }
    }

    @Test fun classifiesConnectorReadActions() {
        listOf(
            "List issues on GitHub? Allow Deny",
            "Read email in Gmail? Allow Deny",
            "Search code in repo",
        ).forEach { text ->
            assertEquals(ApprovalCategory.CONNECTOR_READ, ApprovalTextRules.categoryFor(text))
        }
        listOf(
            "Read and reply to email",
            "Mark email as read",
            "Send email via Gmail",
        ).forEach { text ->
            assertNotEquals(ApprovalCategory.CONNECTOR_READ, ApprovalTextRules.categoryFor(text))
        }
    }
}
