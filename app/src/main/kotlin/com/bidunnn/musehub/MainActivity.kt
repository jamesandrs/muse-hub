package com.bidunnn.musehub

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationResult
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bidunnn.musehub.core.automation.ApprovalCoordinator
import com.bidunnn.musehub.core.automation.PendingApprovalStore
import com.bidunnn.musehub.core.common.quota.QuotaUsageExtractor
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.QuotaRepository
import com.bidunnn.musehub.core.security.PrivacyWindowHelper
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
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
    @Inject lateinit var approvalCoordinator: ApprovalCoordinator
    @Inject lateinit var pendingApprovalStore: PendingApprovalStore
    @Inject lateinit var accountDao: AccountDao
    @Inject lateinit var quotaRepository: QuotaRepository
    @Inject lateinit var quotaExtractor: QuotaUsageExtractor
    @Inject lateinit var notifications: MuseHubNotifications

    private var deletionsDrained by mutableStateOf(false)
    private var isolationLabel by mutableStateOf("Run test")
    private var isolationPassed by mutableStateOf<Boolean?>(null)
    private var deepLinkAccountId by mutableStateOf<String?>(null)
    @Volatile private var hidePreviewsFlag: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkAccountId = intent?.getStringExtra(MuseHubNotifications.EXTRA_OPEN_ACCOUNT_ID)
        notifications.ensureChannels()
        wireAutomationBridge()
        wireQuotaBridge()

        val capabilities = WebViewCapabilities.probe(this)
        lifecycleScope.launch {
            if (capabilities.multiProfile) {
                try { twoPhaseDeleter.drainPendingDeletions() } catch (_: Exception) {}
            }
            deletionsDrained = true
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                accountDao.observeAll().collect { accounts ->
                    val watching = accounts.count { it.isWatched && !it.isSleeping }
                    MuseHubWatchService.syncFromForeground(this@MainActivity, watching)
                }
            }
        }
        lifecycleScope.launch {
            prefs.hideNotificationPreviews.collect { hidePreviewsFlag = it }
        }
        setContent {
            val themeMode by prefs.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val flagSecure by prefs.flagSecureEnabled.collectAsStateWithLifecycle(initialValue = false)
            val hidePreviews by prefs.hideNotificationPreviews.collectAsStateWithLifecycle(initialValue = false)
            val biometricPref by prefs.biometricLockEnabled.collectAsStateWithLifecycle(initialValue = null)
            val firstStartupRequested by prefs.firstStartupPermissionsRequested.collectAsStateWithLifecycle(initialValue = null)
            val pendingItems by pendingApprovalStore.items.collectAsStateWithLifecycle()
            var unlocked by remember { mutableStateOf(false) }
            var autoPrompted by remember { mutableStateOf(false) }
            var lockError by remember { mutableStateOf<String?>(null) }

            // Keep biometric launcher at Activity root (avoids ON_START observer leak)
            val authLauncher = rememberAuthenticationLauncher { result ->
                when (result) {
                    is AuthenticationResult.Success -> { unlocked = true; lockError = null }
                    is AuthenticationResult.Error -> { lockError = "Authentication required to unlock" }
                    else -> Unit
                }
            }
            val triggerUnlock = {
                authLauncher.launch(
                    AuthenticationRequest.biometricRequest("Unlock Muse Hub", Biometric.Fallback.DeviceCredential) {
                        setSubtitle("Confirm identity to access accounts")
                    },
                )
            }

            LaunchedEffect(biometricPref) {
                if (biometricPref == false) unlocked = true
                else if (biometricPref == true && !unlocked && !autoPrompted) {
                    autoPrompted = true
                    triggerUnlock()
                }
            }

            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.OLED -> true
            }
            LaunchedEffect(effectiveDark) {
                val barStyle = if (effectiveDark) SystemBarStyle.dark(AndroidColor.TRANSPARENT) else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            LaunchedEffect(flagSecure) { PrivacyWindowHelper.setSecureFlag(this@MainActivity, flagSecure) }

            MuseHubTheme(themeMode = themeMode) {
                val colors = MuseHubTheme.colors
                Box(Modifier.fillMaxSize()) {
                    when {
                        !capabilities.multiProfile -> UnsupportedWebViewScreen(capabilities.providerVersion, ::openWebViewStore)
                        !deletionsDrained || biometricPref == null || firstStartupRequested == null -> Box(Modifier.fillMaxSize().background(colors.bgCanvas))
                        biometricPref == true && !unlocked -> Box(Modifier.fillMaxSize().background(colors.bgCanvas).padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.bgSurface).border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Muse Hub locked", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
                                lockError?.let { Text(it, style = MuseHubTextStyles.Meta, color = colors.statusDanger) }
                                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(colors.ctaContainer).clickable(onClick = triggerUnlock), contentAlignment = Alignment.Center) {
                                    Text("Unlock", style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)
                                }
                            }
                        }
                        firstStartupRequested == false -> FirstStartupPermissionsFlow(
                            onComplete = { lifecycleScope.launch { prefs.setFirstStartupPermissionsRequested(true) } },
                        )
                        else -> MuseHubAppShell(
                            themeMode = themeMode,
                            flagSecureEnabled = flagSecure,
                            hideNotificationPreviews = hidePreviews,
                            biometricLockEnabled = biometricPref == true,
                            pendingCount = pendingItems.size,
                            deepLinkAccountId = deepLinkAccountId,
                            onDeepLinkConsumed = { deepLinkAccountId = null },
                            isolationStatusLabel = isolationLabel,
                            isolationPassed = isolationPassed,
                            onThemeChange = { mode -> lifecycleScope.launch { prefs.setThemeMode(mode) } },
                            onFlagSecureChange = { enabled -> lifecycleScope.launch { prefs.setFlagSecure(enabled) } },
                            onHidePreviewsChange = { enabled -> lifecycleScope.launch { prefs.setHidePreviews(enabled) } },
                            onBiometricLockChange = { enabled -> lifecycleScope.launch { prefs.setBiometricLock(enabled); if (!enabled) unlocked = true } },
                            onRunIsolationSelfTest = ::runSelfTest,
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(MuseHubNotifications.EXTRA_OPEN_ACCOUNT_ID)?.let { deepLinkAccountId = it }
    }

    override fun onPause() {
        super.onPause()
        webViewPool.parkAllWarm()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        webViewPool.onTrimMemory(level)
    }

    private fun wireAutomationBridge() {
        webViewPool.onApprovalCard = { req -> approvalCoordinator.handleCardDetected(req) }
        webViewPool.onApprovalBanner = { id, label -> approvalCoordinator.handleBannerDetected(id, label) }
        approvalCoordinator.onExecuteInWebView = { id, apId, btn -> webViewPool.executeApprovalDecision(id, apId, btn) }
        approvalCoordinator.onExpandBannerInWebView = { id, label -> webViewPool.expandApprovalBanner(id, label) }
        approvalCoordinator.onRescanInWebView = { id -> webViewPool.rescanApprovals(id) }
        approvalCoordinator.onNotifyPending = { item -> notifications.showPendingApproval(item, hidePreviews = hidePreviewsFlag) }
    }

    private fun wireQuotaBridge() {
        webViewPool.onQuotaRawPayload = { accountId, payload ->
            val reading = quotaExtractor.extract(payload)
            if (reading != null) {
                lifecycleScope.launch {
                    quotaRepository.recordReading(accountId, reading)
                }
            }
        }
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
