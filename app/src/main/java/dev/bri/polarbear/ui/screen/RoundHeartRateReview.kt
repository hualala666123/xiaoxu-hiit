package dev.bri.polarbear.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.data.model.WorkoutSessionWithDetails
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.HrLineChart
import dev.bri.polarbear.ui.components.XLabel
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.util.Loc
import dev.bri.polarbear.util.formatDateTimeFull
import dev.bri.polarbear.workout.alignedLine
import dev.bri.polarbear.workout.isComparableTo
import dev.bri.polarbear.workout.roundHeartRates
import dev.bri.polarbear.workout.templateComparisonSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun RoundHeartRateReview(details: WorkoutSessionWithDetails, showComparison: Boolean = false) {
    val rounds = remember(details) { roundHeartRates(details) }
    if (rounds.isEmpty()) return
    val session = details.session
    var selected by rememberSaveable(session.id) { mutableStateOf(0) }
    var fromRecovery by rememberSaveable(session.id) { mutableStateOf(false) }
    var useHistory by rememberSaveable(session.id) { mutableStateOf(false) }
    val index = selected.coerceIn(0, rounds.lastIndex)
    val round = rounds[index]
    val app = LocalContext.current.applicationContext as PolarBearApp
    var prior by remember(session.id, round.hard.sortOrder, useHistory) { mutableStateOf<WorkoutSessionWithDetails?>(null) }
    var historyLabel by remember(session.id, round.hard.sortOrder, useHistory) { mutableStateOf("") }
    LaunchedEffect(session.id, round.hard.sortOrder, useHistory, showComparison) {
        if (!showComparison || !useHistory) return@LaunchedEffect
        historyLabel = Loc.tr("正在查找可比历史…")
        try {
            prior = withContext(Dispatchers.Default) {
                app.sessionRepository.recentComparable(session.templateName, templateComparisonSummary(session.templateSummary), session.startedAt)
                    .firstOrNull { previous ->
                        previous.session.mode == session.mode && roundHeartRates(previous).any {
                            round.isComparableTo(it, session.maxHrUsed, previous.session.maxHrUsed)
                        }
                    }
            }
            historyLabel = prior?.let { Loc.tr("上次可比：{0}", formatDateTimeFull(it.session.startedAt)) }
                ?: Loc.tr("近期没有结构和区间匹配的记录")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            historyLabel = Loc.tr("暂时无法读取历史对比")
        }
    }
    val other = remember(prior, rounds, index, useHistory) {
        if (useHistory) prior?.let { previous ->
            roundHeartRates(previous).firstOrNull { round.isComparableTo(it, session.maxHrUsed, previous.session.maxHrUsed) }
        } else rounds.drop(index + 1).firstOrNull { it.hard.plannedDurationSeconds == round.hard.plannedDurationSeconds }
            ?: rounds.take(index).lastOrNull { it.hard.plannedDurationSeconds == round.hard.plannedDurationSeconds }
    }
    fun roundName(i: Int) = Loc.tr("第 {0} 个高强段", i + 1)
    fun value(n: Int?, unit: String) = n?.let { "$it $unit" } ?: "—"
    Spacer(Modifier.height(8.dp))
    AppCard(padding = 12.dp) {
        Text(Loc.tr("逐轮心率"), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { selected = index - 1 }, enabled = index > 0) { Text(Loc.tr("上一段")) }
            Text("${roundName(index)} · ${index + 1}/${rounds.size}", fontSize = 12.sp, color = Ink)
            TextButton(onClick = { selected = index + 1 }, enabled = index < rounds.lastIndex) { Text(Loc.tr("下一段")) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(Loc.tr("开始 {0} · 结束 {1} · 峰值 {2}", value(round.start, "bpm"), value(round.end, "bpm"), value(round.peak, "bpm")), fontSize = 12.sp, color = Ink)
            Text(Loc.tr("稳定入区用时：{0}", round.timeToZone?.let { Loc.tr("{0} 秒", it) } ?: "—"), fontSize = 12.sp, color = Ink)
            Text(Loc.tr("恢复回落：30 秒 {0} · 60 秒 {1}", value(round.drop30, "bpm"), value(round.drop60, "bpm")), fontSize = 12.sp, color = Ink)
            Text(Loc.tr("回落以恢复开始心率为基准；缺少对应采样或未稳定入区时显示 —。"), fontSize = 11.sp, color = Ink2)
        }
        if (showComparison) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { fromRecovery = !fromRecovery }) {
                    Text(if (fromRecovery) Loc.tr("恢复起点对齐") else Loc.tr("高强起点对齐"))
                }
                TextButton(onClick = { useHistory = !useHistory }) {
                    Text(if (useHistory) Loc.tr("上次同模板") else Loc.tr("同场对比"))
                }
            }
            val lines = remember(round, other, fromRecovery) {
                listOfNotNull(
                    round.alignedLine(fromRecovery).takeIf { it.isNotEmpty() }?.let { it to ZoneRedDark },
                    other?.alignedLine(fromRecovery)?.takeIf { it.isNotEmpty() }?.let { it to ZoneBlueDark },
                )
            }
            if (useHistory) Text(historyLabel, fontSize = 11.sp, color = Ink2)
            if (lines.isEmpty() || round.alignedLine(fromRecovery).isEmpty()) {
                Text(Loc.tr("本段没有可对齐的恢复数据"), fontSize = 12.sp, color = Ink2)
            } else {
                val start = minOf(0, lines.minOf { it.first.first().elapsedSec })
                val end = maxOf(1, lines.maxOf { it.first.last().elapsedSec })
                val observed = lines.maxOf { line -> line.first.maxOf { it.bpm } }
                val labels = buildList {
                    add(XLabel(start.toFloat(), "${start}s", 0))
                    if (start < -10 && end > 10) add(XLabel(0f, "0s", 1))
                    add(XLabel(end.toFloat(), "${end}s", 2))
                }
                HrLineChart(emptyList(), emptyList(), start.toFloat(), end.toFloat(), 0f,
                    maxOf(session.maxHrUsed, observed), yFloorPct = 35, xLabels = labels,
                    showNowLine = fromRecovery, overlays = lines)
                Text(roundName(index), fontSize = 11.sp, color = ZoneRedDark)
                if (lines.size > 1 && other != null) {
                    Text(if (useHistory) Loc.tr("上次同模板") else roundName(rounds.indexOf(other)), fontSize = 11.sp, color = ZoneBlueDark)
                } else if (!useHistory) Text(Loc.tr("没有同场可对比的高强段"), fontSize = 11.sp, color = Ink2)
            }
        }
    }
}
