package com.bidunnn.musehub.core.ui.feedback

import android.widget.Toast
import org.junit.Assert.assertEquals
import org.junit.Test

class ToastManagerTest {

    @Test
    fun successAndInfoUseShortToastDuration() {
        assertEquals(Toast.LENGTH_SHORT, ToastDurations.forSeverity(ToastSeverity.SUCCESS))
        assertEquals(Toast.LENGTH_SHORT, ToastDurations.forSeverity(ToastSeverity.INFO))
    }

    @Test
    fun warningAndErrorUseLongToastDuration() {
        assertEquals(Toast.LENGTH_LONG, ToastDurations.forSeverity(ToastSeverity.WARNING))
        assertEquals(Toast.LENGTH_LONG, ToastDurations.forSeverity(ToastSeverity.ERROR))
    }
}
