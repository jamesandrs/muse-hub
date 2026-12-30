package com.bidunnn.musehub.core.ui.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ToastManagerTest {

    @Test
    fun severityTimeoutsMatchSpec() {
        assertEquals(3_000L, ToastDurations.forSeverity(ToastSeverity.SUCCESS))
        assertEquals(4_000L, ToastDurations.forSeverity(ToastSeverity.INFO))
        assertEquals(5_000L, ToastDurations.forSeverity(ToastSeverity.WARNING))
        assertEquals(6_000L, ToastDurations.forSeverity(ToastSeverity.ERROR))
    }

    @Test
    fun criticalToastRequiresAcknowledgmentAndClearsNonCritical() {
        val manager = ToastManager()
        manager.show("Saved", ToastSeverity.SUCCESS)
        manager.show("Heads up", ToastSeverity.INFO)
        assertEquals(2, manager.toasts.value.size)

        val id = manager.show("Import failed", ToastSeverity.ERROR, requiresAcknowledgment = true)
        val toasts = manager.toasts.value
        assertEquals(1, toasts.size)
        val critical = toasts.single()
        assertEquals(id, critical.id)
        assertTrue(critical.requiresAcknowledgment)
        assertEquals(0L, critical.durationMillis)

        manager.dismiss(id)
        assertTrue(manager.toasts.value.isEmpty())
    }

    @Test
    fun nonCriticalToastRejectsAction() {
        val manager = ToastManager()
        try {
            manager.show("Saved", ToastSeverity.SUCCESS, action = ToastAction("Undo") {})
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun duplicateTextAndSeverityIsCoalesced() {
        val manager = ToastManager()
        manager.show("Saved", ToastSeverity.SUCCESS)
        manager.show("Saved", ToastSeverity.SUCCESS)
        assertEquals(1, manager.toasts.value.size)
    }
}
