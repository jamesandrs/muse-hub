package com.bidunnn.musehub.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvatarDataUrlTest {
    @Test fun extractsPayloadFromImageDataUrl() {
        assertEquals("AAAA", AvatarDataUrl.parse("data:image/webp;base64,AAAA"))
    }

    @Test fun rejectsNonImageAndNonBase64Inputs() {
        listOf(
            "https://muse.ai/avatar.png",
            "data:text/plain;base64,AAAA",
            "data:image/webp;base64,",
            "data:image/webp;base64,!!!",
            "   ",
            null,
        ).forEach { input ->
            assertNull("Expected null for [$input]", AvatarDataUrl.parse(input))
        }
    }

    @Test fun initialsFallbackReachableWhenDecodeReturnsNull() {
        assertNull(AvatarDataUrl.decodeOrNull("https://muse.ai/avatar.png"))
        assertNull(AvatarDataUrl.decodeOrNull(null))
    }
}
