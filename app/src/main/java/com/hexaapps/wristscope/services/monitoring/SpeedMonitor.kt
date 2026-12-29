package com.hexaapps.wristscope.services.monitoring

import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.calculations.FixResult
import com.hexaapps.wristscope.domain.calculations.HistoryAggregator
import com.hexaapps.wristscope.domain.calculations.SpeedAnalyzer
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import com.hexaapps.wristscope.domain.models.MetricKey
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.SpeedReading
import com.hexaapps.wristscope.sensors.location.LocationSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest

class SpeedMonitor(env: MonitorEnvironment, private val source: LocationSource) :
    InstrumentMonitor<SpeedReading>(InstrumentType.SPEED, env, SpeedReading()) {

    private var analyzer = SpeedAnalyzer(0.0)
    private var baseIntervalMs = 1_000L
    private val intervalMs = MutableStateFlow(1_000L)
    private var stationarySinceMs: Long? = null
    private var sawFix = false
    private var lastRejection: FixResult? = null

    override val isSensorAvailable get() = source.isAvailable
    override val sensorDescription get() = source.description

    override fun prepare(settings: AppSettings) {
        baseIntervalMs = (settings.gpsIntervalSeconds * 1000 * settings.batteryMode.locationFactor).toLong()
        analyzer = SpeedAnalyzer(settings.speedSmoothing.timeConstantSeconds)
        sawFix = false
        lastRejection = null
        stationarySinceMs = null
        applyInterval(baseIntervalMs)
    }

    override fun createHistory() = HistoryAggregator()

    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun acquire(settings: AppSettings) =
        intervalMs.flatMapLatest { source.fixes(it) }.collect { fix ->
            val now = env.clock.elapsedMs()
            val result = analyzer.add(fix, now)
            lastRejection = result.takeIf { it != FixResult.ACCEPTED }
            if (result == FixResult.ACCEPTED) {
                sawFix = true
                adaptInterval(now)
            }
        }

    /** Asks for fewer fixes after standing still for a while, and speeds up on the first movement. */
    private fun adaptInterval(nowMs: Long) {
        if ((analyzer.reading.speedMps ?: return) > 0.0) {
            stationarySinceMs = null
            applyInterval(baseIntervalMs)
        } else {
            val since = stationarySinceMs ?: nowMs.also { stationarySinceMs = it }
            if (nowMs - since > STATIONARY_AFTER_MS) applyInterval(maxOf(baseIntervalMs, STATIONARY_INTERVAL_MS))
        }
    }

    private fun applyInterval(value: Long) {
        analyzer.staleAfterMs = maxOf(5_000, value * 3)
        intervalMs.value = value
    }

    override fun frame(nowMs: Long, detailed: Boolean): Frame<SpeedReading> {
        val lost = analyzer.expire(nowMs)
        val reading = analyzer.reading
        val status = when {
            lost -> SensorStatus.SIGNAL_LOST
            reading.speedMps != null -> SensorStatus.MEASURING
            else -> SensorStatus.WAITING
        }
        val message = when {
            status == SensorStatus.MEASURING -> null
            !source.isEnabled -> "Location is off in watch settings"
            lastRejection == FixResult.INACCURATE -> "Weak signal, move outdoors"
            !sawFix -> "Searching for satellites"
            else -> "Waiting for a new fix"
        }
        return Frame(reading, status, reading.speedMps, message = message)
    }

    override fun withoutLive(reading: SpeedReading) =
        reading.copy(speedMps = null, speedAccuracyMps = null, source = null, fixAgeMs = null)

    override fun onInterrupted() = analyzer.breakTrack()

    override fun alertText(reading: SpeedReading, settings: AppSettings, wasActive: Boolean): String? {
        val kmh = (reading.speedMps ?: return null) * 3.6
        if (settings.speedAlertKmh <= 0) return null
        val threshold = settings.speedAlertKmh * if (wasActive) 0.95 else 1.0
        return if (kmh >= threshold) {
            "${Format.speed(reading.speedMps, settings.speedUnit)} ${settings.speedUnit.label}"
        } else null
    }

    override fun summary(settings: AppSettings) = MeasurementSession(
        type = type, startedAtMs = 0, endedAtMs = 0, durationMs = 0,
        minimum = analyzer.minimumMps,
        maximum = analyzer.reading.maximumMps,
        average = analyzer.reading.averageMps,
        metrics = mapOf(MetricKey.DISTANCE to analyzer.reading.distanceM),
        configuration = mapOf(
            "gps_interval_ms" to baseIntervalMs.toString(),
            "smoothing_s" to settings.speedSmoothing.timeConstantSeconds.toString(),
        ),
        calibration = "NOT_APPLICABLE",
        sensorInfo = sensorDescription,
    )

    private companion object {
        const val STATIONARY_AFTER_MS = 30_000L
        const val STATIONARY_INTERVAL_MS = 4_000L
    }
}
