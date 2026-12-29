package com.bidunnn.musehub.core.backup

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.SkillKind
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MwbImporterTest {

    @Test fun opensAndroidMuseAndroid1ArchiveAndRejectsWrongPassword() {
        val pass = "katasandi123"
        val plainBytes = ByteArrayOutputStream().also { bos ->
            DataOutputStream(bos).use { out ->
                fun w(s: String) { val b = s.toByteArray(); out.writeInt(b.size); out.write(b) }
                out.writeInt(1); w("Personal"); w("work"); out.writeBoolean(true)
                out.writeInt(0)
                out.writeInt(1); out.writeBoolean(true); w("PR Review"); w("Check diffs"); w("desc")
            }
        }.toByteArray()
        val salt = ByteArray(16) { (it + 1).toByte() }
        val nonce = ByteArray(12) { (it + 9).toByte() }
        val key = MwbImporter.derivePbkdf2(pass.toCharArray(), salt)
        val ct = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(MwbImporter.ANDROID_HEADER)
            doFinal(plainBytes)
        }
        val archiveBytes = MwbImporter.ANDROID_HEADER + salt + nonce + ct
        val res = (MwbImporter.open(archiveBytes, pass.toCharArray()) as AppResult.Success).value
        assertEquals(MwbFormat.ANDROID_V1, res.format)
        assertEquals("Personal", res.accounts[0].name)
        assertTrue(res.accounts[0].pinned)
        assertEquals(SkillKind.SKILL, res.entries[0].kind)
        assertEquals("PR Review", res.entries[0].name)
        assertTrue(MwbImporter.open(archiveBytes, "wrongpass123".toCharArray()) is AppResult.Failure)
    }

    @Test fun opensDesktopMwb1Argon2idArchiveAndCookies() {
        val pass = "kata sandi panjang"
        val json = """{"accounts":[{"id":"acc1","name":"Studio","pinned":true}],"skills":[{"name":"Review","body":"Check PRs"}],"prompts":[{"title":"TLDR","body":"Summarize"}],"cookies":{"acc1":[{"name":"hatch_sess","value":"tok99","domain":".muse.ai","path":"/","secure":true,"http_only":true}]}}"""
        val salt = ByteArray(16) { (it + 3).toByte() }
        val nonce = ByteArray(12) { (it + 5).toByte() }
        val key = MwbImporter.deriveArgon2id(pass.toByteArray(Charsets.UTF_8), salt)
        val ct = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            doFinal(json.toByteArray(Charsets.UTF_8))
        }
        val archiveBytes = MwbImporter.DESKTOP_MAGIC + salt + nonce + ct
        val res = (MwbImporter.open(archiveBytes, pass.toCharArray()) as AppResult.Success).value
        assertEquals(MwbFormat.DESKTOP_MWB1, res.format)
        assertEquals("Studio", res.accounts[0].name)
        assertEquals(2, res.entries.size)
        assertEquals("hatch_sess", res.cookiesByAccountId["acc1"]?.first()?.name)
        assertTrue(MwbImporter.open(archiveBytes, "wrong passphrase".toCharArray()) is AppResult.Failure)
        assertTrue(MwbImporter.open("not-mwb".toByteArray(), pass.toCharArray()) is AppResult.Failure)
    }
}
