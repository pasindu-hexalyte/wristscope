package com.hexaapps.wristscope.domain.calculations

import com.hexaapps.wristscope.domain.models.Spectrum
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

object SpectrumAnalyzer {
    const val MIN_FREQUENCY_HZ = 1.0
    const val MIN_CONFIDENCE = 0.35
    private const val MIN_SAMPLES = 64
    private const val DISPLAY_BINS = 32

    /**
     * Sums the power spectra of the three axes. Working per axis matters: the vector magnitude is
     * rectified, which would report a single-axis vibration at twice its real frequency.
     *
     * @param timesNs sensor timestamps, oldest first; intervals need not be uniform.
     * @param noiseFloorRms vibration below this RMS yields no dominant frequency.
     */
    fun analyze(
        timesNs: LongArray,
        axes: Array<DoubleArray>,
        noiseFloorRms: Double = 0.05,
    ): Spectrum? {
        val count = timesNs.size
        if (count < MIN_SAMPLES || axes.any { it.size != count }) return null
        // Never fewer points than samples: decimating without a filter would alias.
        val size = count.takeHighestOneBit().let { if (it == count) it else it * 2 }
        val span = (timesNs.last() - timesNs.first()) / 1e9
        if (span <= 0) return null
        val sampleRate = (count - 1) / span
        // Dropped batches make interpolation invent data, so refuse to analyse across them.
        for (i in 1 until count) if ((timesNs[i] - timesNs[i - 1]) / 1e9 > 5 / sampleRate) return null

        val power = DoubleArray(size / 2)
        val step = span / (size - 1)
        val rate = 1 / step
        var totalSquare = 0.0
        for (axis in axes) {
            val re = resample(timesNs, axis, size, step)
            val mean = re.average()
            for (i in re.indices) {
                re[i] -= mean
                totalSquare += re[i] * re[i]
                re[i] *= 0.5 - 0.5 * cos(2 * PI * i / (size - 1))
            }
            val im = DoubleArray(size)
            Fft.transform(re, im)
            for (k in power.indices) power[k] += re[k] * re[k] + im[k] * im[k]
        }

        val binHz = rate / size
        // Interpolating up from fewer samples does not add bandwidth.
        val maxHz = minOf(sampleRate, rate) * 0.45
        val first = max(2, (MIN_FREQUENCY_HZ / binHz).toInt())
        val last = minOf(power.size - 2, (maxHz / binHz).toInt())
        if (last <= first) return null

        val peak = (first..last).maxBy { power[it] }
        val total = (first..last).sumOf { power[it] }
        val nearPeak = (peak - 2..peak + 2).filter { it in first..last }.sumOf { power[it] }
        val confidence = if (total > 0) nearPeak / total else 0.0
        val rms = sqrt(totalSquare / size)
        val dominant = if (rms >= noiseFloorRms && confidence >= MIN_CONFIDENCE) {
            (peak + parabolicOffset(power[peak - 1], power[peak], power[peak + 1])) * binHz
        } else null

        return Spectrum(downsample(power, first, last), last * binHz, dominant, confidence)
    }

    private fun resample(timesNs: LongArray, values: DoubleArray, size: Int, step: Double): DoubleArray {
        var index = 0
        return DoubleArray(size) { i ->
            val t = timesNs.first() + (i * step * 1e9)
            while (index < timesNs.size - 2 && timesNs[index + 1] < t) index++
            val dt = (timesNs[index + 1] - timesNs[index]).toDouble()
            val fraction = if (dt <= 0) 0.0 else ((t - timesNs[index]) / dt).coerceIn(0.0, 1.0)
            values[index] + fraction * (values[index + 1] - values[index])
        }
    }

    private fun parabolicOffset(left: Double, center: Double, right: Double): Double {
        val a = sqrt(left)
        val b = sqrt(center)
        val c = sqrt(right)
        val denominator = a - 2 * b + c
        return if (abs(denominator) < 1e-12) 0.0 else (0.5 * (a - c) / denominator).coerceIn(-0.5, 0.5)
    }

    private fun downsample(power: DoubleArray, first: Int, last: Int): List<Float> {
        val peak = (first..last).maxOf { power[it] }
        if (peak <= 0) return List(DISPLAY_BINS) { 0f }
        return List(DISPLAY_BINS) { i ->
            val from = i * (last + 1) / DISPLAY_BINS
            val to = max(from + 1, (i + 1) * (last + 1) / DISPLAY_BINS)
            val value = (from until to).maxOf { if (it < first) 0.0 else power[it] }
            sqrt(value / peak).toFloat()
        }
    }
}
