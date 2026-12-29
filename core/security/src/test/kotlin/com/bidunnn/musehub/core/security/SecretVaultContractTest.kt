package com.bidunnn.musehub.core.security

import com.bidunnn.musehub.core.common.AppResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretVaultContractTest {

    @Test
    fun crudAndValidationBehaveCleanly() = runTest {
        val vault: SecretVault = InMemorySecretVault()
        assertNull((vault.get("proxy:main") as AppResult.Success).value)
        assertTrue(vault.put("proxy:main", "s3cr3t") is AppResult.Success)
        assertTrue(vault.contains("proxy:main"))
        assertEquals("s3cr3t", (vault.get("proxy:main") as AppResult.Success).value)
        assertEquals(setOf("proxy:main"), vault.listRefs())

        assertTrue(vault.put("proxy:main", "rotated") is AppResult.Success)
        assertEquals("rotated", (vault.get("proxy:main") as AppResult.Success).value)

        assertTrue(vault.remove("proxy:main") is AppResult.Success)
        assertFalse(vault.contains("proxy:main"))

        assertTrue(vault.put("", "bad") is AppResult.Failure)
        assertTrue(vault.put("bad/path/../ref", "bad") is AppResult.Failure)
    }
}
