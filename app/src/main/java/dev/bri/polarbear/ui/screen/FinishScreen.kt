package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.data.model.SessionPhaseRecord
import dev.bri.polarbear.data.model.WorkoutSessionWithDetails
import dev.bri.polarbear.ui.components.AiActionButton
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.GhostButton
import dev.bri.polarbear.ui.components.Pill
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.components.StatCard
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneGreen
import dev.bri.polarbear.ui.theme.ZoneGreenBg
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.ui.theme.ZoneRed
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.util.isSessionComplete
import dev.bri.polarbear.util.phaseStatusText
import dev.bri.polarbear.util.sessionRoundsLabel
import dev.bri.polarbear.util.sessionRoundsSplit
import dev.bri.polarbear.viewmodel.FinishViewModel
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.isFinishedPhaseStatus
import dev.bri.polarbear.workout.aiInitialTarget
import dev.bri.polarbear.workout.smartTargetSeconds
import dev.bri.polarbear.workout.isTimedAiWork

@Composable
fun FinishScreen(
    viewModel: FinishViewModel,
    sessionId: Long,
    onViewRecord: (Long) -> Unit,
    onAnalyze: (Long) -> Unit,
    onHome: () -> Unit,
) {
    LaunchedEffect(sessionId) { viewModel.load(sessionId) }
    val details by viewModel.details.collectAsState()
    BackHandler(onBack = onHome)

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
            FinishContent(
                details = d,
                onViewRecord = { onViewRecord(d.session.id) },
                onAnalyze = { onAnalyze(d.session.id) },
                onHome = onHome,
            )
        }
    }
}

@Composable
private fun FinishContent(
    details: WorkoutSessionWithDetails,
    onViewRecord: () -> Unit,
    onAnalyze: () -> Unit,
    onHome: () -> Unit,
) {
    val session = details.session
    val records = details.phaseRecords.sortedBy { it.sortOrder }
    val isSmart = session.mode == "SMART"
    val isAi = session.mode == "AI"
    val isAdaptive = isSmart || isAi
    val isMaxHrTest = session.templateName.contains("最大心率测试")
    val app = LocalContext.current.applicationContext as PolarBearApp
    var maxHrApplied by remember(session.maxHr, session.id) {
        mutableStateOf(session.maxHr != null && app.userSettings.maxHr == session.maxHr)
    }
    val title = if (isSessionComplete(session)) Loc.tr("训练完成") else Loc.tr("训练提前结束")
    val subtitle = buildString {
        append(Loc.tr(session.templateName))
        if (session.templateSummary.isNotBlank()) append(" · ").append(session.templateSummary)
    }
    val planned = session.highPlannedSeconds.coerceAtLeast(1)
    val ratio = (session.highInZoneSeconds.toFloat() / planned).coerceIn(0f, 1f)
    val pct = Math.round(ratio * 100f)
    val (roundsValue, roundsUnit) = sessionRoundsSplit(session)
    val hardRecords = if (isAdaptive) {
        records.filter {
            ZoneSlot.fromKey(it.zoneKey) == ZoneSlot.HARD && isFinishedPhaseStatus(it.completionStatus)
        }
    } else {
        emptyList()
    }
    val aerobicRecords = if (isAdaptive) {
        records.filter {
            ZoneSlot.fromKey(it.zoneKey) == ZoneSlot.AEROBIC && isFinishedPhaseStatus(it.completionStatus)
        }
    } else {
        emptyList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(14.dp))

        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(56.dp).clip(CircleShape).background(ZoneGreenBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = ZoneGreenDark, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Ink)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, color = Ink2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isSmart) {
                    Pill(Loc.tr("智能心率模式"), ZoneBlueDark, ZoneBlueBg)
                }
                if (isAi) {
                    Pill(Loc.tr("AI 跟练"), ZoneBlueDark, ZoneBlueBg)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(ZoneGreenBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(ZoneGreenDark))
                    Spacer(Modifier.width(5.dp))
                    Text(Loc.tr("训练记录已保存到本机"), fontSize = 12.sp, color = ZoneGreenDark)
                }
            }
        }

        Spacer(Modifier.height(18.dp))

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
        Spacer(Modifier.height(8.dp))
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

        if (isMaxHrTest) {
            Spacer(Modifier.height(8.dp))
            MaxHrTestResultCard(
                maxHr = session.maxHr,
                applied = maxHrApplied,
                onApply = { bpm ->
                    app.userSettings.save(app.userSettings.age, bpm)
                    maxHrApplied = true
                },
            )
        } else if (session.highPlannedSeconds > 0) {
            Spacer(Modifier.height(8.dp))
            AppCard(padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (isAdaptive) Loc.tr("高强度有效达标") else Loc.tr("高强度区间达标"),
                        fontSize = 12.sp,
                        color = Ink2,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${formatMinSec(session.highInZoneSeconds)} / ${formatMinSec(session.highPlannedSeconds)} · $pct%",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(CardBg2),
                ) {
                    if (ratio > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ratio)
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(ZoneRed),
                        )
                    }
                }
                if (isAdaptive) {
                    SmartFinishNotes(
                        session = details.session,
                        hardRecords = if (isAi) hardRecords.filterNot { it.isTimedAiWork() } else hardRecords,
                        allRecords = records,
                    )
                }
            }
        }

        RoundHeartRateReview(details)

        if (isAdaptive && aerobicRecords.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            AppCard(padding = 12.dp) {
                Text(
                    text = Loc.tr("稳态有氧 · 训练结果"),
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                aerobicRecords.forEachIndexed { idx, r ->
                    if (idx > 0) Spacer(Modifier.height(6.dp))
                    val fixed = isAi && r.targetEffectiveSeconds == 0
                    val target = r.targetEffectiveSeconds.takeIf { it > 0 } ?: r.plannedDurationSeconds
                    val pctA = if (target > 0) Math.round(r.effectiveSeconds * 100f / target) else 0
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = listOfNotNull(r.phaseName, r.blockRepIndex?.let { Loc.tr("第 {0} 轮", it) }).joinToString(" · "),
                            fontSize = 12.sp,
                            color = Ink,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (fixed) Loc.tr("已在区 {0}", formatMinSec(r.effectiveSeconds))
                                else Loc.tr("有效 {0} / {1} · {2}%", formatMinSec(r.effectiveSeconds), formatMinSec(target), pctA),
                            fontSize = 12.sp,
                            color = Ink2,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = if (fixed) Loc.tr("固定时长 {0} / {1} · {2}", formatMinSec(r.actualDurationSeconds), formatMinSec(target), phaseStatusText(r.completionStatus, timed = true))
                            else Loc.tr("实际用时 {0} · {1}", formatMinSec(r.actualDurationSeconds), phaseStatusText(r.completionStatus)),
                        fontSize = 11.sp,
                        color = Ink2,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
        }

        if (isAi && hardRecords.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            AiFinishTrajectoryCards(
                session = details.session,
                hardRecords = hardRecords,
                allRecords = records,
            )
        }

        if (isSmart && hardRecords.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            AppCard(padding = 12.dp) {
                Text(
                    text = Loc.tr("每轮实际用时（含等待补时）"),
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                val chips = hardRecords.mapIndexed { idx, r ->
                    Loc.tr("{0}轮 {1}", r.blockRepIndex ?: (idx + 1), formatMinSec(r.actualDurationSeconds))
                }
                chips.chunked(3).forEachIndexed { rowIdx, row ->
                    if (rowIdx > 0) Spacer(Modifier.height(5.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        row.forEach { text ->
                            Text(
                                text = text,
                                fontSize = 11.sp,
                                color = Ink,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(CardBg2)
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                Text(
                    text = Loc.tr("含等待心率进入有效区间的补时；第 1 轮通常最慢（心率起得慢）。"),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        PrimaryButton(Loc.tr("查看这次记录"), onViewRecord)
        Spacer(Modifier.height(8.dp))
        AiActionButton(Loc.tr("✦ AI 分析这次训练"), onAnalyze)
        Spacer(Modifier.height(4.dp))
        Text(
            text = Loc.tr("会发送：模板、轮数、心率、区间时长、每轮用时（发送前可确认）"),
            fontSize = 11.sp,
            color = Ink2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        )
        GhostButton(Loc.tr("返回主页"), onHome)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MaxHrTestResultCard(maxHr: Int?, applied: Boolean, onApply: (Int) -> Unit) {
    AppCard(padding = 12.dp) {
        Text(Loc.tr("最大心率测试结果"), fontSize = 12.sp, color = Ink2)
        Row(
            modifier = Modifier.padding(top = 3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = maxHr?.toString() ?: "--",
                fontSize = 30.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
                maxLines = 1,
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = Loc.tr("bpm · 本次最高心率"),
                fontSize = 12.sp,
                color = Ink2,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Spacer(Modifier.height(5.dp))
        if (maxHr == null) {
            Text(
                text = Loc.tr("这次没有收到心率数据，请检查心率设备连接后重测。"),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Ink2,
            )
        } else {
            Text(
                text = Loc.tr("把本次最高心率设为新的最大心率；单次受状态影响，建议用 2–3 次测试里较稳定的最高值。测完慢走 2 分钟再开始正式训练。"),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Ink2,
            )
            Spacer(Modifier.height(8.dp))
            if (applied) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(ZoneGreenBg)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(Loc.tr("已设为当前最大心率 {0} bpm", maxHr), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = ZoneGreenDark)
                }
            } else {
                GhostButton(text = Loc.tr("设为最大心率（{0} bpm）", maxHr), onClick = { onApply(maxHr) })
            }
        }
    }
}

@Composable
private fun SmartFinishNotes(
    session: dev.bri.polarbear.data.model.WorkoutSession,
    hardRecords: List<SessionPhaseRecord>,
    allRecords: List<SessionPhaseRecord>,
) {
    val targetPct = session.smartTargetPct.coerceIn(1, 100)
    val isAi = session.mode == "AI"
    if (hardRecords.isNotEmpty()) {
        if (isAi) {
            val met = hardRecords.count { r ->
                val target = if (r.targetEffectiveSeconds > 0) r.targetEffectiveSeconds else 0
                target > 0 && r.effectiveSeconds >= target
            }
            Text(
                text = Loc.tr("高强度有效 {0} / {1} 轮达到本轮最终目标；每轮目标、AI 调整与实际用时见下方轨迹。", met, hardRecords.size),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Ink2,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            val met = hardRecords.count {
                it.effectiveSeconds >= smartTargetSeconds(it.plannedDurationSeconds, targetPct)
            }
            val sample = hardRecords.firstOrNull()?.let {
                "${formatMinSec(it.plannedDurationSeconds)} → " +
                    formatMinSec(smartTargetSeconds(it.plannedDurationSeconds, targetPct))
            }
            Text(
                text = Loc.tr("达标线 = 模板时长的 {0}%{1}；{2} / {3} 轮达标。", targetPct, sample?.let { "（$it）" } ?: "", met, hardRecords.size),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Ink2,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        val highActual = hardRecords.sumOf { it.actualDurationSeconds }
        if (highActual > 0) {
            val waiting = (highActual - session.highInZoneSeconds).coerceAtLeast(0)
            Text(
                text = Loc.tr("高强度段实际用时 {0}，其中 {1} 是等待心率进入有效区间的补时。", formatMinSec(highActual), formatMinSec(waiting)),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Ink2,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    } else {
        Text(
            text = Loc.tr("尚未进入高强度阶段。"),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 8.dp),
        )
    }

    val recRecords = allRecords.filter {
        ZoneSlot.fromKey(it.zoneKey) == ZoneSlot.RECOVERY && isFinishedPhaseStatus(it.completionStatus)
    }
    if (recRecords.isNotEmpty()) {
        val early = recRecords.filter { r ->
            val cap = if (r.targetEffectiveSeconds > 0) r.targetEffectiveSeconds else r.plannedDurationSeconds
            r.actualDurationSeconds < cap
        }
        val timeout = recRecords.size - early.size
        val avgText = if (early.isNotEmpty()) {
            val avg = early.sumOf { it.actualDurationSeconds } / early.size
            Loc.tr("（平均 {0}）", formatMinSec(avg))
        } else {
            ""
        }
        Text(
            text = Loc.tr("恢复：{0} / {1} 次提前结束{2}，{3} 次到上限自动开始。", early.size, recRecords.size, avgText, timeout),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** AI follow: per-round target / AI adjustment / actual time / peak, plus recovery cap adjustments. */
@Composable
private fun AiFinishTrajectoryCards(
    session: dev.bri.polarbear.data.model.WorkoutSession,
    hardRecords: List<SessionPhaseRecord>,
    allRecords: List<SessionPhaseRecord>,
) {
    val targetPct = session.smartTargetPct.coerceIn(1, 100)
    val adjustedHard = hardRecords.count { it.aiAdjustSeconds != 0 }
    val recRecords = allRecords.filter {
        ZoneSlot.fromKey(it.zoneKey) == ZoneSlot.RECOVERY && isFinishedPhaseStatus(it.completionStatus)
    }
    val adjustedRec = recRecords.count { it.aiAdjustSeconds != 0 }

    AppCard(padding = 12.dp) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(Loc.tr("高强度 · 每轮 AI 现场调整"), fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
            Pill(Loc.tr("共 {0} 次", adjustedHard), ZoneBlueDark, ZoneBlueBg)
        }
        Spacer(Modifier.height(5.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(Loc.tr("轮次"), fontSize = 10.sp, color = Ink3, modifier = Modifier.width(42.dp))
            Text(Loc.tr("原目标"), fontSize = 10.sp, color = Ink3, modifier = Modifier.width(44.dp))
            Text(Loc.tr("AI 调整"), fontSize = 10.sp, color = Ink3, modifier = Modifier.width(58.dp))
            Text(Loc.tr("实际"), fontSize = 10.sp, color = Ink3, modifier = Modifier.width(44.dp))
            Spacer(Modifier.weight(1f))
            Text(
                text = Loc.tr("峰值"),
                fontSize = 10.sp,
                color = Ink3,
                modifier = Modifier.width(34.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )
        }
        hardRecords.forEachIndexed { idx, r ->
            // Stored target is the final one; subtract the applied adjustment to recover the
            // initial target (which may be 70% on the first bout or 75% on short bouts).
            val initial = if (r.targetEffectiveSeconds > 0) {
                (r.targetEffectiveSeconds - r.aiAdjustSeconds).coerceAtLeast(1)
            } else {
                aiInitialTarget(r.plannedDurationSeconds, targetPct)
            }
            val adj = r.aiAdjustSeconds
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(Loc.tr("第 {0} 轮", r.blockRepIndex ?: (idx + 1)), fontSize = 11.sp, color = Ink2, modifier = Modifier.width(42.dp))
                Text(if (r.isTimedAiWork()) Loc.tr("计时") else formatMinSec(initial), fontSize = 11.sp, color = Ink, modifier = Modifier.width(44.dp))
                Text(
                    text = when {
                        adj > 0 -> Loc.tr("+{0} 秒", adj)
                        adj < 0 -> Loc.tr("{0} 秒", adj)
                        else -> "—"
                    },
                    fontSize = 11.sp,
                    fontWeight = if (adj != 0) FontWeight.Medium else FontWeight.Normal,
                    color = when {
                        adj > 0 -> ZoneRedDark
                        adj < 0 -> ZoneBlueDark
                        else -> Ink3
                    },
                    modifier = Modifier.width(58.dp),
                )
                Text(formatMinSec(r.actualDurationSeconds), fontSize = 11.sp, color = Ink, modifier = Modifier.width(44.dp))
                Spacer(Modifier.weight(1f))
                Text(
                    text = r.peakBpm?.toString() ?: "--",
                    fontSize = 11.sp,
                    color = Ink,
                    modifier = Modifier.width(34.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
        }
        val note = if (adjustedHard == 0) {
            Loc.tr("AI 本次没有改高强度时间；各轮按初始目标完成。")
        } else {
            hardRecords.filter { it.aiAdjustSeconds != 0 }.joinToString("；") { r ->
                val round = r.blockRepIndex ?: 1
                if (r.aiAdjustSeconds > 0) {
                    Loc.tr("第 {0} 轮追加 {1} 秒", round, r.aiAdjustSeconds)
                } else {
                    Loc.tr("第 {0} 轮提前 {1} 秒收", round, -r.aiAdjustSeconds)
                }
            } + "。"
        }
        Text(
            text = note,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 8.dp),
        )
    }

    if (recRecords.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        AppCard(padding = 12.dp) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(Loc.tr("恢复 · AI 现场调整上限"), fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
                Pill(Loc.tr("共 {0} 次", adjustedRec), ZoneBlueDark, ZoneBlueBg)
            }
            Spacer(Modifier.height(5.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(Loc.tr("轮次后"), fontSize = 10.sp, color = Ink3, modifier = Modifier.width(50.dp))
                Text(Loc.tr("上限"), fontSize = 10.sp, color = Ink3, modifier = Modifier.width(44.dp))
                Text(Loc.tr("AI 调整"), fontSize = 10.sp, color = Ink3, modifier = Modifier.width(58.dp))
                Text(Loc.tr("实际"), fontSize = 10.sp, color = Ink3, modifier = Modifier.width(44.dp))
            }
            recRecords.forEachIndexed { idx, r ->
                val cap = if (r.targetEffectiveSeconds > 0) r.targetEffectiveSeconds else r.plannedDurationSeconds
                val adj = r.aiAdjustSeconds
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Loc.tr("第{0}轮后", r.blockRepIndex ?: (idx + 1)), fontSize = 11.sp, color = Ink2, modifier = Modifier.width(50.dp))
                    Text(formatMinSec(cap), fontSize = 11.sp, color = Ink, modifier = Modifier.width(44.dp))
                    Text(
                        text = when {
                            adj > 0 -> Loc.tr("+{0} 秒", adj)
                            adj < 0 -> Loc.tr("{0} 秒", adj)
                            else -> "—"
                        },
                        fontSize = 11.sp,
                        fontWeight = if (adj != 0) FontWeight.Medium else FontWeight.Normal,
                        color = when {
                            adj > 0 -> ZoneRedDark
                            adj < 0 -> ZoneBlueDark
                            else -> Ink3
                        },
                        modifier = Modifier.width(58.dp),
                    )
                    Text(formatMinSec(r.actualDurationSeconds), fontSize = 11.sp, color = Ink, modifier = Modifier.width(44.dp))
                }
            }
        }
    }
}
