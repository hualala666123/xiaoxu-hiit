package dev.bri.polarbear.util

/**
 * Heart-rate maths used across the app.
 *
 * Percent bounds are rounded individually to whole bpm, e.g. for max HR 186:
 * 50–60% -> 93–112, 60–70% -> 112–130, 80–95% -> 149–177, 95–100% -> 177–186.
 */
object HrMath {

    /** Tanaka equation: 208 − 0.7 × age. */
    fun tanaka(age: Int): Int = Math.round(208.0 - 0.7 * age).toInt()

    fun bpm(maxHr: Int, pct: Int): Int = Math.round(maxHr * pct / 100.0).toInt()

    fun bpmRange(maxHr: Int, lowPct: Int, highPct: Int): String =
        "${bpm(maxHr, lowPct)}–${bpm(maxHr, highPct)}"

    fun pctRange(lowPct: Int, highPct: Int): String = "$lowPct–$highPct%"
}
