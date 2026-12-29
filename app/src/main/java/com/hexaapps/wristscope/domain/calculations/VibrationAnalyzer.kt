package com.hexaapps.wristscope.domain.calculations

import com.hexaapps.wristscope.domain.models.MotionContext
import com.hexaapps.wristscope.domain.models.VibrationReading
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sqrt

object MotionMath {
    fun magnitude(x: Double, y: Double, z: Double): Double = sqrt(x * x + y * y + z * z)
}

/** One-pole low-pass that follows the actual sample spacing instead of assuming a fixed rate. */
class LowPass(cornerHz: Double) {
    private val rc = 1 / (2 * PI * cornerHz)
    private var state: Double? = null

    fun process(value: Double, dtSeconds: Double): Double {
        val previous = state
        val next = if (previous == null) value else previous + dtSeconds / (rc + dtSeconds) * (value - previous)
        state = next
        return next
    }
}

/** Estimates gravity per axis with a slow low-pass and returns what is left. */
class GravityFilter(cornerHz: Double = 0.3) {
    private val filters = Array(3) { LowPass(cornerHz) }

    fun remove(x: Double, y: Double, z: Double, dtSeconds: Double): DoubleArray = doubleArrayOf(
        x - filters[0].process(x, dtSeconds),
        y - filters[1].process(y, dtSeconds),
        z - filters[2].process(z, dtSeconds),
    )
}

class VibrationAnalyzer(
    private val windowSeconds: Double,
    private val noiseFilter: Boolean,
    private val frequencyAnalysis: Boolean,
    private val noiseFloorRms: Double = DEFAULT_NOISE_FLOOR,
    private val gyroscopeAvailable: Boolean = false,
) {
    private class Sample(val timeNs: Long, val x: Double, val y: Double, val z: Double) {
        val square = x * x + y * y + z * z
    }

    private var gravity = GravityFilter()
    private var smoothing = newSmoothing()
    private val samples = ArrayDeque<Sample>()
    private val gyro = ArrayDeque<Pair<Long, Double>>()
    private var lastTimeNs: Long? = null
    private var settleUntilNs: Long? = null
    private var sessionSquareSum = 0.0
    private var sessionCount = 0L
    private var sessionPeak = 0.0
    private var maximumRms: Double? = null
    private var lastDominantHz: Double? = null
    private var minimumRmsValue: Double? = null

    val minimumRms: Double? get() = minimumRmsValue

    /** Returns false for samples that were rejected or used only to settle the gravity filter. */
    fun addAcceleration(timeNs: Long, x: Double, y: Double, z: Double): Boolean {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return false
        val previous = lastTimeNs
        if (previous != null && timeNs <= previous) return false
        // After a gap the filters hold an outdated gravity direction and must settle again.
        if (previous != null && timeNs - previous > MAX_GAP_NS) restart()
        val dt = lastTimeNs?.let { (timeNs - it) / 1e9 } ?: 0.0
        lastTimeNs = timeNs
        val settleUntil = settleUntilNs ?: (timeNs + SETTLE_NS).also { settleUntilNs = it }

        val dynamic = gravity.remove(x, y, z, dt)
        if (noiseFilter) for (i in 0..2) dynamic[i] = smoothing[i].process(dynamic[i], dt)
        if (timeNs < settleUntil) return false

        val sample = Sample(timeNs, dynamic[0], dynamic[1], dynamic[2])
        samples.addLast(sample)
        val keepNs = (max(windowSeconds, if (frequencyAnalysis) FFT_SECONDS else 0.0) * 1e9).toLong()
        while (samples.first().timeNs < timeNs - keepNs) samples.removeFirst()
        sessionSquareSum += sample.square
        sessionCount++
        sessionPeak = max(sessionPeak, sqrt(sample.square))
        return true
    }

    fun addAngularRate(timeNs: Long, x: Double, y: Double, z: Double) {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return
        gyro.addLast(timeNs to x * x + y * y + z * z)
        while (gyro.first().first < timeNs - 1_000_000_000L) gyro.removeFirst()
    }

    /** Forgets filter state after a pause while keeping session statistics. */
    fun restart() {
        gravity = GravityFilter()
        smoothing = newSmoothing()
        samples.clear()
        gyro.clear()
        lastTimeNs = null
        settleUntilNs = null
        lastDominantHz = null
    }

    /**
     * Computes window metrics. Skip [detailed] output while nobody is looking to save work.
     */
    fun snapshot(detailed: Boolean, analyzeSpectrum: Boolean = detailed): VibrationReading? {
        val latest = samples.lastOrNull() ?: return null
        val windowStart = latest.timeNs - (windowSeconds * 1e9).toLong()
        var sum = 0.0
        var count = 0
        var peak = 0.0
        for (i in samples.indices.reversed()) {
            val s = samples[i]
            if (s.timeNs < windowStart) break
            sum += s.square
            peak = max(peak, s.square)
            count++
        }
        val rms = sqrt(sum / count)
        // A partly filled window would record a misleading minimum.
        if (latest.timeNs - samples.first().timeNs >= windowSeconds * 0.9e9) {
            maximumRms = max(maximumRms ?: 0.0, rms)
            minimumRmsValue = minOf(minimumRmsValue ?: rms, rms)
        }

        val span = (latest.timeNs - samples.first().timeNs) / 1e9
        val angular = if (gyro.isEmpty()) null else sqrt(gyro.sumOf { it.second } / gyro.size)
        val analyzed = if (frequencyAnalysis && analyzeSpectrum && span >= FFT_SECONDS * 0.9) {
            SpectrumAnalyzer.analyze(
                LongArray(samples.size) { samples[it].timeNs },
                arrayOf(
                    DoubleArray(samples.size) { samples[it].x },
                    DoubleArray(samples.size) { samples[it].y },
                    DoubleArray(samples.size) { samples[it].z },
                ),
                noiseFloorRms = noiseFloorRms,
            )
        } else null
        if (analyzeSpectrum) lastDominantHz = analyzed?.dominantHz

        return VibrationReading(
            rms = rms,
            magnitude = sqrt(latest.square),
            windowPeak = sqrt(peak),
            sessionPeak = sessionPeak,
            maximumRms = maximumRms,
            sessionRms = sqrt(sessionSquareSum / sessionCount),
            x = latest.x,
            y = latest.y,
            z = latest.z,
            angularRateRms = angular,
            samplingHz = if (span > 0.5) (samples.size - 1) / span else null,
            waveform = if (detailed) waveform() else emptyList(),
            spectrum = analyzed,
            context = classify(rms, angular, lastDominantHz),
            gyroscopeAvailable = gyroscopeAvailable,
        )
    }

    /** Most recent samples of whichever axis is moving most, with its sign preserved. */
    private fun waveform(): List<Float> {
        val recent = samples.subList(max(0, samples.size - WAVEFORM_POINTS), samples.size)
        val axis = listOf<(Sample) -> Double>({ it.x }, { it.y }, { it.z })
            .maxBy { select -> recent.sumOf { select(it) * select(it) } }
        return recent.map { axis(it).toFloat() }
    }

    private fun classify(rms: Double, angularRate: Double?, dominantHz: Double?): MotionContext = when {
        rms < noiseFloorRms * 1.5 && (angularRate ?: 0.0) < 0.1 -> MotionContext.STILL
        // Rotation, or slow oscillation, is what an arm does. Machinery shakes without turning.
        angularRate != null && angularRate > WRIST_ROTATION_RAD_S -> MotionContext.WRIST_MOVEMENT
        dominantHz != null && dominantHz < WRIST_MAX_HZ -> MotionContext.WRIST_MOVEMENT
        dominantHz != null -> MotionContext.VIBRATION
        else -> MotionContext.UNKNOWN
    }

    private fun newSmoothing() = Array(3) { LowPass(NOISE_CORNER_HZ) }

    companion object {
        const val DEFAULT_NOISE_FLOOR = 0.05
        const val FFT_SECONDS = 2.56
        const val SETTLE_NS = 1_500_000_000L
        const val NOISE_CORNER_HZ = 40.0
        const val MAX_GAP_NS = 500_000_000L
        const val WRIST_ROTATION_RAD_S = 1.0
        const val WRIST_MAX_HZ = 4.0
        const val WAVEFORM_POINTS = 96
    }
}
