package com.bidunnn.musehub.feature.hub

import com.bidunnn.musehub.core.database.AccountEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HubFiltersTest {
    private fun acc(id: String, name: String, folder: String? = null, pinned: Boolean = false, sleep: Boolean = false, region: String = "sg-sin") =
        AccountEntity(id = id, displayName = name, folderId = folder, profileKey = "mh_$id", isPinnedKeepAlive = pinned, isSleeping = sleep, regionPresetId = region, createdAtMs = 0L)

    @Test
    fun filtersByCategoryAndQuery() {
        val list = listOf(
            acc("1", "Main", folder = "work", pinned = true, region = "us-nyc"),
            acc("2", "Archive", sleep = true, region = "sg-sin"),
        )
        assertEquals(listOf("1"), HubFilters.apply(list, HubFilter.Pinned, "").map { it.id })
        assertEquals(listOf("2"), HubFilters.apply(list, HubFilter.Sleeping, "").map { it.id })
        assertEquals(listOf("1"), HubFilters.apply(list, HubFilter.Folder("work"), "").map { it.id })
        assertEquals(listOf("1"), HubFilters.apply(list, HubFilter.All, "us-nyc").map { it.id })
    }

    @Test
    fun enforcesMaxFourKeepAlivePins() {
        val four = (1..4).map { acc("$it", "A$it", pinned = true) }
        assertFalse(HubFilters.canPinAnother(four))
        assertTrue(HubFilters.canPinAnother(four.drop(1)))
    }
}
