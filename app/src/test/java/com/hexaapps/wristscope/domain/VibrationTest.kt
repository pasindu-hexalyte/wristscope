package com.hexaapps.wristscope.domain

import com.hexaapps.wristscope.domain.calculations.GravityFilter
import com.hexaapps.wristscope.domain.calculations.MotionMath
import com.hexaapps.wristscope.domain.calculations.SpectrumAnalyzer
import com.hexaapps.wristscope.domain.calculations.VibrationAnalyzer
import com.hexaapps.wristscope.domain.models.MotionContext
import com.hexaapps.wristscope.domain.models.STANDARD_GRAVITY
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VibrationTest {
    private fun VibrationAnalyzer.feed(
        seconds: Double, rate: Double = 100.0, startNs: Long = 0, signal: (Double) -> Double,
    ) {
        for (i in 0 until (seconds * rate).toInt()) {
            val t = i / rate
            addAcceleration(startNs + (t * 1e9).toLong(), signal(t), 0.0, STANDARD_GRAVITY)
        }
    }

    private fun analyzer(noiseFilter: Boolean = false) = VibrationAnalyzer(1.0, noiseFilter, frequencyAnalysis = true)

    @Test fun `magnitude`() = assertEquals(13.0, MotionMath.magnitude(3.0, 4.0, 12.0), 1e-12)

    @Test fun `gravity is removed at any orientation`() {
        val filter = GravityFilter()
        var out = DoubleArray(3)
        repeat(500) { out = filter.remove(5.6, 5.6, 5.7, 0.01) }
        assertEquals(0.0, MotionMath.magnitude(out[0], out[1], out[2]), 1e-9)
    }

    @Test fun `rms and peak of a sine`() {
        val a = analyzer().apply { feed(5.0) { 2 * sin(2 * PI * 12 * it) } }
        val r = a.snapshot(true)!!
        assertEquals(2 / sqrt(2.0), r.rms!!, 0.05)
        assertEquals(2.0, r.windowPeak!!, 0.05)
        assertEquals(2.0, r.sessionPeak!!, 0.1)
        assertEquals(100.0, r.samplingHz!!, 0.5)
    }

    @Test fun `peak leaves the window but stays in the session`() {
        val a = analyzer().apply { feed(6.0) { if (it in 2.0..2.005) 9.0 else 0.0 } }
        val r = a.snapshot(true)!!
        assertTrue(r.sessionPeak!! > 8.0)
        assertTrue(r.windowPeak!! < 1.0)
    }

    @Test fun `dominant frequency is found at every sampling rate`() {
        for ((rate, hz) in listOf(50.0 to 8.0, 100.0 to 17.3, 200.0 to 42.0)) {
            val r = analyzer().apply { feed(6.0, rate) { sin(2 * PI * hz * it) } }.snapshot(true)!!
            assertEquals("$hz Hz sampled at $rate Hz", hz, r.spectrum!!.dominantHz!!, 0.3)
            assertEquals(MotionContext.VIBRATION, r.context)
        }
    }

    @Test fun `frequency survives jittered timestamps`() {
        val random = Random(1)
        val times = LongArray(300) { it * 10_000_000L + random.nextLong(-1_500_000, 1_500_000) }
        val x = DoubleArray(300) { sin(2 * PI * 15 * times[it] / 1e9) }
        val s = SpectrumAnalyzer.analyze(times, arrayOf(x, DoubleArray(300), DoubleArray(300)))!!
        assertEquals(15.0, s.dominantHz!!, 0.3)
    }

    @Test fun `noise and stillness have no dominant frequency`() {
        val random = Random(7)
        val noise = analyzer().apply { feed(6.0) { random.nextDouble(-1.0, 1.0) } }.snapshot(true)!!
        assertNull(noise.spectrum!!.dominantHz)
        val still = analyzer().apply { feed(6.0) { 0.0 } }.snapshot(true)!!
        assertNull(still.spectrum!!.dominantHz)
        assertEquals(MotionContext.STILL, still.context)
    }

    @Test fun `spectrum refuses data with gaps`() {
        val times = LongArray(256) { it * 10_000_000L + if (it > 128) 400_000_000L else 0L }
        assertNull(SpectrumAnalyzer.analyze(times, Array(3) { DoubleArray(256) }))
    }

    @Test fun `rotation is reported as wrist movement`() {
        val a = analyzer()
        a.feed(5.0) { 3 * sin(2 * PI * 10 * it) }
        for (i in 0 until 50) a.addAngularRate(4_000_000_000L + i * 20_000_000L, 2.0, 0.0, 0.0)
        assertEquals(MotionContext.WRIST_MOVEMENT, a.snapshot(true)!!.context)
    }

    @Test fun `invalid and repeated samples are ignored`() {
        val a = analyzer()
        assertFalse(a.addAcceleration(0, Double.NaN, 0.0, 0.0))
        assertNull(a.snapshot(true))
        a.feed(3.0) { 0.0 }
        assertFalse(a.addAcceleration(1_000, 50.0, 0.0, 0.0))
        assertTrue(a.snapshot(true)!!.sessionPeak!! < 0.01)
    }

    @Test fun `a sampling gap does not register as a shock`() {
        val a = analyzer()
        a.feed(3.0) { 0.0 }
        // Resumes lying on its side, so gravity has moved to another axis.
        for (i in 0 until 300) a.addAcceleration(10_000_000_000L + i * 10_000_000L, STANDARD_GRAVITY, 0.0, 0.0)
        assertNotNull(a.snapshot(true))
        assertTrue(a.snapshot(true)!!.sessionPeak!! < 0.01)
    }
}
