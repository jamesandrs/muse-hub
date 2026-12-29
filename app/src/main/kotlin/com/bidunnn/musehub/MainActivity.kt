package com.bidunnn.musehub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.bidunnn.musehub.core.security.PrivacyWindowHelper
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.ui.theme.ThemeMode
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var prefs: AppPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val themeMode by prefs.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val flagSecure by prefs.flagSecureEnabled.collectAsStateWithLifecycle(initialValue = false)
            PrivacyWindowHelper.setSecureFlag(this, flagSecure)
            MuseHubTheme(themeMode = themeMode) {
                MuseHubAppShell(
                    themeMode = themeMode,
                    flagSecureEnabled = flagSecure,
                    onThemeChange = { mode -> lifecycleScope.launch { prefs.setThemeMode(mode) } },
                    onFlagSecureChange = { enabled -> lifecycleScope.launch { prefs.setFlagSecure(enabled) } },
                )
            }
        }
    }
}
