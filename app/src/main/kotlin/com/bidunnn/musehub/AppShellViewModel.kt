package com.bidunnn.musehub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.networkvpn.TunnelManager
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.webviewengine.WebViewProxyOverride
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@HiltViewModel
class AppShellViewModel @Inject constructor(
    tunnelManager: TunnelManager,
    private val proxyOverride: WebViewProxyOverride,
) : ViewModel() {
    val tunnelStates: StateFlow<Map<String, TunnelState>> = tunnelManager.states

    init {
        viewModelScope.launch {
            tunnelManager.activeProxyEndpoint.collect { ep ->
                proxyOverride.apply(ep?.proxyRule)
            }
        }
    }
}
