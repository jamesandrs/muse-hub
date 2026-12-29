package com.bidunnn.musehub

import android.app.Application
import androidx.webkit.ProcessGlobalConfig
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MuseHubApplication : Application() {
    override fun onCreate() {
        configureIsolatedProcessDataDir()
        super.onCreate()
    }

    private fun configureIsolatedProcessDataDir() {
        val proc = getProcessName()
        val suffixIndex = proc.indexOf(":slot")
        if (suffixIndex < 0) return
        val suffix = proc.substring(suffixIndex + 1)
        if (suffix.matches(Regex("slot[1-8]"))) {
            val config = ProcessGlobalConfig().setDataDirectorySuffix(this, suffix)
            ProcessGlobalConfig.apply(config)
        }
    }
}
