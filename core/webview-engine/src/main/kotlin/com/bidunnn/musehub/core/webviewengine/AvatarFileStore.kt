package com.bidunnn.musehub.core.webviewengine

import android.content.Context
import android.graphics.BitmapFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AvatarFileStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val dir: File get() = File(context.noBackupFilesDir, "avatars").also { it.mkdirs() }

    fun fileFor(accountId: String): File = File(dir, "${safeName(accountId)}.img")

    fun exists(accountId: String): Boolean {
        val f = fileFor(accountId)
        return f.isFile && f.length() > 0
    }

    fun readBytes(accountId: String): ByteArray? {
        val f = fileFor(accountId)
        if (!f.isFile) return null
        return runCatching { f.readBytes() }.getOrNull()
    }

    fun writeIfValid(accountId: String, bytes: ByteArray): String? {
        if (!AvatarCachePolicy.validateImageBytes(bytes)) return null
        val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return null
        val ok = bitmap.width > 0 && bitmap.height > 0
        bitmap.recycle()
        if (!ok) return null
        val target = fileFor(accountId)
        val tmp = File(dir, "${safeName(accountId)}.tmp")
        return try {
            FileOutputStream(tmp).use {
                it.write(bytes)
                it.fd.sync()
            }
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    return null
                }
            }
            target.absolutePath
        } catch (_: Exception) {
            tmp.delete()
            null
        }
    }

    fun saveCustomAvatar(accountId: String, bytes: ByteArray): String? = writeIfValid(accountId, bytes)

    fun delete(accountId: String) {
        try { fileFor(accountId).delete() } catch (_: Exception) {}
        try { File(dir, "${safeName(accountId)}.tmp").delete() } catch (_: Exception) {}
    }

    private fun safeName(accountId: String): String =
        accountId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "unknown" }
}
