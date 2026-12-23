package dev.bri.polarbear.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "workout_sessions")
data class WorkoutSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val templateName: String,
    val startedAt: Long,
    val endedAt: Long,
    val endReason: String, // "COMPLETED" | "EARLY_EXIT"
    val totalPhasesPlanned: Int,
    val totalPhasesCompleted: Int,
    // Summary stats captured when the session is saved (schema v5)
    val durationSeconds: Int = 0,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val maxHrUsed: Int = 0,
    val completedRounds: Int = 0,
    val totalRounds: Int = 0,
    val highPlannedSeconds: Int = 0,
    val highInZoneSeconds: Int = 0,
    // Template description at save time (e.g. "1 + 2 分钟 × 8 轮"), added in v6
    val templateSummary: String = "",
    // "STANDARD" | "SMART" | "AI", plus the adaptive parameters used, added in v7
    val mode: String = "STANDARD",
    val smartTargetPct: Int = 0,
    val smartThresholdPct: Int = 0,
)
