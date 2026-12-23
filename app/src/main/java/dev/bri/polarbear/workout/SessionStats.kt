package dev.bri.polarbear.workout

import dev.bri.polarbear.data.model.SessionPhaseRecord

/**
 * Phase completion statuses. "COMPLETED" means the phase reached its target; "TIME_UP",
 * "EARLY_FINISH" and "SAFETY_CUT" are distinct outcomes that still count as a finished phase
 * (the athlete moved on), while "SKIPPED" means the user skipped it.
 */
val FINISHED_PHASE_STATUSES = setOf("COMPLETED", "TIME_UP", "EARLY_FINISH", "SAFETY_CUT")

fun isFinishedPhaseStatus(status: String): Boolean = status in FINISHED_PHASE_STATUSES

/** True when the phase reached its planned target (not merely finished by time / early cut). */
fun isTargetMetStatus(status: String): Boolean = status == "COMPLETED"

fun countFinishedPhases(records: List<SessionPhaseRecord>): Int =
    records.count { isFinishedPhaseStatus(it.completionStatus) }

/**
 * A round only counts as completed when every planned phase of that round has a record and
 * none of them was skipped. Partial records (e.g. an early exit mid-round) no longer inflate
 * the completed-round counter.
 */
fun countCompletedRounds(plan: List<PlanPhase>, records: List<SessionPhaseRecord>): Int {
    val expectedByRound = plan
        .filter { it.blockId != null && it.roundIndex != null }
        .groupBy { it.blockId to it.roundIndex }
    if (expectedByRound.isEmpty()) return 0
    var completed = 0
    expectedByRound.forEach { (key, phases) ->
        val recs = records.filter { it.blockId == key.first && it.blockRepIndex == key.second }
        val allRecorded = recs.size >= phases.size
        val allFinished = recs.all { isFinishedPhaseStatus(it.completionStatus) }
        if (allRecorded && allFinished) completed += 1
    }
    return completed
}
