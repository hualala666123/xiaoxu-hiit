package dev.bri.polarbear.ecg

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Local analysis of a single-lead ECG recording: R-peak detection on the microvolt waveform,
 * heart-rate statistics, HRV (RMSSD / SDNN), artifact ratio and a coarse signal-quality grade.
 *
 * This is deliberately simple and deterministic (no medical-grade arrhythmia classification).
 * It exists to summarise the waveform for the UI and to feed structured numbers to the AI.
 */
object EcgAnalysis {

    const val QUALITY_GOOD = "GOOD"
    const val QUALITY_FAIR = "FAIR"
    const val QUALITY_POOR = "POOR"

    data class Metrics(
        val sampleCount: Int,
        val durationMs: Long,
        val beatCount: Int,
        val avgHr: Int? = null,
        val minHr: Int? = null,
        val maxHr: Int? = null,
        val lastRrMs: Int? = null,
        val rmssdMs: Double? = null,
        val sdnnMs: Double? = null,
        val noisePct: Double = 100.0,
        val irregularPct: Double = 0.0,
        val quality: String = QUALITY_POOR,
    )

    fun analyze(samples: IntArray, sampleRate: Int): Metrics {
        val n = samples.size
        val durationMs = if (sampleRate > 0) n * 1000L / sampleRate else 0L
        if (sampleRate <= 0 || n < sampleRate * 2) {
            return Metrics(sampleCount = n, durationMs = durationMs, beatCount = 0)
        }
        val rPeaks = detectRPeaks(samples, sampleRate)
        if (rPeaks == null || rPeaks.size < 2) {
            return Metrics(
                sampleCount = n,
                durationMs = durationMs,
                beatCount = rPeaks?.size ?: 0,
                noisePct = 100.0,
                quality = QUALITY_POOR,
            )
        }

        // 4. RR intervals, artifact rejection and HRV.
        val rrAll = ArrayList<Double>(rPeaks.size - 1)
        for (i in 1 until rPeaks.size) {
            rrAll.add((rPeaks[i] - rPeaks[i - 1]) * 1000.0 / sampleRate)
        }
        val medianRr = median(rrAll)
        val valid = rrAll.filter { it in 250.0..2000.0 && abs(it - medianRr) <= medianRr * 0.35 }
        val rejected = rrAll.size - valid.size
        var noisePct = if (rrAll.isEmpty()) 100.0 else rejected * 100.0 / rrAll.size
        if (valid.size < 2) {
            return Metrics(
                sampleCount = n,
                durationMs = durationMs,
                beatCount = rPeaks.size,
                avgHr = valid.lastOrNull()?.let { (60000.0 / it).roundToInt() },
                noisePct = max(noisePct, 50.0),
                quality = QUALITY_POOR,
            )
        }

        val meanRr = valid.average()
        val avgHr = (60000.0 / meanRr).roundToInt()
        val minHr = (60000.0 / valid.max()).roundToInt()
        val maxHr = (60000.0 / valid.min()).roundToInt()

        var diffSqSum = 0.0
        var irregularCount = 0
        var diffCount = 0
        for (i in 1 until valid.size) {
            val d = valid[i] - valid[i - 1]
            diffSqSum += d * d
            diffCount++
            if (abs(d) > meanRr * 0.20) irregularCount++
        }
        val rmssd = if (diffCount > 0) sqrt(diffSqSum / diffCount) else null
        var variance = 0.0
        for (rr in valid) variance += (rr - meanRr) * (rr - meanRr)
        val sdnn = sqrt(variance / valid.size)
        val irregularPct = if (diffCount > 0) irregularCount * 100.0 / diffCount else 0.0

        val quality = when {
            valid.size >= 5 && noisePct <= 5.0 && irregularPct <= 10.0 -> QUALITY_GOOD
            valid.size >= 3 && noisePct <= 15.0 -> QUALITY_FAIR
            else -> QUALITY_POOR
        }
        if (quality == QUALITY_POOR) noisePct = max(noisePct, 20.0)

        return Metrics(
            sampleCount = n,
            durationMs = durationMs,
            beatCount = rPeaks.size,
            avgHr = avgHr,
            minHr = minHr,
            maxHr = maxHr,
            lastRrMs = valid.last().roundToInt(),
            rmssdMs = rmssd,
            sdnnMs = sdnn,
            noisePct = noisePct.coerceIn(0.0, 100.0),
            irregularPct = irregularPct.coerceIn(0.0, 100.0),
            quality = quality,
        )
    }

    /** Beat-to-beat RR intervals (ms, artifact-filtered) used for the raw-data payload to AI. */
    fun rrIntervals(samples: IntArray, sampleRate: Int): IntArray {
        if (sampleRate <= 0 || samples.size < sampleRate * 2) return IntArray(0)
        val rPeaks = detectRPeaks(samples, sampleRate) ?: return IntArray(0)
        if (rPeaks.size < 2) return IntArray(0)
        val rrAll = ArrayList<Double>(rPeaks.size - 1)
        for (i in 1 until rPeaks.size) {
            rrAll.add((rPeaks[i] - rPeaks[i - 1]) * 1000.0 / sampleRate)
        }
        val medianRr = median(rrAll)
        return rrAll
            .filter { it in 250.0..2000.0 && abs(it - medianRr) <= medianRr * 0.35 }
            .map { it.roundToInt() }
            .toIntArray()
    }

    /** Baseline removal + QRS energy + multi-threshold R-peak detection. Null for flatline/no signal. */
    private fun detectRPeaks(samples: IntArray, sampleRate: Int): IntArray? {
        val n = samples.size
        // 1. Remove baseline wander with a 0.3 s moving average.
        val prefix = LongArray(n + 1)
        for (i in 0 until n) prefix[i + 1] = prefix[i] + samples[i]
        val maWin = max(3, sampleRate * 3 / 10)
        val filtered = FloatArray(n)
        var maxAbs = 0f
        for (i in 0 until n) {
            val l = max(0, i - maWin / 2)
            val r = min(n - 1, i + maWin / 2)
            val avg = (prefix[r + 1] - prefix[l]).toFloat() / (r - l + 1)
            val v = samples[i] - avg
            filtered[i] = v
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        // Flatline / disconnected electrodes: no usable signal at all.
        if (maxAbs < 40f) return null

        // 2. Smoothed derivative energy (Pan-Tompkins style QRS emphasis).
        val dWin = max(3, sampleRate * 80 / 1000)
        val ePrefix = DoubleArray(n + 1)
        for (i in 1 until n) {
            val d = (filtered[i] - filtered[i - 1]).toDouble()
            ePrefix[i + 1] = ePrefix[i] + d * d
        }
        val energy = FloatArray(n)
        var maxE = 0f
        for (i in 0 until n) {
            val l = max(0, i - dWin / 2)
            val r = min(n - 1, i + dWin / 2)
            val e = ((ePrefix[r + 1] - ePrefix[l]) / (r - l + 1)).toFloat()
            energy[i] = e
            if (e > maxE) maxE = e
        }
        if (maxE <= 0f) return null

        // 3. Try several relative thresholds and accept the first plausible heart rate.
        val durSec = n.toFloat() / sampleRate
        var chosen: IntArray? = null
        var fallback: IntArray? = null
        for (ratio in floatArrayOf(0.40f, 0.30f, 0.22f, 0.15f, 0.10f)) {
            val peaks = detectPeaks(energy, filtered, sampleRate, maxE * ratio)
            if (peaks.size < 3) continue
            if (fallback == null || peaks.size > fallback!!.size) fallback = peaks
            val hr = peaks.size * 60f / durSec
            if (hr in 42f..190f) {
                chosen = peaks
                break
            }
        }
        return chosen ?: fallback
    }

    private fun detectPeaks(
        energy: FloatArray,
        filtered: FloatArray,
        sampleRate: Int,
        threshold: Float,
    ): IntArray {
        val n = energy.size
        val minDist = max(1, sampleRate * 250 / 1000)
        val candidates = ArrayList<Int>()
        var i = 1
        while (i < n - 1) {
            if (energy[i] > threshold && energy[i] >= energy[i - 1] && energy[i] > energy[i + 1]) {
                candidates.add(i)
                i += minDist
            } else {
                i++
            }
        }
        // Refine each energy peak to the local maximum |signal| within +/-50 ms.
        val win = max(1, sampleRate * 50 / 1000)
        val refined = ArrayList<Int>(candidates.size)
        for (p in candidates) {
            val l = max(0, p - win)
            val r = min(n - 1, p + win)
            var bestIdx = p
            var bestAbs = -1f
            for (j in l..r) {
                val a = abs(filtered[j])
                if (a > bestAbs) {
                    bestAbs = a
                    bestIdx = j
                }
            }
            if (refined.isEmpty() || bestIdx - refined.last() >= minDist / 2) {
                refined.add(bestIdx)
            }
        }
        return refined.toIntArray()
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2.0 else sorted[mid]
    }
}
