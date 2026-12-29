package com.hexaapps.wristscope.core.utilities

import com.hexaapps.wristscope.domain.models.AccelerationUnit
import com.hexaapps.wristscope.domain.models.ExposureProfile
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import com.hexaapps.wristscope.domain.models.SoundReading
import com.hexaapps.wristscope.domain.models.SoundScale
import com.hexaapps.wristscope.domain.models.SpeedUnit
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Single place that turns measurements into text, so both appearance modes always agree. */
object Format {
    const val NONE = "--"

    fun number(value: Double?, decimals: Int): String =
        if (value == null || !value.isFinite()) NONE
        else String.format(Locale.getDefault(), "%.${decimals}f", value)
            // "-0.0" is rounding noise, not a direction.
            .let { if (it.trimStart('-').all { c -> c == '0' || !c.isDigit() }) it.trimStart('-') else it }

    /** An uncalibrated estimate is good to a few dB at best, so it gets no decimals. */
    fun level(value: Double?, scale: SoundScale): String =
        number(value, if (scale == SoundScale.ESTIMATED) 0 else 1)

    fun levelUnit(reading: SoundReading): String =
        if (reading.scale == SoundScale.DBFS) "dBFS (${reading.weighting.symbol})"
        else "dB(${reading.weighting.symbol})"

    fun scaleLabel(scale: SoundScale): String = when (scale) {
        SoundScale.CALIBRATED -> "User calibrated"
        SoundScale.ESTIMATED -> "Uncalibrated estimate"
        SoundScale.DBFS -> "Uncalibrated, relative"
    }

    fun speed(mps: Double?, unit: SpeedUnit): String = number(mps?.times(unit.perMps), 1)

    fun acceleration(mps2: Double?, unit: AccelerationUnit): String =
        number(mps2?.times(unit.perMps2), if (unit == AccelerationUnit.G) 3 else 2)

    fun distance(meters: Double?, unit: SpeedUnit): String = when {
        meters == null -> NONE
        unit == SpeedUnit.MPH -> "${number(meters / 1609.344, 2)} mi"
        meters < 1000 -> "${number(meters, 0)} m"
        else -> "${number(meters / 1000, 2)} km"
    }

    fun duration(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        else String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60)
    }

    fun dose(percent: Double?): String = number(percent, if ((percent ?: 0.0) < 10) 1 else 0) +
        if (percent == null) "" else "%"

    fun dateTime(ms: Long): String =
        DateTimeFormatter.ofPattern("d MMM HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms))

    fun profile(p: ExposureProfile): String =
        "${number(p.criterionDb, 0)} dB, ${number(p.exchangeRateDb, 0)} dB exchange, ${number(p.durationHours, 0)} h"

    fun title(type: InstrumentType): String = when (type) {
        InstrumentType.SOUND -> "Sound meter"
        InstrumentType.SPEED -> "Speedometer"
        InstrumentType.VIBRATION -> "Vibration meter"
    }

    /** One-line headline for a stored session: Leq, top speed or RMS. */
    fun headline(s: MeasurementSession, speedUnit: SpeedUnit, unit: AccelerationUnit): String = when (s.type) {
        InstrumentType.SOUND -> {
            val scale = SoundScale.entries.firstOrNull { it.name == s.calibration } ?: SoundScale.ESTIMATED
            "${if (scale == SoundScale.ESTIMATED) "≈" else ""}${level(s.average, scale)} " +
                if (scale == SoundScale.DBFS) "dBFS avg" else "dB avg"
        }
        InstrumentType.SPEED -> "${speed(s.maximum, speedUnit)} ${speedUnit.label} max"
        InstrumentType.VIBRATION -> "${acceleration(s.average, unit)} ${unit.label} RMS"
    }
}
