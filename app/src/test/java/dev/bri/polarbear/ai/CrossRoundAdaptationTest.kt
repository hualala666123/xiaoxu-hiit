package dev.bri.polarbear.ai

import dev.bri.polarbear.data.model.SessionPhaseRecord
import dev.bri.polarbear.workout.AiFollowSettings
import dev.bri.polarbear.workout.AiPolicy
import dev.bri.polarbear.workout.HrPoint
import dev.bri.polarbear.workout.PlanPhase
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.defaultZoneRanges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossRoundAdaptationTest {

    private fun plan4x4(blockId: Long = 1L, cooldown: Boolean = true, otherBlock: Boolean = false): List<PlanPhase> {
        val out = mutableListOf<PlanPhase>()
        if (cooldown) out += PlanPhase("warmup", ZoneSlot.EASY, 300)
        for (r in 1..4) {
            out += PlanPhase("hard", ZoneSlot.HARD, 240, roundIndex = r, totalRounds = 4, blockId = blockId)
            out += PlanPhase("recovery", ZoneSlot.RECOVERY, 120, roundIndex = r, totalRounds = 4, blockId = blockId)
        }
        if (cooldown) out += PlanPhase("cooldown", ZoneSlot.EASY, 300)
        if (otherBlock) {
            for (r in 1..2) {
                out += PlanPhase("hard", ZoneSlot.HARD, 240, roundIndex = r, totalRounds = 2, blockId = blockId + 1)
                out += PlanPhase("recovery", ZoneSlot.RECOVERY, 120, roundIndex = r, totalRounds = 2, blockId = blockId + 1)
            }
        }
        return out
    }

    private fun record(
        sort: Int,
        zone: ZoneSlot,
        status: String,
        actual: Int,
        effective: Int = 0,
        target: Int = 0,
        blockId: Long = 1L,
        round: Int = 1,
        peak: Int? = null,
        lowPct: Int = 0,
        highPct: Int = 0,
    ) = SessionPhaseRecord(
        sessionId = 0,
        sortOrder = sort,
        phaseName = zone.key,
        plannedDurationSeconds = if (zone == ZoneSlot.HARD) 240 else 120,
        actualDurationSeconds = actual,
        completionStatus = status,
        blockId = blockId,
        blockRepIndex = round,
        blockTotalReps = 4,
        zoneKey = zone.key,
        effectiveSeconds = effective,
        targetEffectiveSeconds = target,
        peakBpm = peak,
        zoneLowPct = lowPct,
        zoneHighPct = highPct,
    )

    private fun completedTwoRounds(blockId: Long = 1L): List<SessionPhaseRecord> = listOf(
        record(0, ZoneSlot.HARD, "COMPLETED", 240, 180, 192, blockId, 1, 165, 80, 95),
        record(1, ZoneSlot.RECOVERY, "COMPLETED", 120, target = 150, blockId = blockId, round = 1, lowPct = 60, highPct = 70),
        record(2, ZoneSlot.HARD, "TIME_UP", 285, 180, 192, blockId, 2, 172, 80, 95),
    )

    private fun recoveryContext(plan: List<PlanPhase>, currentIndex: Int, records: List<SessionPhaseRecord>): AiFollowContext {
        val snapshot = buildCrossRoundSnapshot(
            records = records,
            samples = emptyList(),
            maxHr = 180,
            plan = plan,
            currentIndex = currentIndex,
            currentPhaseElapsedSec = 60,
            currentRecoveryCapSec = 150,
            hardCaps = mapOf(0 to 285, 2 to 285),
            settings = AiFollowSettings.DEFAULT,
            policy = AiPolicy(),
            originalRoundsTotal = 4,
            budgetRemainingSec = 1000,
            zones = defaultZoneRanges(),
        )
        return AiFollowContext(
            zone = "recovery",
            checkpoint = "recovery_20s",
            round = 2,
            rounds = 4,
            targetSec = 150,
            effectiveSec = 60,
            elapsedSec = 60,
            currentBpm = 150,
            peakBpm = 172,
            recoveryDropBpm = 22,
            hrTrend = listOf(172, 165, 150),
            thresholdBpm = 153,
            zoneHighBpm = 171,
            maxSec = 360,
            adjustLimitSec = 45,
            recentAdjustments = emptyList(),
            totalElapsedSec = 765,
            plannedTotalSec = 3000,
            allowExtend = false,
            budgetRemainingSec = 1000,
            minRecoverySec = 60,
            firstHardBout = false,
            currentBpmFresh = true,
            checkpointElapsedSec = 60,
            remainingSec = 90,
            peakToCurrentDropBpm = 22,
            recoveryStartDrop30Bpm = snapshot?.previousRounds?.lastOrNull()?.recoveryDrop30Bpm,
            recoveryStartDrop60Bpm = snapshot?.previousRounds?.lastOrNull()?.recoveryDrop60Bpm,
            previousRounds = snapshot?.previousRounds.orEmpty(),
            remainingPlan = snapshot?.remainingPlan ?: RemainingPlanContext(),
            canAdjustRemainingPlan = snapshot != null,
        )
    }

    @Test fun crossRoundKeyNeedsTwoCompletedLongRoundsInSameBlock() {
        val plan = plan4x4()
        assertNull(crossRoundKey(emptyList(), plan, 3))
        val records = completedTwoRounds()
        // recovery round 2 (warmup index 0, hard1 index 1, rec1 index 2, hard2 index 3, rec2 index 4)
        assertEquals(CrossRoundKey(1L, 2), crossRoundKey(records, plan, 4))
        // catch-up on round 3 hard still judges the latest completed round (round 2)
        assertEquals(CrossRoundKey(1L, 2), crossRoundKey(records, plan, 5))

        val otherBlock = listOf(
            record(0, ZoneSlot.HARD, "COMPLETED", 240, 180, 192, 2L, 1, 165, 80, 95),
            record(1, ZoneSlot.RECOVERY, "COMPLETED", 120, target = 150, blockId = 2L, round = 1),
            record(2, ZoneSlot.HARD, "COMPLETED", 240, 180, 192, 2L, 2, 165, 80, 95),
        )
        assertNull(crossRoundKey(otherBlock, plan, 4))

        val shortPlan = listOf(
            PlanPhase("hard", ZoneSlot.HARD, 60, roundIndex = 1, totalRounds = 2, blockId = 1L),
            PlanPhase("rec", ZoneSlot.RECOVERY, 120, roundIndex = 1, totalRounds = 2, blockId = 1L),
            PlanPhase("hard", ZoneSlot.HARD, 60, roundIndex = 2, totalRounds = 2, blockId = 1L),
        )
        assertNull(crossRoundKey(records, shortPlan, 2))
    }

    @Test fun previousRoundsKeepRecordWithoutSamplesAndMarkRecoveryInProgress() {
        val plan = plan4x4()
        val records = completedTwoRounds()
        val snapshot = buildCrossRoundSnapshot(
            records = records,
            samples = emptyList(),
            maxHr = 180,
            plan = plan,
            currentIndex = 4,
            currentPhaseElapsedSec = 20,
            currentRecoveryCapSec = 150,
            hardCaps = mapOf(0 to 285, 2 to 285),
            settings = AiFollowSettings.DEFAULT,
            policy = AiPolicy(),
            originalRoundsTotal = 4,
            budgetRemainingSec = 1000,
            zones = defaultZoneRanges(),
        )
        assertNotNull(snapshot)
        assertEquals(2, snapshot!!.previousRounds.size)
        val first = snapshot.previousRounds[0]
        assertEquals(1, first.round)
        assertEquals("COMPLETED", first.hardStatus)
        assertEquals(285, first.hardCapSec)
        assertEquals("COMPLETED", first.recoveryStatus)
        assertNull(first.recoveryDrop30Bpm)
        assertNull(first.recoveryDrop60Bpm)
        val second = snapshot.previousRounds[1]
        assertEquals(2, second.round)
        assertEquals("TIME_UP", second.hardStatus)
        assertEquals("IN_PROGRESS", second.recoveryStatus)
        assertEquals(20, second.recoveryActualSec)
        assertNull(second.recoveryDrop30Bpm)
        assertNull(second.recoveryDrop60Bpm)
        assertEquals(2, snapshot.remainingPlan.unstartedRounds.size)
        assertEquals(listOf(3, 4), snapshot.remainingPlan.unstartedRounds.map { it.round })
    }

    @Test fun recoveryDropsUseExactSamplesAndMissingOnesStayNull() {
        val plan = plan4x4()
        val records = completedTwoRounds()
        val samples = mutableListOf<HrPoint>()
        // round 1 hard: 0..240, in zone 80-95% (144..171 bpm)
        for (s in 0..240) samples += HrPoint(s, 150)
        // round 1 recovery starts at 240; exact samples at +1, +30, +60
        samples += HrPoint(241, 160)
        samples += HrPoint(270, 130)
        samples += HrPoint(300, 120)
        val snapshot = buildCrossRoundSnapshot(
            records = records,
            samples = samples,
            maxHr = 180,
            plan = plan,
            currentIndex = 4,
            currentPhaseElapsedSec = 20,
            currentRecoveryCapSec = 150,
            hardCaps = mapOf(0 to 285, 2 to 285),
            settings = AiFollowSettings.DEFAULT,
            policy = AiPolicy(),
            originalRoundsTotal = 4,
            budgetRemainingSec = 1000,
            zones = defaultZoneRanges(),
        )!!
        val first = snapshot.previousRounds[0]
        assertEquals(30, first.recoveryDrop30Bpm)
        assertEquals(40, first.recoveryDrop60Bpm)
        assertEquals(0, first.timeToZoneSec)
        // round 2 has no samples and is still listed; its in-progress recovery has no 30/60 drop yet
        val second = snapshot.previousRounds[1]
        assertEquals(172, second.peakBpm) // record-level peak is still available
        assertNull(second.recoveryDrop30Bpm)
        assertNull(second.recoveryDrop60Bpm)
    }

    @Test fun remainingPlanReportsUnstartedConfigAndBudget() {
        val plan = plan4x4()
        val snapshot = buildCrossRoundSnapshot(
            records = completedTwoRounds(),
            samples = emptyList(),
            maxHr = 180,
            plan = plan,
            currentIndex = 4,
            currentPhaseElapsedSec = 60,
            currentRecoveryCapSec = 150,
            hardCaps = mapOf(0 to 285, 2 to 285),
            settings = AiFollowSettings.DEFAULT,
            policy = AiPolicy(),
            originalRoundsTotal = 4,
            budgetRemainingSec = 1000,
            zones = defaultZoneRanges(),
        )!!
        val rp = snapshot.remainingPlan
        assertEquals(1L, rp.blockId)
        assertEquals(2, rp.currentRound)
        assertEquals(4, rp.totalRounds)
        assertEquals(2, rp.unstartedRounds.size)
        assertEquals(480, rp.remainingHardPlannedSec)
        assertEquals(2, rp.maxRemoveRounds)
        assertEquals(4, rp.maxAddRoundsNow) // min(5, 4 cumulative, 1000/240 = 4)
        assertEquals(1000, rp.hardBudgetRemainingSec)
        assertTrue(rp.hasCooldown)
        assertFalse(rp.hasOtherBlocks)
    }

    private fun compute(
        plan: List<PlanPhase> = plan4x4(),
        currentIndex: Int = 4,
        blockId: Long = 1L,
        adj: AiAdjustment,
        budget: Int = 1000,
        originalRounds: Int = 4,
        policy: AiPolicy = AiPolicy(),
    ) = computeRemainingPlanChange(
        plan = plan,
        currentIndex = currentIndex,
        blockId = blockId,
        policy = policy,
        settings = AiFollowSettings.DEFAULT,
        originalRoundsTotal = originalRounds,
        budgetRemainingSec = budget,
        maxHr = 180,
        zones = defaultZoneRanges(),
        adj = adj,
    )

    @Test fun removeRoundDeletesOnlyTailOfCurrentBlockAndKeepsCurrentRound() {
        val before = plan4x4()
        val res = compute(adj = AiAdjustment(removeRounds = 1))
        assertTrue(res.changed)
        assertEquals(1, res.removedRounds)
        assertEquals(4, res.oldBlockTotal)
        assertEquals(3, res.newBlockTotal)
        assertEquals(1, res.policy.removedRounds)
        assertEquals(100, res.policy.targetScalePct)
        val blockRounds = res.newPlan.filter { it.blockId == 1L }.map { it.roundIndex }
        assertTrue(blockRounds.contains(2))
        assertFalse(blockRounds.contains(4))
        assertEquals(3, res.newPlan.first { it.blockId == 1L }.totalRounds)
        assertTrue(res.lines.any { it.contains("总轮数 4 → 3") })
        assertFalse(res.lines.any { it.contains("进入冷身") || it.contains("结束整场") })
        assertEquals(
            before.filter { it.blockId == 1L && (it.roundIndex ?: 0) <= 2 }.map { Triple(it.name, it.zone, it.roundIndex) },
            res.newPlan.filter { it.blockId == 1L && (it.roundIndex ?: 0) <= 2 }.map { Triple(it.name, it.zone, it.roundIndex) },
        )
    }

    @Test fun addRoundInsertsBeforeCooldownAndUsesSharedBudget() {
        val res = compute(adj = AiAdjustment(addRounds = 1), budget = 240)
        assertTrue(res.changed)
        assertEquals(1, res.addedRounds)
        assertEquals(5, res.newBlockTotal)
        assertEquals(1, res.policy.addedRounds)
        val lastBlock = res.newPlan.indexOfLast { it.blockId == 1L }
        assertEquals(5, res.newPlan[lastBlock].roundIndex)
        assertEquals(ZoneSlot.EASY, res.newPlan[lastBlock + 1].zone)
        assertNull(res.newPlan[lastBlock].aiTargetOverrideSec)

        val clipped = compute(adj = AiAdjustment(addRounds = 3), budget = 300)
        assertEquals(1, clipped.addedRounds)
        assertTrue(clipped.clipped)
        assertTrue(clipped.lines.any { it.contains("本场加 1 轮") })

        val none = compute(adj = AiAdjustment(addRounds = 1), budget = 0)
        assertFalse(none.changed)
        assertEquals(0, none.addedRounds)
        assertTrue(none.clipped)
        assertTrue(none.lines.any { it.contains("不能再加轮") })
    }

    @Test fun targetAndRecoveryAndIntensityOnlyAffectUnstartedPhasesOfBlock() {
        val plan = plan4x4(otherBlock = true)
        val target = compute(plan = plan, adj = AiAdjustment(targetScalePct = 90))
        assertTrue(target.changed)
        assertEquals(100, target.policy.targetScalePct) // global policy untouched
        target.newPlan.filter { it.blockId == 1L }.forEach { p ->
            if (p.zone == ZoneSlot.HARD && (p.roundIndex ?: 0) > 2) {
                assertNotNull(p.aiTargetOverrideSec)
            } else {
                assertNull(p.aiTargetOverrideSec)
            }
        }
        assertTrue(target.newPlan.filter { it.blockId == 2L }.all { it.aiTargetOverrideSec == null })

        val recovery = compute(plan = plan, adj = AiAdjustment(recoveryPct = 150))
        assertTrue(recovery.changed)
        assertEquals(100, recovery.policy.recoveryPct)
        recovery.newPlan.filter { it.blockId == 1L }.forEach { p ->
            if (p.zone == ZoneSlot.RECOVERY && (p.roundIndex ?: 0) > 2) {
                assertNotNull(p.aiRecoveryCapOverrideSec)
            } else {
                assertNull(p.aiRecoveryCapOverrideSec)
            }
        }

        val intensity = compute(plan = plan, adj = AiAdjustment(hrLowPct = 82, hrHighPct = 90))
        assertTrue(intensity.changed)
        assertNull(intensity.policy.hrLowPct)
        assertNull(intensity.policy.hrHighPct)
        intensity.newPlan.filter { it.blockId == 1L }.forEach { p ->
            if (p.zone == ZoneSlot.HARD && (p.roundIndex ?: 0) > 2) {
                assertEquals(82, p.aiHrLowPct)
                assertEquals(90, p.aiHrHighPct)
            } else {
                assertNull(p.aiHrLowPct)
                assertNull(p.aiHrHighPct)
            }
        }
        assertTrue(intensity.newPlan.filter { it.blockId == 2L }.all { it.aiHrLowPct == null && it.aiHrHighPct == null })
    }

    @Test fun removingAllFutureRoundsCannotSilentlyEndWorkoutWithoutConfirmation() {
        val noCooldown = plan4x4(cooldown = false)
        val blocked = compute(plan = noCooldown, currentIndex = 4, adj = AiAdjustment(removeRounds = 2))
        assertFalse(blocked.changed)
        assertEquals(0, blocked.removedRounds)
        assertNotNull(blocked.blockedReason)
        assertTrue(blocked.blockedReason!!.contains("需确认提前结束"))

        val withCooldown = plan4x4(cooldown = true)
        val allowedAtRecovery = compute(plan = withCooldown, currentIndex = 4, adj = AiAdjustment(removeRounds = 2))
        assertTrue(allowedAtRecovery.changed)
        assertEquals(2, allowedAtRecovery.removedRounds)
        assertEquals(2, allowedAtRecovery.newBlockTotal)
        assertFalse(allowedAtRecovery.lines.any { it.contains("进入冷身") || it.contains("结束整场") })
    }

    @Test fun combinedCurrentExtendReservationReducesAddRoundsBudget() {
        // 340 s total budget; current extend reserves 100 s -> only 240 s remains for one added round.
        val exact = compute(adj = AiAdjustment(addRounds = 1), budget = 240)
        assertEquals(1, exact.addedRounds)
        assertFalse(exact.clipped)

        // If only 200 s remains for the plan after reserving current extend, no round can be added.
        val insufficient = compute(adj = AiAdjustment(addRounds = 1), budget = 200)
        assertEquals(0, insufficient.addedRounds)
        assertFalse(insufficient.changed)
        assertTrue(insufficient.clipped)
    }

    @Test fun parserAcceptsOnlyStrictRemainingPlanAndPreservesCurrentAction() {
        val ctx = recoveryContext(plan4x4(), 4, completedTwoRounds())
        val decision = AiFollowCoach.parseResponse(
            ctx,
            """{"action":"wait","add_seconds":0,"why":"近两轮恢复偏慢","say":"接下来少练一轮","remaining_plan":{"remove_rounds":1}}""",
            50,
        )
        assertNotNull(decision)
        assertEquals("wait", decision!!.action)
        assertEquals(1, decision.remainingPlan?.removeRounds)
        assertEquals(0, decision.remainingPlan?.addRounds)

        val emptyPlan = AiFollowCoach.parseResponse(
            ctx,
            """{"action":"wait","why":"保持","say":"继续","remaining_plan":{}}""",
            50,
        )
        assertNotNull(emptyPlan)
        assertNull(emptyPlan!!.remainingPlan)

        val recoveryOnly = AiFollowCoach.parseResponse(
            ctx,
            """{"action":"wait","why":"恢复放长一点","say":"后面恢复多留一点","remaining_plan":{"recovery_pct":150}}""",
            50,
        )
        assertNotNull(recoveryOnly)
        assertEquals(150, recoveryOnly!!.remainingPlan?.recoveryPct)
        assertNull(recoveryOnly.remainingPlan?.addRounds?.takeIf { it > 0 })
    }

    @Test fun promptIncludesCrossRoundFactsOnlyWhenEligible() {
        val ctx = recoveryContext(plan4x4(), 4, completedTwoRounds())
        val data = AiFollowCoach.buildMessages(ctx).last().content
        assertTrue(data.contains("前几轮"))
        assertTrue(data.contains("剩余计划可调"))
        assertTrue(data.contains("恢复起点到 30 秒回落"))
        val plain = ctx.copy(
            canAdjustRemainingPlan = false,
            previousRounds = emptyList(),
            remainingPlan = RemainingPlanContext(),
        )
        val plainData = AiFollowCoach.buildMessages(plain).last().content
        assertFalse(plainData.contains("剩余计划可调"))
        assertFalse(plainData.contains("前几轮"))
    }

    @Test fun invalidJsonAndLocalFallbackNeverCarryARemainingPlan() {
        val ctx = recoveryContext(plan4x4(), 4, completedTwoRounds())
        assertNull(AiFollowCoach.parseResponse(ctx, """{"action":"wait","remaining_plan":{""", 0))
        assertNull(AiFollowCoach.localFallback(ctx).remainingPlan)
    }

    @Test fun parserRejectsMalformedUnknownOutOfRangeAndConflictingPlans() {
        val ctx = recoveryContext(plan4x4(), 4, completedTwoRounds())
        assertNull(AiFollowCoach.parseResponse(ctx, """{"action":"wait","remaining_plan":{"add_rounds":1,"remove_rounds":1}}""", 0))
        assertNull(AiFollowCoach.parseResponse(ctx, """{"action":"wait","remaining_plan":{"finishCurrent":true}}""", 0))
        assertNull(AiFollowCoach.parseResponse(ctx, """{"action":"wait","remaining_plan":{"add_rounds":"1"}}""", 0))
        assertNull(AiFollowCoach.parseResponse(ctx, """{"action":"wait","remaining_plan":{"add_rounds":1.0}}""", 0))
        assertNull(AiFollowCoach.parseResponse(ctx, """{"action":"wait","remaining_plan":{"add_rounds":6}}""", 0))
        assertNull(AiFollowCoach.parseResponse(ctx, """{"action":"wait","remaining_plan":{"remove_rounds":3}}""", 0))
        assertNull(AiFollowCoach.parseResponse(ctx, """{"action":"wait","remaining_plan":{"target_scale_pct":10}}""", 0))
        assertNull(AiFollowCoach.parseResponse(ctx, """{"action":"wait","remaining_plan":{"hr_low_pct":90}}""", 0))
        assertNull(AiFollowCoach.parseResponse(ctx, """{"action":"wait","remaining_plan":{"recovery_pct":999}}""", 0))
        val noPlanCtx = ctx.copy(canAdjustRemainingPlan = false)
        assertNull(AiFollowCoach.parseResponse(noPlanCtx, """{"action":"wait","remaining_plan":{"remove_rounds":1}}""", 0))
        assertNotNull(AiFollowCoach.parseResponse(noPlanCtx, """{"action":"wait","say":"继续"}""", 0))
    }
}
