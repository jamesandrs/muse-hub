package com.bidunnn.musehub

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

enum class StartupPermissionStep { NOTIFICATIONS, BACKGROUND }

fun startupPermissionSteps(
    notificationsGranted: Boolean,
    batteryOptimizationIgnored: Boolean,
): List<StartupPermissionStep> {
    val steps = mutableListOf<StartupPermissionStep>()
    if (!notificationsGranted) steps += StartupPermissionStep.NOTIFICATIONS
    if (!batteryOptimizationIgnored) steps += StartupPermissionStep.BACKGROUND
    return steps
}

fun clampStartupStepIndex(stepIndex: Int, steps: List<StartupPermissionStep>): Int =
    if (steps.isEmpty()) 0 else stepIndex.coerceIn(0, steps.lastIndex)

private fun isIgnoringBatteryOptimizations(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

@Composable
fun FirstStartupPermissionsFlow(onComplete: () -> Unit) {
    val colors = MuseHubTheme.colors
    val context = LocalContext.current
    val steps = remember {
        startupPermissionSteps(
            notificationsGranted = MuseHubNotifications.canPost(context),
            batteryOptimizationIgnored = isIgnoringBatteryOptimizations(context),
        )
    }
    if (steps.isEmpty()) {
        LaunchedEffect(Unit) { onComplete() }
        Box(Modifier.fillMaxSize().background(colors.bgCanvas))
        return
    }

    var stepIndex by rememberSaveable { mutableIntStateOf(0) }
    val currentStepIndex = clampStartupStepIndex(stepIndex, steps)
    var notificationsDenied by rememberSaveable { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val advance: () -> Unit = {
        if (!finished) {
            if (currentStepIndex >= steps.lastIndex) {
                finished = true
                onComplete()
            } else {
                stepIndex = currentStepIndex + 1
            }
        }
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            advance()
        } else {
            notificationsDenied = true
        }
    }
    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { }
    val batteryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { advance() }

    Box(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.bgSurface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Step ${currentStepIndex + 1} of ${steps.size}",
                style = MuseHubTextStyles.Meta,
                color = colors.textTertiary,
            )
            when (steps[currentStepIndex]) {
                StartupPermissionStep.NOTIFICATIONS -> {
                    if (!notificationsDenied) {
                        Text("Allow notifications", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
                        Text(
                            "Muse Hub uses notifications for approval cards, replies, and backup results. You can change this later in Android settings.",
                            style = MuseHubTextStyles.Body,
                            color = colors.textSecondary,
                        )
                        PrimaryButton("Allow notifications") {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        SecondaryButton("Not now", onClick = advance)
                    } else {
                        Text("Notifications are off", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
                        Text(
                            "Muse Hub can still be used. Enable notifications later in Android settings if you want approval alerts.",
                            style = MuseHubTextStyles.Body,
                            color = colors.textSecondary,
                        )
                        PrimaryButton("Open settings") {
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            try {
                                settingsLauncher.launch(intent)
                            } catch (_: ActivityNotFoundException) {
                                context.startActivity(
                                    Intent(Settings.ACTION_SETTINGS),
                                )
                            }
                        }
                        SecondaryButton("Continue", onClick = advance)
                    }
                }
                StartupPermissionStep.BACKGROUND -> {
                    Text("Keep background watch running", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
                    Text(
                        "Android may pause Muse Hub's background watcher unless battery optimization is off for it. This keeps approval alerts and backups reliable.",
                        style = MuseHubTextStyles.Body,
                        color = colors.textSecondary,
                    )
                    PrimaryButton("Allow background") {
                        val request = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}"),
                        )
                        try {
                            batteryLauncher.launch(request)
                        } catch (_: ActivityNotFoundException) {
                            try {
                                batteryLauncher.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            } catch (_: ActivityNotFoundException) {
                                advance()
                            }
                        }
                    }
                    SecondaryButton("Not now", onClick = advance)
                }
            }
        }
    }
}

@Composable
private fun PrimaryButton(label: String, onClick: () -> Unit) {
    val colors = MuseHubTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.ctaContainer)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MuseHubTextStyles.Control, color = colors.ctaOnContainer, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SecondaryButton(label: String, onClick: () -> Unit) {
    val colors = MuseHubTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MuseHubTextStyles.Control, color = colors.textSecondary, textAlign = TextAlign.Center)
    }
}
