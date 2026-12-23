package dev.bri.polarbear.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiCoachParseTest {

    private fun hardCtx(checkpoint: String = "target", allowExtend: Boolean = true) = AiFollowContext(
        zone = "hard",
        checkpoint = checkpoint,
        round = 2,
        rounds = 8,
        targetSec = 60,
        effectiveSec = 60,
        elapsedSec = 70,
        currentBpm = 150,
        peakBpm = 160,
        recoveryDropBpm = null,
        hrTrend = listOf(145, 148, 150),
        thresholdBpm = 140,
        zoneHighBpm = 170,
        maxSec = 120,
        adjustLimitSec = 15,
        recentAdjustments = emptyList(),
        totalElapsedSec = 600,
        plannedTotalSec = 1200,
        allowExtend = allowExtend,
        budgetRemainingSec = 300,
        minRecoverySec = 20,
        firstHardBout = false,
    )

    private fun aerobicCtx(
        checkpoint: String = "aerobic_periodic",
        bpm: Int? = 140,
        fresh: Boolean = true,
        canWalk: Boolean = true,
        canExtend: Boolean = true,
    ) = AiAerobicContext(
        checkpoint = checkpoint,
        elapsedSec = 900,
        effectiveSec = 600,
        targetSec = 1440,
        capSec = 1860,
        currentBpm = bpm,
        avgBpm = 140,
        firstAvgBpm = 138,
        recentAvgBpm = 141,
        driftPct = 2,
        hrTrend = listOf(138, 140, 141),
        lowBpm = 110,
        highBpm = 150,
        lowPct = 60,
        highPct = 75,
        walkRemainingSec = 0,
        walksUsed = 0,
        canWalkNow = canWalk,
        canExtend = canExtend,
        maxExtendSecNow = 300,
        totalElapsedSec = 1200,
        recentAdjustments = emptyList(),
        currentFresh = fresh,
        recentSampleCount = 60,
    )

    @Test fun followExtendWithoutAddSecondsIsRejected() {
        assertNull(AiFollowCoach.parseResponse(hardCtx("lagging"), """{"action":"extend","say":"继续"}""", 0))
        assertNull(AiFollowCoach.parseResponse(hardCtx("lagging"), """{"action":"extend","add_seconds":0,"say":"继续"}""", 0))
    }

    @Test fun followValidExtendIsClampedToLimit() {
        val d = AiFollowCoach.parseResponse(
            hardCtx("lagging"),
            """{"action":"extend","add_seconds":99,"say":"再坚持一下","why":"追加"}""",
            120,
        )!!
        assertEquals("extend", d.action)
        assertEquals(15, d.addSeconds)
        assertEquals("AI", d.source)
    }

    @Test fun followUnknownActionIsRejected() {
        assertNull(AiFollowCoach.parseResponse(hardCtx(), """{"action":"teleport","add_seconds":10}""", 0))
    }

    @Test fun aerobicUnknownActionAndMissingSecondsAreRejected() {
        assertNull(AiAerobicCoach.parseResponse(aerobicCtx(), """{"action":"sprint","say":"冲"}""", 0))
        assertNull(AiAerobicCoach.parseResponse(aerobicCtx(), """{"action":"extend","say":"再加一点"}""", 0))
        assertNull(AiAerobicCoach.parseResponse(aerobicCtx(), """{"action":"walk","add_seconds":0,"say":"走走"}""", 0))
        assertNull(AiAerobicCoach.parseResponse(aerobicCtx(), """{"action":"extend","add_seconds":120}""", 0))
    }

    @Test fun aerobicValidExtendClampsToConfiguredRange() {
        val d = AiAerobicCoach.parseResponse(
            aerobicCtx(),
            """{"action":"extend","add_seconds":999,"say":"状态不错，再加两分钟","why":"加时","label":"加时"}""",
            80,
        )!!
        assertEquals("extend", d.action)
        assertEquals(300, d.addSeconds)
    }

    @Test fun aerobicCapFallbackDoesNotEndEarly() {
        val d = AiAerobicCoach.localFallback(aerobicCtx(checkpoint = "aerobic_cap"))
        assertEquals("keep", d.action)
        assertEquals("LOCAL", d.source)
    }

    @Test fun aerobicTargetFallbackSuggestsEndingInsteadOfSilentlyStopping() {
        val d = AiAerobicCoach.localFallback(aerobicCtx(checkpoint = "aerobic_target"))
        assertEquals("finish", d.action)
        assertEquals("LOCAL", d.source)
        assertEquals("建议结束", d.label)
    }

    @Test fun aerobicFallbackIgnoresStaleOrMissingHeartRate() {
        val stale = AiAerobicCoach.localFallback(aerobicCtx(bpm = 170, fresh = false))
        assertEquals("keep", stale.action)
        val missing = AiAerobicCoach.localFallback(aerobicCtx(bpm = null, fresh = true))
        assertEquals("keep", missing.action)
        val freshHigh = AiAerobicCoach.localFallback(aerobicCtx(bpm = 170, fresh = true))
        assertEquals("walk", freshHigh.action)
    }
}
