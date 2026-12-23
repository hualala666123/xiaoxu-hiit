package dev.bri.polarbear.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import dev.bri.polarbear.data.model.HrSample
import dev.bri.polarbear.data.model.SessionPhaseRecord
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.data.model.WorkoutSessionWithDetails
import dev.bri.polarbear.data.model.ZoneSnapshot
import kotlinx.coroutines.flow.Flow

@Dao
abstract class WorkoutSessionDao {
    // Show every saved session, including legacy rows whose duration was backfilled on migration.
    @Query("SELECT * FROM workout_sessions ORDER BY startedAt DESC")
    abstract fun observeAll(): Flow<List<WorkoutSession>>

    @Query("SELECT * FROM workout_sessions WHERE id = :id")
    abstract fun observeById(id: Long): Flow<WorkoutSession?>

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE id = :id")
    abstract fun observeWithDetails(id: Long): Flow<List<WorkoutSessionWithDetails>>

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE templateName = :name AND (templateSummary = :summary OR (substr(templateSummary, 1, length(:summary)) = :summary AND (substr(templateSummary, length(:summary) + 1, 1) IN ('（', '(', ' ')))) AND startedAt < :before AND endReason = 'COMPLETED' ORDER BY startedAt DESC, id DESC LIMIT 5")
    abstract suspend fun recentComparable(name: String, summary: String, before: Long): List<WorkoutSessionWithDetails>

    @Insert
    abstract suspend fun insertSession(session: WorkoutSession): Long

    @Insert
    abstract suspend fun insertZoneSnapshots(snapshots: List<ZoneSnapshot>)

    @Insert
    abstract suspend fun insertHrSamples(samples: List<HrSample>)

    @Insert
    abstract suspend fun insertPhaseRecords(records: List<SessionPhaseRecord>)

    /**
     * Atomic save: either the session and all of its children are written, or nothing is.
     * Any failure rolls the whole transaction back so retrying cannot leave half a record or
     * insert duplicates.
     */
    @Transaction
    open suspend fun saveSession(
        session: WorkoutSession,
        zoneSnapshots: List<ZoneSnapshot>,
        hrSamples: List<HrSample>,
        phaseRecords: List<SessionPhaseRecord>,
    ): Long {
        val sessionId = insertSession(session)
        if (zoneSnapshots.isNotEmpty()) {
            insertZoneSnapshots(zoneSnapshots.map { it.copy(sessionId = sessionId) })
        }
        if (hrSamples.isNotEmpty()) {
            insertHrSamples(hrSamples.map { it.copy(sessionId = sessionId) })
        }
        if (phaseRecords.isNotEmpty()) {
            insertPhaseRecords(phaseRecords.map { it.copy(sessionId = sessionId) })
        }
        return sessionId
    }

    @Query("DELETE FROM workout_sessions WHERE id = :id")
    abstract suspend fun deleteById(id: Long)
}
