package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SecretRedactor
import com.bidunnn.musehub.core.security.InMemorySecretVault
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileNetworkIsolationTest {
    private val accountA = "11111111-1111-4111-8111-111111111111"
    private val accountB = "22222222-2222-4222-8222-222222222222"

    @Test fun accountsKeepDistinctConfAndWarpCredentials() = runTest {
        val vault = InMemorySecretVault()
        val store = ProfileNetworkBindingStore(vault)
        val warp = WarpIdentityManager(vault)

        store.saveConf(accountA, "a-sg.conf", "[Interface]\nPrivateKey = A_SECRET\n[Peer]\nEndpoint = a:2408")
        store.saveConf(accountB, "b-jp.conf", "[Interface]\nPrivateKey = B_SECRET\n[Peer]\nEndpoint = b:2408")
        warp.saveIdentity(accountA, WarpIdentityRecord("A1", "privA", "engage:2408"))
        warp.saveIdentity(accountB, WarpIdentityRecord("B2", "privB", "engage:2408"))
        warp.saveRegistration(accountA, WarpRegistration("devA", "privA", "peerA", "172.16.0.2", null, "engage:2408"))
        warp.saveRegistration(accountB, WarpRegistration("devB", "privB", "peerB", "172.16.0.3", null, "engage:2408"))

        val confA = (store.loadActiveConf(accountA) as AppResult.Success).value
        val confB = (store.loadActiveConf(accountB) as AppResult.Success).value
        assertEquals("a-sg.conf", confA?.fileName)
        assertEquals("b-jp.conf", confB?.fileName)
        assertTrue(confA!!.confText.contains("A_SECRET"))
        assertFalse(confA.confText.contains("B_SECRET"))
        assertTrue(confB!!.confText.contains("B_SECRET"))

        assertEquals("devA", warp.loadRegistration(accountA)?.deviceId)
        assertEquals("devB", warp.loadRegistration(accountB)?.deviceId)
        assertEquals("A1", warp.loadIdentity(accountA)?.deviceTag)
        assertEquals("B2", warp.loadIdentity(accountB)?.deviceTag)
    }

    @Test fun logoutThenReloginRestoresPreviouslySelectedConf() = runTest {
        val vault = InMemorySecretVault()
        val store = ProfileNetworkBindingStore(vault)
        store.saveConf(accountA, "tokyo.conf", "[Interface]\nPrivateKey = KEEP\n[Peer]\nEndpoint = jp:2408")

        assertTrue(store.onSessionCleared(accountA) is AppResult.Success)
        val restored = (store.loadActiveConf(accountA) as AppResult.Success).value
        assertNotNull(restored)
        assertEquals("tokyo.conf", restored?.fileName)
        assertTrue(restored!!.confText.contains("KEEP"))
    }

    @Test fun accountWithoutConfBehavesCleanly() = runTest {
        val store = ProfileNetworkBindingStore(InMemorySecretVault())
        val loaded = store.loadActiveConf(accountA)
        assertTrue(loaded is AppResult.Success)
        assertNull((loaded as AppResult.Success).value)
        assertNull(store.maskedWarpPlusLicense(accountA).getOrNull())
    }

    @Test fun resetWarpIdentityAffectsOnlyTargetAccount() = runTest {
        val vault = InMemorySecretVault()
        val warp = WarpIdentityManager(vault)
        val store = ProfileNetworkBindingStore(vault)
        warp.saveIdentity(accountA, WarpIdentityRecord("A1", "privA", "engage:2408"))
        warp.saveRegistration(accountA, WarpRegistration("devA", "privA", "peerA", "172.16.0.2", null, "engage:2408"))
        warp.saveIdentity(accountB, WarpIdentityRecord("B2", "privB", "engage:2408"))
        warp.saveRegistration(accountB, WarpRegistration("devB", "privB", "peerB", "172.16.0.3", null, "engage:2408"))
        store.saveConf(accountB, "b.conf", "[Interface]\nPrivateKey = B\n[Peer]\nEndpoint = b:2408")

        assertTrue(warp.resetIdentity(accountA) is AppResult.Success)
        assertNull(warp.loadIdentity(accountA))
        assertNull(warp.loadRegistration(accountA))
        assertEquals("B2", warp.loadIdentity(accountB)?.deviceTag)
        assertEquals("devB", warp.loadRegistration(accountB)?.deviceId)
        assertEquals("b.conf", (store.loadActiveConf(accountB) as AppResult.Success).value?.fileName)
    }

    @Test fun malformedAccountIdsAreRejectedInsteadOfUsingGlobalKey() = runTest {
        val vault = InMemorySecretVault()
        val store = ProfileNetworkBindingStore(vault)
        val warp = WarpIdentityManager(vault)
        listOf("", "  ", "short", "1234567", "../evil", "a/b", "*", "account with space").forEach { bad ->
            assertTrue(AccountSecretKeys.requireAccountUuid(bad) is AppResult.Failure)
            assertTrue(store.saveConf(bad, "x.conf", "[Interface]\n[Peer]") is AppResult.Failure)
            assertTrue(store.loadActiveConf(bad) is AppResult.Failure)
            assertTrue(warp.saveIdentity(bad, WarpIdentityRecord("x", "y", "z")) is AppResult.Failure)
        }
        assertTrue(vault.listRefs().isEmpty())
    }

    @Test fun warpPlusLicenseIsStoredEncryptedMaskedAndNeverExposed() = runTest {
        val vault = InMemorySecretVault()
        val store = ProfileNetworkBindingStore(vault)
        val raw = "a1B2c3D4-e5F6g7H8-i9J0k1L2"
        assertTrue(store.saveWarpPlusLicense(accountA, raw) is AppResult.Success)
        val masked = (store.maskedWarpPlusLicense(accountA) as AppResult.Success).value
        assertNotNull(masked)
        assertFalse(masked!!.contains("a1B2c3D4"))
        assertTrue(masked.endsWith("k1L2"))
        val stored = (vault.get(AccountSecretKeys.warpPlusLicenseRef(accountA)) as AppResult.Success).value
        assertEquals(raw, stored)
    }

    @Test fun secretRedactorMasksConfPrivateKeyWarpPlusAndProxyPassword() {
        val conf = "[Interface]\nPrivateKey = TOP_SECRET_KEY\n[Peer]\nEndpoint = 1.2.3.4:2408"
        val redactedConf = SecretRedactor.redact(conf)
        assertFalse(redactedConf.contains("TOP_SECRET_KEY"))
        assertTrue(redactedConf.contains("[REDACTED]"))

        val license = "a1B2c3D4-e5F6g7H8-i9J0k1L2"
        assertFalse(SecretRedactor.redact("license=$license").contains(license))

        val proxy = "socks5://user:hunter2pass@127.0.0.1:1080"
        assertFalse(SecretRedactor.redact(proxy).contains("hunter2pass"))
    }

    @Test fun sameConfSavedForTwoAccountsSharesConfigId() = runTest {
        val vault = InMemorySecretVault()
        val store = ProfileNetworkBindingStore(vault)
        val conf = "[Interface]\nPrivateKey = SHARED\n[Peer]\nEndpoint = sg:2408"
        store.saveConf(accountA, "shared.conf", conf)
        store.saveConf(accountB, "shared-copy.conf", conf)
        val idA = (store.loadActiveConf(accountA) as AppResult.Success).value?.configId
        val idB = (store.loadActiveConf(accountB) as AppResult.Success).value?.configId
        assertNotNull(idA)
        assertEquals(idA, idB)
        assertTrue(idA!!.startsWith("cfg_"))
    }

    @Test fun loadAllConfBindingsReturnsBothAccountsAndSkipsInvalid() = runTest {
        val vault = InMemorySecretVault()
        val store = ProfileNetworkBindingStore(vault)
        store.saveConf(accountA, "a.conf", "[Interface]\nPrivateKey = A\n[Peer]\nEndpoint = a:2408")
        store.saveConf(accountB, "b.conf", "[Interface]\nPrivateKey = B\n[Peer]\nEndpoint = b:2408")
        val all = store.loadAllConfBindings(listOf(accountA, accountB, "bad-id", ""))
        assertEquals(2, all.size)
        assertEquals("a.conf", all[accountA]?.fileName)
        assertEquals("b.conf", all[accountB]?.fileName)
        val empty = store.loadAllConfBindings(emptyList())
        assertTrue(empty.isEmpty())
    }

    @Test fun cloneConfToSeparateConfigGivesActingAccountNewIdOthersKeepOld() = runTest {
        val vault = InMemorySecretVault()
        val store = ProfileNetworkBindingStore(vault)
        val conf = "[Interface]\nPrivateKey = SHARED\n[Peer]\nEndpoint = sg:2408"
        store.saveConf(accountA, "shared.conf", conf)
        store.saveConf(accountB, "shared.conf", conf)
        val idBbefore = (store.loadActiveConf(accountB) as AppResult.Success).value?.configId
        val cloned = store.cloneConfToSeparateConfig(accountA)
        assertTrue(cloned is AppResult.Success)
        val idAafter = (cloned as AppResult.Success).value?.configId
        val idBafter = (store.loadActiveConf(accountB) as AppResult.Success).value?.configId
        assertNotNull(idAafter)
        assertNotEquals(idBbefore, idAafter)
        assertEquals(idBbefore, idBafter)
        assertEquals("shared.conf", (cloned as AppResult.Success).value?.fileName)
        assertTrue((cloned as AppResult.Success).value?.confText?.contains("SHARED") == true)
    }

    @Test fun legacyBindingWithoutConfigIdDecodesToDeterministicLegacyIdAndGroups() = runTest {
        val vault = InMemorySecretVault()
        val store = ProfileNetworkBindingStore(vault)
        val confA = "[Interface]\nPrivateKey = LEG\n[Peer]\nEndpoint = sg:2408"
        val escaped = confA.replace("\n", "\\n").replace("\"", "\\\"")
        vault.put(AccountSecretKeys.confBindingRef(accountA), """{"fileName":"leg.conf","confText":"$escaped"}""")
        vault.put(AccountSecretKeys.confBindingRef(accountB), """{"fileName":"leg.conf","confText":"$escaped"}""")
        val idA = (store.loadActiveConf(accountA) as AppResult.Success).value?.configId
        val idB = (store.loadActiveConf(accountB) as AppResult.Success).value?.configId
        assertNotNull(idA)
        assertEquals(idA, idB)
        assertTrue(idA!!.startsWith("legacy_"))
        val resaved = store.saveConf(accountA, "leg.conf", confA)
        assertTrue(resaved is AppResult.Success)
        val idAfter = (store.loadActiveConf(accountA) as AppResult.Success).value?.configId
        assertEquals(idA, idAfter)
    }

    @Test fun fingerprintIgnoresCrlfAndTrailingSpacesButTracksContent() = runTest {
        val base = "[Interface]\nPrivateKey = K\n[Peer]\nEndpoint = sg:2408"
        val crlf = base.replace("\n", "\r\n")
        val trailing = base.split("\n").joinToString("\n") { it + "   " } + "\n\n\n"
        assertEquals(TunnelConfigIdentity.fingerprint(base), TunnelConfigIdentity.fingerprint(crlf))
        assertEquals(TunnelConfigIdentity.fingerprint(base), TunnelConfigIdentity.fingerprint(trailing))
        val changed = base.replace("PrivateKey = K", "PrivateKey = K2")
        assertNotEquals(TunnelConfigIdentity.fingerprint(base), TunnelConfigIdentity.fingerprint(changed))
        assertTrue(TunnelConfigIdentity.newConfigId().startsWith("cfg_"))
    }
}
