package com.bidunnn.musehub

import androidx.lifecycle.ViewModel
import com.bidunnn.musehub.core.networkvpn.TunnelManager
import com.bidunnn.musehub.core.networkvpn.TunnelState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class AppShellViewModel @Inject constructor(
    tunnelManager: TunnelManager,
) : ViewModel() {
    val tunnelStates: StateFlow<Map<String, TunnelState>> = tunnelManager.states
}
