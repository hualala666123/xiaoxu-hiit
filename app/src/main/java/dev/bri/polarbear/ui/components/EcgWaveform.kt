package dev.bri.polarbear.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.bri.polarbear.ui.theme.ZoneTeal
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val EcgGridColor = Color(0xFF0E9384)

/**
 * Single-lead ECG waveform view. When [envelope] is true the whole recording is drawn as a
 * min/max envelope per pixel column (used for "整段" overview); otherwise it is a polyline of
 * [samples] across the full width.
 */
@Composable
fun EcgWaveform(
    samples: List<Int>,
    modifier: Modifier = Modifier,
    height: Dp = 132.dp,
    lineColor: Color = ZoneTeal,
    showGrid: Boolean = true,
    envelope: Boolean = false,
    emptyText: String? = null,
    /** When > 0, use this fixed peak scale (µV) instead of auto-scaling to the window. */
    scaleMaxAbs: Int = 0,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFFCFEFD)),
    ) {
        val w = size.width
        val h = size.height
        if (showGrid) {
            val fine = 6.dp.toPx()
            val bold = 24.dp.toPx()
            var x = 0f
            while (x <= w) {
                val isBold = (x % bold) < 0.5f
                drawLine(
                    color = EcgGridColor.copy(alpha = if (isBold) 0.12f else 0.06f),
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 1f,
                )
                x += fine
            }
            var y = 0f
            while (y <= h) {
                val isBold = (y % bold) < 0.5f
                drawLine(
                    color = EcgGridColor.copy(alpha = if (isBold) 0.12f else 0.06f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1f,
                )
                y += fine
            }
        }
        if (samples.isEmpty()) return@Canvas
        var maxAbs = 1
        for (v in samples) {
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        val effectiveMax = if (scaleMaxAbs > 0) scaleMaxAbs else maxAbs
        val scale = (h * 0.36f) / max(effectiveMax.toFloat(), 300f)
        val baseline = h * 0.60f

        if (envelope) {
            val n = samples.size
            val columns = w.roundToInt().coerceAtLeast(1)
            for (col in 0 until columns) {
                val start = (col.toLong() * n / columns).toInt()
                val end = (((col + 1).toLong() * n / columns).toInt()).coerceAtMost(n)
                if (start >= end) continue
                var lo = samples[start]
                var hi = samples[start]
                for (i in start until end) {
                    val v = samples[i]
                    if (v < lo) lo = v
                    if (v > hi) hi = v
                }
                val y1 = baseline - hi * scale
                val y2 = baseline - lo * scale
                drawLine(
                    color = lineColor,
                    start = Offset(col.toFloat(), y1),
                    end = Offset(col.toFloat(), y2 + 0.6f),
                    strokeWidth = 1.1f,
                )
            }
            return@Canvas
        }

        val n = samples.size
        val path = Path()
        for (i in 0 until n) {
            val x = if (n == 1) w / 2f else i * w / (n - 1)
            val y = baseline - samples[i] * scale
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** Compact sparkline for the ECG record list (no grid, auto-scaled). */
@Composable
fun EcgSparkline(
    samples: IntArray,
    modifier: Modifier = Modifier,
    height: Dp = 28.dp,
    lineColor: Color = ZoneTeal,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(7.dp))
            .background(Color(0xFFF7FBF8)),
    ) {
        if (samples.size < 2) return@Canvas
        var maxAbs = 1
        for (v in samples) {
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        val w = size.width
        val h = size.height
        val baseline = h * 0.55f
        val scale = (h * 0.40f) / maxAbs.toFloat()
        val path = Path()
        for (i in samples.indices) {
            val x = i * w / (samples.size - 1)
            val y = baseline - samples[i] * scale
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
