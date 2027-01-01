package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApprovalTargetExtractorTest {

    private val deleteFileFields = mapOf(
        "Action" to "Delete a GitHub file",
        "Account" to "jamesandrs",
        "Branch or ref" to "main",
        "Repository owner" to "jamesandrs",
        "Repository" to "9router-rs",
        "File path" to "docs/DEVICE-AB.md",
        "Content" to "Permanently delete account",
    )

    @Test fun extractsModalKeyValueFieldsForDeleteGithubFile() {
        val target = ApprovalTargetExtractor.extract(deleteFileFields, "Review approval", "")
        assertEquals("Delete a GitHub file", target.toolAction)
        assertEquals("jamesandrs/9router-rs", target.repository)
        assertEquals("main", target.branchRef)
        assertEquals("docs/DEVICE-AB.md", target.targetPath)
        assertEquals("github.com", target.targetHost)
        assertEquals(ApprovalCategory.ACTION, target.category)
        assertFalse(target.isPermanentDelete)
        assertFalse(target.isCheckoutOrPurchase)
        assertTrue(target.summary.contains("Delete a GitHub file"))
        assertTrue(target.summary.contains("jamesandrs/9router-rs"))
        assertTrue(target.summary.contains("main"))
        assertTrue(target.summary.contains("docs/DEVICE-AB.md"))
    }

    @Test fun classifiesListCommitsAsConnectorRead() {
        val target = ApprovalTargetExtractor.extract(
            mapOf("Action" to "List commits on GitHub", "PerPage" to "5"),
            "",
            "",
        )
        assertEquals("List commits on GitHub", target.toolAction)
        assertEquals(ApprovalCategory.CONNECTOR_READ, target.category)
        assertEquals("github.com", target.targetHost)
        assertFalse(target.isPermanentDelete)
        assertNull(target.repository)
        assertNull(target.targetPath)
    }

    @Test fun ignoresContentFieldEntirely() {
        val target = ApprovalTargetExtractor.extract(deleteFileFields, "", "")
        assertEquals(ApprovalCategory.ACTION, target.category)
        assertFalse(target.isPermanentDelete)
        assertFalse(target.summary.contains("Permanently delete", ignoreCase = true))
        assertFalse(target.summary.contains("secret", ignoreCase = true))
    }

    @Test fun lowerCaseLabelsAreRecognized() {
        val target = ApprovalTargetExtractor.extract(
            mapOf(
                "action" to "Delete a GitHub file",
                "repository owner" to "jamesandrs",
                "repository" to "9router-rs",
                "branch or ref" to "main",
                "file path" to "docs/DEVICE-AB.md",
            ),
            "",
            "",
        )
        assertEquals("jamesandrs/9router-rs", target.repository)
        assertEquals("docs/DEVICE-AB.md", target.targetPath)
        assertEquals("github.com", target.targetHost)
    }

    @Test fun preservesFileExtensionsInPath() {
        val target = ApprovalTargetExtractor.extract(
            mapOf("Action" to "Delete a GitHub file", "Repository owner" to "o", "Repository" to "r", "File path" to "src/app/index.ts"),
            "",
            "",
        )
        assertEquals("src/app/index.ts", target.targetPath)
    }

    @Test fun rejectsPathTraversalAndAbsolutePaths() {
        val traversal = ApprovalTargetExtractor.extract(
            mapOf("Action" to "Delete a GitHub file", "Repository owner" to "o", "Repository" to "r", "File path" to "../../etc/passwd"),
            "",
            "",
        )
        assertNull(traversal.targetPath)

        val absolute = ApprovalTargetExtractor.extract(
            mapOf("Action" to "Delete a GitHub file", "Repository owner" to "o", "Repository" to "r", "File path" to "/etc/passwd"),
            "",
            "",
        )
        assertNull(absolute.targetPath)
    }

    @Test fun fallsBackToTitleAndMuseHostWhenFieldsMissing() {
        val target = ApprovalTargetExtractor.extract(emptyMap(), "Send email to team", "Send email to team\nDetails")
        assertEquals("Send email to team", target.toolAction)
        assertEquals("muse.ai", target.targetHost)
        assertEquals(ApprovalCategory.ACTION, target.category)
        assertFalse(target.isPermanentDelete)
    }

    @Test fun filenameNeverBecomesHost() {
        val target = ApprovalTargetExtractor.extract(
            mapOf("Action" to "Update changelog.md", "File path" to "changelog.md"),
            "Update changelog.md",
            "",
        )
        assertEquals("muse.ai", target.targetHost)
    }

    @Test fun repositoryWithoutOwnerIsKeptAsIs() {
        val target = ApprovalTargetExtractor.extract(
            mapOf("Action" to "Delete a GitHub file", "Repository" to "9router-rs"),
            "",
            "",
        )
        assertEquals("9router-rs", target.repository)
        assertEquals("github.com", target.targetHost)
    }

    @Test fun flagsPaymentAndIrreversibleActionsFromToolAction() {
        val payment = ApprovalTargetExtractor.extract(mapOf("Action" to "Pay $49.00 with Stripe"), "", "")
        assertTrue(payment.isCheckoutOrPurchase)
        assertEquals(ApprovalCategory.CHECKOUT, payment.category)

        val permanent = ApprovalTargetExtractor.extract(mapOf("Action" to "Permanently delete repository"), "", "")
        assertTrue(permanent.isPermanentDelete)
        assertEquals(ApprovalCategory.PERMANENT_DELETE, permanent.category)
    }
}
