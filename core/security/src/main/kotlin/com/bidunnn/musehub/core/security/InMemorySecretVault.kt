package com.bidunnn.musehub.core.security

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class InMemorySecretVault : SecretVault {
    private val mutex = Mutex()
    private val store = linkedMapOf<String, String>()

    override suspend fun put(ref: String, secret: String): AppResult<Unit> = mutex.withLock {
        validateSecretRef(ref)?.let { return AppResult.Failure(AppError.Validation(it)) }
        store[ref] = secret
        AppResult.Success(Unit)
    }

    override suspend fun get(ref: String): AppResult<String?> = mutex.withLock {
        validateSecretRef(ref)?.let { return AppResult.Failure(AppError.Validation(it)) }
        AppResult.Success(store[ref])
    }

    override suspend fun remove(ref: String): AppResult<Unit> = mutex.withLock {
        validateSecretRef(ref)?.let { return AppResult.Failure(AppError.Validation(it)) }
        store.remove(ref)
        AppResult.Success(Unit)
    }

    override suspend fun contains(ref: String): Boolean = mutex.withLock {
        store.containsKey(ref)
    }

    override suspend fun listRefs(): Set<String> = mutex.withLock {
        store.keys.toSet()
    }
}
