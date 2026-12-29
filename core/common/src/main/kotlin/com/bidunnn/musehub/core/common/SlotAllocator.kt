package com.bidunnn.musehub.core.common

object SlotAllocator {
    const val MAX_SLOTS = 8
    const val BASE_PROXY_PORT = 18190

    fun allocateLowestUnused(usedSlots: Collection<Int>, maxSlots: Int = MAX_SLOTS): Int? {
        val used = usedSlots.toSet()
        return (1..maxSlots).firstOrNull { it !in used }
    }

    fun portForSlot(slotIndex: Int): Int {
        require(slotIndex in 1..MAX_SLOTS) { "Slot index out of range: $slotIndex" }
        return BASE_PROXY_PORT + slotIndex
    }
}
