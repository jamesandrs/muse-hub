package com.bidunnn.musehub.core.backup

enum class BackupOperation { EXPORT, IMPORT }

enum class BackupPhase(val label: String) {
    SNAPSHOT("Reading local data"),
    SERIALIZE("Encoding backup"),
    ENCRYPT("Encrypting backup"),
    WRITE("Writing backup file"),
    READ("Reading backup file"),
    DECRYPT("Decrypting backup"),
    PARSE("Decoding backup"),
    PLAN("Checking restore plan"),
    APPLY_DB("Applying database changes"),
    APPLY_SECRETS("Restoring secrets"),
    RESTORE_COOKIES("Restoring sessions"),
}

data class BackupProgress(
    val operation: BackupOperation,
    val phase: BackupPhase,
    val fraction: Float? = null,
)

val BackupProgress.title: String
    get() = when (operation) {
        BackupOperation.EXPORT -> "Exporting backup..."
        BackupOperation.IMPORT -> "Importing backup..."
    }
