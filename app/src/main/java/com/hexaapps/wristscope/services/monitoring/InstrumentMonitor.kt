package com.hexaapps.wristscope.services.monitoring

import com.hexaapps.wristscope.core.utilities.Clock
import com.hexaapps.wristscope.core.utilities.DisplayState
import com.hexaapps.wristscope.data.preferences.SettingsRepository
import com.hexaapps.wristscope.data.repositories.SessionRepository
import com.hexaapps.wristscope.domain.calculations.HistoryAggregator
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import com.hexaapps.wristscope.domain.models.MonitorState
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.sensors.SensorException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Collaborators shared by every instrument. */
class MonitorEnvironment(
    val scope: CoroutineScope,
    val dispatcher: CoroutineDispatcher,
    val settings: SettingsRepository,
    val sessions: SessionRepository,
    val display: DisplayState,
    val clock: Clock,
    val alerts: AlertSink,
)

fun interface AlertSink {
    fun raise(type: InstrumentType, text: String)
}

/** One published measurement. */
class Frame<R>(
    val reading: R,
    val status: SensorStatus,
    val historyValue: Double? = null,
    val historyPeak: Double? = historyValue,
    val message: String? = null,
)

/**
 * Runs one instrument's measurement session independently of any screen or service.
 *
 * All acquisition and analysis is confined to a single-threaded dispatcher, so subclasses need no
 * locking.
 */
abstract class InstrumentMonitor<R : Any>(
    val type: InstrumentType,
    protected val env: MonitorEnvironment,
    private val emptyReading: R,
) {
    private val dispatcher = env.dispatcher.limitedParallelism(1)
    private val commands = Mutex()
    private var job: Job? = null
    private var sessionSettings = AppSettings()
    private var history = HistoryAggregator()
    private var startedAtMs = 0L
    private var accumulatedMs = 0L
    private var resumedAtMs: Long? = null
    private var lastCheckpointMs = 0L
    private var alertActive = false
    private var lastAlertMs: Long? = null
    private var hasData = false

    /** Row being written for the running session, or 0. */
    @Volatile
    var activeSessionId = 0L
        private set

    private val mutableState = MutableStateFlow(MonitorState(SessionPhase.IDLE, SensorStatus.READY, 0, emptyReading))
    val state: StateFlow<MonitorState<R>> = mutableState.asStateFlow()

    private val mutableCompleted = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val completed: SharedFlow<Long> = mutableCompleted.asSharedFlow()

    abstract val isSensorAvailable: Boolean
    protected abstract val sensorDescription: String

    /** Creates fresh analysis state for a new session. */
    protected abstract fun prepare(settings: AppSettings)
    protected abstract fun createHistory(): HistoryAggregator

    /** Collects from the sensor until cancelled. */
    protected abstract suspend fun acquire(settings: AppSettings)
    protected abstract fun frame(nowMs: Long, detailed: Boolean): Frame<R>

    /** Drops live values but keeps session statistics, so a paused instrument never looks live. */
    protected abstract fun withoutLive(reading: R): R

    /** Called on resume, before acquisition restarts. */
    protected abstract fun onInterrupted()
    protected abstract fun alertText(reading: R, settings: AppSettings, wasActive: Boolean): String?
    protected abstract fun summary(settings: AppSettings): MeasurementSession

    fun start() {
        // The phase changes synchronously so the hosting service never sees a gap between
        // accepting the command and the session existing.
        if (!claimStart()) return
        env.scope.launch(dispatcher) {
            commands.withLock {
                sessionSettings = env.settings.current()
                resetSession()
                launchAcquisition()
            }
        }
    }

    fun pause() = command {
        if (state.value.phase != SessionPhase.RUNNING) return@command
        stopAcquisition()
        mutableState.update { 
            it.copy(
                phase = SessionPhase.PAUSED, status = SensorStatus.READY, elapsedMs = elapsed(),
                reading = withoutLive(it.reading), alertActive = false, message = null,
            )
        }
        checkpoint(completed = false)
    }

    fun resume() = command {
        if (state.value.phase != SessionPhase.PAUSED) return@command
        onInterrupted()
        mutableState.update { it.copy(phase = SessionPhase.RUNNING, status = SensorStatus.WAITING, message = null) }
        launchAcquisition()
    }

    /** Discards everything measured so far and keeps measuring. */
    fun reset() = command {
        val phase = state.value.phase
        if (phase == SessionPhase.IDLE) return@command
        val running = phase == SessionPhase.RUNNING
        stopAcquisition()
        resetSession()
        mutableState.value = MonitorState(phase, SensorStatus.WAITING, 0, emptyReading)
        if (running) launchAcquisition()
    }

    fun stop() = command {
        if (state.value.phase == SessionPhase.IDLE) return@command
        stopAcquisition()
        val id = if (hasData) checkpoint(completed = true) else null
        // A reset can leave an earlier checkpoint behind with nothing new to replace it.
        if (!hasData && activeSessionId != 0L) env.sessions.delete(activeSessionId)
        activeSessionId = 0
        mutableState.value = MonitorState(SessionPhase.IDLE, SensorStatus.READY, 0, emptyReading)
        id?.let { mutableCompleted.emit(it) }
    }

    /** Ends a session that never got permission to run. */
    fun fail(message: String) = command {
        stopAcquisition()
        mutableState.value =
            MonitorState(SessionPhase.IDLE, SensorStatus.ERROR, 0, emptyReading, message = message)
    }

    private fun claimStart(): Boolean {
        while (true) {
            val current = mutableState.value
            if (current.phase != SessionPhase.IDLE) return false
            val next = MonitorState(SessionPhase.RUNNING, SensorStatus.WAITING, 0, emptyReading)
            if (mutableState.compareAndSet(current, next)) return true
        }
    }

    private fun command(block: suspend () -> Unit) {
        env.scope.launch(dispatcher) { commands.withLock { block() } }
    }

    private fun resetSession() {
        prepare(sessionSettings)
        history = createHistory()
        startedAtMs = env.clock.wallMs()
        accumulatedMs = 0
        resumedAtMs = null
        lastCheckpointMs = 0
        alertActive = false
        lastAlertMs = null
        hasData = false
    }

    private fun launchAcquisition() {
        resumedAtMs = env.clock.elapsedMs()
        job = env.scope.launch(dispatcher) {
            try {
                coroutineScope {
                    val publisher = launch { publishLoop() }
                    acquire(sessionSettings)
                    publisher.cancel()
                    throw SensorException("The sensor stopped delivering data")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep the session so nothing measured is lost; the user can resume or stop.
                accumulate()
                mutableState.update {
                    it.copy(
                        phase = SessionPhase.PAUSED,
                        status = SensorStatus.ERROR,
                        elapsedMs = elapsed(),
                        reading = withoutLive(it.reading),
                        alertActive = false,
                        message = e.message ?: "Sensor error",
                    )
                }
            }
        }
    }

    private suspend fun stopAcquisition() {
        job?.cancelAndJoin()
        job = null
        accumulate()
    }

    private fun accumulate() {
        resumedAtMs?.let { accumulatedMs += env.clock.elapsedMs() - it }
        resumedAtMs = null
    }

    private fun elapsed(): Long = accumulatedMs + (resumedAtMs?.let { env.clock.elapsedMs() - it } ?: 0)

    private suspend fun publishLoop() {
        while (currentJobActive()) {
            val visible = env.display.interactive.value
            publish(visible)
            val interval = if (visible) (env.settings.loaded.value ?: sessionSettings).uiIntervalMs else HIDDEN_INTERVAL_MS
            // Wakes early when the screen turns on so the user never looks at an old value.
            withTimeoutOrNull(interval) { env.display.interactive.first { it != visible } }
        }
    }

    private suspend fun currentJobActive() = kotlinx.coroutines.currentCoroutineContext().isActive

    private suspend fun publish(detailed: Boolean) {
        val now = env.clock.elapsedMs()
        val elapsed = elapsed()
        val frame = frame(now, detailed)
        frame.historyValue?.let {
            hasData = true
            history.add(elapsed, it, frame.historyPeak ?: it)
        }
        val settings = env.settings.loaded.value ?: sessionSettings
        val alert = if (frame.status == SensorStatus.MEASURING) alertText(frame.reading, settings, alertActive) else null
        if (alert != null && !alertActive && lastAlertMs.let { it == null || now - it > ALERT_INTERVAL_MS }) {
            lastAlertMs = now
            env.alerts.raise(type, alert)
        }
        alertActive = alert != null
        mutableState.update {
            it.copy(
                status = frame.status,
                elapsedMs = elapsed,
                reading = frame.reading,
                history = history.points,
                alertActive = alertActive,
                message = frame.message,
            )
        }
        if (hasData && elapsed - lastCheckpointMs >= CHECKPOINT_MS) checkpoint(completed = false)
    }

    /** Saves progress so a killed process loses at most a minute. */
    private suspend fun checkpoint(completed: Boolean): Long? {
        if (!hasData) return null
        val elapsed = elapsed()
        lastCheckpointMs = elapsed
        if (completed) history.flush()
        val session = summary(sessionSettings).copy(
            id = activeSessionId,
            startedAtMs = startedAtMs,
            endedAtMs = env.clock.wallMs(),
            durationMs = elapsed,
            completed = completed,
        )
        // Cancelling between the insert and storing its id would leave a duplicate row.
        return withContext(NonCancellable) {
            env.sessions.save(session, history.points).also { activeSessionId = it }
        }
    }

    private companion object {
        const val HIDDEN_INTERVAL_MS = 1_000L
        const val CHECKPOINT_MS = 60_000L
        const val ALERT_INTERVAL_MS = 30_000L
    }
}
