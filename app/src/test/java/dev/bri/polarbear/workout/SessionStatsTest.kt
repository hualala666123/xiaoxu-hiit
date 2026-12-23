package dev.bri.polarbear.workout

import dev.bri.polarbear.data.model.SessionPhaseRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStatsTest {

    private fun record(
        order: Int,
        status: String,
        blockId: Long? = null,
        rep: Int? = null,
        zone: String = "hard",
    ) = SessionPhaseRecord(
        sessionId = 0,
        sortOrder = order,
        phaseName = "p$order",
        plannedDurationSeconds = 60,
        actualDurationSeconds = 60,
        completionStatus = status,
        blockId = blockId,
        blockRepIndex = rep,
        zoneKey = zone,
    )

    @Test fun finishedStatusesExcludeSkippedAndInterrupted() {
        assertTrue(isFinishedPhaseStatus("COMPLETED"))
        assertTrue(isFinishedPhaseStatus("TIME_UP"))
        assertTrue(isFinishedPhaseStatus("EARLY_FINISH"))
        assertTrue(isFinishedPhaseStatus("SAFETY_CUT"))
        assertFalse(isFinishedPhaseStatus("SKIPPED"))
        assertFalse(isFinishedPhaseStatus("INTERRUPTED"))
        assertEquals(4, countFinishedPhases(listOf(
            record(0, "COMPLETED"), record(1, "TIME_UP"), record(2, "EARLY_FINISH"),
            record(3, "SAFETY_CUT"), record(4, "SKIPPED"), record(5, "INTERRUPTED"),
        )))
    }

    @Test fun partialRoundDoesNotCountAsCompleted() {
        val plan = listOf(
            PlanPhase("h", ZoneSlot.HARD, 60, roundIndex = 1, totalRounds = 2, blockId = 1L),
            PlanPhase("r", ZoneSlot.RECOVERY, 120, roundIndex = 1, totalRounds = 2, blockId = 1L),
            PlanPhase("h", ZoneSlot.HARD, 60, roundIndex = 2, totalRounds = 2, blockId = 1L),
            PlanPhase("r", ZoneSlot.RECOVERY, 120, roundIndex = 2, totalRounds = 2, blockId = 1L),
        )
        // Round 1 complete, round 2 only hard finished -> only 1 completed round.
        val records = listOf(
            record(0, "COMPLETED", 1L, 1), record(1, "TIME_UP", 1L, 1, "recovery"),
            record(2, "EARLY_FINISH", 1L, 2),
        )
        assertEquals(1, countCompletedRounds(plan, records))
        // Skipped phase in round 1 -> round 1 no longer counts.
        val withSkip = records.toMutableList().apply { this[1] = record(1, "SKIPPED", 1L, 1, "recovery") }
        assertEquals(0, countCompletedRounds(plan, withSkip))
    }

    @Test fun noBlocksMeansZeroRounds() {
        val plan = listOf(PlanPhase("easy", ZoneSlot.EASY, 300))
        assertEquals(0, countCompletedRounds(plan, listOf(record(0, "COMPLETED", zone = "easy"))))
    }
}

class HeartRateStreakTest {
    @Test fun latePacketDoesNotResetOrAdvanceHighHeartRateGuard() {
        var streak = AI_SAFETY_PEAK_SECONDS - 1
        repeat(2) {
            streak = advanceHeartRateStreak(streak, conditionMet = true, hasNewPacket = false)
            assertEquals(AI_SAFETY_PEAK_SECONDS - 1, streak)
        }
        assertEquals(AI_SAFETY_PEAK_SECONDS, advanceHeartRateStreak(streak, conditionMet = true, hasNewPacket = true))
    }

    @Test fun nonQualifyingPacketResetsRecoveryAndIsNotCounted() {
        val reset = advanceHeartRateStreak(14, conditionMet = false, hasNewPacket = true)
        assertEquals(0, reset)
        assertEquals(1, advanceHeartRateStreak(reset, conditionMet = true, hasNewPacket = true))
    }

    @Test fun expiredReadingClearsStreakWithoutNewPacket() {
        assertEquals(0, advanceHeartRateStreak(4, conditionMet = false, hasNewPacket = false))
    }
}
