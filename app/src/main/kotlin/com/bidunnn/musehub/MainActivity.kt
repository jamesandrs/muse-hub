package com.bidunnn.musehub

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.bidunnn.musehub.core.security.PrivacyWindowHelper
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.ui.theme.ThemeMode
import com.bidunnn.musehub.core.webviewengine.IsolationSelfTest
import com.bidunnn.musehub.core.webviewengine.TwoPhaseDeleter
import com.bidunnn.musehub.core.webviewengine.WebViewCapabilities
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var prefs: AppPreferences
    @Inject lateinit var twoPhaseDeleter: TwoPhaseDeleter
    @Inject lateinit var webViewPool: WebViewPool

    private var deletionsDrained by mutableStateOf(false)
    private var isolationLabel by mutableStateOf("Run test")
    private var isolationPassed by mutableStateOf<Boolean?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val capabilities = WebViewCapabilities.probe(this)
        // Drain queued Chromium ProfileStore deletions strictly BEFORE any WebView initializes
        lifecycleScope.launch {
            if (capabilities.multiProfile) {
                try { twoPhaseDeleter.drainPendingDeletions() } catch (_: Exception) {}
            }
            deletionsDrained = true
        }
        setContent {
            val themeMode by prefs.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val flagSecure by prefs.flagSecureEnabled.collectAsStateWithLifecycle(initialValue = false)
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.OLED -> true
            }
            LaunchedEffect(effectiveDark) {
                val barStyle = if (effectiveDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            LaunchedEffect(flagSecure) {
                PrivacyWindowHelper.setSecureFlag(this@MainActivity, flagSecure)
            }
            MuseHubTheme(themeMode = themeMode) {
                when {
                    !capabilities.multiProfile -> UnsupportedWebViewScreen(
                        providerVersion = capabilities.providerVersion,
                        onOpenStore = ::openWebViewStore,
                    )
                    !deletionsDrained -> Box(Modifier.fillMaxSize().background(MuseHubTheme.colors.bgCanvas))
                    else -> MuseHubAppShell(
                        themeMode = themeMode,
                        flagSecureEnabled = flagSecure,
                        isolationStatusLabel = isolationLabel,
                        isolationPassed = isolationPassed,
                        onThemeChange = { mode -> lifecycleScope.launch { prefs.setThemeMode(mode) } },
                        onFlagSecureChange = { enabled -> lifecycleScope.launch { prefs.setFlagSecure(enabled) } },
                        onRunIsolationSelfTest = ::runSelfTest,
                    )
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        webViewPool.parkAllWarm()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        webViewPool.onTrimMemory(level)
    }

    private fun runSelfTest() {
        isolationLabel = "Testing..."
        isolationPassed = null
        lifecycleScope.launch {
            val report = IsolationSelfTest.run()
            isolationPassed = report.passed
            isolationLabel = if (report.passed) "Passed (0 leaks)" else "Failed"
        }
    }

    private fun openWebViewStore() {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.webview"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.webview"))
        try { startActivity(market) } catch (_: Exception) { try { startActivity(web) } catch (_: Exception) {} }
    }
}
