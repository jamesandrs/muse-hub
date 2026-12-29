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

    @Test fun rejectsInvalidJsonEmptyAndStripsInjectionChars() {
        assertTrue(SessionCookieImportParser.parse("") is AppResult.Failure)
        assertTrue(SessionCookieImportParser.parse("not json") is AppResult.Failure)
        assertTrue(SessionCookieImportParser.parse("[]") is AppResult.Failure)
        val inj = """[{"name":"hatch_sess","value":"ok; Evil=1","domain":".muse.ai"}]"""
        val list = (SessionCookieImportParser.parse(inj) as AppResult.Success).value
        assertFalse(list[0].value.contains(";"))
    }
}
