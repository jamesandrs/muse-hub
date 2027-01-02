package com.bidunnn.musehub.feature.workspace

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bidunnn.musehub.core.database.AutoApproveLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickAccountSheetPolicyTest {
    @Test
    fun sheetEnablesDragGesturesAndSkipsPartialExpansion() {
        val config = QuickAccountSheetPolicy.modalConfig
        assertTrue("sheet must open expanded", config.skipPartiallyExpanded)
        assertTrue("sheet drag must dismiss the quick account sheet", config.sheetGesturesEnabled)
    }

    @Test
    fun sheetTakesTheBottomHalfOfTheWindow() {
        assertEquals(0.5f, QuickAccountSheetPolicy.SHEET_MAX_HEIGHT_FRACTION, 0.0001f)
        assertEquals(400.dp, QuickAccountSheetPolicy.sheetMaxHeight(800.dp))
        assertEquals(320.dp, QuickAccountSheetPolicy.sheetMaxHeight(640.dp))
        listOf(640, 800, 1000).forEach { window ->
            val gap = window.dp - QuickAccountSheetPolicy.sheetMaxHeight(window.dp)
            assertTrue("sheet must leave the top half as scrim on a ${window}dp window (gap=$gap)", gap >= 48.dp)
        }
    }

    @Test
    fun warmChipKeepsFullNameAndUsesSingleLineEllipsis() {
        assertEquals("bydznesiaoff", QuickAccountSheetPolicy.warmChipLabel("bydznesiaoff"))
        assertEquals(1, QuickAccountSheetPolicy.WARM_LABEL_MAX_LINES)
        assertEquals(TextOverflow.Ellipsis, QuickAccountSheetPolicy.WARM_LABEL_OVERFLOW)
    }

    @Test
    fun importSessionOpensDialogAtomicallyAndClosesSheet() {
        val start = QuickSheetUiState(sheetVisible = true)
        val result = QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.ImportSession)
        assertFalse(result.state.sheetVisible)
        assertTrue(result.state.importDialogVisible)
        assertEquals(QuickSheetEffect.OpenImportSession, result.effect)
    }

    @Test
    fun diagnosticsOpensSheetStateWithoutLosingEffect() {
        val start = QuickSheetUiState(sheetVisible = true)
        val result = QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.OpenDiagnostics)
        assertFalse(result.state.sheetVisible)
        assertTrue(result.state.diagnosticsVisible)
        assertEquals(QuickSheetEffect.OpenDiagnostics, result.effect)
    }

    @Test
    fun resyncAvatarDoesNotDismissSheetAndEmitsEffect() {
        val start = QuickSheetUiState(sheetVisible = true)
        val result = QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.ResyncAvatar)
        assertTrue(result.state.sheetVisible)
        assertEquals(QuickSheetEffect.ResyncAvatar, result.effect)
    }

    @Test
    fun autoApproveAndWatchChangesKeepSheetOpenAndEmitEffects() {
        val start = QuickSheetUiState(sheetVisible = true)
        val level = QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.SetAutoApprove(AutoApproveLevel.L2_TRUST))
        assertTrue(level.state.sheetVisible)
        assertEquals(QuickSheetEffect.SetAutoApprove(AutoApproveLevel.L2_TRUST), level.effect)

        val watch = QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.SetWatched(true))
        assertTrue(watch.state.sheetVisible)
        assertEquals(QuickSheetEffect.SetWatched(true), watch.effect)
    }

    @Test
    fun actionRowsCloseSheetAndEmitExpectedEffects() {
        val start = QuickSheetUiState(sheetVisible = true)
        assertEquals(QuickSheetEffect.ReloadPage, QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.ReloadPage).also { assertFalse(it.state.sheetVisible) }.effect)
        assertEquals(QuickSheetEffect.GoHome, QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.GoHome).also { assertFalse(it.state.sheetVisible) }.effect)
        assertEquals(QuickSheetEffect.OpenSpoof, QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.OpenSpoof).also { assertFalse(it.state.sheetVisible) }.effect)
        assertEquals(QuickSheetEffect.OpenNetwork, QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.OpenNetwork).also { assertFalse(it.state.sheetVisible) }.effect)
        assertEquals(QuickSheetEffect.KeepWarmHome, QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.KeepWarmHome).also { assertFalse(it.state.sheetVisible) }.effect)
        assertEquals(QuickSheetEffect.SleepAndClose, QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.SleepAndClose).also { assertFalse(it.state.sheetVisible) }.effect)
        assertEquals(QuickSheetEffect.SwitchAccount("acc2"), QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.SwitchAccount("acc2")).also { assertFalse(it.state.sheetVisible) }.effect)
    }

    @Test
    fun dismissIntentsClearOnlyTheirOwnState() {
        val start = QuickSheetUiState(sheetVisible = true, importDialogVisible = true, diagnosticsVisible = true)
        assertFalse(QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.DismissSheet).state.sheetVisible)
        assertFalse(QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.DismissImportSession).state.importDialogVisible)
        assertFalse(QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.DismissDiagnostics).state.diagnosticsVisible)
        assertNull(QuickAccountSheetPolicy.reduce(start, QuickSheetIntent.DismissSheet).effect)
    }
}
