package com.hexaapps.wristscope.features.instrument

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hexaapps.wristscope.core.utilities.Haptics
import com.hexaapps.wristscope.domain.models.MonitorState
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.services.monitoring.InstrumentMonitor
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Commands and state for one instrument screen. The session itself outlives this object. */
class InstrumentViewModel<R : Any>(
    private val monitor: InstrumentMonitor<R>,
    private val haptics: Haptics,
    private val startSession: () -> Unit,
) : ViewModel() {
    val state: StateFlow<MonitorState<R>> = monitor.state
    val sensorAvailable: Boolean = monitor.isSensorAvailable

    private val finishedSessions = Channel<Long>(Channel.CONFLATED)

    /** Ids of sessions stopped from this screen, for opening their summary. */
    val finished: Flow<Long> = finishedSessions.receiveAsFlow()
    private var stopRequested = false

    init {
        viewModelScope.launch {
            monitor.completed.collect { if (stopRequested) finishedSessions.trySend(it) }
        }
    }

    fun primary() {
        haptics.confirm()
        when (state.value.phase) {
            SessionPhase.IDLE -> {
                stopRequested = false
                startSession()
            }
            SessionPhase.RUNNING -> monitor.pause()
            SessionPhase.PAUSED -> monitor.resume()
        }
    }

    fun stop() {
        haptics.confirm()
        stopRequested = true
        monitor.stop()
    }

    fun reset() {
        haptics.confirm()
        monitor.reset()
    }
}
