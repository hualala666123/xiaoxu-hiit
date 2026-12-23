package dev.bri.polarbear.workout

import dev.bri.polarbear.data.model.SessionPhaseRecord
import dev.bri.polarbear.data.model.WorkoutSessionWithDetails

internal fun isTimedShortInterval(phase: PlanPhase): Boolean = phase.zone == ZoneSlot.HARD && phase.durationSeconds <= 60

internal fun fixedPhaseComplete(actualSeconds: Int, plannedSeconds: Int): Boolean = actualSeconds >= plannedSeconds

internal fun SessionPhaseRecord.isTimedAiWork(): Boolean = zoneKey == ZoneSlot.HARD.key &&
    plannedDurationSeconds <= 60 && targetEffectiveSeconds == 0 && zoneLowPct > 0

internal fun recoveryBaselineMedian(values: List<Int>): Int? {
    if (values.size < 3) return null
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else Math.round((sorted[mid - 1] + sorted[mid]) / 2f)
}

internal fun warmupCap(plannedSeconds: Int): Int = plannedSeconds + minOf(60, plannedSeconds / 4)

internal fun boundedRoundAddition(requested: Int, originalRounds: Int, alreadyAdded: Int, remainingHardSeconds: Int, hardSecondsPerRound: Int): Int =
    if (hardSecondsPerRound <= 0) 0 else minOf(
        requested.coerceIn(0, 5), (originalRounds - alreadyAdded).coerceAtLeast(0),
        remainingHardSeconds.coerceAtLeast(0) / hardSecondsPerRound,
    )

internal fun unstartedTailRounds(total: Int, currentRound: Int, requested: Int): IntRange {
    val count = requested.coerceIn(0, (total - currentRound).coerceAtLeast(0))
    return (total - count + 1)..total
}

internal enum class CruiseCue { WAIT, HOLD, EASE, SLOW, PICK_UP }

/** Use elapsed-time windows, not packet counts, so faster straps do not change the trend horizon. */
internal fun aerobicCruiseCue(
    samples: List<HrPoint>, elapsed: Int, phaseStart: Int, bpm: Int?, low: Int, high: Int,
): CruiseCue {
    if (bpm == null) return CruiseCue.WAIT
    if (bpm >= high + 8) return CruiseCue.SLOW
    val recent = samples.asReversed().asSequence()
        .takeWhile { it.elapsedSec > phaseStart && it.elapsedSec >= elapsed - 30 }
        .toList()
    val prior = recent.filter { it.elapsedSec < elapsed - 15 }
    val latest = recent.filter { it.elapsedSec > elapsed - 10 }
    val trend = if (prior.size >= 4 && latest.size >= 4) {
        latest.map { it.bpm }.average() - prior.map { it.bpm }.average()
    } else null
    return when {
        bpm > high && elapsed - phaseStart >= AI_AEROBIC_HIGH_GRACE_SECONDS && (trend == null || trend > -3) -> CruiseCue.SLOW
        elapsed - phaseStart < 30 -> CruiseCue.HOLD
        bpm > high -> CruiseCue.HOLD
        bpm >= high - 2 && trend != null && trend >= 5 -> CruiseCue.EASE
        bpm < low && trend != null && trend <= -3 && latest.all { it.bpm < low } -> CruiseCue.PICK_UP
        else -> CruiseCue.HOLD
    }
}

internal data class RoundHeartRate(
    val hard: SessionPhaseRecord,
    val recovery: SessionPhaseRecord?,
    val workLine: List<HrPoint>,
    val recoveryLine: List<HrPoint>,
    val start: Int?,
    val end: Int?,
    val peak: Int?,
    val timeToZone: Int?,
    val drop30: Int?,
    val drop60: Int?,
)

/** Derive phase boundaries from actual recorded durations; no schema change or backfill needed. */
internal fun roundHeartRates(
    records: List<SessionPhaseRecord>, samples: List<HrPoint>, maxHr: Int,
): List<RoundHeartRate> {
    if (samples.isEmpty()) return emptyList()
    val points = samples.sortedBy { it.elapsedSec }.distinctBy { it.elapsedSec }
    var elapsed = 0
    val phases = records.sortedBy { it.sortOrder }.map { record ->
        val start = elapsed
        elapsed += record.actualDurationSeconds.coerceAtLeast(0)
        Triple(record, start, elapsed)
    }
    // Tick samples at the phase end belong to the phase that just finished.
    // Do not reuse those samples as the next phase's starting heart rate.
    fun slice(start: Int, end: Int): List<HrPoint> {
        val firstSecond = if (start == 0) 0 else start + 1
        val found = points.binarySearchBy(firstSecond) { it.elapsedSec }
        val index = if (found >= 0) found else -found - 1
        return points.subList(index, points.size).asSequence().takeWhile { it.elapsedSec <= end }
            .map { HrPoint(it.elapsedSec - start, it.bpm) }.toList()
    }
    return phases.mapIndexedNotNull { i, (hard, start, end) ->
        if (ZoneSlot.fromKey(hard.zoneKey) != ZoneSlot.HARD || end <= start) return@mapIndexedNotNull null
        val work = slice(start, end)
        if (work.isEmpty()) return@mapIndexedNotNull null
        val recoveryPhase = phases.getOrNull(i + 1)?.takeIf { (candidate, from, to) ->
            ZoneSlot.fromKey(candidate.zoneKey) == ZoneSlot.RECOVERY && from == end && to > from &&
                candidate.blockId == hard.blockId && candidate.blockRepIndex == hard.blockRepIndex
        }
        val recovery = recoveryPhase?.let { slice(it.second, it.third) }.orEmpty()
        val recoveryStart = recovery.firstOrNull()?.takeIf { it.elapsedSec <= 1 }?.bpm
        fun drop(at: Int): Int? = recoveryStart?.let { base ->
            recovery.firstOrNull { it.elapsedSec == at }?.let { base - it.bpm }
        }
        val lo = if (maxHr > 0 && hard.zoneLowPct in 1..100) (maxHr * hard.zoneLowPct + 50) / 100 else null
        val hi = if (maxHr > 0 && hard.zoneHighPct in 1..100) (maxHr * hard.zoneHighPct + 50) / 100 else null
        val entry = if (lo != null && hi != null && hi >= lo) {
            work.asSequence().windowed(3).firstOrNull { window ->
                window.last().elapsedSec - window.first().elapsedSec == 2 && window.all { it.bpm in lo..hi }
            }?.first()?.elapsedSec
        } else null
        RoundHeartRate(
            hard, recoveryPhase?.first, work, recovery,
            work.firstOrNull()?.takeIf { it.elapsedSec <= 1 }?.bpm,
            work.lastOrNull()?.takeIf { it.elapsedSec >= end - start - 1 }?.bpm,
            work.maxOfOrNull { it.bpm }, entry, drop(30), drop(60),
        )
    }
}

internal fun roundHeartRates(details: WorkoutSessionWithDetails): List<RoundHeartRate> = roundHeartRates(
    details.phaseRecords,
    details.hrSamples.map { HrPoint((it.elapsedMs / 1000L).toInt(), it.bpm) },
    details.session.maxHrUsed,
)

internal fun RoundHeartRate.alignedLine(recoveryStart: Boolean): List<HrPoint> {
    if (recoveryStart && recovery == null) return emptyList()
    val offset = hard.actualDurationSeconds
    return if (recoveryStart) {
        workLine.map { HrPoint(it.elapsedSec - offset, it.bpm) } + recoveryLine
    } else {
        workLine + recoveryLine.map { HrPoint(it.elapsedSec + offset, it.bpm) }
    }
}

internal fun templateComparisonSummary(summary: String): String = summary
    .substringBefore("（AI 调整：")
    .substringBefore(" (AI adjustment:")
    .substringBefore(" (AI adjustments:")

internal fun RoundHeartRate.isComparableTo(other: RoundHeartRate, maxHr: Int, otherMaxHr: Int): Boolean =
    maxHr > 0 && maxHr == otherMaxHr && hard.sortOrder == other.hard.sortOrder &&
        hard.phaseName == other.hard.phaseName && hard.blockRepIndex == other.hard.blockRepIndex &&
        hard.plannedDurationSeconds == other.hard.plannedDurationSeconds &&
        hard.zoneLowPct > 0 && hard.zoneHighPct > hard.zoneLowPct &&
        hard.zoneLowPct == other.hard.zoneLowPct && hard.zoneHighPct == other.hard.zoneHighPct &&
        recovery?.plannedDurationSeconds == other.recovery?.plannedDurationSeconds &&
        recovery?.zoneLowPct == other.recovery?.zoneLowPct && recovery?.zoneHighPct == other.recovery?.zoneHighPct
