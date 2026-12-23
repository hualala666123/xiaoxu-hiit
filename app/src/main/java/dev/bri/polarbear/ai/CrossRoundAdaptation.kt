package dev.bri.polarbear.ai

import dev.bri.polarbear.data.model.SessionPhaseRecord
import dev.bri.polarbear.util.HrMath
import dev.bri.polarbear.util.Loc
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.workout.AI_HR_HIGH_FLOOR_PCT
import dev.bri.polarbear.workout.AI_HR_LOW_FLOOR_PCT
import dev.bri.polarbear.workout.AI_HR_MAX_STEP_PCT
import dev.bri.polarbear.workout.AI_MAX_ADDED_ROUNDS_PCT
import dev.bri.polarbear.workout.AI_MAX_TARGET_SCALE_PCT
import dev.bri.polarbear.workout.AI_MIN_TARGET_SCALE_PCT
import dev.bri.polarbear.workout.AI_RECOVERY_SCALE_MAX_PCT
import dev.bri.polarbear.workout.AI_RECOVERY_SCALE_MIN_PCT
import dev.bri.polarbear.workout.AiFollowSettings
import dev.bri.polarbear.workout.AiPolicy
import dev.bri.polarbear.workout.HrPoint
import dev.bri.polarbear.workout.PlanPhase
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.aiInitialTarget
import dev.bri.polarbear.workout.aiRecoveryCapFor
import dev.bri.polarbear.workout.aiScaledTarget
import dev.bri.polarbear.workout.boundedRoundAddition
import dev.bri.polarbear.workout.roundHeartRates

data class CrossRoundKey(val blockId: Long, val round: Int)

data class PreviousRound(
    val blockId: Long,
    val round: Int,
    val hardStatus: String,
    val hardPlannedSec: Int,
    val hardActualSec: Int,
    val hardTargetSec: Int,
    val hardEffectiveSec: Int,
    val hardCapSec: Int?,
    val hardLowPct: Int,
    val hardHighPct: Int,
    val peakBpm: Int?,
    val timeToZoneSec: Int?,
    val recoveryStatus: String?,
    val recoveryActualSec: Int?,
    val recoveryCapSec: Int?,
    val recoveryDrop30Bpm: Int?,
    val recoveryDrop60Bpm: Int?,
)

data class UnstartedRoundPlan(
    val round: Int,
    val hardTemplateSec: Int,
    val recoveryTemplateSec: Int,
    val hardTargetSec: Int,
    val recoveryCapSec: Int,
)

data class RemainingPlanContext(
    val blockId: Long? = null,
    val currentRound: Int = 0,
    val totalRounds: Int = 0,
    val unstartedRounds: List<UnstartedRoundPlan> = emptyList(),
    val remainingHardPlannedSec: Int = 0,
    val remainingHardTargetSec: Int = 0,
    val maxAddRoundsNow: Int = 0,
    val maxRemoveRounds: Int = 0,
    val hardBudgetRemainingSec: Int = 0,
    val canAdjustTarget: Boolean = false,
    val canAdjustIntensity: Boolean = false,
    val canAdjustRecovery: Boolean = false,
    val targetScaleMinPct: Int = AI_MIN_TARGET_SCALE_PCT,
    val targetScaleMaxPct: Int = AI_MAX_TARGET_SCALE_PCT,
    val hrLowFloorPct: Int = AI_HR_LOW_FLOOR_PCT,
    val hrLowMaxPct: Int = 100,
    val hrHighFloorPct: Int = AI_HR_HIGH_FLOOR_PCT,
    val hrHighMaxPct: Int = 100,
    val recoveryPctMin: Int = AI_RECOVERY_SCALE_MIN_PCT,
    val recoveryPctMax: Int = AI_RECOVERY_SCALE_MAX_PCT,
    val hasOtherBlocks: Boolean = false,
    val hasCooldown: Boolean = false,
)

data class CrossRoundSnapshot(
    val key: CrossRoundKey,
    val previousRounds: List<PreviousRound>,
    val remainingPlan: RemainingPlanContext,
)

data class CrossRoundPlanResult(
    val newPlan: List<PlanPhase>,
    val policy: AiPolicy,
    val lines: List<String>,
    val appliedCount: Int,
    val addedRounds: Int,
    val removedRounds: Int,
    val requestedAddRounds: Int,
    val requestedRemoveRounds: Int,
    val changed: Boolean,
    val clipped: Boolean,
    val oldBlockTotal: Int,
    val newBlockTotal: Int,
    val roundDetail: String,
    val changedBlock: Long?,
    val blockedReason: String?,
)

private fun completedHardRecords(records: List<SessionPhaseRecord>, blockId: Long): List<SessionPhaseRecord> =
    records.sortedBy { it.sortOrder }.filter {
        it.zoneKey == ZoneSlot.HARD.key &&
            it.blockId == blockId &&
            it.blockRepIndex != null &&
            it.actualDurationSeconds > 0 &&
            it.completionStatus != "SKIPPED"
    }

/**
 * Cross-round evaluation is attached only to a long-interval block (all hard phases > 60 s)
 * once at least two hard rounds in that block have actually ended. The key is the latest
 * completed hard round, so an evaluation that catches up in the next round still counts once
 * for the round whose data it is judging.
 */
fun crossRoundKey(records: List<SessionPhaseRecord>, plan: List<PlanPhase>, currentIndex: Int): CrossRoundKey? {
    val current = plan.getOrNull(currentIndex) ?: return null
    if (current.zone != ZoneSlot.HARD && current.zone != ZoneSlot.RECOVERY) return null
    val blockId = current.blockId ?: return null
    val blockHard = plan.filter { it.blockId == blockId && it.zone == ZoneSlot.HARD }
    if (blockHard.isEmpty() || blockHard.any { it.durationSeconds <= 60 }) return null
    val completed = completedHardRecords(records, blockId)
    if (completed.size < 2) return null
    val latestRound = completed.last().blockRepIndex ?: return null
    return CrossRoundKey(blockId, latestRound)
}

private data class RecoveryInProgress(
    val blockId: Long,
    val round: Int,
    val elapsedSec: Int,
    val capSec: Int,
    val plannedSec: Int,
)

private fun buildPreviousRounds(
    records: List<SessionPhaseRecord>,
    samples: List<HrPoint>,
    maxHr: Int,
    blockId: Long,
    currentRecovery: RecoveryInProgress?,
    hardCaps: Map<Int, Int>,
): List<PreviousRound> {
    val withCurrent = records.toMutableList()
    if (currentRecovery != null) {
        val hard = completedHardRecords(records, currentRecovery.blockId)
            .lastOrNull { it.blockRepIndex == currentRecovery.round }
        if (hard != null) {
            withCurrent += SessionPhaseRecord(
                sessionId = 0,
                sortOrder = withCurrent.size,
                phaseName = "recovery",
                plannedDurationSeconds = currentRecovery.plannedSec,
                actualDurationSeconds = currentRecovery.elapsedSec,
                completionStatus = "IN_PROGRESS",
                blockId = currentRecovery.blockId,
                blockRepIndex = currentRecovery.round,
                blockTotalReps = hard.blockTotalReps,
                zoneKey = ZoneSlot.RECOVERY.key,
                targetEffectiveSeconds = currentRecovery.capSec,
            )
        }
    }
    val sorted = withCurrent.sortedBy { it.sortOrder }
    val metrics = roundHeartRates(withCurrent, samples, maxHr).associateBy { it.hard.sortOrder }
    return completedHardRecords(records, blockId).takeLast(3).map { hard ->
        val hardIndex = sorted.indexOfFirst { it.sortOrder == hard.sortOrder }
        val next = sorted.getOrNull(hardIndex + 1)?.takeIf {
            it.zoneKey == ZoneSlot.RECOVERY.key &&
                it.blockId == hard.blockId &&
                it.blockRepIndex == hard.blockRepIndex
        }
        val inProgress = next?.completionStatus == "IN_PROGRESS"
        val metric = metrics[hard.sortOrder]
        PreviousRound(
            blockId = hard.blockId ?: blockId,
            round = hard.blockRepIndex ?: 0,
            hardStatus = hard.completionStatus,
            hardPlannedSec = hard.plannedDurationSeconds,
            hardActualSec = hard.actualDurationSeconds,
            hardTargetSec = hard.targetEffectiveSeconds,
            hardEffectiveSec = hard.effectiveSeconds,
            hardCapSec = hardCaps[hard.sortOrder],
            hardLowPct = hard.zoneLowPct,
            hardHighPct = hard.zoneHighPct,
            peakBpm = metric?.peak ?: hard.peakBpm,
            timeToZoneSec = metric?.timeToZone,
            recoveryStatus = when {
                next == null -> null
                inProgress -> "IN_PROGRESS"
                else -> next.completionStatus
            },
            recoveryActualSec = next?.actualDurationSeconds,
            recoveryCapSec = when {
                next == null -> null
                inProgress -> currentRecovery?.capSec
                next.targetEffectiveSeconds > 0 -> next.targetEffectiveSeconds
                else -> null
            },
            recoveryDrop30Bpm = metric?.drop30,
            recoveryDrop60Bpm = metric?.drop60,
        )
    }
}

private fun effectiveHardTarget(phase: PlanPhase, policy: AiPolicy, settings: AiFollowSettings): Int =
    phase.aiTargetOverrideSec
        ?: aiScaledTarget(aiInitialTarget(phase.durationSeconds, settings, false), policy.targetScalePct)

private fun effectiveRecoveryCap(phase: PlanPhase, policy: AiPolicy, settings: AiFollowSettings): Int =
    phase.aiRecoveryCapOverrideSec
        ?: aiRecoveryCapFor(phase.durationSeconds, 0, settings, policy.recoveryPct)

private fun buildRemainingPlanContext(
    plan: List<PlanPhase>,
    currentIndex: Int,
    blockId: Long,
    currentRound: Int,
    settings: AiFollowSettings,
    policy: AiPolicy,
    originalRoundsTotal: Int,
    budgetRemainingSec: Int,
    zones: List<ZoneRange>,
): RemainingPlanContext {
    val blockPhases = plan.filter { it.blockId == blockId }
    val total = blockPhases.firstOrNull()?.totalRounds ?: currentRound
    val unstarted = blockPhases
        .filter { (it.roundIndex ?: 0) > currentRound }
        .groupBy { it.roundIndex ?: 0 }
        .toSortedMap()
        .map { (round, phases) ->
            val hard = phases.filter { it.zone == ZoneSlot.HARD }
            val recovery = phases.filter { it.zone == ZoneSlot.RECOVERY }
            UnstartedRoundPlan(
                round = round,
                hardTemplateSec = hard.sumOf { it.durationSeconds },
                recoveryTemplateSec = recovery.sumOf { it.durationSeconds },
                hardTargetSec = hard.sumOf { effectiveHardTarget(it, policy, settings) },
                recoveryCapSec = recovery.sumOf { effectiveRecoveryCap(it, policy, settings) },
            )
        }
    val roundHard = blockPhases
        .filter { it.roundIndex == 1 && it.zone == ZoneSlot.HARD }
        .sumOf { it.durationSeconds }
    val maxByPct = (originalRoundsTotal * AI_MAX_ADDED_ROUNDS_PCT / 100).coerceAtLeast(0)
    val maxByPolicy = (maxByPct - policy.addedRounds).coerceAtLeast(0)
    val maxByBudget = if (roundHard > 0) budgetRemainingSec.coerceAtLeast(0) / roundHard else 0
    val baseLow = settings.effectivePct(zones)
    val userHigh = zones.first { it.slot == ZoneSlot.HARD }.highPct
    val hasUnstartedHard = unstarted.any { it.hardTemplateSec > 0 }
    val hasUnstartedRecovery = unstarted.any { it.recoveryTemplateSec > 0 }
    return RemainingPlanContext(
        blockId = blockId,
        currentRound = currentRound,
        totalRounds = total,
        unstartedRounds = unstarted,
        remainingHardPlannedSec = unstarted.sumOf { it.hardTemplateSec },
        remainingHardTargetSec = unstarted.sumOf { it.hardTargetSec },
        maxAddRoundsNow = minOf(5, maxByPolicy, maxByBudget).coerceAtLeast(0),
        maxRemoveRounds = unstarted.size,
        hardBudgetRemainingSec = budgetRemainingSec.coerceAtLeast(0),
        canAdjustTarget = hasUnstartedHard,
        canAdjustIntensity = hasUnstartedHard,
        canAdjustRecovery = hasUnstartedRecovery,
        hrLowFloorPct = AI_HR_LOW_FLOOR_PCT,
        hrLowMaxPct = baseLow,
        hrHighFloorPct = maxOf(AI_HR_HIGH_FLOOR_PCT, userHigh - AI_HR_MAX_STEP_PCT),
        hrHighMaxPct = userHigh,
        hasOtherBlocks = plan.any { it.blockId != null && it.blockId != blockId },
        hasCooldown = plan.drop(currentIndex + 1).any { it.zone == ZoneSlot.EASY },
    )
}

fun buildCrossRoundSnapshot(
    records: List<SessionPhaseRecord>,
    samples: List<HrPoint>,
    maxHr: Int,
    plan: List<PlanPhase>,
    currentIndex: Int,
    currentPhaseElapsedSec: Int,
    currentRecoveryCapSec: Int,
    hardCaps: Map<Int, Int>,
    settings: AiFollowSettings,
    policy: AiPolicy,
    originalRoundsTotal: Int,
    budgetRemainingSec: Int,
    zones: List<ZoneRange>,
): CrossRoundSnapshot? {
    val key = crossRoundKey(records, plan, currentIndex) ?: return null
    val current = plan.getOrNull(currentIndex) ?: return null
    val currentRound = current.roundIndex ?: return null
    val currentRecovery = if (current.zone == ZoneSlot.RECOVERY && current.blockId == key.blockId) {
        val hard = completedHardRecords(records, key.blockId).lastOrNull { it.blockRepIndex == currentRound }
        if (hard != null) {
            RecoveryInProgress(key.blockId, currentRound, currentPhaseElapsedSec, currentRecoveryCapSec, current.durationSeconds)
        } else null
    } else null
    return CrossRoundSnapshot(
        key = key,
        previousRounds = buildPreviousRounds(records, samples, maxHr, key.blockId, currentRecovery, hardCaps),
        remainingPlan = buildRemainingPlanContext(
            plan, currentIndex, key.blockId, currentRound, settings, policy,
            originalRoundsTotal, budgetRemainingSec, zones,
        ),
    )
}

private fun effectiveLow(phase: PlanPhase, policy: AiPolicy, baseLow: Int): Int =
    minOf(baseLow, phase.aiHrLowPct ?: policy.hrLowPct ?: 100)

private fun effectiveHigh(phase: PlanPhase, policy: AiPolicy, userHigh: Int): Int =
    phase.aiHrHighPct ?: policy.hrHighPct ?: userHigh

private fun blockedResult(
    plan: List<PlanPhase>,
    policy: AiPolicy,
    current: PlanPhase,
    reason: String,
): CrossRoundPlanResult {
    val total = plan.filter { it.blockId == current.blockId }.firstOrNull()?.totalRounds ?: 0
    return CrossRoundPlanResult(
        newPlan = plan,
        policy = policy,
        lines = listOf(reason),
        appliedCount = 0,
        addedRounds = 0,
        removedRounds = 0,
        requestedAddRounds = 0,
        requestedRemoveRounds = 0,
        changed = false,
        clipped = false,
        oldBlockTotal = total,
        newBlockTotal = total,
        roundDetail = "",
        changedBlock = current.blockId,
        blockedReason = reason,
    )
}

/**
 * Validate and compute the remaining-plan part of an AI response. Only unstarted phases of
 * [blockId] are changed; current/completed phases and other blocks are never touched. Target,
 * intensity and recovery changes are stored as per-phase overrides rather than writing the
 * session-wide AiPolicy. Round counters still use AiPolicy so the session-wide cumulative
 * limit remains enforced.
 */
fun computeRemainingPlanChange(
    plan: List<PlanPhase>,
    currentIndex: Int,
    blockId: Long,
    policy: AiPolicy,
    settings: AiFollowSettings,
    originalRoundsTotal: Int,
    budgetRemainingSec: Int,
    maxHr: Int,
    zones: List<ZoneRange>,
    adj: AiAdjustment,
): CrossRoundPlanResult {
    val current = plan.getOrNull(currentIndex)
        ?: return blockedResult(plan, policy, PlanPhase("", ZoneSlot.EASY, 0), Loc.tr("当前阶段已变化，剩余计划未调整"))
    val disallowed = adj.skipToCooldown || adj.finishCurrent || adj.endWorkout ||
        adj.shortenCurrentSec != 0 || adj.extendCurrentSec != 0 || adj.extendRecoverySec != 0 ||
        adj.aerobicWalkSec != 0 || adj.aerobicExtendSec != 0 || adj.aerobicCeilingDrop != 0 ||
        adj.aerobicTargetPct != null
    if (disallowed) {
        return blockedResult(plan, policy, current, Loc.tr("剩余计划不接受当前段动作或整场结束指令"))
    }
    if (adj.addRounds > 0 && adj.removeRounds > 0) {
        return blockedResult(plan, policy, current, Loc.tr("加轮和减轮不能同时请求"))
    }
    if (current.blockId != blockId || (current.zone != ZoneSlot.HARD && current.zone != ZoneSlot.RECOVERY)) {
        return blockedResult(plan, policy, current, Loc.tr("当前阶段不在可调整的循环块内"))
    }
    val currentRound = current.roundIndex ?: 0
    if (currentRound <= 0) {
        return blockedResult(plan, policy, current, Loc.tr("当前轮次未知，剩余计划未调整"))
    }
    val oldTotal = plan.filter { it.blockId == blockId }.firstOrNull()?.totalRounds ?: currentRound
    val future = (oldTotal - currentRound).coerceAtLeast(0)
    val requestedAdd = adj.addRounds.coerceAtLeast(0)
    val requestedRemove = adj.removeRounds.coerceAtLeast(0)
    val proto = plan.filter { it.blockId == blockId && it.roundIndex == 1 }
    val roundHard = proto.filter { it.zone == ZoneSlot.HARD }.sumOf { it.durationSeconds }
    val hasCooldown = plan.drop(currentIndex + 1).any { it.zone == ZoneSlot.EASY }

    var newPlan = plan
    var newPolicy = policy
    var addCount = 0
    var removeCount = 0
    var clipped = false
    var blockedReason: String? = null
    val roundLines = mutableListOf<String>()

    if (requestedRemove > 0) {
        if (future == 0) {
            roundLines += Loc.tr("这已经是最后一轮，后面没有可减的轮次")
            clipped = true
        } else {
            val count = minOf(requestedRemove, future)
            val keepUntil = oldTotal - count
            val lastBlockIdx = plan.indexOfLast { it.blockId == blockId }
            val hasLaterContent = lastBlockIdx >= 0 && lastBlockIdx < plan.lastIndex
            if (count == future && !hasLaterContent) {
                blockedReason = Loc.tr("不能用普通减轮结束整场，需确认提前结束")
                roundLines += blockedReason
            } else {
                removeCount = count
                newPlan = plan.map { p ->
                    if (p.blockId == blockId) p.copy(totalRounds = oldTotal - count) else p
                }.filter { p -> p.blockId != blockId || (p.roundIndex ?: 0) <= keepUntil }
                newPolicy = newPolicy.copy(removedRounds = newPolicy.removedRounds + count)
                val from = keepUntil + 1
                val rangeText = if (oldTotal > from) Loc.tr("第 {0}–{1} 轮", from, oldTotal) else Loc.tr("第 {0} 轮", from)
                roundLines += Loc.tr("跳过剩余 {0} 轮（{1}）· 总轮数 {2} → {3}", count, rangeText, oldTotal, oldTotal - count)
                if (count < requestedRemove) clipped = true
            }
        }
    }
    if (requestedAdd > 0 && removeCount == 0 && blockedReason == null) {
        val maxByPct = (originalRoundsTotal * AI_MAX_ADDED_ROUNDS_PCT / 100).coerceAtLeast(0)
        addCount = boundedRoundAddition(requestedAdd, maxByPct, policy.addedRounds, budgetRemainingSec, roundHard)
        if (addCount > 0) {
            val finalTotal = oldTotal + addCount
            val lastBlockIdx = newPlan.indexOfLast { it.blockId == blockId }
            val copies = mutableListOf<PlanPhase>()
            for (k in 1..addCount) {
                val ridx = oldTotal + k
                proto.forEach { p ->
                    copies += p.copy(
                        roundIndex = ridx,
                        totalRounds = finalTotal,
                        aiTargetOverrideSec = null,
                        aiRecoveryCapOverrideSec = null,
                        aiHrLowPct = null,
                        aiHrHighPct = null,
                    )
                }
            }
            newPlan = newPlan.toMutableList().also { it.addAll(lastBlockIdx + 1, copies) }.map { p ->
                if (p.blockId == blockId) p.copy(totalRounds = finalTotal) else p
            }
            newPolicy = newPolicy.copy(addedRounds = policy.addedRounds + addCount)
            val tail = if (addCount > 1) Loc.tr("第 {0}–{1} 轮", oldTotal + 1, finalTotal) else Loc.tr("第 {0} 轮", finalTotal)
            roundLines += if (hasCooldown) {
                Loc.tr("本场加 {0} 轮：{1} → {2} 轮（{3}，冷身前）", addCount, oldTotal, finalTotal, tail)
            } else {
                Loc.tr("本场加 {0} 轮：{1} → {2} 轮（{3}）", addCount, oldTotal, finalTotal, tail)
            }
            if (addCount < requestedAdd) clipped = true
        } else {
            roundLines += Loc.tr("不能再加轮（本场最多 +{0} 轮 / 高强总时长已达上限）", maxByPct)
            clipped = true
        }
    }

    var adjustedPlan = newPlan
    val adjustLines = mutableListOf<String>()
    var adjustApplied = 0

    if (adj.targetScalePct != null) {
        val newScale = adj.targetScalePct.coerceIn(AI_MIN_TARGET_SCALE_PCT, AI_MAX_TARGET_SCALE_PCT)
        val targets = adjustedPlan.filter {
            it.blockId == blockId && (it.roundIndex ?: 0) > currentRound && it.zone == ZoneSlot.HARD
        }
        if (targets.isNotEmpty()) {
            val first = targets.first()
            val oldFirst = effectiveHardTarget(first, policy, settings)
            val newFirst = aiScaledTarget(aiInitialTarget(first.durationSeconds, settings, false), newScale)
            var changed = false
            adjustedPlan = adjustedPlan.map { p ->
                if (p.blockId == blockId && (p.roundIndex ?: 0) > currentRound && p.zone == ZoneSlot.HARD) {
                    val base = aiInitialTarget(p.durationSeconds, settings, false)
                    val cur = p.aiTargetOverrideSec ?: aiScaledTarget(base, policy.targetScalePct)
                    val nw = aiScaledTarget(base, newScale)
                    if (nw != cur) {
                        changed = true
                        val policyScaled = aiScaledTarget(base, policy.targetScalePct)
                        p.copy(aiTargetOverrideSec = if (nw == policyScaled) null else nw)
                    } else p
                } else p
            }
            if (changed) {
                adjustApplied++
                adjustLines += Loc.tr("后续高强度目标 {0} → {1}（{2}%）", formatMinSec(oldFirst), formatMinSec(newFirst), newScale)
            }
        }
    }

    if (adj.recoveryPct != null) {
        val newRec = adj.recoveryPct.coerceIn(AI_RECOVERY_SCALE_MIN_PCT, AI_RECOVERY_SCALE_MAX_PCT)
        val recoveries = adjustedPlan.filter {
            it.blockId == blockId && (it.roundIndex ?: 0) > currentRound && it.zone == ZoneSlot.RECOVERY
        }
        if (recoveries.isNotEmpty()) {
            val first = recoveries.first()
            val oldFirst = effectiveRecoveryCap(first, policy, settings)
            val newFirst = aiRecoveryCapFor(first.durationSeconds, 0, settings, newRec)
            var changed = false
            adjustedPlan = adjustedPlan.map { p ->
                if (p.blockId == blockId && (p.roundIndex ?: 0) > currentRound && p.zone == ZoneSlot.RECOVERY) {
                    val cur = p.aiRecoveryCapOverrideSec ?: aiRecoveryCapFor(p.durationSeconds, 0, settings, policy.recoveryPct)
                    val nw = aiRecoveryCapFor(p.durationSeconds, 0, settings, newRec)
                    if (nw != cur) {
                        changed = true
                        val policyCap = aiRecoveryCapFor(p.durationSeconds, 0, settings, policy.recoveryPct)
                        p.copy(aiRecoveryCapOverrideSec = if (nw == policyCap) null else nw)
                    } else p
                } else p
            }
            if (changed) {
                adjustApplied++
                adjustLines += Loc.tr("后续恢复上限 {0} → {1}", formatMinSec(oldFirst), formatMinSec(newFirst))
            }
        }
    }

    if (adj.hrLowPct != null || adj.hrHighPct != null) {
        val targets = adjustedPlan.filter {
            it.blockId == blockId && (it.roundIndex ?: 0) > currentRound && it.zone == ZoneSlot.HARD
        }
        if (targets.isNotEmpty()) {
            val baseLow = settings.effectivePct(zones)
            val userHigh = zones.first { it.slot == ZoneSlot.HARD }.highPct
            val floorHigh = maxOf(AI_HR_HIGH_FLOOR_PCT, userHigh - AI_HR_MAX_STEP_PCT)
            val first = targets.first()
            val oldLow = effectiveLow(first, policy, baseLow)
            val oldHigh = effectiveHigh(first, policy, userHigh)
            var newLow = if (adj.hrLowPct != null) adj.hrLowPct.coerceIn(AI_HR_LOW_FLOOR_PCT, baseLow) else oldLow
            var newHigh = if (adj.hrHighPct != null) adj.hrHighPct.coerceIn(floorHigh, userHigh) else oldHigh
            if (newLow >= newHigh) newLow = (newHigh - 1).coerceAtLeast(AI_HR_LOW_FLOOR_PCT)
            val policyLow = minOf(baseLow, policy.hrLowPct ?: 100)
            val policyHigh = policy.hrHighPct ?: userHigh
            var changed = false
            adjustedPlan = adjustedPlan.map { p ->
                if (p.blockId == blockId && (p.roundIndex ?: 0) > currentRound && p.zone == ZoneSlot.HARD) {
                    val curLow = effectiveLow(p, policy, baseLow)
                    val curHigh = effectiveHigh(p, policy, userHigh)
                    if (curLow != newLow || curHigh != newHigh) {
                        changed = true
                        p.copy(
                            aiHrLowPct = if (newLow == policyLow) null else newLow,
                            aiHrHighPct = if (newHigh == policyHigh) null else newHigh,
                        )
                    } else p
                } else p
            }
            if (changed) {
                adjustApplied++
                adjustLines += Loc.tr(
                    "后续高强度强度带 {0}–{1}% → {2}–{3}%（{4}–{5} bpm）",
                    oldLow, oldHigh, newLow, newHigh, HrMath.bpm(maxHr, newLow), HrMath.bpm(maxHr, newHigh),
                )
            }
        }
    }

    val roundApplied = (if (addCount > 0) 1 else 0) + (if (removeCount > 0) 1 else 0)
    val changed = adjustedPlan != plan || newPolicy != policy
    val finalTotal = oldTotal + addCount - removeCount
    return CrossRoundPlanResult(
        newPlan = adjustedPlan,
        policy = newPolicy,
        lines = adjustLines + roundLines,
        appliedCount = adjustApplied + roundApplied,
        addedRounds = addCount,
        removedRounds = removeCount,
        requestedAddRounds = requestedAdd,
        requestedRemoveRounds = requestedRemove,
        changed = changed,
        clipped = clipped,
        oldBlockTotal = oldTotal,
        newBlockTotal = finalTotal,
        roundDetail = roundLines.joinToString("\n"),
        changedBlock = if (addCount > 0 || removeCount > 0) blockId else null,
        blockedReason = blockedReason,
    )
}
