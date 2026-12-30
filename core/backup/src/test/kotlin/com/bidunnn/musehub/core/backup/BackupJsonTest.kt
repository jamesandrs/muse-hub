package com.bidunnn.musehub.core.backup

import com.bidunnn.musehub.core.database.ApprovalCategory
import com.bidunnn.musehub.core.database.ApprovalDecision
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupJsonTest {

    @Test
    fun compactJsonOmitsDefaultsAndNulls() {
        val payload = BackupPayload(
            accounts = listOf(BackupAccount(id = "a", displayName = "A", profileKey = "mh_a", createdAtMs = 1L)),
        )
        val json = BackupJson.encodeToString(payload)
        assertFalse(json.contains("\"isSleeping\""))
        assertFalse(json.contains("\"folderId\""))
        assertFalse(json.contains("\"includeSubdomains\""))
    }

    @Test
    fun compactJsonRoundTripsOldDefaultedPayload() {
        val raw = """
            {
              "schemaVersion": 1,
              "accounts": [
                {"id":"a","displayName":"A","profileKey":"mh_a","createdAtMs":1}
              ],
              "approvalRules": [
                {"id":"r1","accountId":"a","category":"BROWSE","hostPattern":"example.com","createdAtMs":2}
              ]
            }
        """.trimIndent()
        val payload = BackupJson.decodeFromString<BackupPayload>(raw)
        assertEquals(1, payload.accounts.size)
        val account = payload.accounts.single()
        assertEquals("a", account.id)
        assertEquals("mh_a", account.profileKey)
        assertEquals(1L, account.createdAtMs)
        assertFalse(account.isSleeping)
        assertNull(account.folderId)
        assertEquals(1, payload.approvalRules.size)
        val rule = payload.approvalRules.single()
        assertFalse(rule.includeSubdomains)
        assertEquals(ApprovalCategory.BROWSE, rule.category)
        assertEquals(ApprovalDecision.ALWAYS_ALLOW.name, rule.decision)
        assertTrue(payload.secrets.isEmpty())
    }
}
