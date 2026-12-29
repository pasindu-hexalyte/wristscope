package com.hexaapps.wristscope.data.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import com.hexaapps.wristscope.domain.models.InstrumentType
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: InstrumentType,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val durationMs: Long,
    val minimum: Double?,
    val maximum: Double?,
    val average: Double?,
    val metrics: Map<String, String>,
    val configuration: Map<String, String>,
    val calibration: String,
    val sensorInfo: String,
    val completed: Boolean,
)

@Entity(
    tableName = "session_points",
    primaryKeys = ["sessionId", "position"],
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PointEntity(
    val sessionId: Long,
    val position: Int,
    val offsetMs: Long,
    val average: Float,
    val maximum: Float,
)

class Converters {
    @TypeConverter
    fun mapToString(map: Map<String, String>): String =
        map.entries.joinToString("\n") { "${it.key}=${it.value.replace("\n", " ")}" }

    @TypeConverter
    fun stringToMap(text: String): Map<String, String> =
        text.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY startedAtMs DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE type = :type ORDER BY startedAtMs DESC LIMIT 1")
    suspend fun latest(type: InstrumentType): SessionEntity?

    @Query("SELECT * FROM sessions WHERE id = :id")
    fun observe(id: Long): Flow<SessionEntity?>

    @Query("SELECT * FROM session_points WHERE sessionId = :id ORDER BY position")
    suspend fun points(id: Long): List<PointEntity>

    @Upsert
    suspend fun upsert(session: SessionEntity): Long

    @Insert
    suspend fun insertPoints(points: List<PointEntity>)

    @Query("DELETE FROM session_points WHERE sessionId = :id")
    suspend fun deletePoints(id: Long)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: Long)

    @Transaction
    suspend fun save(session: SessionEntity, points: List<PointEntity>): Long {
        // Upsert reports -1 when it updated an existing row.
        val id = upsert(session).takeIf { it > 0 } ?: session.id
        deletePoints(id)
        insertPoints(points.map { it.copy(sessionId = id) })
        return id
    }
}

@Database(entities = [SessionEntity::class, PointEntity::class], version = 1)
@TypeConverters(Converters::class)
abstract class WristScopeDatabase : RoomDatabase() {
    abstract fun sessions(): SessionDao
}
