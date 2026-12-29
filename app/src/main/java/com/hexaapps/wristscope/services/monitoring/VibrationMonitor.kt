package com.hexaapps.wristscope.services.monitoring

import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.calculations.HistoryAggregator
import com.hexaapps.wristscope.domain.calculations.VibrationAnalyzer
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import com.hexaapps.wristscope.domain.models.MetricKey
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.domain.models.Spectrum
import com.hexaapps.wristscope.domain.models.VibrationReading
import com.hexaapps.wristscope.sensors.motion.MotionKind
import com.hexaapps.wristscope.sensors.motion.MotionSource

class VibrationMonitor(env: MonitorEnvironment, private val source: MotionSource) :
    InstrumentMonitor<VibrationReading>(InstrumentType.VIBRATION, env, VibrationReading()) {

    private var analyzer = VibrationAnalyzer(1.0, noiseFilter = true, frequencyAnalysis = true)
    private var last = VibrationReading()
    private var lastSampleMs: Long? = null
    private var lastSpectrumMs = 0L
    private var spectrum: Spectrum? = null

    /** Most confident dominant frequency of the session, which is what the summary reports. */
    private var bestSpectrum: Spectrum? = null

    override val isSensorAvailable get() = source.isAvailable
    override val sensorDescription get() = source.description

    /** The vibration motor shakes the accelerometer, so haptics stay off while this is true. */
    val isMeasuring: Boolean get() = state.value.phase == SessionPhase.RUNNING

    override fun prepare(settings: AppSettings) {
        analyzer = VibrationAnalyzer(
            windowSeconds = settings.vibrationWindowMs / 1000.0,
            noiseFilter = settings.noiseFilter,
            frequencyAnalysis = settings.frequencyAnalysis,
            noiseFloorRms = maxOf(
                VibrationAnalyzer.DEFAULT_NOISE_FLOOR,
                (settings.motionCalibration?.noiseFloorRms ?: 0.0) * 2,
            ),
            gyroscopeAvailable = source.hasGyroscope,
        )
        last = VibrationReading(gyroscopeAvailable = source.hasGyroscope)
        clearLive()
        bestSpectrum = null
    }

    private fun clearLive() {
        lastSampleMs = null
        lastSpectrumMs = 0
        spectrum = null
    }

    override fun createHistory() = HistoryAggregator()

    override suspend fun acquire(settings: AppSettings) =
        source.samples(settings.batteryMode.motionPeriodUs).collect { s ->
            if (s.kind == MotionKind.ACCELERATION) {
                if (analyzer.addAcceleration(s.timeNs, s.x, s.y, s.z)) lastSampleMs = env.clock.elapsedMs()
            } else {
                analyzer.addAngularRate(s.timeNs, s.x, s.y, s.z)
            }
        }

    override fun frame(nowMs: Long, detailed: Boolean): Frame<VibrationReading> {
        val sampleMs = lastSampleMs ?: return Frame(last, SensorStatus.WAITING, message = "Settling gravity filter")
        if (nowMs - sampleMs > LOST_AFTER_MS) {
            return Frame(withoutLive(last), SensorStatus.SIGNAL_LOST, message = "Accelerometer stopped responding")
        }
        // The spectrum spans seconds of data, so recomputing it for every frame would waste power.
        // With the display off it still runs occasionally so the summary has a frequency.
        val due = nowMs - lastSpectrumMs >= if (detailed) SPECTRUM_INTERVAL_MS else HIDDEN_SPECTRUM_INTERVAL_MS
        val snapshot = analyzer.snapshot(detailed = detailed, analyzeSpectrum = due)
            ?: return Frame(last, SensorStatus.WAITING)
        if (due) {
            lastSpectrumMs = nowMs
            spectrum = snapshot.spectrum
            snapshot.spectrum?.let {
                if (it.dominantHz != null && it.confidence > (bestSpectrum?.confidence ?: 0.0)) bestSpectrum = it
            }
        }
        last = snapshot.copy(spectrum = spectrum)
        return Frame(last, SensorStatus.MEASURING, last.rms, last.windowPeak)
    }

    override fun withoutLive(reading: VibrationReading) = VibrationReading(
        sessionPeak = reading.sessionPeak, maximumRms = reading.maximumRms, sessionRms = reading.sessionRms,
        gyroscopeAvailable = reading.gyroscopeAvailable,
    )

    override fun onInterrupted() {
        analyzer.restart()
        clearLive()
    }

    override fun alertText(reading: VibrationReading, settings: AppSettings, wasActive: Boolean): String? {
        val rms = reading.rms ?: return null
        if (settings.vibrationAlertMps2 <= 0) return null
        val threshold = settings.vibrationAlertMps2 * if (wasActive) 0.9 else 1.0
        val unit = settings.accelerationUnit
        return if (rms >= threshold) "${Format.acceleration(rms, unit)} ${unit.label} RMS" else null
    }

    override fun summary(settings: AppSettings) = MeasurementSession(
        type = type, startedAtMs = 0, endedAtMs = 0, durationMs = 0,
        minimum = analyzer.minimumRms,
        maximum = last.maximumRms,
        average = last.sessionRms,
        metrics = buildMap {
            last.sessionPeak?.let { put(MetricKey.PEAK_ACCELERATION, it) }
            last.samplingHz?.let { put(MetricKey.SAMPLING, it) }
            bestSpectrum?.let {
                put(MetricKey.FREQUENCY, it.dominantHz!!)
                put(MetricKey.FREQUENCY_CONFIDENCE, it.confidence)
            }
        },
        configuration = mapOf(
            "window_ms" to settings.vibrationWindowMs.toString(),
            "noise_filter" to settings.noiseFilter.toString(),
            "frequency_analysis" to settings.frequencyAnalysis.toString(),
        ),
        calibration = if (settings.motionCalibration == null) "NOT_CHECKED" else "REST_CHECKED",
        sensorInfo = sensorDescription,
    )

    private companion object {
        const val LOST_AFTER_MS = 1_500L
        const val SPECTRUM_INTERVAL_MS = 1_000L
        const val HIDDEN_SPECTRUM_INTERVAL_MS = 10_000L
    }
}
