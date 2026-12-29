package com.hexaapps.wristscope.data.repositories

import com.hexaapps.wristscope.data.database.PointEntity
import com.hexaapps.wristscope.data.database.SessionDao
import com.hexaapps.wristscope.data.database.SessionEntity
import com.hexaapps.wristscope.domain.models.HistoryPoint
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SessionRepository(private val dao: SessionDao) {
    val sessions: Flow<List<MeasurementSession>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    fun session(id: Long): Flow<MeasurementSession?> = dao.observe(id).map { it?.toDomain() }

    suspend fun latest(type: InstrumentType): MeasurementSession? = dao.latest(type)?.toDomain()

    suspend fun points(id: Long): List<HistoryPoint> =
        dao.points(id).map { HistoryPoint(it.offsetMs, it.average, it.maximum) }

    /** Inserts when the id is zero, otherwise replaces the stored session. Returns the id. */
    suspend fun save(session: MeasurementSession, points: List<HistoryPoint>): Long = dao.save(
        session.toEntity(),
        points.mapIndexed { index, p -> PointEntity(session.id, index, p.offsetMs, p.average, p.maximum) },
    )

    suspend fun delete(id: Long) = dao.delete(id)

    private fun SessionEntity.toDomain() = MeasurementSession(
        id, type, startedAtMs, endedAtMs, durationMs, minimum, maximum, average,
        metrics.mapNotNull { (k, v) -> v.toDoubleOrNull()?.let { k to it } }.toMap(),
        configuration, calibration, sensorInfo, completed,
    )

    private fun MeasurementSession.toEntity() = SessionEntity(
        id, type, startedAtMs, endedAtMs, durationMs,
        minimum, maximum, average,
        metrics.mapValues { it.value.toString() }, configuration, calibration, sensorInfo, completed,
    )
}
