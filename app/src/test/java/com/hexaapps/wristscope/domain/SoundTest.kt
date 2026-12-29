package com.hexaapps.wristscope.domain

import com.hexaapps.wristscope.domain.calculations.EquivalentLevel
import com.hexaapps.wristscope.domain.calculations.ExponentialDetector
import com.hexaapps.wristscope.domain.calculations.ExposureAccumulator
import com.hexaapps.wristscope.domain.calculations.FrequencyWeightingFilter
import com.hexaapps.wristscope.domain.calculations.SoundAnalyzer
import com.hexaapps.wristscope.domain.calculations.SoundMath
import com.hexaapps.wristscope.domain.models.ExposureProfile
import com.hexaapps.wristscope.domain.models.FrequencyWeighting
import com.hexaapps.wristscope.domain.models.SoundScale
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundTest {
    private val rate = 48_000
    private val niosh = ExposureProfile.presets.first { it.name == "NIOSH REL" }
    private val osha = ExposureProfile.presets.first { it.name == "OSHA PEL" }

    private fun tone(frequency: Double, amplitude: Double, seconds: Double) =
        ShortArray((rate * seconds).toInt()) { (amplitude * 32767 * sin(2 * PI * frequency * it / rate)).toInt().toShort() }

    private fun SoundAnalyzer.feed(samples: ShortArray) =
        samples.toList().chunked(2400).forEach { process(it.toShortArray()) }

    @Test fun `rms of a sine is amplitude over root two`() {
        val samples = DoubleArray(48_000) { sin(2 * PI * 1000 * it / rate) }
        assertEquals(1 / sqrt(2.0), SoundMath.rms(samples)!!, 1e-6)
    }

    @Test fun `rms rejects empty and invalid data`() {
        assertNull(SoundMath.rms(DoubleArray(0)))
        assertNull(SoundMath.rms(DoubleArray(4), 5))
        assertNull(SoundMath.rms(doubleArrayOf(0.1, Double.NaN)))
    }

    @Test fun `decibel conversion`() {
        assertEquals(0.0, SoundMath.amplitudeToDbfs(1.0)!!, 1e-9)
        assertEquals(-20.0, SoundMath.amplitudeToDbfs(0.1)!!, 1e-9)
        assertEquals(SoundMath.FLOOR_DBFS, SoundMath.amplitudeToDbfs(0.0)!!, 0.0)
        assertNull(SoundMath.amplitudeToDbfs(-1.0))
        assertNull(SoundMath.amplitudeToDbfs(Double.NaN))
    }

    @Test fun `calibration offset maps the measurement onto the reference`() {
        val offset = SoundMath.calibrationOffset(referenceDb = 94.0, measuredDbfs = -26.5)
        assertEquals(94.0, -26.5 + offset, 1e-9)
        assertEquals(112.35, SoundMath.NOMINAL_OFFSET_DB, 0.01)
    }

    /** Reference values from IEC 61672-1 table 3, inside the band where the design is accurate. */
    @Test fun `weighting matches the standard curves`() {
        val a = mapOf(31.5 to -39.4, 63.0 to -26.2, 125.0 to -16.1, 250.0 to -8.6, 500.0 to -3.2, 1000.0 to 0.0, 2000.0 to 1.2, 4000.0 to 1.0)
        val c = mapOf(31.5 to -3.0, 63.0 to -0.8, 125.0 to -0.2, 1000.0 to 0.0, 4000.0 to -0.8)
        for ((weighting, table) in mapOf(FrequencyWeighting.A to a, FrequencyWeighting.C to c)) {
            val filter = FrequencyWeightingFilter(weighting, rate)
            table.forEach { (f, expected) ->
                assertEquals("$weighting at $f Hz", expected, 20 * log10(filter.responseAt(f)), 0.4)
            }
        }
        val a8k = 20 * log10(FrequencyWeightingFilter(FrequencyWeighting.A, rate).responseAt(8000.0))
        assertEquals("documented high-frequency droop", -1.1, a8k, 1.5)
    }

    @Test fun `filter output agrees with its computed response`() {
        val filter = FrequencyWeightingFilter(FrequencyWeighting.A, rate)
        val output = DoubleArray(rate) { filter.process(sin(2 * PI * 125 * it / rate)) }
        val settled = output.copyOfRange(rate / 2, rate)
        assertEquals(filter.responseAt(125.0) / sqrt(2.0), SoundMath.rms(settled)!!, 1e-3)
    }

    @Test fun `leq averages energy and not decibels`() {
        val leq = EquivalentLevel()
        leq.add(10.0.pow(-6.0), 1.0) // -60 dB
        leq.add(10.0.pow(-2.0), 1.0) // -20 dB
        assertEquals(-23.01, leq.dbfs!!, 0.01) // the arithmetic mean would be -40
    }

    @Test fun `leq ignores invalid blocks`() {
        val leq = EquivalentLevel()
        assertNull(leq.dbfs)
        leq.add(Double.NaN, 1.0)
        leq.add(0.5, 0.0)
        assertNull(leq.dbfs)
    }

    @Test fun `slow response reaches 63 percent of a step after one second`() {
        val detector = ExponentialDetector(1.0)
        detector.add(0.0, 0.05)
        var value = 0.0
        repeat(20) { value = detector.add(1.0, 0.05) }
        assertEquals(0.632, value, 0.001)
    }

    @Test fun `dose follows criterion and exchange rate`() {
        fun dose(profile: ExposureProfile, level: Double, hours: Double) =
            ExposureAccumulator(profile).apply { add(level, hours * 3600) }.dosePercent
        assertEquals(100.0, dose(niosh, 85.0, 8.0), 1e-9)
        assertEquals(100.0, dose(niosh, 88.0, 4.0), 1e-9)
        assertEquals(100.0, dose(osha, 95.0, 4.0), 1e-9)
        assertEquals(0.0, dose(niosh, 79.9, 8.0), 0.0)
    }

    @Test fun `twa inverts dose`() {
        assertEquals(85.0, ExposureAccumulator(niosh).apply { add(85.0, 8 * 3600.0) }.timeWeightedAverage!!, 1e-9)
        assertEquals(85.0, ExposureAccumulator(osha).apply { add(90.0, 4 * 3600.0) }.timeWeightedAverage!!, 1e-9)
        assertNull(ExposureAccumulator(niosh).timeWeightedAverage)
    }

    @Test fun `analyzer reads a calibrated tone at its true level`() {
        val analyzer = SoundAnalyzer(rate, niosh, SoundScale.CALIBRATED, offsetDb = 100.0)
        analyzer.feed(tone(1000.0, 0.1, 3.0)) // RMS -23.01 dBFS
        val r = analyzer.reading
        assertEquals(76.99, r.level!!, 0.1)
        assertEquals(76.99, r.equivalent!!, 0.1)
        assertEquals(80.0, r.peak!!, 0.2)
        assertTrue(r.minimum!! <= r.level!! && r.level!! <= r.maximum!!)
    }

    @Test fun `relative scale never reports dose`() {
        val analyzer = SoundAnalyzer(rate, niosh, SoundScale.DBFS, 0.0)
        analyzer.feed(tone(1000.0, 0.9, 1.0))
        assertNotNull(analyzer.reading.level)
        assertNull(analyzer.reading.dosePercent)
        assertNull(analyzer.reading.twa)
    }

    @Test fun `invalid and muted audio yields no reading`() {
        val analyzer = SoundAnalyzer(rate, niosh, SoundScale.ESTIMATED, 112.0)
        assertFalse(analyzer.process(ShortArray(0)))
        assertFalse(analyzer.process(ShortArray(10), 11))
        repeat(30) { assertFalse(analyzer.process(ShortArray(2400))) }
        assertNull(analyzer.reading.level)
        assertEquals(1.5, analyzer.mutedSeconds, 1e-9)
        analyzer.feed(tone(1000.0, 0.1, 1.0))
        assertEquals(0.0, analyzer.mutedSeconds, 0.0)
    }

    @Test fun `clipping is flagged`() {
        val analyzer = SoundAnalyzer(rate, niosh, SoundScale.ESTIMATED, 112.0)
        analyzer.feed(tone(1000.0, 1.0, 1.0))
        assertTrue(analyzer.reading.clipped)
    }
}
