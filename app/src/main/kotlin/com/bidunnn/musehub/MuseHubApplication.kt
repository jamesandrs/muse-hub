package com.bidunnn.musehub

import android.app.Application
import androidx.webkit.ProcessGlobalConfig
import androidx.webkit.WebViewFeature
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class MuseHubApplication : Application() {
    @Inject lateinit var automationWiring: AutomationWiring

    override fun onCreate() {
        configureIsolatedProcessDataDir()
        super.onCreate()
        if (!getProcessName().contains(":slot")) {
            automationWiring.wire()
        }
    }

    private fun configureIsolatedProcessDataDir() {
        val proc = getProcessName()
        val suffixIndex = proc.indexOf(":slot")
        if (suffixIndex < 0) return
        val suffix = proc.substring(suffixIndex + 1)
        if (!suffix.matches(Regex("slot[1-8]"))) return
        if (WebViewFeature.isStartupFeatureSupported(this, WebViewFeature.STARTUP_FEATURE_SET_DATA_DIRECTORY_SUFFIX)) {
            val config = ProcessGlobalConfig().setDataDirectorySuffix(this, suffix)
            ProcessGlobalConfig.apply(config)
        }
    }
}
