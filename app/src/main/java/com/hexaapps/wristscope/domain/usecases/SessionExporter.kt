package com.hexaapps.wristscope.domain.usecases

import com.hexaapps.wristscope.domain.models.HistoryPoint
import com.hexaapps.wristscope.domain.models.MeasurementSession
import java.time.Instant
import java.util.Locale

enum class ExportFormat(val extension: String, val mimeType: String) {
    CSV("csv", "text/csv"),
    JSON("json", "application/json"),
}

/** Serialises stored sessions. Values are SI units or dB so exports do not depend on display settings. */
object SessionExporter {
    fun export(format: ExportFormat, session: MeasurementSession, points: List<HistoryPoint>): String =
        when (format) {
            ExportFormat.CSV -> toCsv(session, points)
            ExportFormat.JSON -> toJson(session, points)
        }

    private fun fields(session: MeasurementSession): List<Pair<String, Any?>> = buildList {
        add("type" to session.type.name)
        add("started_at" to Instant.ofEpochMilli(session.startedAtMs).toString())
        add("ended_at" to Instant.ofEpochMilli(session.endedAtMs).toString())
        add("duration_ms" to session.durationMs)
        add("completed" to session.completed)
        add("minimum" to session.minimum)
        add("maximum" to session.maximum)
        add("average" to session.average)
        add("calibration" to session.calibration)
        add("sensor" to session.sensorInfo)
    }

    private fun toCsv(session: MeasurementSession, points: List<HistoryPoint>) = buildString {
        append("field,value\r\n")
        (fields(session) + session.metrics.toList() + session.configuration.toList()).forEach { (key, value) ->
            append(csv(key)).append(',').append(csv(value?.let(::plain) ?: "")).append("\r\n")
        }
        append("\r\noffset_ms,average,maximum\r\n")
        points.forEach { append("${it.offsetMs},${plain(it.average)},${plain(it.maximum)}\r\n") }
    }

    private fun toJson(session: MeasurementSession, points: List<HistoryPoint>) = buildString {
        append("{\n")
        fields(session).forEach { (key, value) -> append("  ${quote(key)}: ${json(value)},\n") }
        append("  \"metrics\": ${jsonObject(session.metrics)},\n")
        append("  \"configuration\": ${jsonObject(session.configuration)},\n")
        append("  \"points\": [")
        points.forEachIndexed { index, point ->
            if (index > 0) append(',')
            append("\n    {\"offset_ms\": ${point.offsetMs}, \"average\": ${json(point.average)}, ")
            append("\"maximum\": ${json(point.maximum)}}")
        }
        append(if (points.isEmpty()) "]\n}\n" else "\n  ]\n}\n")
    }

    private fun plain(value: Any): String = when (value) {
        is Double -> String.format(Locale.ROOT, "%.4f", value)
        is Float -> String.format(Locale.ROOT, "%.4f", value)
        else -> value.toString()
    }

    private fun json(value: Any?): String = when (value) {
        null -> "null"
        is Double -> if (value.isFinite()) plain(value) else "null"
        is Float -> if (value.isFinite()) plain(value) else "null"
        is Number, is Boolean -> value.toString()
        else -> quote(value.toString())
    }

    private fun jsonObject(map: Map<String, Any?>) =
        map.entries.joinToString(", ", "{", "}") { "${quote(it.key)}: ${json(it.value)}" }

    private fun csv(value: String) =
        if (value.any { it in ",\"\r\n" }) "\"${value.replace("\"", "\"\"")}\"" else value

    private fun quote(value: String) = buildString {
        append('"')
        value.forEach { c ->
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c < ' ' -> append(String.format(Locale.ROOT, "\\u%04x", c.code))
                else -> append(c)
            }
        }
        append('"')
    }
}
