package com.bidunnn.musehub.core.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditSanitizerTest {

    @Test fun redactsSessionCookieBearerPasswordAndWarpKey() {
        val raw = "hatch_sess=ses_abc123; Authorization: Bearer tok_999; password=hunter2; key aB3dE6gH-12345678-abcdefgh"
        val out = AuditSanitizer.sanitizeText(raw)!!
        assertFalse(out.contains("ses_abc123"))
        assertFalse(out.contains("tok_999"))
        assertFalse(out.contains("hunter2"))
        assertFalse(out.contains("aB3dE6gH-12345678-abcdefgh"))
        assertTrue(out.contains("[REDACTED]"))
    }

    @Test fun stripsContentBlocks() {
        val out = AuditSanitizer.sanitizeText("Action: Delete a GitHub file\nContent: secret body")!!
        assertFalse(out.contains("secret body"))
        assertTrue(out.contains("Delete a GitHub file"))
    }

    @Test fun redactSummaryNeverKeepsContentBody() {
        val out = AuditSanitizer.redactSummary("Action: Delete a GitHub file\nContent: secret body")!!
        assertFalse(out.contains("secret body"))
    }

    @Test fun truncatesLongText() {
        val out = AuditSanitizer.sanitizeText("a".repeat(500), maxLen = 240)!!
        assertEquals(240, out.length)
    }

    @Test fun rejectsTraversalAndAbsolutePathsAndNormalizesSeparators() {
        assertNull(AuditSanitizer.sanitizePath("../../etc/passwd"))
        assertNull(AuditSanitizer.sanitizePath("/etc/passwd"))
        assertEquals("docs/DEVICE-AB.md", AuditSanitizer.sanitizePath("docs/DEVICE-AB.md"))
        assertEquals("a/b/c.ts", AuditSanitizer.sanitizePath("a\\b\\c.ts"))
    }

    @Test fun sanitizeHostAcceptsOnlyRealHosts() {
        assertEquals("github.com", AuditSanitizer.sanitizeHost("GitHub.com"))
        assertNull(AuditSanitizer.sanitizeHost("changelog.md"))
        assertNull(AuditSanitizer.sanitizeHost("index.ts"))
        assertNull(AuditSanitizer.sanitizeHost("not a host"))
        assertNull(AuditSanitizer.sanitizeHost(""))
    }
}
