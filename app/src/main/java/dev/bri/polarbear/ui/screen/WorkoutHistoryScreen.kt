package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.Pill
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneAmberBg
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneBlueText
import dev.bri.polarbear.ui.theme.ZoneGreenBg
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.util.formatHistoryTime
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.util.isSessionComplete
import dev.bri.polarbear.util.sessionStatusText
import dev.bri.polarbear.viewmodel.WorkoutHistoryViewModel

@Composable
fun WorkoutHistoryScreen(
    viewModel: WorkoutHistoryViewModel,
    onBack: () -> Unit,
    onNavigateToSession: (Long) -> Unit,
    onAnalyzeSession: (Long) -> Unit,
    onOpenAiSummary: () -> Unit,
) {
    val sessions by viewModel.sessions.collectAsState()
    var range by remember { mutableStateOf("ALL") }
    var modeFilter by remember { mutableStateOf("ALL") }
    val now = remember(sessions) { System.currentTimeMillis() }
    val filtered = remember(sessions, range, modeFilter) {
        val cutoff = when (range) {
            "7D" -> now - 7L * 24 * 60 * 60 * 1000
            "30D" -> now - 30L * 24 * 60 * 60 * 1000
            else -> 0L
        }
        sessions.filter { s ->
            s.startedAt >= cutoff && (modeFilter == "ALL" || s.mode == modeFilter)
        }
    }
    val weekSessions = remember(sessions) {
        val cutoff = now - 7L * 24 * 60 * 60 * 1000
        sessions.filter { it.startedAt >= cutoff }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Text(
            text = Loc.tr("‹ 返回"),
            fontSize = 14.sp,
            color = Ink2,
            modifier = Modifier
                .padding(start = 12.dp, top = 6.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 6.dp, vertical = 6.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(Loc.tr("历史记录"), fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
            Text(Loc.tr("共 {0} 次", filtered.size), fontSize = 13.sp, color = Ink2)
        }

        if (sessions.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("ALL" to Loc.tr("全部"), "7D" to Loc.tr("近 7 天"), "30D" to Loc.tr("近 30 天")).forEach { (key, label) ->
                    FilterChip(label, selected = range == key) { range = key }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    "ALL" to Loc.tr("全部模式"),
                    "STANDARD" to Loc.tr("标准"),
                    "SMART" to Loc.tr("智能"),
                    "AI" to Loc.tr("AI"),
                ).forEach { (key, label) ->
                    FilterChip(label, selected = modeFilter == key) { modeFilter = key }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        if (sessions.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(Loc.tr("还没有训练记录"), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Ink)
                Spacer(Modifier.height(6.dp))
                Text(Loc.tr("完成一次训练后会自动保存在这里"), fontSize = 13.sp, color = Ink2)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "week_summary") {
                    WeekSummaryCard(weekSessions)
                }
                item(key = "ai_summary") {
                    AiSummaryCard(onClick = onOpenAiSummary)
                }
                items(filtered, key = { it.id }) { session ->
                    SessionCard(
                        session = session,
                        onClick = { onNavigateToSession(session.id) },
                        onAnalyze = { onAnalyzeSession(session.id) },
                    )
                }
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = Loc.tr("当前筛选条件下没有记录"),
                            fontSize = 13.sp,
                            color = Ink2,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        )
                    }
                }
                item {
                    Text(
                        text = Loc.tr("记录只保存在这台手机上。点「AI 分析」或「AI 总结」才会把所选记录发给 DeepSeek；普通聊天默认不附带历史（可在 AI 设置里手动开启本地查询/自动摘要）。"),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = Ink3,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Ink else Paper)
            .border(1.dp, if (selected) Ink else Hairline, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(label, fontSize = 12.sp, color = if (selected) Paper else Ink2)
    }
}

@Composable
private fun WeekSummaryCard(weekSessions: List<WorkoutSession>) {
    val totalSec = weekSessions.sumOf { it.durationSeconds }
    val completed = weekSessions.count { isSessionComplete(it) }
    val avgHr = weekSessions.mapNotNull { it.avgHr }.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() }
    AppCard(padding = 12.dp) {
        Text(Loc.tr("近 7 天汇总"), fontSize = 12.sp, color = Ink2)
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SummaryStat(Loc.tr("训练次数"), weekSessions.size.toString(), Modifier.weight(1f))
            SummaryStat(Loc.tr("完成"), completed.toString(), Modifier.weight(1f))
            SummaryStat(Loc.tr("总时长"), formatMinSec(totalSec), Modifier.weight(1f))
            SummaryStat(Loc.tr("平均心率"), avgHr?.toString() ?: "--", Modifier.weight(1f))
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink, maxLines = 1)
        Text(label, fontSize = 11.sp, color = Ink2, maxLines = 1, modifier = Modifier.padding(top = 1.dp))
    }
}

@Composable
private fun AiSummaryCard(onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ZoneBlueBg)
            .border(1.dp, Color(0x4D378ADD), shape)
            .clickable(onClick = onClick)
            .padding(11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ZoneBlueDark),
                contentAlignment = Alignment.Center,
            ) {
                Text("✦", fontSize = 11.sp, color = Paper)
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = Loc.tr("AI 总结最近 5 次"),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = ZoneBlueText,
                modifier = Modifier.weight(1f),
            )
            Text(Loc.tr("去分析 ›"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ZoneBlueDark)
        }
        Text(
            text = Loc.tr("把最近 5 次的时长、平均/最高心率、区间停留、每轮用时发到 DeepSeek API 看趋势（发送前可确认）"),
            fontSize = 11.sp,
            lineHeight = 17.sp,
            color = ZoneBlueText,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun SessionCard(session: WorkoutSession, onClick: () -> Unit, onAnalyze: () -> Unit) {
    val completed = isSessionComplete(session)
    val statusText = sessionStatusText(session)
    AppCard(
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        padding = 12.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = Loc.tr(session.templateName),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    if (completed) {
                        Pill(statusText, ZoneGreenDark, ZoneGreenBg)
                    } else {
                        Pill(statusText, ZoneAmberText, ZoneAmberBg)
                    }
                }
                Text(
                    text = formatHistoryTime(session.startedAt) + when (session.mode) {
                        "SMART" -> Loc.tr(" · 智能模式")
                        "AI" -> Loc.tr(" · AI 跟练")
                        else -> ""
                    },
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 3.dp),
                )
                Row(
                    modifier = Modifier.padding(top = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(formatMinSec(session.durationSeconds), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink)
                    Spacer(Modifier.width(14.dp))
                    HrInline(Loc.tr("平均"), session.avgHr)
                    Spacer(Modifier.width(12.dp))
                    HrInline(Loc.tr("最高"), session.maxHr)
                }
            }
            Text("›", fontSize = 20.sp, color = Ink3, modifier = Modifier.padding(start = 8.dp))
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(Loc.tr("查看详情 ›"), fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(ZoneBlueBg)
                    .clickable(onClick = onAnalyze)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(Loc.tr("✦ AI 分析"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ZoneBlueDark)
            }
        }
    }
}

@Composable
private fun HrInline(label: String, value: Int?) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("$label ", fontSize = 12.sp, color = Ink2)
        Text(value?.toString() ?: "--", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink)
    }
}
