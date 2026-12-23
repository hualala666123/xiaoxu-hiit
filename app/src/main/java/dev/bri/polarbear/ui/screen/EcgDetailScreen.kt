package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.data.model.EcgRecord
import dev.bri.polarbear.ecg.EcgFiles
import dev.bri.polarbear.ui.components.EcgWaveform
import dev.bri.polarbear.ui.theme.CardBg
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneBlue
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.ui.theme.ZoneTeal
import dev.bri.polarbear.util.formatHistoryTime
import dev.bri.polarbear.viewmodel.EcgDetailViewModel
import java.util.Locale

@Composable
fun EcgDetailScreen(
    viewModel: EcgDetailViewModel,
    recordId: Long,
    onBack: () -> Unit,
    onOpenAiCoach: (Long) -> Unit,
) {
    val record by viewModel.record.collectAsState()
    val samples by viewModel.samples.collectAsState()
    val aiLoading by viewModel.aiLoading.collectAsState()
    val aiError by viewModel.aiError.collectAsState()
    val context = LocalContext.current
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(recordId) { viewModel.bind(recordId) }

    val rec = record
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        EcgTopBar(
            backLabel = Loc.tr("‹ 返回"),
            title = Loc.tr("心电图记录"),
            onBack = onBack,
            trailing = {
                if (rec != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EcgPillButton(Loc.tr("导出"), onClick = { viewModel.shareCsv(context) })
                        EcgPillButton(Loc.tr("删除"), onClick = { showDeleteConfirm = true })
                    }
                }
            },
        )

        if (rec == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(Loc.tr("记录不存在或已删除"), fontSize = 13.sp, color = Ink2)
            }
            return@Column
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        formatHistoryTime(rec.startedAt),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink,
                    )
                    Text(
                        Loc.tr("静息记录 · 仅支持 博能 Polar H10 · {0}", formatDurationCn(rec.durationMs)),
                        fontSize = 11.5.sp,
                        color = Ink2,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                QualityPill(rec.quality)
            }

            WaveformReview(rec, samples)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailStat(
                    Loc.tr("平均心率"),
                    rec.avgHr?.toString() ?: "—",
                    "bpm",
                    Modifier.weight(1f),
                )
                DetailStat(
                    Loc.tr("最低 – 最高"),
                    if (rec.minHr != null && rec.maxHr != null) "${rec.minHr}–${rec.maxHr}" else "—",
                    "bpm",
                    Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailStat(
                    Loc.tr("RMSSD（HRV 参考）"),
                    rec.rmssdMs?.let { String.format(Locale.US, "%.0f", it) } ?: "—",
                    "ms",
                    Modifier.weight(1f),
                )
                DetailStat(
                    Loc.tr("噪声/伪差占比"),
                    rec.noisePct?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                    "%",
                    Modifier.weight(1f),
                )
            }

            AiSummaryCard(
                record = rec,
                loading = aiLoading,
                error = aiError,
                onGenerate = { viewModel.interpret() },
            )

            CoachCard(record = rec, onOpenAiCoach = { onOpenAiCoach(rec.id) })

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EcgTealButton(
                    text = Loc.tr("问 AI 教练 ›"),
                    onClick = { onOpenAiCoach(rec.id) },
                    modifier = Modifier.weight(1f),
                )
                EcgOutlineButton(
                    text = Loc.tr("导出 CSV"),
                    onClick = { viewModel.shareCsv(context) },
                    modifier = Modifier.weight(1f),
                )
            }

            EcgInfoNote(
                Loc.tr("心电波形功能仅支持 博能 Polar H10 胸带（Polar PMD 心电服务）；其他心率带只能记录常规心率，无法记录心电。"),
            )
            EcgDisclaimer(
                Loc.tr("不用于医疗诊断；如记录到明显不适或异常，请保存记录并咨询医生。"),
            )
            Spacer(Modifier.height(10.dp))
        }
    }

    if (showDeleteConfirm && rec != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = Paper,
            title = { Text(Loc.tr("删除这条心电图记录？"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Text(
                    Loc.tr("将删除这条记录：原始波形文件、本地指标和 AI 总结都会从本机移除，无法恢复。"),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Ink2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    viewModel.delete(onDone = onBack)
                }) {
                    Text(Loc.tr("删除"), color = ZoneRedDark, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(Loc.tr("取消"), color = Ink2)
                }
            },
        )
    }
}

@Composable
private fun WaveformReview(record: EcgRecord, samples: IntArray) {
    var fullMode by remember { mutableStateOf(false) }
    val window = EcgFiles.SAMPLE_RATE * 10
    val maxOffset = (samples.size - window).coerceAtLeast(0)
    var offset by remember(samples) { mutableIntStateOf(0) }
    val shown = remember(samples, fullMode, offset) {
        when {
            samples.isEmpty() -> emptyList()
            fullMode || samples.size <= window -> samples.toList()
            else -> {
                val start = offset.coerceIn(0, maxOffset)
                samples.copyOfRange(start, (start + window).coerceAtMost(samples.size)).toList()
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardBg)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Loc.tr("波形回看"), fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(CardBg2)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SegmentButton(Loc.tr("10 秒"), selected = !fullMode) { fullMode = false }
                SegmentButton(Loc.tr("整段"), selected = fullMode) { fullMode = true }
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!fullMode && maxOffset > 0) {
                        Modifier.pointerInput(samples, fullMode, maxOffset) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                offset = (offset - dragAmount.x * 1.6f).toInt().coerceIn(0, maxOffset)
                            }
                        }
                    } else {
                        Modifier
                    }
                ),
        ) {
            if (shown.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFCFEFD)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(Loc.tr("原始波形文件缺失或已损坏"), fontSize = 12.sp, color = Ink3)
                }
            } else {
                EcgWaveform(
                    samples = shown,
                    height = 132.dp,
                    envelope = fullMode,
                    lineColor = ZoneTeal,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row {
            Text(
                if (fullMode) Loc.tr("整段总览（按列取峰值）") else Loc.tr("左右拖动查看 · 双指缩放（后续版本）"),
                fontSize = 10.5.sp,
                color = Ink2,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (fullMode) {
                    Loc.tr("共 {0} 个采样点", record.sampleCount)
                } else {
                    val startSec = (offset / EcgFiles.SAMPLE_RATE).coerceAtLeast(0)
                    val totalSec = (record.durationMs / 1000L).coerceAtLeast(0)
                    Loc.tr("10 s · {0}s / {1}s", startSec, totalSec)
                },
                fontSize = 10.5.sp,
                color = Ink2,
            )
        }
    }
}

@Composable
private fun SegmentButton(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) Paper else Ink2,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) Color(0xFF2C2C2A) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun DetailStat(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CardBg)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Ink, maxLines = 1)
            Text(" $unit", fontSize = 10.5.sp, color = Ink2, modifier = Modifier.padding(bottom = 2.dp))
        }
        Text(label, fontSize = 10.5.sp, color = Ink2, maxLines = 1, modifier = Modifier.padding(top = 1.dp))
    }
}

@Composable
private fun AiSummaryCard(
    record: EcgRecord,
    loading: Boolean,
    error: String?,
    onGenerate: () -> Unit,
) {
    val hasSummary = record.aiStatus == "DONE" && !record.aiBody.isNullOrBlank()
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardBg)
            .border(1.dp, ZoneBlue.copy(alpha = 0.35f), shape)
            .padding(11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(ZoneBlueDark)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text("✦", fontSize = 9.sp, color = Paper)
            }
            Spacer(Modifier.width(5.dp))
            Text(Loc.tr("AI 总结"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ZoneBlueDark)
            if (hasSummary) {
                Spacer(Modifier.width(5.dp))
                EcgTag(Loc.tr("一次性"), Ink2, CardBg2)
            }
            Spacer(Modifier.weight(1f))
            if (hasSummary && !loading) {
                Text(
                    Loc.tr("重新总结 ›"),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = ZoneBlueDark,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onGenerate)
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        when {
            hasSummary -> {
                val title = record.aiTitle
                if (!title.isNullOrBlank()) {
                    Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = Ink)
                    Spacer(Modifier.height(4.dp))
                }
                Text(record.aiBody.orEmpty(), fontSize = 12.5.sp, lineHeight = 20.sp, color = Ink)
                val basis = record.aiBasis.orEmpty()
                    .split('\n')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (basis.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    basis.forEach { line ->
                        Row(modifier = Modifier.padding(vertical = 1.dp)) {
                            Text("· ", fontSize = 12.sp, color = Ink2)
                            Text(line, fontSize = 12.sp, lineHeight = 18.sp, color = Ink2)
                        }
                    }
                }
                if (loading) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = ZoneTeal,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(Loc.tr("正在重新总结…"), fontSize = 11.sp, color = Ink2)
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, fontSize = 11.sp, lineHeight = 16.sp, color = ZoneAmberText)
                }
            }
            loading -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = ZoneTeal,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(Loc.tr("AI 正在总结这段心电图…"), fontSize = 12.5.sp, color = Ink2)
                }
            }
            else -> {
                Text(
                    Loc.tr("把这次记录的原始数据（前 20 秒逐点波形、逐拍 RR 间期和本地指标）发给 AI，做一次简要总结。想继续追问细节，可以用下面的「问 AI 教练」。"),
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = Ink,
                )
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, fontSize = 11.sp, lineHeight = 16.sp, color = ZoneAmberText)
                }
                Spacer(Modifier.height(8.dp))
                EcgTealButton(
                    text = Loc.tr("AI 总结一下"),
                    onClick = onGenerate,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            Loc.tr("AI 总结仅用于训练与恢复参考，不构成医疗诊断，不能替代医生或心电图检查。"),
            fontSize = 10.sp,
            lineHeight = 15.sp,
            color = Ink3,
        )
    }
}

@Composable
private fun CoachCard(
    record: EcgRecord,
    onOpenAiCoach: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Paper)
            .border(1.dp, ZoneBlue.copy(alpha = 0.35f), shape)
            .clickable(onClick = onOpenAiCoach)
            .padding(11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(ZoneBlueDark)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text("✦", fontSize = 9.sp, color = Paper)
            }
            Spacer(Modifier.width(5.dp))
            Text(Loc.tr("AI 教练解读"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ZoneBlueDark)
            Spacer(Modifier.width(5.dp))
            EcgTag(Loc.tr("可追问"), ZoneGreenDark, CardBg2)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            Loc.tr("把这次记录的原始数据（本地指标、前 20 秒逐点波形、逐拍 RR 间期）发给 AI 教练，进行可对话式分析，可以继续追问细节。"),
            fontSize = 12.sp,
            lineHeight = 19.sp,
            color = Ink,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            Loc.tr("AI 解读仅用于训练与恢复参考，不构成医疗诊断，不能替代医生或心电图检查。"),
            fontSize = 10.sp,
            lineHeight = 15.sp,
            color = Ink3,
        )
    }
}
