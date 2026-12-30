package com.bidunnn.musehub.core.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupProgressTest {

    @Test
    fun exportAndImportTitlesAreExact() {
        assertEquals(
            "Exporting backup...",
            BackupProgress(BackupOperation.EXPORT, BackupPhase.SNAPSHOT).title,
        )
        assertEquals(
            "Importing backup...",
            BackupProgress(BackupOperation.IMPORT, BackupPhase.READ).title,
        )
    }

    @Test
    fun phaseLabelsAreExact() {
        assertEquals("Reading local data", BackupPhase.SNAPSHOT.label)
        assertEquals("Encoding backup", BackupPhase.SERIALIZE.label)
        assertEquals("Encrypting backup", BackupPhase.ENCRYPT.label)
        assertEquals("Writing backup file", BackupPhase.WRITE.label)
        assertEquals("Reading backup file", BackupPhase.READ.label)
        assertEquals("Decrypting backup", BackupPhase.DECRYPT.label)
        assertEquals("Decoding backup", BackupPhase.PARSE.label)
        assertEquals("Checking restore plan", BackupPhase.PLAN.label)
        assertEquals("Applying database changes", BackupPhase.APPLY_DB.label)
        assertEquals("Restoring secrets", BackupPhase.APPLY_SECRETS.label)
        assertEquals("Restoring sessions", BackupPhase.RESTORE_COOKIES.label)
    }
}
