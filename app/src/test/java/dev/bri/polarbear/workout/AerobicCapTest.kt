package dev.bri.polarbear.workout

import org.junit.Assert.assertEquals
import org.junit.Test

class AerobicCapTest {

    @Test fun capExtensionNeededCoversRemainingEffectiveTimeAtTargetPct() {
        // 42:45 effective target at 80 % needs 53:27 of phase time + 30 s slack -> 54:00.
        assertEquals(54 * 60, aerobicCapExtendNeeded(42 * 60 + 45, 80))
        // Exactly zero remaining needs nothing.
        assertEquals(0, aerobicCapExtendNeeded(0, 80))
        // Never below the 60 s minimum.
        assertEquals(60, aerobicCapExtendNeeded(10, 80))
        // Higher target pct needs less phase time for the same effective remainder.
        assertEquals(12 * 60, aerobicCapExtendNeeded(10 * 60, 90))
        assertEquals(18 * 60, aerobicCapExtendNeeded(10 * 60, 60))
    }
}
