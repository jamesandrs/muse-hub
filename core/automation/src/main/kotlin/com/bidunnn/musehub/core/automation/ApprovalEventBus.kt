package com.bidunnn.musehub.core.automation

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

@Singleton
class ApprovalEventBus @Inject constructor() {
    private val _events = MutableSharedFlow<ApprovalResolvedEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<ApprovalResolvedEvent> = _events.asSharedFlow()

    fun emit(event: ApprovalResolvedEvent) {
        _events.tryEmit(event)
    }
}
