package com.bidunnn.musehub.core.backup

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPassphraseWipeTest {

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun passphraseWipedWhenCancelledWaitingForOperationMutex() = runTest {
        val mutex = Mutex()
        mutex.lock()
        val passphrase = "secret".toCharArray()
        val job = launch {
            withWipedPassphrase(passphrase, mutex) { }
        }
        runCurrent()
        job.cancelAndJoin()
        assertTrue(passphrase.all { it == '\u0000' })
        mutex.unlock()
    }

    @Test
    fun passphraseWipedAfterSuccessfulLockedOperation() = runTest {
        val mutex = Mutex()
        val passphrase = "secret".toCharArray()
        val result = withWipedPassphrase(passphrase, mutex) { "ok" }
        assertEquals("ok", result)
        assertTrue(passphrase.all { it == '\u0000' })
    }
}
