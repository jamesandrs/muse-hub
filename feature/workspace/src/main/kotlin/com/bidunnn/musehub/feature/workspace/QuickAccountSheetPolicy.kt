package com.bidunnn.musehub.feature.workspace

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.bidunnn.musehub.core.database.AutoApproveLevel

data class QuickSheetModalConfig(
    val skipPartiallyExpanded: Boolean,
    val sheetGesturesEnabled: Boolean,
)

data class QuickSheetUiState(
    val sheetVisible: Boolean = false,
    val importDialogVisible: Boolean = false,
    val diagnosticsVisible: Boolean = false,
)

sealed interface QuickSheetIntent {
    data object OpenSheet : QuickSheetIntent
    data object DismissSheet : QuickSheetIntent
    data class SwitchAccount(val accountId: String) : QuickSheetIntent
    data object ReloadPage : QuickSheetIntent
    data object GoHome : QuickSheetIntent
    data object ImportSession : QuickSheetIntent
    data object ResyncAvatar : QuickSheetIntent
    data object OpenSpoof : QuickSheetIntent
    data object OpenNetwork : QuickSheetIntent
    data object OpenDiagnostics : QuickSheetIntent
    data object KeepWarmHome : QuickSheetIntent
    data object SleepAndClose : QuickSheetIntent
    data class SetAutoApprove(val level: AutoApproveLevel) : QuickSheetIntent
    data class SetWatched(val watched: Boolean) : QuickSheetIntent
    data object DismissImportSession : QuickSheetIntent
    data object DismissDiagnostics : QuickSheetIntent
}

sealed interface QuickSheetEffect {
    data class SwitchAccount(val accountId: String) : QuickSheetEffect
    data object ReloadPage : QuickSheetEffect
    data object GoHome : QuickSheetEffect
    data object OpenImportSession : QuickSheetEffect
    data object ResyncAvatar : QuickSheetEffect
    data object OpenSpoof : QuickSheetEffect
    data object OpenNetwork : QuickSheetEffect
    data object OpenDiagnostics : QuickSheetEffect
    data object KeepWarmHome : QuickSheetEffect
    data object SleepAndClose : QuickSheetEffect
    data class SetAutoApprove(val level: AutoApproveLevel) : QuickSheetEffect
    data class SetWatched(val watched: Boolean) : QuickSheetEffect
}

data class QuickSheetReduction(
    val state: QuickSheetUiState,
    val effect: QuickSheetEffect? = null,
)

object QuickAccountSheetPolicy {
    val modalConfig = QuickSheetModalConfig(
        skipPartiallyExpanded = true,
        sheetGesturesEnabled = true,
    )
    const val QUICK_SHEET_HANDLE_TAG = "quick-sheet-handle"
    const val QUICK_SHEET_BODY_TAG = "quick-sheet-body"
    const val QUICK_SHEET_WATCH_TAG = "quick-sheet-watch"

    /** Sheet never covers the whole window; the leftover strip is the scrim above the 26dp corners. */
    const val SHEET_MAX_HEIGHT_FRACTION = 0.9f
    const val WARM_LABEL_MAX_LINES = 1
    val WARM_LABEL_OVERFLOW = TextOverflow.Ellipsis

    fun warmChipLabel(displayName: String): String = displayName

    fun sheetMaxHeight(windowHeight: Dp): Dp = windowHeight * SHEET_MAX_HEIGHT_FRACTION

    fun reduce(state: QuickSheetUiState, intent: QuickSheetIntent): QuickSheetReduction = when (intent) {
        QuickSheetIntent.OpenSheet -> QuickSheetReduction(state.copy(sheetVisible = true))
        QuickSheetIntent.DismissSheet -> QuickSheetReduction(state.copy(sheetVisible = false))
        QuickSheetIntent.DismissImportSession -> QuickSheetReduction(state.copy(importDialogVisible = false))
        QuickSheetIntent.DismissDiagnostics -> QuickSheetReduction(state.copy(diagnosticsVisible = false))
        is QuickSheetIntent.SwitchAccount -> QuickSheetReduction(
            state.copy(sheetVisible = false),
            QuickSheetEffect.SwitchAccount(intent.accountId),
        )
        QuickSheetIntent.ReloadPage -> QuickSheetReduction(
            state.copy(sheetVisible = false),
            QuickSheetEffect.ReloadPage,
        )
        QuickSheetIntent.GoHome -> QuickSheetReduction(
            state.copy(sheetVisible = false),
            QuickSheetEffect.GoHome,
        )
        QuickSheetIntent.ImportSession -> QuickSheetReduction(
            state.copy(sheetVisible = false, importDialogVisible = true),
            QuickSheetEffect.OpenImportSession,
        )
        QuickSheetIntent.ResyncAvatar -> QuickSheetReduction(state, QuickSheetEffect.ResyncAvatar)
        QuickSheetIntent.OpenSpoof -> QuickSheetReduction(
            state.copy(sheetVisible = false),
            QuickSheetEffect.OpenSpoof,
        )
        QuickSheetIntent.OpenNetwork -> QuickSheetReduction(
            state.copy(sheetVisible = false),
            QuickSheetEffect.OpenNetwork,
        )
        QuickSheetIntent.OpenDiagnostics -> QuickSheetReduction(
            state.copy(sheetVisible = false, diagnosticsVisible = true),
            QuickSheetEffect.OpenDiagnostics,
        )
        QuickSheetIntent.KeepWarmHome -> QuickSheetReduction(
            state.copy(sheetVisible = false),
            QuickSheetEffect.KeepWarmHome,
        )
        QuickSheetIntent.SleepAndClose -> QuickSheetReduction(
            state.copy(sheetVisible = false),
            QuickSheetEffect.SleepAndClose,
        )
        is QuickSheetIntent.SetAutoApprove -> QuickSheetReduction(
            state,
            QuickSheetEffect.SetAutoApprove(intent.level),
        )
        is QuickSheetIntent.SetWatched -> QuickSheetReduction(
            state,
            QuickSheetEffect.SetWatched(intent.watched),
        )
    }
}
