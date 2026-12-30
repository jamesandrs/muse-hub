package com.bidunnn.musehub

import org.junit.Assert.assertEquals
import org.junit.Test

class FirstStartupPermissionsTest {

    @Test
    fun neitherGrantedRequestsNotificationsThenBackground() {
        assertEquals(
            listOf(StartupPermissionStep.NOTIFICATIONS, StartupPermissionStep.BACKGROUND),
            startupPermissionSteps(notificationsGranted = false, batteryOptimizationIgnored = false),
        )
    }

    @Test
    fun notificationsGrantedRequestsBackgroundOnly() {
        assertEquals(
            listOf(StartupPermissionStep.BACKGROUND),
            startupPermissionSteps(notificationsGranted = true, batteryOptimizationIgnored = false),
        )
    }

    @Test
    fun backgroundGrantedRequestsNotificationsOnly() {
        assertEquals(
            listOf(StartupPermissionStep.NOTIFICATIONS),
            startupPermissionSteps(notificationsGranted = false, batteryOptimizationIgnored = true),
        )
    }

    @Test
    fun bothGrantedRequestsNothing() {
        assertEquals(
            emptyList<StartupPermissionStep>(),
            startupPermissionSteps(notificationsGranted = true, batteryOptimizationIgnored = true),
        )
    }

    @Test
    fun stepIndexIsClampedWhenStepsShrink() {
        assertEquals(
            0,
            clampStartupStepIndex(stepIndex = 1, steps = listOf(StartupPermissionStep.BACKGROUND)),
        )
        assertEquals(
            0,
            clampStartupStepIndex(stepIndex = 3, steps = emptyList()),
        )
        assertEquals(
            1,
            clampStartupStepIndex(
                stepIndex = 1,
                steps = listOf(StartupPermissionStep.NOTIFICATIONS, StartupPermissionStep.BACKGROUND),
            ),
        )
    }
}
