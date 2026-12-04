package com.watcherval.app.service

import com.watcherval.app.model.TimerSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Shared reactive state holder linking [IntervalTimerService] and the Compose UI.
 */
object TimerStateHolder {
    private val _state = MutableStateFlow(TimerSnapshot())
    val state: StateFlow<TimerSnapshot> = _state.asStateFlow()

    fun update(snapshot: TimerSnapshot) {
        _state.value = snapshot
    }

    fun update(transform: (TimerSnapshot) -> TimerSnapshot) {
        _state.update(transform)
    }
}
