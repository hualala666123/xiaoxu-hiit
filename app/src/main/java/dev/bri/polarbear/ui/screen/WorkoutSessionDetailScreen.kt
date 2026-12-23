package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.data.model.WorkoutSessionWithDetails
import dev.bri.polarbear.ui.components.AiActionButton
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.HrLineChart
import dev.bri.polarbear.ui.components.Pill
import dev.bri.polarbear.ui.components.StatCard
import dev.bri.polarbear.ui.components.XLabel
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneBlue
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneGreen
import dev.bri.polarbear.ui.theme.ZoneRed
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.util.HrMath
import dev.bri.polarbear.util.SessionExporter
import dev.bri.polarbear.util.formatDateTimeFull
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.util.formatMinutesLabel
import dev.bri.polarbear.util.phaseStatusText
import dev.bri.polarbear.util.sessionRoundsLabel
import dev.bri.polarbear.util.sessionRoundsSplit
import dev.bri.polarbear.viewmodel.WorkoutSessionDetailViewModel
import dev.bri.polarbear.workout.HrPoint
import dev.bri.polarbear.workout.PlanSegment
import dev.bri.polarbear.workout.ZoneBand
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.buildBands
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.normalizeZones
import dev.bri.polarbear.workout.zoneStaySeconds
import dev.bri.polarbear.workout.isTimedAiWork

@Composable
fun WorkoutSessionDetailScreen(
    viewModel: WorkoutSessionDetailViewModel,
    sessionId: Long,
    onBack: () -> Unit,
    onAnalyze: (Long) -> Unit,
) {
    LaunchedEffect(sessionId) { viewModel.load(sessionId) }
    val details by viewModel.details.collectAsState()
    var showDeleteDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val d = details
        if (d == null) {
            CircularProgressIndicator(color = BtnDark, modifier = Modifier.align(Alignment.Center))
        } else {
            DetailContent(
                details = d,
                onBack = onBack,
                onDelete = { showDeleteDialog = true },
                onAnalyze = { onAnalyze(d.session.id) },
            )
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = Paper,
            title = { Text(Loc.tr("删除这条记录？"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = { Text(Loc.tr("删除后无法恢复。"), fontSize = 14.sp, color = Ink2) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    viewModel.delete(onBack)
                }) { Text(Loc.tr("删除"), color = ZoneRedDark, fontWeight = FontWeight.Medium) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(Loc.tr("取消"), color = Ink2) }
            },
        )
    }
}

@Composable
private fun DetailContent(
    details: WorkoutSessionWithDetails,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onAnalyze: () -> Unit,
) {
    val session = details.session
    val total = session.durationSeconds
    val maxHrUsed = session.maxHrUsed.takeIf { it > 0 } ?: 180

    val derived = remember(details) {
        val samples = details.hrSamples
            .sortedBy { it.elapsedMs }
            .map { HrPoint((it.elapsedMs / 1000L).toInt(), it.bpm) }

        // Zone snapshot saved with the session (3 slot rows); old records fall back to defaults.
        val snapZones = details.zoneSnapshots
            .sortedBy { it.sortOrder }
            .mapNotNull { snap ->
                val slot = ZoneSlot.fromKey(snap.name)
                if (slot != null && snap.highPct > snap.lowPct) ZoneRange(slot, snap.lowPct, snap.highPct) else null
            }
            .sortedBy { it.slot.ordinal }
        val zones = if (snapZones.size == ZoneSlot.entries.size) normalizeZones(snapZones) else defaultZoneRanges()
        val bands = buildBands(zones, maxHrUsed)

        val records = details.phaseRecords.sortedBy { it.sortOrder }
        val segments = mutableListOf<PlanSegment>()
        var t = 0
        records.forEach { r ->
            val slot = ZoneSlot.fromKey(r.zoneKey) ?: ZoneSlot.fromLegacyName(r.phaseName) ?: ZoneSlot.EASY
            val zr = zones.first { it.slot == slot }
            val dur = r.actualDurationSeconds.coerceAtLeast(0)
            segments += PlanSegment(
                startSec = t,
                endSec = t + dur,
                lowBpm = HrMath.bpm(maxHrUsed, zr.lowPct),
                highBpm = HrMath.bpm(maxHrUsed, zr.highPct),
                color = slot.bandColor,
            )
            t += dur
        }
        val peak = samples.maxByOrNull { it.bpm }
        val stays = zoneStaySeconds(samples, bands)
        DetailDerived(samples, segments, peak, stays, zones, bands)
    }

    val subtitle = buildString {
        append(formatDateTimeFull(session.startedAt))
        if (session.templateSummary.isNotBlank()) append(" · ").append(session.templateSummary)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Text(
            text = Loc.tr("‹ 返回"),
            fontSize = 14.sp,
            color = Ink2,
            modifier = Modifier
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 4.dp, vertical = 6.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(Loc.tr("训练记录"), fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
            Text(
                text = Loc.tr("删除"),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = ZoneRedDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = Loc.tr(session.templateName),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
                modifier = Modifier.weight(1f),
            )
            when (session.mode) {
                "SMART" -> Pill(Loc.tr("智能心率模式"), ZoneBlueDark, ZoneBlueBg)
                "AI" -> Pill(Loc.tr("AI 跟练"), ZoneBlueDark, ZoneBlueBg)
            }
        }
        Text(
            text = subtitle,
            fontSize = 12.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(12.dp))

        StatsGrid(session)
        Spacer(Modifier.height(8.dp))

        // Full-session curve
        AppCard(background = Paper, border = true, padding = 10.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(12.dp).height(2.dp).background(Ink))
                Spacer(Modifier.width(4.dp))
                Text(Loc.tr("实时心率"), fontSize = 11.sp, color = Ink2)
                Spacer(Modifier.width(10.dp))
                Row(Modifier.width(15.dp).height(9.dp).clip(RoundedCornerShape(2.dp))) {
                    listOf(ZoneGreen, ZoneRed, ZoneBlue).forEach { c ->
                        Box(Modifier.weight(1f).fillMaxHeight().background(c))
                    }
                }
                Spacer(Modifier.width(4.dp))
                Text(Loc.tr("计划区间"), fontSize = 11.sp, color = Ink2)
                Spacer(Modifier.weight(1f))
                Text(Loc.tr("整场 {0}", formatMinutesLabel(total)), fontSize = 11.sp, color = Ink2, maxLines = 1)
            }
            Spacer(Modifier.height(2.dp))

            if (derived.samples.isEmpty() || total <= 0) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(Loc.tr("这次训练没有记录到心率数据"), fontSize = 13.sp, color = Ink2)
                }
            } else {
                val totalF = total.toFloat()
                val labels = listOf(
                    XLabel(0f, "0", 0),
                    XLabel(totalF * 0.25f, minuteLabel(total * 0.25f), 1),
                    XLabel(totalF * 0.5f, minuteLabel(total * 0.5f), 1),
                    XLabel(totalF * 0.75f, minuteLabel(total * 0.75f), 1),
                    XLabel(totalF, minuteLabel(total.toFloat()), 2),
                )
                HrLineChart(
                    samples = derived.samples,
                    segments = derived.segments,
                    windowStartSec = 0f,
                    windowEndSec = totalF,
                    nowSec = totalF,
                    maxHr = maxHrUsed,
                    yFloorPct = derived.zones.first { it.slot == ZoneSlot.EASY }.lowPct,
                    xLabels = labels,
                    showNowLine = false,
                    peak = derived.peak,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Zone stay times
        AppCard(padding = 12.dp) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(Loc.tr("各区间停留时间"), fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
                Text(Loc.tr("合计 {0}", formatMinSec(total)), fontSize = 12.sp, color = Ink2)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(CardBg2),
            ) {
                derived.bands.forEachIndexed { i, band ->
                    val sec = derived.stays.getOrElse(i) { 0 }
                    if (sec > 0) {
                        Box(
                            modifier = Modifier
                                .weight(sec.toFloat())
                                .fillMaxHeight()
                                .background(band.color),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            for (rowStart in 0 until derived.bands.size step 2) {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    for (col in 0..1) {
                        val idx = rowStart + col
                        if (idx < derived.bands.size) {
                            val band = derived.bands[idx]
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(9.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(band.color),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = band.label,
                                    fontSize = 13.sp,
                                    color = Ink,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = formatMinSec(derived.stays.getOrElse(idx) { 0 }),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Ink,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        RoundHeartRateReview(details, showComparison = true)

        if (details.phaseRecords.isNotEmpty()) {
            PhaseRecordsCard(details.phaseRecords.sortedBy { it.sortOrder }, session.mode == "AI")
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(12.dp))
        AiActionButton(Loc.tr("✦ AI 分析这次训练"), onAnalyze)
        Text(
            text = Loc.tr("发送前会弹出确认，可查看将发送的摘要"),
            fontSize = 11.sp,
            color = Ink2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        Spacer(Modifier.height(10.dp))
        val context = LocalContext.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = Loc.tr("导出 TCX"),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = ZoneBlueDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { SessionExporter.shareTcx(context, details) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Text(
                text = Loc.tr("导出 CSV"),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = ZoneBlueDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { SessionExporter.shareCsv(context, details) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

private data class DetailDerived(
    val samples: List<HrPoint>,
    val segments: List<PlanSegment>,
    val peak: HrPoint?,
    val stays: List<Int>,
    val zones: List<ZoneRange>,
    val bands: List<ZoneBand>,
)

private fun minuteLabel(seconds: Float): String = Math.round(seconds / 60f).toString()

@Composable
private fun PhaseRecordsCard(records: List<dev.bri.polarbear.data.model.SessionPhaseRecord>, isAi: Boolean) {
    AppCard(padding = 12.dp) {
        Text(Loc.tr("各阶段记录"), fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(bottom = 6.dp))
        records.forEachIndexed { idx, r ->
            if (idx > 0) Spacer(Modifier.height(8.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val round = r.blockRepIndex?.let { Loc.tr("第 {0} 轮", it) }
                    Text(
                        text = listOfNotNull(r.phaseName, round).joinToString(" · "),
                        fontSize = 13.sp,
                        color = Ink,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = phaseStatusText(r.completionStatus, timed = isAi &&
                            (r.isTimedAiWork() || (r.zoneKey == ZoneSlot.AEROBIC.key && r.targetEffectiveSeconds == 0) || r.zoneKey == ZoneSlot.EASY.key)),
                        fontSize = 11.sp,
                        color = if (r.completionStatus == "COMPLETED") ZoneGreen else Ink2,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatMinSec(r.actualDurationSeconds),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink,
                        maxLines = 1,
                    )
                }
                val details = buildList {
                    if (isAi && r.isTimedAiWork()) {
                        add(Loc.tr("短间歇计时 · 计划 {0}", formatMinSec(r.plannedDurationSeconds)))
                    } else if (isAi && r.zoneKey == ZoneSlot.AEROBIC.key && r.targetEffectiveSeconds == 0) {
                        add(Loc.tr("固定时长 {0} · 已在区 {1}", formatMinSec(r.plannedDurationSeconds), formatMinSec(r.effectiveSeconds)))
                    } else if (r.targetEffectiveSeconds > 0 && r.zoneKey != ZoneSlot.EASY.key) {
                        add(if (r.zoneKey == ZoneSlot.RECOVERY.key) Loc.tr("恢复上限 {0}", formatMinSec(r.targetEffectiveSeconds))
                            else Loc.tr("有效 {0} / 目标 {1}", formatMinSec(r.effectiveSeconds), formatMinSec(r.targetEffectiveSeconds)))
                    }
                    if (r.zoneLowPct > 0 && r.zoneHighPct > r.zoneLowPct) {
                        add(Loc.tr("生效区间 {0}%–{1}%", r.zoneLowPct, r.zoneHighPct))
                    }
                    if (r.aiAdjustSeconds != 0) {
                        add(if (r.aiAdjustSeconds > 0) Loc.tr("AI +{0} 秒", r.aiAdjustSeconds) else Loc.tr("AI {0} 秒", r.aiAdjustSeconds))
                    }
                    r.peakBpm?.let { add(Loc.tr("峰值 {0} bpm", it)) }
                }
                if (details.isNotEmpty()) {
                    Text(
                        text = details.joinToString(" · "),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = Ink2,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsGrid(session: WorkoutSession) {
    val (roundsValue, roundsUnit) = sessionRoundsSplit(session)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard(
                label = Loc.tr("总时长"),
                value = formatMinSec(session.durationSeconds),
                modifier = Modifier.weight(1f),
            )
            StatCard(
                label = sessionRoundsLabel(session),
                value = roundsValue,
                unit = roundsUnit,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard(
                label = Loc.tr("平均心率"),
                value = session.avgHr?.toString() ?: "--",
                unit = "bpm",
                modifier = Modifier.weight(1f),
            )
            StatCard(
                label = Loc.tr("最高心率"),
                value = session.maxHr?.toString() ?: "--",
                unit = "bpm",
                modifier = Modifier.weight(1f),
            )
        }
    }
}
