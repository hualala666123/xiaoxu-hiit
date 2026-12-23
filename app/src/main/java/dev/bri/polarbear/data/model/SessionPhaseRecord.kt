package dev.bri.polarbear.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "session_phase_records",
    foreignKeys = [ForeignKey(
        entity = WorkoutSession::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("sessionId")],
)
data class SessionPhaseRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val sortOrder: Int,
    val phaseName: String,
    val plannedDurationSeconds: Int,
    val actualDurationSeconds: Int,
    // "COMPLETED" (target met / finished normally) | "TIME_UP" | "EARLY_FINISH" |
    // "SAFETY_CUT" | "SKIPPED"
    val completionStatus: String,
    val blockId: Long? = null,
    val blockRepIndex: Int? = null,
    val blockTotalReps: Int? = null,
    // Zone slot used by this phase ("easy" / "recovery" / "hard"), added in v6
    val zoneKey: String? = null,
    // Effective seconds accumulated in a smart-mode hard phase, added in v7
    val effectiveSeconds: Int = 0,
    // AI follow mode, added in v8:
    // hard/aerobic -> final effective target; recovery -> final recovery cap.
    // In AI aerobic records, 0 means a fixed-time phase with no effective-time target.
    val targetEffectiveSeconds: Int = 0,
    // AI adjustment applied to this phase: +extend / -cut seconds (0 = untouched)
    val aiAdjustSeconds: Int = 0,
    // "AI" or "LOCAL" (local rule fallback) when an adjustment happened, null otherwise
    val aiSource: String? = null,
    // Peak heart rate seen during this phase
    val peakBpm: Int? = null,
    // Effective zone thresholds in force for this phase, added in v9 (0 = legacy/unknown)
    val zoneLowPct: Int = 0,
    val zoneHighPct: Int = 0,
)
