package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.database.IsolationMode

object IsolationModeGuard {
    fun canOpenInSharedPool(mode: IsolationMode): Boolean = mode == IsolationMode.SHARED_POOL

    fun blockedMessage(accountName: String): String =
        "$accountName uses Dedicated Slot isolation. Dedicated :slotN processes activate in Milestone 3 so cookies are never stranded in the shared pool."
}
