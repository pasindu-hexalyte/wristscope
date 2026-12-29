package com.hexaapps.wristscope.domain

import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.calculations.GaugeScale
import com.hexaapps.wristscope.domain.calculations.HistoryAggregator
import com.hexaapps.wristscope.domain.models.AccelerationUnit
import com.hexaapps.wristscope.domain.models.HistoryPoint
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import com.hexaapps.wristscope.domain.models.SoundScale
import com.hexaapps.wristscope.domain.models.SpeedRange
import com.hexaapps.wristscope.domain.models.SpeedUnit
import com.hexaapps.wristscope.domain.models.VibrationSensitivity
import com.hexaapps.wristscope.domain.usecases.ExportFormat
import com.hexaapps.wristscope.domain.usecases.SessionExporter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SupportTest {
    @Before fun locale() = Locale.setDefault(Locale.US)

    @Test fun `every configurable dial scale is usable`() {
        val scales = SpeedRange.entries.flatMap { r -> SpeedUnit.entries.map { GaugeScale.speed(r, it) to r.maxKmh / 3.6 * it.perMps } } +
            VibrationSensitivity.entries.flatMap { s -> AccelerationUnit.entries.map { GaugeScale.vibration(s, it) to s.fullScaleMps2 * it.perMps2 } }
        scales.forEach { (scale, needed) ->
            assertTrue("$scale covers $needed", scale.max >= needed - 1e-6)
            assertTrue("$scale labels", scale.majorCount in 3..8)
            assertEquals(scale.max, scale.min + scale.majorCount * scale.majorStep, 1e-9)
        }
    }

    @Test fun `needle position is linear and clamped`() {
        val scale = GaugeScale.sound(SoundScale.CALIBRATED)
        assertEquals(0.5, scale.fraction(70.0), 1e-9)
        assertEquals(0.0, scale.fraction(-5.0), 0.0)
        assertEquals(1.0, scale.fraction(500.0), 0.0)
    }

    @Test fun `history stays bounded and keeps maxima`() {
        val history = HistoryAggregator(capacity = 60)
        for (s in 0 until 3600) history.add(s * 1000L, 1.0, if (s == 1800) 99.0 else 1.0)
        history.flush()
        assertTrue(history.points.size <= 60)
        assertEquals(99f, history.points.maxOf { it.maximum })
        assertEquals(1f, history.points.last().average)
        assertEquals(history.points.sortedBy { it.offsetMs }, history.points)
    }

    @Test fun `decibel buckets average energy`() =
        assertEquals(77.0f, HistoryAggregator.decibelMean(listOf(60f, 80f)), 0.1f)

    @Test fun `uncalibrated estimates show no decimals`() {
        assertEquals("75", Format.level(74.6, SoundScale.ESTIMATED))
        assertEquals("74.6", Format.level(74.6, SoundScale.CALIBRATED))
        assertEquals("0.00", Format.number(-0.001, 2))
        assertEquals("-1.5", Format.number(-1.5, 1))
    }

    private val session = MeasurementSession(
        id = 3, type = InstrumentType.SPEED, startedAtMs = 0, endedAtMs = 60_000, durationMs = 60_000,
        minimum = null, maximum = 12.5, average = 10.0, metrics = mapOf("distance_m" to 600.0),
        configuration = mapOf("note" to "a \"quoted\", value"), calibration = "NOT_APPLICABLE", sensorInfo = "GNSS",
    )

    @Test fun `csv export escapes and uses a dot separator in every locale`() {
        Locale.setDefault(Locale.GERMANY)
        val csv = SessionExporter.export(ExportFormat.CSV, session, listOf(HistoryPoint(0, 1.5f, 2f)))
        assertTrue(csv.contains("maximum,12.5000\r\n"))
        assertTrue(csv.contains("note,\"a \"\"quoted\"\", value\"\r\n"))
        assertTrue(csv.endsWith("offset_ms,average,maximum\r\n0,1.5000,2.0000\r\n"))
    }

    @Test fun `json export is well formed`() {
        val json = SessionExporter.export(ExportFormat.JSON, session, listOf(HistoryPoint(0, 1f, 2f), HistoryPoint(1000, 3f, Float.NaN)))
        assertTrue(json.contains("\"minimum\": null"))
        assertTrue(json.contains("\"note\": \"a \\\"quoted\\\", value\""))
        assertTrue(json.contains("\"maximum\": null}"))
        assertEquals(json.count { it == '{' }, json.count { it == '}' })
    }
}
