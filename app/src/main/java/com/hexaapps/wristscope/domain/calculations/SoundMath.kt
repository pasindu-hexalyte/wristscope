package com.hexaapps.wristscope.domain.calculations

import com.hexaapps.wristscope.domain.models.ExposureProfile
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

object SoundMath {
    /** Digital silence is reported at this floor rather than as negative infinity. */
    const val FLOOR_DBFS = -120.0

    /**
     * Offset implied by the Android CDD microphone recommendation: a 1 kHz tone at 90 dB SPL gives
     * RMS 2500 on 16-bit samples. Devices only approximate this, so it supports an estimate and
     * never a verified level.
     */
    val NOMINAL_OFFSET_DB = 90.0 - 20 * log10(2500.0 / 32768.0)

    fun rms(samples: DoubleArray, count: Int = samples.size): Double? {
        if (count <= 0 || count > samples.size) return null
        var sum = 0.0
        for (i in 0 until count) {
            if (!samples[i].isFinite()) return null
            sum += samples[i] * samples[i]
        }
        return sqrt(sum / count)
    }

    /** 0 dBFS is an RMS of 1.0, so a full-scale sine reads -3.01 dBFS. */
    fun amplitudeToDbfs(amplitude: Double): Double? = when {
        !amplitude.isFinite() || amplitude < 0 -> null
        amplitude == 0.0 -> FLOOR_DBFS
        else -> (20 * log10(amplitude)).coerceAtLeast(FLOOR_DBFS)
    }

    fun energyToDbfs(meanSquare: Double): Double? =
        if (!meanSquare.isFinite() || meanSquare < 0) null else amplitudeToDbfs(sqrt(meanSquare))

    /** Offset that makes a measured dBFS value agree with a reference meter. */
    fun calibrationOffset(referenceDb: Double, measuredDbfs: Double): Double = referenceDb - measuredDbfs
}

/** Leq: averages energy over time, never decibels. */
class EquivalentLevel {
    private var energySeconds = 0.0
    var seconds = 0.0
        private set

    fun add(meanSquare: Double, durationSeconds: Double) {
        if (!meanSquare.isFinite() || meanSquare < 0 || durationSeconds <= 0) return
        energySeconds += meanSquare * durationSeconds
        seconds += durationSeconds
    }

    val dbfs: Double? get() = if (seconds <= 0) null else SoundMath.energyToDbfs(energySeconds / seconds)
}

/** Exponential time weighting (Fast / Slow) on the squared signal. */
class ExponentialDetector(private val timeConstantSeconds: Double) {
    private var state: Double? = null

    fun add(meanSquare: Double, durationSeconds: Double): Double {
        val previous = state
        // Seeding with the first block avoids a false ramp up from silence.
        val next = if (previous == null) meanSquare else {
            val decay = exp(-durationSeconds / timeConstantSeconds)
            previous * decay + meanSquare * (1 - decay)
        }
        state = next
        return next
    }
}

class ExposureAccumulator(private val profile: ExposureProfile) {
    var dosePercent = 0.0
        private set

    fun add(levelDb: Double, durationSeconds: Double) {
        if (!levelDb.isFinite() || durationSeconds <= 0 || levelDb < profile.thresholdDb) return
        val allowedSeconds =
            profile.durationHours * 3600 / 2.0.pow((levelDb - profile.criterionDb) / profile.exchangeRateDb)
        dosePercent += 100 * durationSeconds / allowedSeconds
    }

    /**
     * The steady level that would give this dose over the profile's full reference duration, which
     * treats the rest of the shift as quiet. Null until any dose has accumulated.
     */
    val timeWeightedAverage: Double?
        get() = if (dosePercent <= 0) null
        else profile.criterionDb + profile.exchangeRateDb / log10(2.0) * log10(dosePercent / 100)
}
