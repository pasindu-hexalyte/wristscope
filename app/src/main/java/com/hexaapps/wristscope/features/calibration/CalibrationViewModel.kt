package com.hexaapps.wristscope.features.calibration

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hexaapps.wristscope.data.preferences.SettingsRepository
import com.hexaapps.wristscope.domain.calculations.EquivalentLevel
import com.hexaapps.wristscope.domain.calculations.FrequencyWeightingFilter
import com.hexaapps.wristscope.domain.calculations.MotionMath
import com.hexaapps.wristscope.domain.calculations.SoundMath
import com.hexaapps.wristscope.domain.calculations.VibrationAnalyzer
import com.hexaapps.wristscope.domain.models.MotionCalibration
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.domain.models.SoundCalibration
import com.hexaapps.wristscope.sensors.SensorException
import com.hexaapps.wristscope.sensors.audio.AudioSource
import com.hexaapps.wristscope.sensors.motion.MotionKind
import com.hexaapps.wristscope.sensors.motion.MotionSource
import com.hexaapps.wristscope.services.monitoring.SoundMonitor
import com.hexaapps.wristscope.services.monitoring.VibrationMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class CalibrationState(
    val listening: Boolean = false,
    /** Weighted average over the last few seconds, relative to digital full scale. */
    val measuredDbfs: Double? = null,
    val referenceDb: Double = 74.0,
    val restCheckRunning: Boolean = false,
    val message: String? = null,
) {
    val offsetDb: Double? get() = measuredDbfs?.let { SoundMath.calibrationOffset(referenceDb, it) }
}

class CalibrationViewModel(
    private val audio: AudioSource,
    private val motion: MotionSource,
    private val sound: SoundMonitor,
    private val vibration: VibrationMonitor,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val mutable = MutableStateFlow(CalibrationState())
    val state: StateFlow<CalibrationState> = mutable.asStateFlow()
    private var listening: Job? = null
    val microphoneAvailable = audio.isAvailable
    val accelerometerAvailable = motion.isAvailable

    /** Opens the microphone for as long as the calibration screen is listening. */
    fun listen() {
        if (listening?.isActive == true) return
        if (sound.state.value.phase != SessionPhase.IDLE) {
            mutable.update { it.copy(message = "Stop the sound session first") }
            return
        }
        mutable.update { it.copy(listening = true, measuredDbfs = null, message = null) }
        listening = viewModelScope.launch {
            try {
                val weighting = settings.current().exposure.frequencyWeighting
                var filter: FrequencyWeightingFilter? = null
                val recent = ArrayDeque<Double>()
                var skipped = 0
                audio.blocks().map { block ->
                    val active = filter ?: FrequencyWeightingFilter(weighting, block.sampleRate).also { filter = it }
                    block.samples.sumOf { active.process(it / 32768.0).let { v -> v * v } } / block.samples.size
                }.flowOn(Dispatchers.Default).collect { meanSquare ->
                    if (skipped++ < SETTLING_BLOCKS) return@collect
                    recent.addLast(meanSquare)
                    if (recent.size > AVERAGED_BLOCKS) recent.removeFirst()
                    if (skipped % 10 != 0) return@collect
                    val average = EquivalentLevel().apply { recent.forEach { add(it, 1.0) } }.dbfs
                    mutable.update { state -> state.copy(measuredDbfs = average.takeIf { recent.size == AVERAGED_BLOCKS }) }
                }
            } catch (e: SensorException) {
                mutable.update { it.copy(message = e.message) }
            } finally {
                mutable.update { it.copy(listening = false) }
            }
        }
    }

    fun stopListening() {
        listening?.cancel()
        listening = null
    }

    fun adjustReference(delta: Double) =
        mutable.update { it.copy(referenceDb = (it.referenceDb + delta).coerceIn(30.0, 130.0)) }

    fun saveSound() {
        val current = state.value
        val measured = current.measuredDbfs ?: return
        val offset = current.offsetDb ?: return
        if (measured < MINIMUM_DBFS) {
            mutable.update { it.copy(message = "Signal too quiet. Use a steady source of 70 dB or more.") }
            return
        }
        stopListening()
        viewModelScope.launch {
            settings.update { it.copy(soundCalibration = SoundCalibration(offset, System.currentTimeMillis())) }
            mutable.update { it.copy(message = "Calibration saved") }
        }
    }

    fun clearSound() {
        viewModelScope.launch {
            settings.update { it.copy(soundCalibration = null) }
            mutable.update { it.copy(message = "Calibration removed") }
        }
    }

    /** Measures the accelerometer's own noise and gravity reading with the watch lying still. */
    fun checkRest() {
        if (state.value.restCheckRunning) return
        if (vibration.state.value.phase != SessionPhase.IDLE) {
            mutable.update { it.copy(message = "Stop the vibration session first") }
            return
        }
        mutable.update { it.copy(restCheckRunning = true, message = null) }
        viewModelScope.launch {
            val message = try {
                withContext(Dispatchers.Default) { measureRest() }
            } catch (e: SensorException) {
                e.message
            }
            mutable.update { it.copy(restCheckRunning = false, message = message) }
        }
    }

    private suspend fun measureRest(): String {
        val analyzer = VibrationAnalyzer(1.0, noiseFilter = true, frequencyAnalysis = false)
        var magnitudeSum = 0.0
        var count = 0
        withTimeoutOrNull(REST_CHECK_MS) {
            motion.samples(10_000).collect { s ->
                if (s.kind == MotionKind.ACCELERATION && analyzer.addAcceleration(s.timeNs, s.x, s.y, s.z)) {
                    magnitudeSum += MotionMath.magnitude(s.x, s.y, s.z)
                    count++
                }
            }
        }
        val rest = analyzer.snapshot(detailed = false)?.sessionRms ?: return "The accelerometer sent no data"
        if (rest > MAXIMUM_REST_RMS) return "Movement detected. Lay the watch on a solid surface and retry."
        settings.update {
            it.copy(motionCalibration = MotionCalibration(rest, magnitudeSum / count, System.currentTimeMillis()))
        }
        return "Rest check saved"
    }

    private companion object {
        const val SETTLING_BLOCKS = 10
        const val AVERAGED_BLOCKS = 60 // three seconds at 20 blocks per second
        const val MINIMUM_DBFS = -80.0
        const val REST_CHECK_MS = 6_000L
        const val MAXIMUM_REST_RMS = 0.25
    }
}
