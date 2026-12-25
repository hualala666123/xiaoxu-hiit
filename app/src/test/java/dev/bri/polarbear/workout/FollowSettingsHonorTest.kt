package dev.bri.polarbear.workout

import org.junit.Assert.assertEquals
import org.junit.Test

/** User-configured AI-follow values must be used as set — no hidden 70 / 75 / 80 overrides. */
class FollowSettingsHonorTest {

    private fun zones(hardLow: Int, hardHigh: Int): List<ZoneRange> =
        defaultZoneRanges().map {
            if (it.slot == ZoneSlot.HARD) it.copy(lowPct = hardLow, highPct = hardHigh) else it
        }

    @Test fun thresholdIsUsedAsSetForShortAndLongHardPhases() {
        val z = zones(80, 95)
        val s = AiFollowSettings(thresholdPct = 95)
        assertEquals(95, aiEffectiveThresholdPct(60, s, z))
        assertEquals(95, aiEffectiveThresholdPct(90, s, z))
        assertEquals(95, aiEffectiveThresholdPct(240, s, z))
    }

    @Test fun targetPctIsUsedAsSetForFirstAndShortRounds() {
        val s = AiFollowSettings(targetPct = 95)
        assertEquals(95, aiTargetPctFor(60, s, isFirstHard = true))
        assertEquals(95, aiTargetPctFor(90, s, isFirstHard = true))
        assertEquals(95, aiTargetPctFor(240, s, isFirstHard = true))
        assertEquals(95, aiTargetPctFor(240, s, isFirstHard = false))
        // 4:00 at 95 % -> 3:48; a 1:00 short interval -> 0:57.
        assertEquals(228, aiInitialTarget(240, s, isFirstHard = true))
        assertEquals(57, aiInitialTarget(60, s, isFirstHard = true))
    }

    @Test fun thresholdBoundsFollowTheUsersRedZone() {
        assertEquals(90..98, effectiveThresholdBounds(zones(90, 98)))
        // A hard zone below the old hidden 80 % floor is still respected (recovery clamps it to 70).
        assertEquals(70..75, effectiveThresholdBounds(zones(65, 75)))
        // A threshold set outside the red zone is clamped into it, never to a hidden 80..95.
        assertEquals(98, AiFollowSettings(thresholdPct = 99).effectivePct(zones(90, 98)))
        assertEquals(90, AiFollowSettings(thresholdPct = 70).effectivePct(zones(90, 98)))
        assertEquals(75, AiFollowSettings(thresholdPct = 80).effectivePct(zones(65, 75)))
    }
}
