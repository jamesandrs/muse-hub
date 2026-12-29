package com.bidunnn.musehub.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlotAllocatorTest {
    @Test fun picksLowestUnusedSlotAndRejectsWhenFull() {
        assertEquals(1, SlotAllocator.allocateLowestUnused(emptyList()))
        assertEquals(2, SlotAllocator.allocateLowestUnused(listOf(1, 3, 4)))
        assertNull(SlotAllocator.allocateLowestUnused((1..8).toList()))
        assertEquals(18191, SlotAllocator.portForSlot(1))
        assertEquals(18198, SlotAllocator.portForSlot(8))
    }
}
