package com.hexaapps.wristscope.domain.calculations

import com.hexaapps.wristscope.domain.models.ExposureProfile
import com.hexaapps.wristscope.domain.models.FrequencyWeighting
import com.hexaapps.wristscope.domain.models.SoundReading
import com.hexaapps.wristscope.domain.models.SoundScale
import kotlin.math.abs
import kotlin.math.max

/** Turns PCM blocks into sound metrics. Keeps statistics only; samples are discarded per block. */
class SoundAnalyzer(
    private val sampleRate: Int,
    private val profile: ExposureProfile,
    private val scale: SoundScale,
    private val offsetDb: Double,
) {
    private val levelFilter = FrequencyWeightingFilter(profile.frequencyWeighting, sampleRate)
    private val peakFilter = FrequencyWeightingFilter(FrequencyWeighting.C, sampleRate)
    private val detector = ExponentialDetector(profile.timeWeighting.seconds)
    private val equivalent = EquivalentLevel()
    private val exposure = ExposureAccumulator(profile)
    private var peak = 0.0
    private var warmupSamples = (sampleRate * WARMUP_SECONDS).toInt()

    /** Length of the current run of all-zero audio, which is how Android delivers a blocked microphone. */
    var mutedSeconds = 0.0
        private set

    var reading = SoundReading(weighting = profile.frequencyWeighting, scale = scale)
        private set

    /** Returns false when the block carried no usable audio. */
    fun process(samples: ShortArray, count: Int = samples.size): Boolean {
        if (count <= 0 || count > samples.size) return false
        if ((0 until count).all { samples[it] == 0.toShort() }) {
            mutedSeconds += count.toDouble() / sampleRate
            return false
        }
        mutedSeconds = 0.0
        var sum = 0.0
        var used = 0
        var clippedSamples = 0
        for (i in 0 until count) {
            val raw = samples[i] / 32768.0
            val weighted = levelFilter.process(raw)
            val peakWeighted = peakFilter.process(raw)
            // Microphone start-up thumps and filter settling would otherwise set the maximum.
            if (warmupSamples > 0) {
                warmupSamples--
                continue
            }
            if (abs(raw) >= CLIP_LEVEL) clippedSamples++
            sum += weighted * weighted
            peak = max(peak, abs(peakWeighted))
            used++
        }
        if (used == 0) return false

        val meanSquare = sum / used
        val duration = used.toDouble() / sampleRate
        equivalent.add(meanSquare, duration)
        val level = SoundMath.energyToDbfs(detector.add(meanSquare, duration))?.plus(offsetDb) ?: return false
        val exposureMeaningful = scale != SoundScale.DBFS
        if (exposureMeaningful) exposure.add(level, duration)

        reading = reading.copy(
            level = level,
            minimum = minOf(reading.minimum ?: level, level),
            maximum = maxOf(reading.maximum ?: level, level),
            equivalent = equivalent.dbfs?.plus(offsetDb),
            peak = SoundMath.amplitudeToDbfs(peak)?.plus(offsetDb),
            dosePercent = if (exposureMeaningful) exposure.dosePercent else null,
            twa = if (exposureMeaningful) exposure.timeWeightedAverage else null,
            clipped = clippedSamples > 0,
        )
        return true
    }

    private companion object {
        const val WARMUP_SECONDS = 0.3
        const val CLIP_LEVEL = 32700 / 32768.0
    }
}
