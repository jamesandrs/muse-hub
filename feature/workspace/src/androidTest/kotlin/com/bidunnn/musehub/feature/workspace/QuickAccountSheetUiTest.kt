package com.bidunnn.musehub.feature.workspace

import android.accessibilityservice.AccessibilityService
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.AutoApproveLevel
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val SHEET_SURFACE_TAG = "quick-sheet-surface"

@RunWith(AndroidJUnit4::class)
class QuickAccountSheetUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun sheetNeverCoversTheFullWindow() {
        compose.setContent {
            MuseHubTheme {
                SheetTestHost(
                    modifier = Modifier.testTag(SHEET_SURFACE_TAG),
                    effects = Collections.synchronizedList(mutableListOf()),
                    dismissCount = AtomicInteger(),
                    behindClicks = AtomicInteger(),
                )
            }
        }
        val window = compose.onNode(isDialog()).getUnclippedBoundsInRoot()
        val sheet = compose.onNodeWithTag(SHEET_SURFACE_TAG).getUnclippedBoundsInRoot()
        val gap = sheet.top - window.top
        assertTrue("sheet must leave a scrim gap below the status bar (gap=$gap)", gap >= 40.dp)
        val sheetHeight = sheet.bottom - sheet.top
        val windowHeight = window.bottom - window.top
        assertTrue("sheet must stay in the bottom half of the window ($sheetHeight of $windowHeight)", sheetHeight <= windowHeight * 0.55f)
    }

    @Test
    fun swipeDownOnHandleDismissesSheet() {
        val dismissCount = AtomicInteger()
        val behindClicks = AtomicInteger()
        compose.setContent {
            MuseHubTheme {
                SheetTestHost(
                    effects = Collections.synchronizedList(mutableListOf()),
                    dismissCount = dismissCount,
                    behindClicks = behindClicks,
                )
            }
        }
        compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_HANDLE_TAG).assertIsDisplayed()
        compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_HANDLE_TAG).performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 400f, durationMillis = 300)
        }
        compose.waitUntil(5_000) { dismissCount.get() == 1 }
        assertEquals(1, dismissCount.get())
        assertEquals(0, behindClicks.get())
    }

    @Test
    fun swipeDownOnBodyDismissesSheet() {
        val dismissCount = AtomicInteger()
        compose.setContent {
            MuseHubTheme {
                SheetTestHost(
                    effects = Collections.synchronizedList(mutableListOf()),
                    dismissCount = dismissCount,
                    behindClicks = AtomicInteger(),
                )
            }
        }
        compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_BODY_TAG).performTouchInput {
            swipeDown(startY = top + 10f, endY = top + 400f, durationMillis = 300)
        }
        compose.waitUntil(5_000) { dismissCount.get() == 1 }
        assertEquals(1, dismissCount.get())
    }

    @Test
    fun overflowingBodyScrollsThenDismissesFromTop() {
        val dismissCount = AtomicInteger()
        compose.setContent {
            MuseHubTheme {
                SheetTestHost(
                    modifier = Modifier.heightIn(max = 360.dp),
                    effects = Collections.synchronizedList(mutableListOf()),
                    dismissCount = dismissCount,
                    behindClicks = AtomicInteger(),
                )
            }
        }
        compose.onNodeWithText("Warm accounts (no reload)").assertIsDisplayed()
        compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_BODY_TAG).performTouchInput {
            swipeUp(startY = bottom - 10f, endY = top + 10f, durationMillis = 300)
        }
        compose.waitForIdle()
        assertEquals(0, dismissCount.get())
        compose.onNodeWithText("Sleep & keep login (free RAM)").assertIsDisplayed()
        compose.onNodeWithText("Warm accounts (no reload)").performScrollTo()
        compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_BODY_TAG).performTouchInput {
            swipeDown(startY = top + 10f, endY = top + 400f, durationMillis = 300)
        }
        compose.waitUntil(5_000) { dismissCount.get() == 1 }
        assertEquals(1, dismissCount.get())
    }

    @Test
    fun handleHasNoClickableRippleWrapper() {
        compose.setContent {
            MuseHubTheme {
                SheetTestHost(
                    effects = Collections.synchronizedList(mutableListOf()),
                    dismissCount = AtomicInteger(),
                    behindClicks = AtomicInteger(),
                )
            }
        }
        compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_HANDLE_TAG).assertExists().assertHasNoClickAction()
        compose.onNodeWithText("bydznesiaoff").assertIsDisplayed()
    }

    @Test
    fun reloadRowInvokesEffect() = assertRowEffect(
        label = "Reload page",
        expected = QuickSheetEffect.ReloadPage,
        closesSheet = true,
    )

    @Test
    fun goHomeRowInvokesEffect() = assertRowEffect(
        label = "Reset blank & go to muse.ai",
        expected = QuickSheetEffect.GoHome,
        closesSheet = true,
    )

    @Test
    fun importSessionRowInvokesEffect() = assertRowEffect(
        label = "Import session (JSON)",
        expected = QuickSheetEffect.OpenImportSession,
        closesSheet = true,
    )

    @Test
    fun regionSpoofRowInvokesEffect() = assertRowEffect(
        label = "Region & device spoof",
        expected = QuickSheetEffect.OpenSpoof,
        closesSheet = true,
    )

    @Test
    fun networkRowInvokesEffect() = assertRowEffect(
        label = "Network & WARP / proxy",
        expected = QuickSheetEffect.OpenNetwork,
        closesSheet = true,
    )

    @Test
    fun diagnosticsRowInvokesEffect() = assertRowEffect(
        label = "WebView diagnostics",
        expected = QuickSheetEffect.OpenDiagnostics,
        closesSheet = true,
    )

    @Test
    fun keepWarmRowInvokesEffect() = assertRowEffect(
        label = "Return to Hub (keep warm)",
        expected = QuickSheetEffect.KeepWarmHome,
        closesSheet = true,
    )

    @Test
    fun sleepRowInvokesEffect() = assertRowEffect(
        label = "Sleep & keep login (free RAM)",
        expected = QuickSheetEffect.SleepAndClose,
        closesSheet = true,
    )

    @Test
    fun warmChipSwitchesAccount() = assertRowEffect(
        label = "bydznesiaoff",
        expected = QuickSheetEffect.SwitchAccount("bydznesiaoff"),
        closesSheet = true,
    )

    @Test
    fun trustSegmentKeepsSheetOpen() = assertRowEffect(
        label = "Trust",
        expected = QuickSheetEffect.SetAutoApprove(AutoApproveLevel.L2_TRUST),
        closesSheet = false,
    )

    @Test
    fun resyncAvatarKeepsSheetOpen() = assertRowEffect(
        label = "Re-sync avatar",
        expected = QuickSheetEffect.ResyncAvatar,
        closesSheet = false,
    )

    @Test
    fun watchToggleKeepsSheetOpen() {
        val effects = Collections.synchronizedList(mutableListOf<QuickSheetEffect>())
        val dismissCount = AtomicInteger()
        compose.setContent {
            MuseHubTheme {
                SheetTestHost(effects = effects, dismissCount = dismissCount, behindClicks = AtomicInteger())
            }
        }
        compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_WATCH_TAG).performClick()
        compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_HANDLE_TAG).assertIsDisplayed()
        assertEquals(0, dismissCount.get())
        assertEquals(listOf(QuickSheetEffect.SetWatched(true)), effects.snapshot())
    }

    @Test
    fun scrimTapDismissesWithoutPassingTouchToBackground() {
        val dismissCount = AtomicInteger()
        val behindClicks = AtomicInteger()
        compose.setContent {
            MuseHubTheme {
                SheetTestHost(
                    effects = Collections.synchronizedList(mutableListOf()),
                    dismissCount = dismissCount,
                    behindClicks = behindClicks,
                )
            }
        }
        compose.onNode(isDialog()).performTouchInput { click(Offset(4f, 4f)) }
        compose.waitUntil(5_000) { dismissCount.get() == 1 }
        assertEquals(1, dismissCount.get())
        assertEquals(0, behindClicks.get())
    }

    @Test
    fun systemBackDismissesSheet() {
        val dismissCount = AtomicInteger()
        compose.setContent {
            MuseHubTheme {
                SheetTestHost(
                    effects = Collections.synchronizedList(mutableListOf()),
                    dismissCount = dismissCount,
                    behindClicks = AtomicInteger(),
                )
            }
        }
        compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_HANDLE_TAG).assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitUntil(5_000) { dismissCount.get() == 1 }
        assertEquals(1, dismissCount.get())
    }

    private fun assertRowEffect(label: String, expected: QuickSheetEffect, closesSheet: Boolean) {
        val effects = Collections.synchronizedList(mutableListOf<QuickSheetEffect>())
        val dismissCount = AtomicInteger()
        compose.setContent {
            MuseHubTheme {
                SheetTestHost(effects = effects, dismissCount = dismissCount, behindClicks = AtomicInteger())
            }
        }
        compose.onNodeWithText(label).performClick()
        if (closesSheet) {
            assertEquals(0, dismissCount.get())
            compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_HANDLE_TAG).assertDoesNotExist()
        } else {
            compose.onNodeWithTag(QuickAccountSheetPolicy.QUICK_SHEET_HANDLE_TAG).assertIsDisplayed()
            assertEquals(0, dismissCount.get())
        }
        assertEquals(listOf(expected), effects.snapshot())
    }

    private fun MutableList<QuickSheetEffect>.snapshot(): List<QuickSheetEffect> {
        var copy: List<QuickSheetEffect> = emptyList()
        compose.runOnIdle { copy = synchronized(this) { toList() } }
        return copy
    }
}

@Composable
private fun SheetTestHost(
    modifier: Modifier = Modifier,
    effects: MutableList<QuickSheetEffect>,
    dismissCount: AtomicInteger,
    behindClicks: AtomicInteger,
) {
    var ui by remember { mutableStateOf(QuickSheetUiState(sheetVisible = true)) }
    val current = remember { testAccount("bidunnn0") }
    val accounts = remember { listOf(testAccount("bydzid"), testAccount("bidunnn0"), testAccount("bydznesiaoff")) }

    fun handle(intent: QuickSheetIntent) {
        val reduction = QuickAccountSheetPolicy.reduce(ui, intent)
        ui = reduction.state
        reduction.effect?.let(effects::add)
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .testTag("behind")
                .clickable { behindClicks.incrementAndGet() },
        )
        if (ui.sheetVisible) {
            QuickAccountSheet(
                current = current,
                accounts = accounts,
                warmIds = setOf("bidunnn0"),
                onDismissRequest = {
                    ui = ui.copy(sheetVisible = false)
                    dismissCount.incrementAndGet()
                },
                onSwitch = { handle(QuickSheetIntent.SwitchAccount(it)) },
                onSleepAndClose = { handle(QuickSheetIntent.SleepAndClose) },
                onKeepWarmHome = { handle(QuickSheetIntent.KeepWarmHome) },
                onOpenSpoof = { handle(QuickSheetIntent.OpenSpoof) },
                onOpenNetwork = { handle(QuickSheetIntent.OpenNetwork) },
                onReload = { handle(QuickSheetIntent.ReloadPage) },
                onGoHome = { handle(QuickSheetIntent.GoHome) },
                onImportSession = { handle(QuickSheetIntent.ImportSession) },
                onLevelChange = { handle(QuickSheetIntent.SetAutoApprove(it)) },
                onWatchChange = { handle(QuickSheetIntent.SetWatched(it)) },
                onResyncAvatar = { handle(QuickSheetIntent.ResyncAvatar) },
                onDiagnostics = { handle(QuickSheetIntent.OpenDiagnostics) },
                modifier = modifier,
            )
        }
    }
}

private fun testAccount(id: String) = AccountEntity(id = id, displayName = id, profileKey = id, createdAtMs = 0L)
