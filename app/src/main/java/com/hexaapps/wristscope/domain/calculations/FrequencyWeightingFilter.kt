package com.hexaapps.wristscope.domain.calculations

import com.hexaapps.wristscope.domain.models.FrequencyWeighting
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * IEC 61672-1 A and C weighting as cascaded first-order sections, discretised with the bilinear
 * transform and normalised to 0 dB at 1 kHz.
 *
 * The bilinear transform compresses the top of the band, so at 48 kHz the response falls below the
 * analogue curve above roughly 8 kHz. See docs/MEASUREMENTS.md.
 */
class FrequencyWeightingFilter(weighting: FrequencyWeighting, private val sampleRate: Int) {
    private class Section(val b0: Double, val b1: Double, val a1: Double) {
        var x1 = 0.0
        var y1 = 0.0
        fun process(x: Double): Double {
            val y = b0 * x + b1 * x1 - a1 * y1
            x1 = x
            y1 = y
            return y
        }
    }

    private val sections: Array<Section> = when (weighting) {
        FrequencyWeighting.Z -> emptyArray()
        FrequencyWeighting.C -> arrayOf(highPass(F1), highPass(F1), lowPass(F4), lowPass(F4))
        FrequencyWeighting.A -> arrayOf(
            highPass(F1), highPass(F1), highPass(F2), highPass(F3), lowPass(F4), lowPass(F4),
        )
    }

    private val gain: Double = 1.0 / rawResponse(1000.0)

    fun process(sample: Double): Double {
        var value = sample
        for (section in sections) value = section.process(value)
        return value * gain
    }

    fun reset() = sections.forEach { it.x1 = 0.0; it.y1 = 0.0 }

    /** Linear magnitude response at [frequencyHz], 1.0 at 1 kHz. */
    fun responseAt(frequencyHz: Double): Double = rawResponse(frequencyHz) * gain

    private fun rawResponse(frequencyHz: Double): Double {
        val w = 2 * PI * frequencyHz / sampleRate
        return sections.fold(1.0) { acc, s ->
            acc * hypot(s.b0 + s.b1 * cos(w), s.b1 * sin(w)) / hypot(1 + s.a1 * cos(w), s.a1 * sin(w))
        }
    }

    private fun highPass(cornerHz: Double): Section {
        val k = 2.0 * sampleRate
        val w = 2 * PI * cornerHz
        return Section(k / (k + w), -k / (k + w), (w - k) / (k + w))
    }

    private fun lowPass(cornerHz: Double): Section {
        val k = 2.0 * sampleRate
        val w = 2 * PI * cornerHz
        return Section(w / (k + w), w / (k + w), (w - k) / (k + w))
    }

    private companion object {
        const val F1 = 20.598997
        const val F2 = 107.65265
        const val F3 = 737.86223
        const val F4 = 12194.217
    }
}
