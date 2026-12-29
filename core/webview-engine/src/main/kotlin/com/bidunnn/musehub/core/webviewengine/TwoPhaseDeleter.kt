package com.bidunnn.musehub.core.webviewengine

import androidx.annotation.UiThread
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import com.bidunnn.musehub.core.database.PendingDeletionStore
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TwoPhaseDeleter @Inject constructor(
    private val pendingDeletionStore: PendingDeletionStore,
) {
    @UiThread
    suspend fun drainPendingDeletions(): Int {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return 0
        val pending = pendingDeletionStore.peekAll()
        if (pending.isEmpty()) return 0
        val store = ProfileStore.getInstance()
        var deleted = 0
        for (key in pending) {
            val removed = runCatching { store.deleteProfile(key) }.getOrDefault(false)
            if (removed || store.getProfile(key) == null) {
                pendingDeletionStore.remove(key)
                deleted++
            }
        }
        return deleted
    }
}
