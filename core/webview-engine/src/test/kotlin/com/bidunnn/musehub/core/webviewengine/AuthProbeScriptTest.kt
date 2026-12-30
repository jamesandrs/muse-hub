package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthProbeScriptTest {
    @Test fun probesLoginPaneAndChatComposerWithoutReadingSecrets() {
        val js = AuthProbeScript.build()
        assertTrue(js.contains("native-auth-access-pane"))
        assertTrue(js.contains("input[type=\"password\"]"))
        assertTrue(js.contains("hatch-side-chats-panel-content"))
        assertTrue(js.contains("login"))
        assertTrue(js.contains("chat"))
        assertTrue(js.contains("checkVisibility"))
        assertFalse("Must never read password values", js.contains(".value"))
    }
}
