package dev.bri.polarbear.workout

import dev.bri.polarbear.data.model.SessionPhaseRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartRateTrainingTest {
    private fun record(order: Int, zone: String, duration: Int, rep: Int? = 1) = SessionPhaseRecord(
        sessionId = 0, sortOrder = order, phaseName = zone, plannedDurationSeconds = duration,
        actualDurationSeconds = duration, completionStatus = "COMPLETED", blockId = 1,
        blockRepIndex = rep, zoneKey = zone, zoneLowPct = 75, zoneHighPct = 90,
    )

    @Test fun cruiseDoesNotChaseRisingLowHeartRate() {
        fun trace(old: Int, new: Int) = (1..30).map { HrPoint(it, if (it < 16) old else new) }
        assertEquals(CruiseCue.HOLD, aerobicCruiseCue(trace(116, 126), 30, 0, 126, 130, 145))
        assertEquals(CruiseCue.PICK_UP, aerobicCruiseCue(trace(132, 126), 30, 0, 126, 130, 145))
        assertEquals(CruiseCue.EASE, aerobicCruiseCue(trace(136, 144), 30, 0, 144, 130, 145))
        assertEquals(CruiseCue.HOLD, aerobicCruiseCue(trace(152, 147), 30, 0, 147, 130, 145))
        assertEquals(CruiseCue.SLOW, aerobicCruiseCue(trace(146, 149), 30, 0, 149, 130, 145))
        assertEquals(CruiseCue.SLOW, aerobicCruiseCue(emptyList(), 3, 0, 153, 130, 145))
        assertEquals(CruiseCue.WAIT, aerobicCruiseCue(emptyList(), 30, 0, null, 130, 145))
    }

    @Test fun fixedTimeAndShortIntervalBoundary() {
        assertTrue(isTimedShortInterval(PlanPhase("hard", ZoneSlot.HARD, 60)))
        assertFalse(isTimedShortInterval(PlanPhase("hard", ZoneSlot.HARD, 61)))
        assertFalse(isTimedShortInterval(PlanPhase("aerobic", ZoneSlot.AEROBIC, 60)))
        assertFalse(fixedPhaseComplete(59, 60))
        assertTrue(fixedPhaseComplete(60, 60))
        assertEquals(150, warmupCap(120))
        assertEquals(540, warmupCap(480))
    }

    @Test fun samplesAtBoundariesAreNotSharedAndRecoveryUsesItsOwnStart() {
        val records = listOf(record(0, "easy", 5), record(1, "hard", 5), record(2, "recovery", 60))
        val samples = listOf(HrPoint(5, 199), HrPoint(6, 140), HrPoint(7, 155), HrPoint(8, 160),
            HrPoint(9, 175), HrPoint(10, 178), HrPoint(11, 168), HrPoint(40, 145), HrPoint(70, 125))
        val entry = roundHeartRates(records, samples, 200).single()
        assertEquals(140, entry.start)
        assertEquals(178, entry.end)
        assertEquals(178, entry.peak)
        assertEquals(2, entry.timeToZone)
        assertEquals(23, entry.drop30)
        assertEquals(43, entry.drop60)
        assertEquals(-4, entry.alignedLine(true).first().elapsedSec)
        assertEquals(1, entry.alignedLine(false).first().elapsedSec)
    }

    @Test fun missingThresholdsAndRecoverySamplesStayMissing() {
        val hard = record(0, "hard", 5).copy(zoneLowPct = 0, zoneHighPct = 0)
        val recovery = record(1, "recovery", 59)
        val samples = listOf(HrPoint(1, 155), HrPoint(2, 156), HrPoint(3, 157), HrPoint(6, 150), HrPoint(35, 120), HrPoint(65, 100))
        val entry = roundHeartRates(listOf(hard, recovery), samples, 200).single()
        assertNull(entry.timeToZone)
        assertEquals(30, entry.drop30)
        assertNull(entry.drop60)
        assertNull(roundHeartRates(listOf(hard, recovery.copy(blockRepIndex = 2)), samples, 200).single().recovery)
        assertNull(roundHeartRates(listOf(hard, recovery), samples.filterNot { it.elapsedSec == 6 }, 200).single().drop30)
    }

    @Test fun comparisonRequiresSameRoundAndEffectiveThresholds() {
        val hard = record(0, "hard", 60)
        val samples = listOf(HrPoint(1, 150))
        val round = roundHeartRates(listOf(hard), samples, 200).single()
        assertTrue(round.isComparableTo(round, 200, 200))
        assertFalse(round.isComparableTo(round, 200, 201))
        assertFalse(round.isComparableTo(round.copy(hard = hard.copy(zoneLowPct = 76)), 200, 200))
        assertFalse(round.isComparableTo(round.copy(hard = hard.copy(blockRepIndex = 2)), 200, 200))
        assertNull(recoveryBaselineMedian(listOf(20, 30)))
        assertEquals(30, recoveryBaselineMedian(listOf(28, 40, 30)))
        assertEquals(29, recoveryBaselineMedian(listOf(28, 40, 30, 20)))
    }

    @Test fun aerobicTargetUsesInitialTargetSettingAndFixedDurationUsesTemplate() {
        assertEquals(2016, aiAerobicInitialTarget(42 * 60, AiFollowSettings()))
        assertEquals(2268, aiAerobicInitialTarget(42 * 60, AiFollowSettings(targetPct = 90)))
        assertEquals(42 * 60, aiAerobicInitialTarget(42 * 60, AiFollowSettings(targetPct = 90, aerobicFixedDuration = true)))
    }

    @Test fun roundChangesKeepTheActiveRoundAndObeyAllBudgets() {
        assertEquals(4..4, unstartedTailRounds(4, 2, 1))
        assertEquals(3..4, unstartedTailRounds(4, 2, 4))
        assertTrue(unstartedTailRounds(4, 4, 1).isEmpty())
        assertEquals(5, boundedRoundAddition(7, 8, 0, 900, 60))
        assertEquals(1, boundedRoundAddition(5, 4, 3, 900, 60))
        assertEquals(2, boundedRoundAddition(5, 4, 0, 140, 60))
        assertEquals(0, boundedRoundAddition(1, 4, 4, 900, 60))
    }
}
