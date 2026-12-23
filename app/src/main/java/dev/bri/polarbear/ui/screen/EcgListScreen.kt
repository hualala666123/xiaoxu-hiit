package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.data.model.EcgRecord
import dev.bri.polarbear.ui.components.EcgSparkline
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.theme.CardBg
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.util.formatHistoryTime
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.viewmodel.EcgListViewModel
import java.util.Locale

@Composable
fun EcgListScreen(
    viewModel: EcgListViewModel,
    onBack: () -> Unit,
    onNew: () -> Unit,
    onOpen: (Long) -> Unit,
) {
    val records by viewModel.records.collectAsState()
    val thumbs by viewModel.thumbs.collectAsState()
    var filter by remember { mutableStateOf("ALL") }
    var pendingDelete by remember { mutableStateOf<EcgRecord?>(null) }
    val now = remember(records) { System.currentTimeMillis() }
    val shown = remember(records, filter, now) {
        when (filter) {
            "7D" -> records.filter { it.startedAt >= now - 7L * 24 * 60 * 60 * 1000 }
            else -> records
        }
    }
    val weekCount = remember(records, now) {
        records.count { it.startedAt >= now - 7L * 24 * 60 * 60 * 1000 }
    }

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
                EcgPillButton(Loc.tr("＋ 新建"), onClick = onNew)
            },
        )

        if (records.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Loc.tr("还没有心电图记录"), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ink)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Loc.tr("心电记录仅支持 博能 Polar H10 胸带。连接后可以记录一段安静状态下的原始心电波形，保存后可先让 AI 总结，或发给 AI 教练追问解读。"),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = Ink2,
                    )
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(Loc.tr("去记录"), onClick = onNew)
                }
            }
            return@Column
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                Loc.tr("共 {0} 条 · 最近 7 天 {1} 条", records.size, weekCount),
                fontSize = 12.sp,
                color = Ink2,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL" to Loc.tr("全部"), "7D" to Loc.tr("近 7 天")).forEach { (key, label) ->
                    ListFilterChip(label, selected = filter == key) { filter = key }
                }
            }
        }
        Spacer(Modifier.height(6.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (shown.isEmpty()) {
                item {
                    Text(
                        Loc.tr("当前筛选条件下没有记录"),
                        fontSize = 12.sp,
                        color = Ink2,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            items(shown, key = { it.id }) { rec ->
                EcgRecordCard(
                    record = rec,
                    thumb = thumbs[rec.id],
                    selected = false,
                    onClick = { onOpen(rec.id) },
                    onDelete = { pendingDelete = rec },
                )
            }
            item {
                Spacer(Modifier.height(4.dp))
                EcgInfoNote(
                    Loc.tr("本地保存原始波形与元数据；只有你在详情页点「AI 总结一下」或「问 AI 教练」时，才把本地指标、前 20 秒原始波形和逐拍 RR 间期发给 AI，完整原始文件不上传。仅支持 博能 Polar H10。"),
                )
                Spacer(Modifier.height(8.dp))
                EcgDisclaimer(Loc.tr("不用于医疗诊断；如记录到明显不适或异常，请保存记录并咨询医生。"))
            }
        }
    }

    val toDelete = pendingDelete
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Paper,
            title = { Text(Loc.tr("删除这条心电图记录？"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Text(
                    Loc.tr("将删除 {0} 的记录：原始波形文件、本地指标和 AI 总结都会从本机移除，无法恢复。", formatHistoryTime(toDelete.startedAt)),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Ink2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    viewModel.delete(toDelete)
                }) {
                    Text(Loc.tr("删除"), color = ZoneRedDark, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(Loc.tr("取消"), color = Ink2)
                }
            },
        )
    }
}

@Composable
private fun ListFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        text = label,
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) Paper else Ink2,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) Color(0xFF2C2C2A) else CardBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    )
}

@Composable
private fun EcgRecordCard(
    record: EcgRecord,
    thumb: IntArray?,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) Color(0xFFFBFDFF) else Paper)
            .border(1.dp, if (selected) ZoneBlueDark.copy(alpha = 0.5f) else Hairline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatHistoryTime(record.startedAt),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
                modifier = Modifier.weight(1f),
            )
            QualityPill(record.quality)
            Spacer(Modifier.width(6.dp))
            Text(
                formatMinSec((record.durationMs / 1000L).toInt()),
                fontSize = 11.sp,
                color = Ink2,
            )
        }
        Spacer(Modifier.height(5.dp))
        if (thumb != null && thumb.isNotEmpty()) {
            EcgSparkline(samples = thumb)
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFFF7FBF8)),
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (record.avgHr != null) {
                StatText(Loc.tr("平均"), "${record.avgHr}", "bpm")
                if (record.minHr != null && record.maxHr != null) {
                    StatText(Loc.tr("最低"), "${record.minHr}")
                    StatText(Loc.tr("最高"), "${record.maxHr}")
                }
            } else if (record.noisePct != null) {
                StatText(Loc.tr("噪声"), String.format(Locale.US, "%.1f", record.noisePct), "%")
            } else {
                StatText(Loc.tr("心搏"), "${record.beatCount}")
            }
            Spacer(Modifier.weight(1f))
            Text(
                Loc.tr("删除"),
                fontSize = 11.sp,
                color = ZoneRedDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 5.dp, vertical = 3.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(Loc.tr("详情 ›"), fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Ink2)
        }
    }
}

@Composable
private fun StatText(label: String, value: String, unit: String? = null) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("$label ", fontSize = 10.5.sp, color = Ink2)
        Text(value, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = Ink)
        if (unit != null) Text(" $unit", fontSize = 10.sp, color = Ink2)
    }
}
