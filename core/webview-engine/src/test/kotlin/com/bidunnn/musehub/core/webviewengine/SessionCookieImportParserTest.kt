package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.common.AppResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCookieImportParserTest {

    @Test fun parsesCookieEditorArrayFormat() {
        val json = """[{"name":"hatch_sess","value":"secretTok123","domain":".muse.ai","path":"/","secure":true,"httpOnly":true},{"name":"c_user","value":"42","domain":".facebook.com","path":"/","secure":true}]"""
        val list = (SessionCookieImportParser.parse(json) as AppResult.Success).value
        assertEquals(2, list.size)
        assertEquals("hatch_sess", list[0].name)
        assertEquals("https://muse.ai", list[0].targetHttpsUrl())
        assertTrue(list[0].toSetCookieHeader().contains("HttpOnly"))
        assertEquals("https://facebook.com", list[1].targetHttpsUrl())
        val summary = SessionCookieImportParser.summarize(list)
        assertTrue(summary.contains("hatch_sess"))
        assertFalse("Summary must never leak cookie values", summary.contains("secretTok123"))
    }

    @Test fun parsesWrappedObjectAndFlatCookieMap() {
        val wrapped = """{"cookies":[{"name":"hatch_sess","value":"abc","domain":".muse.ai"}]}"""
        val wList = (SessionCookieImportParser.parse(wrapped) as AppResult.Success).value
        assertEquals(1, wList.size)
        assertEquals("hatch_sess", wList[0].name)

        val flat = """{"hatch_sess":"xyz","hatch_native_auth_device":"dev1"}"""
        val fList = (SessionCookieImportParser.parse(flat) as AppResult.Success).value
        assertEquals(2, fList.size)
        assertTrue(fList.first { it.name == "hatch_sess" }.httpOnly)
    }

    private fun sessionCookie(raw: String): ImportedCookie {
        val parsed = SessionCookieImportParser.parse(raw)
        assertTrue("expected success for input", parsed is AppResult.Success)
        val list = (parsed as AppResult.Success).value
        assertEquals(1, list.size)
        return list[0]
    }

    @Test fun parseSessionIdAcceptsPlainKeyValueAndJson() {
        assertEquals("ses_abc123", (SessionCookieImportParser.parseSessionId("session=ses_abc123") as AppResult.Success).value)
        assertEquals("ses_abc123", (SessionCookieImportParser.parseSessionId("""{"session":"ses_abc123"}""") as AppResult.Success).value)
        assertEquals("ses_abc123", (SessionCookieImportParser.parseSessionId("  session = ses_abc123  ") as AppResult.Success).value)
        val cookie = sessionCookie("session=ses_abc123")
        assertEquals("hatch_sess", cookie.name)
        assertEquals("ses_abc123", cookie.value)
        assertTrue(cookie.httpOnly)
        assertTrue(cookie.secure)
        assertEquals("ses_abc123", sessionCookie("""{"session":"ses_abc123"}""").value)
        assertEquals("ses_abc123", sessionCookie("\n\n  session=ses_abc123 \n").value)
        assertEquals("ses_abc123", sessionCookie("{\n  \"session\": \"ses_abc123\"\n}").value)
    }

    @Test fun parseSessionIdRejectsBareEmptyAndMalformed() {
        val invalid = listOf(
            "", "  \n ", "ses_abc123", "session=", "session=  ", "session=abc123",
            "session=ses_abc123; Evil=1", "session=ses_abc def", "session=ses_abc123\nextra",
            """{"session":""}""", """{"session":"abc123"}""", """{"session":123}""",
            """{"session":"ses_abc def"}""", """{"session":"ses_abc;Evil=1"}""",
            """{"session":"ses_abc\ndef"}""", "not a session", "session:ses_abc123",
        )
        for (raw in invalid) {
            val res = SessionCookieImportParser.parseSessionId(raw)
            assertTrue("expected failure for <$raw>, got $res", res is AppResult.Failure)
            val msg = (res as AppResult.Failure).error.message
            assertTrue("actionable msg for <$raw>: $msg", msg.contains("session=ses_"))
        }
        assertTrue(SessionCookieImportParser.parse("ses_abc123") is AppResult.Failure)
        assertTrue(SessionCookieImportParser.parse("session=abc123") is AppResult.Failure)
    }

    @Test fun rejectsInvalidJsonEmptyAndStripsInjectionChars() {
        assertTrue(SessionCookieImportParser.parse("") is AppResult.Failure)
        assertTrue(SessionCookieImportParser.parse("[]") is AppResult.Failure)
        val inj = """[{"name":"hatch_sess","value":"ok; Evil=1","domain":".muse.ai"}]"""
        val list = (SessionCookieImportParser.parse(inj) as AppResult.Success).value
        assertFalse(list[0].value.contains(";"))
    }
}
