package dev.bri.polarbear.ecg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

class EcgAnalysisTest {

    private fun syntheticEcg(
        seconds: Int,
        bpm: Double,
        sampleRate: Int = 130,
        noiseAmp: Double = 12.0,
    ): IntArray {
        val n = seconds * sampleRate
        val rr = 60.0 / bpm
        val out = IntArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / sampleRate
            val phase = (t % rr) / rr // 0..1 within one beat
            val center = 0.22
            val qrs = 1100.0 * exp(-((phase - center) * (phase - center)) / (2 * 0.012 * 0.012))
            val q = -160.0 * exp(-((phase - (center - 0.03)) * (phase - (center - 0.03))) / (2 * 0.008 * 0.008))
            val twave = 140.0 * exp(-((phase - 0.52) * (phase - 0.52)) / (2 * 0.05 * 0.05))
            val pwave = -60.0 * exp(-((phase - 0.08) * (phase - 0.08)) / (2 * 0.025 * 0.025))
            val baseline = 180.0 * sin(2 * PI * 0.22 * t)
            val noise = noiseAmp * (sin(t * 37.0) + sin(t * 71.0)) / 2.0
            out[i] = (qrs + q + twave + pwave + baseline + noise).roundToInt()
        }
        return out
    }

    @Test
    fun detectsCleanSyntheticRhythmAtSeventyTwoBpm() {
        val samples = syntheticEcg(seconds = 30, bpm = 72.0)
        val m = EcgAnalysis.analyze(samples, 130)
        assertNotNull(m.avgHr)
        assertTrue("avgHr=${m.avgHr}", m.avgHr!! in 70..74)
        assertEquals(30_000L, m.durationMs)
        assertTrue("beats=${m.beatCount}", m.beatCount in 33..38)
        assertTrue("noise=${m.noisePct}", m.noisePct <= 10.0)
        assertTrue("quality=${m.quality}", m.quality == EcgAnalysis.QUALITY_GOOD || m.quality == EcgAnalysis.QUALITY_FAIR)
        assertNotNull(m.rmssdMs)
        assertNotNull(m.sdnnMs)
    }

    @Test
    fun flatlineIsPoorQuality() {
        val samples = IntArray(130 * 10)
        val m = EcgAnalysis.analyze(samples, 130)
        assertEquals(EcgAnalysis.QUALITY_POOR, m.quality)
        assertEquals(0, m.beatCount)
        assertEquals(100.0, m.noisePct, 0.001)
    }

    @Test
    fun tooShortRecordingIsPoorQuality() {
        val samples = syntheticEcg(seconds = 1, bpm = 70.0)
        val m = EcgAnalysis.analyze(samples, 130)
        assertEquals(EcgAnalysis.QUALITY_POOR, m.quality)
        assertEquals(null, m.avgHr)
    }
}
