package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.ui.theme.CardBg
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneAmberBg
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneTeal
import dev.bri.polarbear.ui.theme.ZoneTealBg
import dev.bri.polarbear.ui.theme.ZoneTealDark

private enum class EntryIcon { ECG, BREATH, HRR, HEART, LOG }

@Composable
fun MoreFeaturesScreen(
    onBack: () -> Unit,
    onOpenEcg: () -> Unit,
    onOpenDebugLog: () -> Unit,
) {
    var plannedName by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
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
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(Loc.tr("更多功能"), fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
                Text(Loc.tr("实验"), fontSize = 13.sp, color = Ink2)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardBg)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    Loc.tr("这里放还在打磨的功能，可能不完善、会调整或移除；不影响日常训练主流程。"),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = Ink2,
                )
            }
            Spacer(Modifier.height(12.dp))

            SectionLabel(Loc.tr("实验性功能"))
            Spacer(Modifier.height(4.dp))
            MoreEntry(
                icon = EntryIcon.ECG,
                title = Loc.tr("心电图 ECG"),
                subtitle = Loc.tr("仅支持 博能 Polar H10 · 记录原始心电波形，可 AI 总结与追问解读"),
                tag = Loc.tr("实验"),
                tagFg = ZoneTealDark,
                tagBg = ZoneTealBg,
                enabled = true,
                highlight = true,
                onClick = onOpenEcg,
            )
            Spacer(Modifier.height(8.dp))
            MoreEntry(
                icon = EntryIcon.BREATH,
                title = Loc.tr("呼吸训练（共振呼吸）"),
                subtitle = Loc.tr("跟随节拍慢呼吸，观察心率与 HRV 变化"),
                tag = Loc.tr("规划中"),
                tagFg = Ink2,
                tagBg = Color(0xFFE7E5DD),
                enabled = false,
                onClick = { plannedName = Loc.tr("呼吸训练（共振呼吸）") },
            )
            Spacer(Modifier.height(8.dp))
            MoreEntry(
                icon = EntryIcon.HRR,
                title = Loc.tr("训练后心率恢复 HRR"),
                subtitle = Loc.tr("结束后记录 1 / 2 / 3 分钟心率回落"),
                tag = Loc.tr("规划中"),
                tagFg = Ink2,
                tagBg = Color(0xFFE7E5DD),
                enabled = false,
                onClick = { plannedName = Loc.tr("训练后心率恢复 HRR") },
            )
            Spacer(Modifier.height(8.dp))
            MoreEntry(
                icon = EntryIcon.HEART,
                title = Loc.tr("静息心率测量"),
                subtitle = Loc.tr("晨起静坐 3 分钟，记录当天静息心率"),
                tag = Loc.tr("规划中"),
                tagFg = Ink2,
                tagBg = Color(0xFFE7E5DD),
                enabled = false,
                onClick = { plannedName = Loc.tr("静息心率测量") },
            )

            Spacer(Modifier.height(14.dp))
            SectionLabel(Loc.tr("调试"))
            Spacer(Modifier.height(4.dp))
            MoreEntry(
                icon = EntryIcon.LOG,
                title = Loc.tr("传感器调试日志"),
                subtitle = Loc.tr("查看 BLE 连接与心电控制命令日志，排查断连"),
                tag = Loc.tr("调试"),
                tagFg = ZoneAmberText,
                tagBg = ZoneAmberBg,
                enabled = true,
                onClick = onOpenDebugLog,
            )

            Spacer(Modifier.height(18.dp))
            Text(
                Loc.tr("实验性功能仅用于训练与恢复参考，不构成医疗诊断；可能改动或移除。心电功能仅支持 博能 Polar H10 胸带。"),
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = Ink3,
                modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
            )
        }
    }

    val pending = plannedName
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { plannedName = null },
            containerColor = Paper,
            title = { Text(pending, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Text(
                    Loc.tr("这个实验性功能还在规划中，后续版本会开放。"),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Ink2,
                )
            },
            confirmButton = {
                TextButton(onClick = { plannedName = null }) {
                    Text(Loc.tr("知道了"), color = Ink, fontWeight = FontWeight.Medium)
                }
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        color = Ink2,
        letterSpacing = 0.5.sp,
        modifier = Modifier.padding(horizontal = 2.dp),
    )
}

@Composable
private fun MoreEntry(
    icon: EntryIcon,
    title: String,
    subtitle: String,
    tag: String,
    tagFg: Color,
    tagBg: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    highlight: Boolean = false,
) {
    val shape = RoundedCornerShape(12.dp)
    val bg = if (enabled) Paper else CardBg
    val borderColor = if (highlight) ZoneTeal.copy(alpha = 0.40f) else if (enabled) Hairline else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (enabled) ZoneTealBg else Color(0xFFE7E5DD)),
            contentAlignment = Alignment.Center,
        ) {
            EntryIconView(icon, if (enabled) ZoneTeal else Ink3)
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    title,
                    fontSize = 14.sp,
                    fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal,
                    color = if (enabled) Ink else Ink2,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(tagBg)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(tag, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = tagFg)
                }
            }
            Text(
                subtitle,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = Ink2,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text("›", fontSize = 16.sp, color = Ink3)
    }
}

@Composable
private fun EntryIconView(icon: EntryIcon, color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (icon) {
            EntryIcon.ECG -> {
                val path = Path().apply {
                    moveTo(0f, h * 0.55f)
                    lineTo(w * 0.22f, h * 0.55f)
                    lineTo(w * 0.33f, h * 0.25f)
                    lineTo(w * 0.46f, h * 0.82f)
                    lineTo(w * 0.58f, h * 0.12f)
                    lineTo(w * 0.70f, h * 0.66f)
                    lineTo(w * 0.78f, h * 0.55f)
                    lineTo(w, h * 0.55f)
                }
                drawPath(path, color, style = stroke)
            }
            EntryIcon.BREATH -> {
                drawCircle(color, radius = w * 0.36f, center = Offset(w / 2, h / 2), style = stroke)
                drawCircle(color, radius = w * 0.11f, center = Offset(w / 2, h / 2))
            }
            EntryIcon.HRR -> {
                val path = Path().apply {
                    moveTo(0f, h * 0.70f)
                    lineTo(w * 0.18f, h * 0.70f)
                    lineTo(w * 0.30f, h * 0.20f)
                    lineTo(w * 0.44f, h * 0.85f)
                    lineTo(w * 0.58f, h * 0.45f)
                    lineTo(w * 0.72f, h * 0.62f)
                    lineTo(w * 0.86f, h * 0.52f)
                    lineTo(w, h * 0.56f)
                }
                drawPath(path, color, style = stroke)
            }
            EntryIcon.HEART -> {
                val path = Path().apply {
                    moveTo(w * 0.5f, h * 0.86f)
                    cubicTo(w * 0.08f, h * 0.58f, w * 0.06f, h * 0.22f, w * 0.30f, h * 0.18f)
                    cubicTo(w * 0.42f, h * 0.16f, w * 0.48f, h * 0.26f, w * 0.5f, h * 0.34f)
                    cubicTo(w * 0.52f, h * 0.26f, w * 0.58f, h * 0.16f, w * 0.70f, h * 0.18f)
                    cubicTo(w * 0.94f, h * 0.22f, w * 0.92f, h * 0.58f, w * 0.5f, h * 0.86f)
                }
                drawPath(path, color, style = stroke)
            }
            EntryIcon.LOG -> {
                val r = 2.dp.toPx()
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.10f, h * 0.18f),
                    size = androidx.compose.ui.geometry.Size(w * 0.80f, h * 0.64f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                    style = stroke,
                )
                drawLine(color, Offset(w * 0.28f, h * 0.42f), Offset(w * 0.46f, h * 0.42f), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.56f, h * 0.42f), Offset(w * 0.72f, h * 0.42f), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.28f, h * 0.62f), Offset(w * 0.72f, h * 0.62f), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }
}
