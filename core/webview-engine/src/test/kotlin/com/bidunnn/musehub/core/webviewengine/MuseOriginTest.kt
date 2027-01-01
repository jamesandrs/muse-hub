package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MuseOriginTest {
    @Test fun museOriginsMatchWithOrWithoutSubdomain() {
        assertTrue(MuseOrigin.isMuseUrl("https://muse.ai/space/x"))
        assertTrue(MuseOrigin.isMuseUrl("https://space.muse.ai/x"))
        assertTrue(MuseOrigin.isMuseUrl("https://a.b.muse.ai:8443/path?q=1"))
    }

    @Test fun nonMuseHostsNeverMatch() {
        assertFalse(MuseOrigin.isMuseUrl("https://notmuse.ai/x"))
        assertFalse(MuseOrigin.isMuseUrl("https://muse.ai.evil.test/x"))
        assertFalse(MuseOrigin.isMuseUrl("https://museai.ai/x"))
        assertFalse(MuseOrigin.isMuseUrl("https://evil-muse.ai/x"))
    }

    @Test fun invalidOrBlankNeverMatch() {
        assertFalse(MuseOrigin.isMuseUrl(""))
        assertFalse(MuseOrigin.isMuseUrl("not a url"))
        assertFalse(MuseOrigin.isMuseUrl("ftp://muse.ai/x"))
    }
}
