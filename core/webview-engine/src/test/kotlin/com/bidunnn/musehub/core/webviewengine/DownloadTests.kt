package com.bidunnn.musehub.core.webviewengine

import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadTests {
    @Test fun parsesRfc5987AndPreservesRealExtension() {
        val q = 39.toChar()
        val cd = "attachment; filename*=UTF-8$q$q" + "tokyo%20memo.pdf"
        assertEquals("tokyo memo.pdf", DownloadFilenameSanitizer.resolveFilename(cd, "blob:https://muse.ai/123", "application/pdf"))
    }
    @Test fun blocksTraversalAndReplacesDownloadBin() {
        val safe = DownloadFilenameSanitizer.sanitize("../../evil/report.pdf")
        assertFalse(safe.contains(".."))
        assertFalse(safe.contains("/"))
        assertEquals("muse_download.png", DownloadFilenameSanitizer.resolveFilename("filename=download.bin", "data:image/png;base64,AA", "image/png"))
    }
    @Test fun deduplicatesCollisions() {
        assertEquals("spec (2).pdf", DownloadFilenameSanitizer.resolveFilename("filename=spec.pdf", "https://muse.ai/spec.pdf", "application/pdf", setOf("spec.pdf", "spec (1).pdf")))
    }
    @Test fun assemblesChunkedBase64AndRejectsOverflowOrOutOfOrder() {
        val acc = ChunkedDownloadAccumulator(maxBytes = 10)
        val c0 = Base64.getEncoder().encodeToString("hello".toByteArray())
        val c1 = Base64.getEncoder().encodeToString("world".toByteArray())
        assertTrue(acc.append(index = 0, base64Chunk = c0).isSuccess)
        assertTrue(acc.append(index = 2, base64Chunk = c1).isFailure)
        assertTrue(acc.append(index = 0, base64Chunk = c0).isFailure)
        assertTrue(acc.append(index = 1, base64Chunk = c1).isSuccess)
        assertArrayEquals("helloworld".toByteArray(), acc.finish())
        val over = ChunkedDownloadAccumulator(maxBytes = 4)
        assertTrue(over.append(index = 0, base64Chunk = c0).isFailure)
    }
}
