package dev.bri.polarbear.ui.components

import dev.bri.polarbear.util.Loc

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.ui.theme.ChartLabel
import dev.bri.polarbear.ui.theme.GridLine
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.util.HrMath
import dev.bri.polarbear.viewmodel.ZoneStatus
import dev.bri.polarbear.workout.HrPoint
import dev.bri.polarbear.workout.PlanSegment
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.buildAerobicBands
import dev.bri.polarbear.workout.buildBands
import dev.bri.polarbear.workout.normalizeZones
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** X axis label for [HrLineChart]; align: 0 = left, 1 = center, 2 = right. */
data class XLabel(val sec: Float, val text: String, val align: Int)

/**
 * Semi-circular gauge from the green zone's lower bound up to 100% HRmax with the coloured bands
 * derived from the user's three zones (green / blue / red + grey gaps + dark-red top), a dot at
 * the current heart rate and the big bpm number + zone status underneath.
 */
@Composable
fun HrGauge(
    bpm: Int?,
    maxHr: Int,
    zones: List<ZoneRange>,
    status: ZoneStatus,
    modifier: Modifier = Modifier,
    statusTextOverride: String? = null,
    statusColorOverride: Color? = null,
    /** Aerobic phase: draw easy → aerobic (teal) → above-ceiling instead of the HIIT bands. */
    aerobic: Boolean = false,
) {
    val safeMax = maxHr.coerceAtLeast(60)
    val normalized = normalizeZones(zones)
    val lowPct = normalized.first { it.slot == ZoneSlot.EASY }.lowPct
    val spanPct = (100 - lowPct).coerceAtLeast(1)
    val bands = if (aerobic) buildAerobicBands(normalized, safeMax) else buildBands(normalized, safeMax)

    val statusText = statusTextOverride ?: when (status) {
        ZoneStatus.IN_ZONE -> Loc.tr("在目标区间内")
        ZoneStatus.TOO_HIGH -> Loc.tr("▲ 偏高")
        ZoneStatus.TOO_LOW -> Loc.tr("▼ 偏低")
        ZoneStatus.UNKNOWN -> if (bpm == null) Loc.tr("等待心率数据") else ""
    }
    val statusColor = statusColorOverride ?: when (status) {
        ZoneStatus.IN_ZONE -> ZoneGreenDark
        ZoneStatus.TOO_HIGH -> ZoneRedDark
        ZoneStatus.TOO_LOW -> ZoneAmberText
        ZoneStatus.UNKNOWN -> Ink3
    }

    Box(modifier = modifier.fillMaxWidth().aspectRatio(200f / 106f)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h * 0.79f
            val r = w * 0.355f
            val stroke = w * 0.038f
            bands.forEach { band ->
                val p0 = (band.lowPct - lowPct) / spanPct.toFloat()
                val p1 = (band.highPct - lowPct) / spanPct.toFloat()
                drawArc(
                    color = band.color,
                    startAngle = 180f + 180f * p0,
                    sweepAngle = 180f * (p1 - p0),
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(2 * r, 2 * r),
                    style = Stroke(width = stroke),
                )
            }
            if (bpm != null) {
                val v0 = HrMath.bpm(safeMax, lowPct).toFloat()
                val p = ((bpm - v0) / (safeMax - v0)).coerceIn(0f, 1f)
                val rad = (180.0 + 180.0 * p) * PI / 180.0
                val px = cx + r * cos(rad).toFloat()
                val py = cy + r * sin(rad).toFloat()
                drawCircle(Color.White, radius = stroke * 0.72f, center = Offset(px, py))
                drawCircle(Color(0xFF2C2C2A), radius = stroke * 0.54f, center = Offset(px, py))
            }
            drawIntoCanvas { canvas ->
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 11.sp.toPx()
                    color = ChartLabel.toArgb()
                    textAlign = Paint.Align.CENTER
                }
                val baseline = h * 0.975f
                canvas.nativeCanvas.drawText("$lowPct%", cx - r - w * 0.085f, baseline, paint)
                canvas.nativeCanvas.drawText("100%", cx + r + w * 0.085f, baseline, paint)
            }
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = bpm?.toString() ?: "--",
                    fontSize = 44.sp,
                    lineHeight = 46.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                )
                Spacer(Modifier.width(4.dp))
                Text("bpm", fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text(statusText, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = statusColor)
        }
    }
}

/**
 * Heart-rate curve with the planned zone bands behind it.
 *
 * @param samples    live (or stored) heart-rate points, x = elapsed seconds
 * @param segments   planned timeline with bpm bounds + colour per phase
 * @param nowSec     current time on the same axis as [samples] (dot is drawn at the last visible sample)
 * @param yFloorPct  lower percentage used to compute the y-axis floor (green zone's low bound)
 * @param peak       when set, marks the highest point with "最高 xxx" (detail screen)
 */
@Composable
fun HrLineChart(
    samples: List<HrPoint>,
    segments: List<PlanSegment>,
    windowStartSec: Float,
    windowEndSec: Float,
    nowSec: Float,
    maxHr: Int,
    yFloorPct: Int = 50,
    xLabels: List<XLabel>,
    showNowLine: Boolean,
    peak: HrPoint? = null,
    modifier: Modifier = Modifier,
    overlays: List<Pair<List<HrPoint>, Color>> = emptyList(),
) {
    Canvas(modifier = modifier.fillMaxWidth().aspectRatio(220f / 124f)) {
        val w = size.width
        val h = size.height
        val left = 27.dp.toPx()
        val right = 4.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = 20.dp.toPx()
        val chartW = (w - left - right).coerceAtLeast(1f)
        val chartH = (h - top - bottom).coerceAtLeast(1f)
        val safeMax = maxHr.coerceAtLeast(60)
        val span = (windowEndSec - windowStartSec).coerceAtLeast(1f)

        val vLow = HrMath.bpm(safeMax, yFloorPct.coerceIn(1, 99)).toFloat()
        val yMin = (((vLow - 25f) / 10f).toInt().coerceAtLeast(4)) * 10f
        val yMax = ceil((safeMax + 10f) / 10f) * 10f

        fun X(sec: Float): Float = left + ((sec - windowStartSec) / span) * chartW
        fun Y(value: Float): Float =
            top + (1f - (value.coerceIn(yMin, yMax) - yMin) / (yMax - yMin)) * chartH

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 10.sp.toPx()
            color = ChartLabel.toArgb()
        }

        // Horizontal grid + y axis labels
        val rawStep = (yMax - yMin) / 4f
        val step = listOf(10f, 15f, 20f, 25f, 30f, 40f, 50f).firstOrNull { it >= rawStep } ?: 50f
        var gv = ceil(yMin / step) * step
        while (gv <= yMax + 0.01f) {
            val gy = Y(gv)
            drawLine(GridLine, Offset(left, gy), Offset(w - right, gy), strokeWidth = 0.6.dp.toPx())
            drawIntoCanvas { canvas ->
                labelPaint.textAlign = Paint.Align.RIGHT
                canvas.nativeCanvas.drawText(
                    gv.toInt().toString(),
                    left - 5.dp.toPx(),
                    gy + 3.5.dp.toPx(),
                    labelPaint,
                )
            }
            gv += step
        }

        // Planned zone bands (finished phases solid-ish, upcoming phases lighter)
        segments.forEach { seg ->
            val a = maxOf(seg.startSec.toFloat(), windowStartSec)
            val b = minOf(seg.endSec.toFloat(), windowEndSec)
            if (b > a) {
                val x1 = X(a)
                val x2 = X(b)
                val alpha = if (seg.endSec <= nowSec + 0.5f) 0.26f else 0.13f
                drawRect(
                    color = seg.color.copy(alpha = alpha),
                    topLeft = Offset(x1, Y(seg.highBpm.toFloat())),
                    size = Size(
                        (x2 - x1).coerceAtLeast(1.dp.toPx()),
                        (Y(seg.lowBpm.toFloat()) - Y(seg.highBpm.toFloat())).coerceAtLeast(1f),
                    ),
                )
            }
        }

        // "Now" vertical dashed line
        if (showNowLine && nowSec in windowStartSec..windowEndSec) {
            val nx = X(nowSec)
            drawLine(
                color = ChartLabel,
                start = Offset(nx, top),
                end = Offset(nx, top + chartH),
                strokeWidth = 0.8.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
            )
        }

        // Heart-rate line
        val lineEnd = minOf(nowSec, windowEndSec)
        val visible = samples.filter { it.elapsedSec >= windowStartSec - 1f && it.elapsedSec <= lineEnd }
        if (visible.isNotEmpty()) {
            val path = Path()
            visible.forEachIndexed { i, p ->
                val x = X(p.elapsedSec.toFloat())
                val y = Y(p.bpm.toFloat())
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = Color(0xFF2C2C2A),
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            if (peak == null) {
                val last = visible.last()
                val lx = X(last.elapsedSec.toFloat())
                val ly = Y(last.bpm.toFloat())
                drawCircle(Color.White, radius = 4.dp.toPx(), center = Offset(lx, ly))
                drawCircle(Color(0xFF2C2C2A), radius = 2.8.dp.toPx(), center = Offset(lx, ly))
            }
        }

        // Comparison curves use the same axes. Leave gaps instead of interpolating missing samples.
        overlays.forEach { (points, color) ->
            val path = Path()
            var previous: Int? = null
            for (point in points) {
                if (point.elapsedSec.toFloat() !in windowStartSec..windowEndSec) continue
                val x = X(point.elapsedSec.toFloat())
                val y = Y(point.bpm.toFloat())
                if (previous?.let { point.elapsedSec - it <= 3 } == true) path.lineTo(x, y) else {
                    path.moveTo(x, y)
                    drawCircle(color, radius = 1.1.dp.toPx(), center = Offset(x, y))
                }
                previous = point.elapsedSec
            }
            drawPath(path, color, style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round))
        }

        // Peak marker (detail chart)
        if (peak != null) {
            val px = X(peak.elapsedSec.toFloat())
            val py = Y(peak.bpm.toFloat())
            drawCircle(Color.White, radius = 4.4.dp.toPx(), center = Offset(px, py))
            drawCircle(ZoneRedDark, radius = 2.8.dp.toPx(), center = Offset(px, py))
            val peakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 10.5.sp.toPx()
                color = ZoneRedDark.toArgb()
                isFakeBoldText = true
            }
            val label = Loc.tr("最高 {0}", peak.bpm)
            val tw = peakPaint.measureText(label)
            val gap = 6.dp.toPx()
            val tx: Float
            if (px - gap - tw >= left) {
                peakPaint.textAlign = Paint.Align.RIGHT
                tx = px - gap
            } else {
                peakPaint.textAlign = Paint.Align.LEFT
                tx = px + gap
            }
            val ty = (py - gap).coerceAtLeast(top + peakPaint.textSize)
            drawIntoCanvas { canvas -> canvas.nativeCanvas.drawText(label, tx, ty, peakPaint) }
        }

        // X axis labels
        drawIntoCanvas { canvas ->
            val baseline = h - 4.dp.toPx()
            xLabels.forEach { l ->
                labelPaint.textAlign = when (l.align) {
                    0 -> Paint.Align.LEFT
                    2 -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
                val lx = X(l.sec).coerceIn(left - 6.dp.toPx(), w - right)
                canvas.nativeCanvas.drawText(l.text, lx, baseline, labelPaint)
            }
        }
    }
}
