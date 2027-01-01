package com.bidunnn.musehub.core.networkvpn

object SlotAllocator {
    fun portForSlot(slotIndex: Int): Int = 18190 + slotIndex
    fun hostForSlot(): String = "127.0.0.1"
}
