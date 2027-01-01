package com.bidunnn.musehub

import com.bidunnn.musehub.core.database.AccountEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchSelectionTest {

    private fun account(id: String, watched: Boolean, sleeping: Boolean) = AccountEntity(
        id = id,
        displayName = id,
        profileKey = "mh_$id",
        isWatched = watched,
        isSleeping = sleeping,
        createdAtMs = 1L,
    )

    @Test fun selectsOnlyWatchedNonSleepingAccounts() {
        val accounts = listOf(
            account("a", watched = true, sleeping = false),
            account("b", watched = false, sleeping = false),
            account("c", watched = true, sleeping = true),
            account("d", watched = false, sleeping = true),
        )
        assertEquals(listOf("a"), MuseHubWatchService.watchedAccountIds(accounts))
    }

    @Test fun returnsEmptyWhenNothingWatched() {
        assertEquals(
            emptyList<String>(),
            MuseHubWatchService.watchedAccountIds(listOf(account("b", watched = false, sleeping = false))),
        )
    }
}
