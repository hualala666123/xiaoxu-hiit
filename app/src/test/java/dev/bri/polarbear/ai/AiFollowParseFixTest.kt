package dev.bri.polarbear.ai

import org.junit.Assert.assertEquals
import org.junit.Test

/** Regression tests for AI interval-coach parsing fixes. */
class AiFollowParseFixTest {

    private fun ctx(checkpoint: String, allowExtend: Boolean = true, adjustLimitSec: Int = 60) = AiFollowContext(
        zone = "hard",
        checkpoint = checkpoint,
        round = 1,
        rounds = 4,
        targetSec = 240,
        effectiveSec = 180,
        elapsedSec = 240,
        currentBpm = 150,
        peakBpm = 160,
        recoveryDropBpm = null,
        hrTrend = listOf(148, 150),
        thresholdBpm = 152,
        zoneHighBpm = 180,
        maxSec = 300,
        adjustLimitSec = adjustLimitSec,
        recentAdjustments = emptyList(),
        totalElapsedSec = 600,
        plannedTotalSec = 1200,
        allowExtend = allowExtend,
        budgetRemainingSec = 0,
        minRecoverySec = 0,
        firstHardBout = false,
    )

    @Test fun extendWhenNotAllowedAtLaggingHoldsToCapInsteadOfCuttingShort() {
        val d = AiFollowCoach.parseResponse(
            ctx("lagging", allowExtend = false),
            """{"action":"extend","add_seconds":15,"say":"再顶一下"}""",
            0,
        )!!
        assertEquals("hold", d.action)
        assertEquals(0, d.addSeconds)
    }

    @Test fun extendWhenNotAllowedAtTargetStillFinishes() {
        val d = AiFollowCoach.parseResponse(
            ctx("target", allowExtend = false),
            """{"action":"extend","add_seconds":15,"say":"再顶一下"}""",
            0,
        )!!
        assertEquals("finish", d.action)
        assertEquals(0, d.addSeconds)
    }

    @Test fun shortenHonorsConfiguredWorkLimitInsteadOfFixed15Seconds() {
        val d = AiFollowCoach.parseResponse(
            ctx("lagging", adjustLimitSec = 60),
            """{"action":"shorten","add_seconds":-40,"say":"心率偏高，提前收"}""",
            0,
        )!!
        assertEquals("shorten", d.action)
        assertEquals(-40, d.addSeconds)
    }
}
