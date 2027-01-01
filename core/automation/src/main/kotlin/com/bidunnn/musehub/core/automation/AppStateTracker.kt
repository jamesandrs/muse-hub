package com.bidunnn.musehub.core.automation

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppStateTracker @Inject constructor() {
    @Volatile
    var isForeground: Boolean = true

    fun onForeground() {
        isForeground = true
    }

    fun onBackground() {
        isForeground = false
    }
}
