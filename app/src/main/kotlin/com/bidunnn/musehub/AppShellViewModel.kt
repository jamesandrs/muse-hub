package com.bidunnn.musehub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.networkvpn.TunnelConflict
import com.bidunnn.musehub.core.networkvpn.TunnelConflictDecision
import com.bidunnn.musehub.core.networkvpn.TunnelManager
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.webviewengine.WebViewProxyOverride
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AppShellViewModel @Inject constructor(
    private val tunnelManager: TunnelManager,
    private val proxyOverride: WebViewProxyOverride,
    accountDao: AccountDao,
) : ViewModel() {
    val tunnelStates: StateFlow<Map<String, TunnelState>> = tunnelManager.states
    val pendingConflict: StateFlow<TunnelConflict?> = tunnelManager.pendingConflict
    val accountNames: StateFlow<Map<String, String>> = accountDao.observeAll()
        .map { list -> list.associate { it.id to it.displayName } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        viewModelScope.launch {
            tunnelManager.activeProxyEndpoint.collect { ep ->
                proxyOverride.apply(ep?.proxyRule)
            }
        }
    }

    fun resolveConflict(decision: TunnelConflictDecision) {
        viewModelScope.launch { tunnelManager.resolveConflict(decision) }
    }

    fun dismissConflict() {
        tunnelManager.dismissConflict()
    }
}
