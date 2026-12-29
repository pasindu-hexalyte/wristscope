package com.hexaapps.wristscope.services.monitoring

import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.calculations.HistoryAggregator
import com.hexaapps.wristscope.domain.calculations.SoundAnalyzer
import com.hexaapps.wristscope.domain.calculations.SoundMath
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import com.hexaapps.wristscope.domain.models.MetricKey
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.SoundReading
import com.hexaapps.wristscope.domain.models.SoundScale
import com.hexaapps.wristscope.domain.models.UncalibratedDisplay
import com.hexaapps.wristscope.sensors.audio.AudioSource

fun AppSettings.soundScale(): SoundScale = when {
    soundCalibration != null -> SoundScale.CALIBRATED
    uncalibratedDisplay == UncalibratedDisplay.ESTIMATED -> SoundScale.ESTIMATED
    else -> SoundScale.DBFS
}

private fun AppSettings.soundOffset(): Double = when (soundScale()) {
    SoundScale.CALIBRATED -> soundCalibration!!.offsetDb
    SoundScale.ESTIMATED -> SoundMath.NOMINAL_OFFSET_DB
    SoundScale.DBFS -> 0.0
}

class SoundMonitor(env: MonitorEnvironment, private val source: AudioSource) :
    InstrumentMonitor<SoundReading>(InstrumentType.SOUND, env, SoundReading()) {

    private var analyzer: SoundAnalyzer? = null
    private var sampleRate = 0
    private var last = SoundReading()

    override val isSensorAvailable get() = source.isAvailable
    override val sensorDescription get() = source.description

    override fun prepare(settings: AppSettings) {
        analyzer = null
        last = SoundReading(weighting = settings.exposure.frequencyWeighting, scale = settings.soundScale())
    }

    override fun createHistory() = HistoryAggregator(mean = HistoryAggregator::decibelMean)

    override suspend fun acquire(settings: AppSettings) = source.blocks().collect { block ->
        val active = analyzer?.takeIf { sampleRate == block.sampleRate }
            ?: SoundAnalyzer(block.sampleRate, settings.exposure, settings.soundScale(), settings.soundOffset())
                .also { analyzer = it; sampleRate = block.sampleRate }
        active.process(block.samples)
    }

    override fun frame(nowMs: Long, detailed: Boolean): Frame<SoundReading> {
        val current = analyzer ?: return Frame(last, SensorStatus.WAITING)
        last = current.reading
        if (current.mutedSeconds > MUTED_AFTER_SECONDS) {
            return Frame(last.copy(level = null), SensorStatus.SIGNAL_LOST, message = "Microphone is muted by the system")
        }
        return Frame(
            last,
            if (last.level == null) SensorStatus.WAITING else SensorStatus.MEASURING,
            last.level,
            message = if (last.clipped) "Input overload" else null,
        )
    }

    override fun withoutLive(reading: SoundReading) = reading.copy(level = null, clipped = false)

    override fun onInterrupted() = Unit

    override fun alertText(reading: SoundReading, settings: AppSettings, wasActive: Boolean): String? {
        val level = reading.level ?: return null
        if (reading.scale == SoundScale.DBFS || settings.soundAlertDb <= 0) return null
        val threshold = settings.soundAlertDb - if (wasActive) HYSTERESIS_DB else 0
        val prefix = if (reading.scale == SoundScale.ESTIMATED) "About " else ""
        return if (level >= threshold) "$prefix${Format.level(level, reading.scale)} ${Format.levelUnit(reading)}" else null
    }

    override fun summary(settings: AppSettings): MeasurementSession {
        val profile = settings.exposure
        return MeasurementSession(
            type = type, startedAtMs = 0, endedAtMs = 0, durationMs = 0,
            minimum = last.minimum,
            maximum = last.maximum,
            average = last.equivalent,
            metrics = buildMap {
                last.equivalent?.let { put(MetricKey.EQUIVALENT, it) }
                last.peak?.let { put(MetricKey.PEAK_LEVEL, it) }
                last.dosePercent?.let { put(MetricKey.DOSE, it) }
                last.twa?.let { put(MetricKey.TWA, it) }
            },
            configuration = mapOf(
                "frequency_weighting" to profile.frequencyWeighting.name,
                "time_weighting" to profile.timeWeighting.name,
                "exposure_profile" to profile.name,
                "criterion_db" to profile.criterionDb.toString(),
                "exchange_rate_db" to profile.exchangeRateDb.toString(),
                "criterion_hours" to profile.durationHours.toString(),
                "threshold_db" to profile.thresholdDb.toString(),
                "offset_db" to Format.number(settings.soundOffset(), 2),
                "sample_rate_hz" to sampleRate.toString(),
            ),
            calibration = last.scale.name,
            sensorInfo = sensorDescription,
        )
    }

    private companion object {
        const val MUTED_AFTER_SECONDS = 1.0
        const val HYSTERESIS_DB = 3
    }
}
