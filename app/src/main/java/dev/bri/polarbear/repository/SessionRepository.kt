package dev.bri.polarbear.repository

import dev.bri.polarbear.data.db.WorkoutSessionDao
import dev.bri.polarbear.data.model.HrSample
import dev.bri.polarbear.data.model.SessionPhaseRecord
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.data.model.WorkoutSessionWithDetails
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import dev.bri.polarbear.data.model.ZoneSnapshot

class SessionRepository(private val dao: WorkoutSessionDao) {
    fun observeAll(): Flow<List<WorkoutSession>> = dao.observeAll()

    fun observeSession(id: Long): Flow<WorkoutSession?> = dao.observeById(id)

    fun observeWithDetails(id: Long): Flow<WorkoutSessionWithDetails?> =
        dao.observeWithDetails(id).map { it.firstOrNull() }

    suspend fun recentComparable(name: String, summary: String, before: Long): List<WorkoutSessionWithDetails> =
        dao.recentComparable(name, summary, before)

    suspend fun save(
        session: WorkoutSession,
        zoneSnapshots: List<ZoneSnapshot>,
        hrSamples: List<HrSample>,
        phaseRecords: List<SessionPhaseRecord>,
    ): Long = dao.saveSession(session, zoneSnapshots, hrSamples, phaseRecords)

    suspend fun delete(id: Long) = dao.deleteById(id)
}
