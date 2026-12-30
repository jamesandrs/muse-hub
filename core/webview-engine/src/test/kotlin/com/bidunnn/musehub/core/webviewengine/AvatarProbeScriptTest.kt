package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarProbeScriptTest {
    @Test fun capturesCurrentAvatarSlotAtAvatarSize() {
        val js = AvatarProbeScript.build()
        assertTrue(js.contains("[data-hatch-avatar-slot=\"current\"]"))
        assertTrue(js.contains("96"))
        assertTrue(js.contains("image/webp"))
        assertTrue(js.contains("{avatar:"))
    }
}
