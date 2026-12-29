package com.hexaapps.wristscope.domain

import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.calculations.FixResult
import com.hexaapps.wristscope.domain.calculations.GeoMath
import com.hexaapps.wristscope.domain.calculations.LocationFix
import com.hexaapps.wristscope.domain.calculations.SpeedAnalyzer
import com.hexaapps.wristscope.domain.models.SpeedSource
import com.hexaapps.wristscope.domain.models.SpeedUnit
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedTest {
    private val metersPerDegree = 111_195.0

    private fun fix(meters: Double, atMs: Long, speed: Double? = null, accuracy: Double? = 4.0) =
        LocationFix(meters / metersPerDegree, 0.0, atMs, accuracy, speed, speed?.let { 0.3 })

    @Test fun `unit conversion`() {
        Locale.setDefault(Locale.US)
        assertEquals("36.0", Format.speed(10.0, SpeedUnit.KMH))
        assertEquals("22.4", Format.speed(10.0, SpeedUnit.MPH))
        assertEquals("10.0", Format.speed(10.0, SpeedUnit.MPS))
        assertEquals("--", Format.speed(null, SpeedUnit.KMH))
    }

    @Test fun `distance between known points`() {
        // Paris to London, great circle.
        assertEquals(343_500.0, GeoMath.distanceMeters(48.8566, 2.3522, 51.5074, -0.1278), 1_000.0)
        assertEquals(0.0, GeoMath.distanceMeters(1.0, 1.0, 1.0, 1.0), 0.0)
    }

    @Test fun `steady travel gives speed distance and average`() {
        val a = SpeedAnalyzer(0.8)
        for (s in 0..60) a.add(fix(s * 10.0, s * 1000L, 10.0), s * 1000L)
        assertEquals(10.0, a.reading.speedMps!!, 1e-6)
        assertEquals(600.0, a.reading.distanceM, 1.0)
        assertEquals(10.0, a.reading.averageMps!!, 0.05)
        assertEquals(SpeedSource.GNSS, a.reading.source)
    }

    @Test fun `stale and out of order fixes are rejected`() {
        val a = SpeedAnalyzer(0.0)
        assertEquals(FixResult.STALE, a.add(fix(0.0, 1_000, 5.0), 10_000))
        assertNull(a.reading.speedMps)
        assertEquals(FixResult.ACCEPTED, a.add(fix(0.0, 10_000, 5.0), 10_000))
        assertEquals(FixResult.OUT_OF_ORDER, a.add(fix(9.0, 10_000, 9.0), 10_500))
        assertEquals(5.0, a.reading.speedMps!!, 0.0)
    }

    @Test fun `poor accuracy and nonsense values are rejected`() {
        val a = SpeedAnalyzer(0.0)
        assertEquals(FixResult.INACCURATE, a.add(fix(0.0, 1, 5.0, accuracy = 80.0), 1))
        assertEquals(FixResult.INACCURATE, a.add(fix(0.0, 1, 5.0, accuracy = null), 1))
        assertEquals(FixResult.INVALID, a.add(fix(0.0, 1, 900.0), 1))
        assertEquals(FixResult.INVALID, a.add(fix(0.0, 1, Double.NaN), 1))
        assertEquals(FixResult.INVALID, a.add(LocationFix(95.0, 0.0, 1, 4.0, 1.0, null), 1))
        assertNull(a.reading.speedMps)
    }

    @Test fun `old speed disappears instead of being repeated`() {
        val a = SpeedAnalyzer(0.0)
        a.add(fix(0.0, 0, 8.0), 0)
        assertTrue(!a.expire(4_000))
        assertEquals(8.0, a.reading.speedMps!!, 0.0)
        assertTrue(a.expire(6_000))
        assertNull(a.reading.speedMps)
        assertEquals(8.0, a.reading.maximumMps!!, 0.0)
    }

    @Test fun `speed is derived only when displacement beats the uncertainty`() {
        val a = SpeedAnalyzer(0.0)
        a.add(fix(0.0, 0), 0)
        a.add(fix(2.0, 1_000), 1_000)
        assertNull(a.reading.speedMps)
        a.add(fix(22.0, 2_000), 2_000)
        assertEquals(20.0, a.reading.speedMps!!, 0.1)
        assertEquals(SpeedSource.DERIVED, a.reading.source)
    }

    @Test fun `standing still accumulates no distance`() {
        val a = SpeedAnalyzer(0.0)
        for (s in 0..120) a.add(fix(if (s % 2 == 0) 0.0 else 6.0, s * 1000L, 0.1), s * 1000L)
        assertEquals(0.0, a.reading.distanceM, 0.0)
        assertEquals(0.0, a.reading.speedMps!!, 0.0)
    }

    @Test fun `movement during a pause is not counted`() {
        val a = SpeedAnalyzer(0.0)
        for (s in 0..10) a.add(fix(s * 10.0, s * 1000L, 10.0), s * 1000L)
        val before = a.reading.distanceM
        a.breakTrack()
        assertNull(a.reading.speedMps)
        a.add(fix(5_000.0, 20_000, 10.0), 20_000)
        assertEquals(before, a.reading.distanceM, 0.0)
    }

    @Test fun `smoothing damps a spike`() {
        val a = SpeedAnalyzer(2.5)
        a.add(fix(0.0, 0, 10.0), 0)
        a.add(fix(10.0, 1_000, 20.0), 1_000)
        assertEquals(13.3, a.reading.speedMps!!, 0.1)
    }
}
