package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.bri.polarbear.ai.AiChatStore
import dev.bri.polarbear.ai.AiConversation
import dev.bri.polarbear.ai.AiModels
import dev.bri.polarbear.ai.AiPreparedPrompt
import dev.bri.polarbear.ai.AiSettings
import dev.bri.polarbear.ai.AiUsage
import dev.bri.polarbear.ai.TemplateImportParser
import dev.bri.polarbear.ui.components.Pill
import dev.bri.polarbear.ui.components.ToggleSwitch
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.CardBg
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.HairlineStrong
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneAmberBg
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneBlue
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneBlueText
import dev.bri.polarbear.ui.theme.ZoneGray
import dev.bri.polarbear.ui.theme.ZoneGreen
import dev.bri.polarbear.ui.theme.ZoneGreenBg
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.util.formatHistoryTime
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.viewmodel.AiTestState
import dev.bri.polarbear.workout.TemplateItem
import dev.bri.polarbear.workout.TemplatePhase
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.countTemplatePhases
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.flattenTemplate
import dev.bri.polarbear.workout.normalizeZones
import dev.bri.polarbear.workout.templateSummaryLine
import dev.bri.polarbear.workout.templateTotalRounds
import dev.bri.polarbear.workout.templateTotalSeconds
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

// ---------------------------------------------------------------------------
// Small helpers
// ---------------------------------------------------------------------------

fun formatTokenCount(n: Int): String =
    if (n >= 10_000) String.format(Locale.US, "%.1fk", n / 1000.0) else String.format(Locale.US, "%,d", n)

fun maskApiKey(key: String): String {
    val k = key.trim()
    if (k.isEmpty()) return ""
    return if (k.length <= 8) "sk-••••••••" else k.take(3) + "•".repeat(12) + k.takeLast(4)
}

fun formatClockTime(millis: Long): String {
    val dt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    return "%02d:%02d".format(dt.hour, dt.minute)
}

fun dayGroupLabel(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        date == today -> Loc.tr("今天")
        date == today.minusDays(1) -> Loc.tr("昨天")
        date.year == today.year -> Loc.tr("{0}月{1}日", date.monthValue, date.dayOfMonth)
        else -> Loc.tr("{0}年{1}月{2}日", date.year, date.monthValue, date.dayOfMonth)
    }
}

fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

fun copyToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

fun readClipboard(context: Context): String? = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val clip = cm?.primaryClip
    if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(context)?.toString() else null
}.getOrNull()

fun zoneRangeFor(slot: ZoneSlot, zones: List<ZoneRange>): ZoneRange =
    zones.firstOrNull { it.slot == slot } ?: defaultZoneRanges().first { it.slot == slot }

// ---------------------------------------------------------------------------
// Top bar & buttons
// ---------------------------------------------------------------------------

@Composable
fun AiTopBar(
    title: String,
    onBack: () -> Unit,
    actions: List<Pair<String, () -> Unit>> = emptyList(),
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = Loc.tr("‹ 返回"),
            fontSize = 13.sp,
            color = Ink2,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 2.dp, vertical = 6.dp),
        )
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
                .padding(vertical = 6.dp),
        )
        actions.forEach { (label, onClick) ->
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = ZoneBlueDark,
                maxLines = 1,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onClick)
                    .padding(horizontal = 5.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
fun AiBlueButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    background: Color = ZoneBlue,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (enabled) background else ZoneGray)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Paper, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun AiOutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Ink,
    borderColor: Color = HairlineStrong,
    background: Color = Paper,
) {
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun RadioDot(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .border(1.5.dp, if (selected) ZoneBlue else HairlineStrong, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(9.dp).clip(CircleShape).background(ZoneBlue))
    }
}

@Composable
private fun LogoTile(size: Int = 32, glyphSize: Int = 15) {
    Box(
        modifier = Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(ZoneBlue),
        contentAlignment = Alignment.Center,
    ) {
        Text("✦", fontSize = glyphSize.sp, color = Paper)
    }
}

// ---------------------------------------------------------------------------
// Markdown rendering (headings, bold, inline code, bullet / numbered lists, code blocks)
// ---------------------------------------------------------------------------

private sealed interface MdBlock {
    data class Heading(val text: String) : MdBlock
    data class Para(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Numbered(val marker: String, val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
}

private val NUMBERED_RE = Regex("^\\d+[.、)]\\s+.*")

private fun parseMarkdownBlocks(src: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val paragraph = StringBuilder()
    val code = StringBuilder()
    var inCode = false
    fun flushParagraph() {
        if (paragraph.isNotBlank()) {
            blocks += MdBlock.Para(paragraph.toString().trim())
            paragraph.clear()
        }
    }
    for (rawLine in src.replace("\r\n", "\n").lines()) {
        val line = rawLine.trimEnd()
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            if (inCode) {
                blocks += MdBlock.Code(code.toString().trimEnd('\n'))
                code.clear()
                inCode = false
            } else {
                flushParagraph()
                inCode = true
            }
            continue
        }
        if (inCode) {
            code.append(line).append('\n')
            continue
        }
        when {
            trimmed.isEmpty() -> flushParagraph()
            trimmed.startsWith("### ") -> {
                flushParagraph()
                blocks += MdBlock.Heading(trimmed.removePrefix("### ").trim())
            }
            trimmed.startsWith("## ") -> {
                flushParagraph()
                blocks += MdBlock.Heading(trimmed.removePrefix("## ").trim())
            }
            trimmed.startsWith("# ") -> {
                flushParagraph()
                blocks += MdBlock.Heading(trimmed.removePrefix("# ").trim())
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> {
                flushParagraph()
                blocks += MdBlock.Bullet(trimmed.drop(2).trim())
            }
            NUMBERED_RE.matches(trimmed) -> {
                flushParagraph()
                val idx = trimmed.indexOfFirst { it == '.' || it == '、' || it == ')' }
                blocks += MdBlock.Numbered(trimmed.take(idx + 1), trimmed.substring(idx + 1).trim())
            }
            else -> {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(trimmed)
            }
        }
    }
    if (inCode) blocks += MdBlock.Code(code.toString().trimEnd('\n'))
    flushParagraph()
    return blocks
}

private fun inlineMarkdown(src: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < src.length) {
        when {
            src.startsWith("**", i) -> {
                val end = src.indexOf("**", i + 2)
                if (end > i) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(src.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(src[i])
                    i++
                }
            }
            src[i] == '`' -> {
                val end = src.indexOf('`', i + 1)
                if (end > i) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = CardBg2)) {
                        append(src.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(src[i])
                    i++
                }
            }
            src[i] == '[' -> {
                val end = src.indexOf(']', i + 1)
                if (end in i + 2..i + 4 && src.substring(i + 1, end).all { it.isDigit() }) {
                    withStyle(SpanStyle(color = ZoneBlueDark, fontWeight = FontWeight.SemiBold, fontSize = 10.sp)) {
                        append(src.substring(i, end + 1))
                    }
                    i = end + 1
                } else {
                    append(src[i])
                    i++
                }
            }
            else -> {
                append(src[i])
                i++
            }
        }
    }
}

@Composable
fun AiMarkdown(text: String, modifier: Modifier = Modifier, color: Color = Ink) {
    val blocks = remember(text) { parseMarkdownBlocks(text) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> Text(
                    text = inlineMarkdown(block.text),
                    color = color,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp,
                )
                is MdBlock.Para -> Text(
                    text = inlineMarkdown(block.text),
                    color = color,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                )
                is MdBlock.Bullet -> Row(verticalAlignment = Alignment.Top) {
                    Text("•", fontSize = 13.sp, color = Ink2, modifier = Modifier.width(12.dp))
                    Text(
                        text = inlineMarkdown(block.text),
                        color = color,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
                is MdBlock.Numbered -> Row(verticalAlignment = Alignment.Top) {
                    Text(block.marker, fontSize = 13.sp, color = Ink2, modifier = Modifier.width(20.dp))
                    Text(
                        text = inlineMarkdown(block.text),
                        color = color,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
                is MdBlock.Code -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardBg2)
                        .horizontalScroll(rememberScrollState())
                        .padding(8.dp),
                ) {
                    Text(
                        text = block.text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = Ink,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Template reply helpers
// ---------------------------------------------------------------------------

private val FENCE_RE = Regex("```[a-zA-Z]*\\s*\\n?[\\s\\S]*?```")

/** Reply text with the template JSON block removed (it is rendered as a card instead). */
fun templateTextWithoutJson(content: String): String {
    var text = FENCE_RE.replace(content) { m -> if (m.value.contains("\"items\"")) "" else m.value }
    val itemsIdx = text.indexOf("\"items\"")
    if (itemsIdx >= 0) {
        val braceIdx = text.lastIndexOf('{', itemsIdx)
        if (braceIdx >= 0) text = text.substring(0, braceIdx)
    }
    return text.trim()
}

/** Raw template JSON for the "查看 JSON" dialog. */
fun extractTemplateJson(content: String): String {
    for (m in FENCE_RE.findAll(content)) {
        val inner = m.value.trim().removePrefix("```").let { rest ->
            rest.dropWhile { it != '\n' }.trim().removeSuffix("```").trim()
        }
        if (inner.contains("\"items\"")) return inner
    }
    // Fallback: first balanced {...} that contains "items".
    var i = 0
    while (i < content.length) {
        if (content[i] == '{') {
            var depth = 0
            var inString = false
            var escape = false
            for (j in i until content.length) {
                val c = content[j]
                if (inString) {
                    when {
                        escape -> escape = false
                        c == '\\' -> escape = true
                        c == '"' -> inString = false
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        '{' -> depth++
                        '}' -> {
                            depth--
                            if (depth == 0) {
                                val candidate = content.substring(i, j + 1)
                                if (candidate.contains("\"items\"")) return candidate
                                break
                            }
                        }
                    }
                }
            }
            if (depth == 0) {
                i += 1
                continue
            }
        }
        i++
    }
    return content.trim()
}

@Composable
fun AiTemplateStructure(
    items: List<TemplateItem>,
    maxHr: Int,
    zones: List<ZoneRange>,
    modifier: Modifier = Modifier,
    blockSurface: Color = Paper,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            when (item) {
                is TemplateItem.PhaseItem -> AiPhaseRow(item.phase, maxHr, zones)
                is TemplateItem.BlockItem -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(blockSurface)
                        .border(1.dp, Hairline, RoundedCornerShape(9.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(Loc.tr("重复循环"), fontSize = 11.sp, color = Ink2, modifier = Modifier.weight(1f))
                        Pill(Loc.tr("×{0} 轮", item.repeatCount), Ink2, CardBg2)
                    }
                    item.phases.forEach { phase -> AiPhaseRow(phase, maxHr, zones) }
                }
            }
        }
    }
}

@Composable
private fun AiPhaseRow(phase: TemplatePhase, maxHr: Int, zones: List<ZoneRange>) {
    val range = zoneRangeFor(phase.zone, zones)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(3.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(phase.zone.bandColor),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = Loc.tr(phase.name),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(formatMinSec(phase.durationSeconds), fontSize = 12.sp, color = Ink2, maxLines = 1)
            }
            Text(
                text = "${range.pctHrmax()} · ${range.bpmRange(maxHr)} bpm",
                fontSize = 11.sp,
                color = Ink2,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

/** Human-readable lines for the heart-rate zone changes the AI proposed, e.g. 高强度 80–95% → 75–100%. */
private fun aiZoneChangeLines(currentZones: List<ZoneRange>, parsed: TemplateImportParser.ParsedTemplate, maxHr: Int): List<String> {
    if (!parsed.hasZoneChanges) return emptyList()
    val before = normalizeZones(currentZones)
    val after = TemplateImportParser.applyZones(currentZones, parsed.zones)
    return after.mapNotNull { a ->
        val b = before.first { it.slot == a.slot }
        if (a.lowPct == b.lowPct && a.highPct == b.highPct) null
        else "${a.slot.hint} ${b.pctLabel()} → ${a.pctLabel()}（${a.bpmRange(maxHr)} bpm）"
    }
}

@Composable
fun AiTemplateCard(
    parsed: TemplateImportParser.ParsedTemplate,
    maxHr: Int,
    zones: List<ZoneRange>,
    onPreview: () -> Unit,
    onShowJson: () -> Unit,
) {
    val zoneLines = aiZoneChangeLines(zones, parsed, maxHr)
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(shape)
            .background(ZoneBlueBg)
            .border(1.dp, Color(0x4D378ADD), shape)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("✦", fontSize = 11.sp, color = ZoneBlueDark)
            Spacer(Modifier.width(5.dp))
            Text(
                text = Loc.tr("识别到训练模板"),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = ZoneBlueText,
                modifier = Modifier.weight(1f),
            )
            Pill(Loc.tr("可导入"), ZoneGreenDark, ZoneGreenBg)
        }
        Text(
            text = parsed.name,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            modifier = Modifier.padding(top = 5.dp),
        )
        Text(
            text = templateSummaryLine(parsed.items),
            fontSize = 11.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 1.dp),
        )
        if (zoneLines.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(ZoneAmberBg)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(Loc.tr("建议调整心率区间（默认不应用）"), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = ZoneAmberText)
                zoneLines.forEach { line ->
                    Text(line, fontSize = 10.5.sp, lineHeight = 15.sp, color = ZoneAmberText)
                }
            }
        }
        AiTemplateStructure(
            items = parsed.items,
            maxHr = maxHr,
            zones = zones,
            modifier = Modifier.padding(top = 7.dp),
            blockSurface = Paper,
        )
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AiBlueButton(Loc.tr("预览并导入"), onPreview, Modifier.weight(1f))
            AiOutlineButton(Loc.tr("查看 JSON"), onShowJson, Modifier.weight(1f))
        }
    }
}

// ---------------------------------------------------------------------------
// Dialogs
// ---------------------------------------------------------------------------

@Composable
fun AiDialogCard(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .heightIn(max = 580.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Paper)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            content = content,
        )
    }
}

@Composable
fun AiConfirmDialog(
    prompt: AiPreparedPrompt,
    confirmEnabled: Boolean,
    onToggleConfirm: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    AiDialogCard(onDismiss = onCancel) {
        Text(Loc.tr("发送到 DeepSeek API？"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Text(
            text = Loc.tr("将把下面的文字摘要发给 DeepSeek API；按 token 计费，费用以开放平台账单为准。"),
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 4.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 9.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(CardBg)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(Loc.tr("会发送"), fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Ink)
            prompt.fields.forEach { field ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = field.label,
                        fontSize = 11.5.sp,
                        color = Ink2,
                        modifier = Modifier.width(52.dp),
                    )
                    Text(
                        text = field.value,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = Ink,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 7.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(CardBg2)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Text(
                text = Loc.tr("不会发送：手机号 / 账号、姓名、位置、通讯录、设备标识。"),
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = ZoneGreenDark,
            )
            Text(
                text = Loc.tr("回复由 AI 生成，仅供参考，不构成医疗建议。"),
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = ZoneAmberText,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = Loc.tr("发送训练数据前都确认"),
                fontSize = 12.sp,
                color = Ink,
                modifier = Modifier.weight(1f),
            )
            ToggleSwitch(checked = confirmEnabled, onCheckedChange = onToggleConfirm)
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AiOutlineButton(Loc.tr("取消"), onCancel, Modifier.weight(1f))
            AiBlueButton(
                text = if (prompt.actionLabel.contains("定制") || prompt.actionLabel.contains("设计") || prompt.actionLabel.contains("模板")) Loc.tr("发送并生成") else Loc.tr("发送并分析"),
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun AiImportPreviewDialog(
    parsed: TemplateImportParser.ParsedTemplate,
    maxHr: Int,
    zones: List<ZoneRange>,
    onCancel: () -> Unit,
    onSave: (applyGlobalZones: Boolean) -> Unit,
) {
    val items = parsed.items
    var applyGlobalZones by remember(parsed) { mutableStateOf(false) }
    val zoneLines = aiZoneChangeLines(zones, parsed, maxHr)
    val effectiveZones = if (applyGlobalZones) TemplateImportParser.applyZones(zones, parsed.zones) else zones
    val phases = countTemplatePhases(items)
    val rounds = templateTotalRounds(items)
    val total = templateTotalSeconds(items)
    val durationByZone = flattenTemplate(items).groupingBy { it.zone }.fold(0) { seconds, phase -> seconds + phase.durationSeconds }
    val checkLine = buildString {
        append(Loc.tr("{0} 个阶段", phases))
        if (rounds > 0) append(Loc.tr(" · {0} 轮重复", rounds))
        durationByZone[ZoneSlot.AEROBIC]?.let { append(Loc.tr(" · 有氧阶段 {0}", formatMinSec(it))) }
        durationByZone[ZoneSlot.HARD]?.let { append(Loc.tr(" · 净高强度 {0}", formatMinSec(it))) }
        append(Loc.tr(" · 总时长 {0}", formatMinSec(total)))
    }
    AiDialogCard(onDismiss = onCancel) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Loc.tr("导入 AI 模板"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
            Pill(Loc.tr("已解析"), ZoneGreenDark, ZoneGreenBg)
        }
        Text(
            text = parsed.name,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = templateSummaryLine(items),
            fontSize = 11.5.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 1.dp),
        )
        AiTemplateStructure(
            items = items,
            maxHr = maxHr,
            zones = effectiveZones,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(CardBg)
                .padding(9.dp),
            blockSurface = Paper,
        )
        if (zoneLines.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ZoneAmberBg)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Loc.tr("同时更新全局心率区间"), fontSize = 11.sp, fontWeight = FontWeight.Medium, color = ZoneAmberText, modifier = Modifier.weight(1f))
                    ToggleSwitch(checked = applyGlobalZones, onCheckedChange = { applyGlobalZones = it })
                }
                Text(
                    Loc.tr("开启后影响其他模板；关闭则沿用当前设置。"),
                    fontSize = 11.sp,
                    color = ZoneAmberText,
                )
                zoneLines.forEach { line ->
                    Text(line, fontSize = 11.5.sp, lineHeight = 16.sp, color = ZoneAmberText)
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(CardBg)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Loc.tr("结构校验"), fontSize = 11.sp, color = Ink2, modifier = Modifier.weight(1f))
                Pill(Loc.tr("通过"), ZoneGreenDark, ZoneGreenBg)
            }
            Text(
                text = checkLine,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = Ink,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        Text(
            text = Loc.tr("保存后可在编辑页继续改；不会自动切换当前模板。"),
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AiOutlineButton(Loc.tr("取消"), onCancel, Modifier.weight(1f))
            AiBlueButton(Loc.tr("保存并打开编辑"), { onSave(applyGlobalZones && zoneLines.isNotEmpty()) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun AiSmallConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    danger: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AiDialogCard(onDismiss = onDismiss) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Text(
            text = message,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 5.dp),
        )
        Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AiOutlineButton(Loc.tr("取消"), onDismiss, Modifier.weight(1f))
            AiBlueButton(
                text = confirmText,
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                background = if (danger) ZoneRedDark else ZoneBlue,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// API key input
// ---------------------------------------------------------------------------

@Composable
fun AiKeyInput(
    value: String,
    onValueChange: (String) -> Unit,
    onPaste: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = Loc.tr("sk-… 粘贴你的 API Key"),
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CardBg)
            .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            cursorBrush = SolidColor(ZoneBlue),
            textStyle = TextStyle(fontSize = 13.sp, color = Ink, fontFamily = FontFamily.Monospace),
            modifier = Modifier.weight(1f).padding(vertical = 7.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            fontSize = 12.sp,
                            color = Ink3,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                        )
                    }
                    inner()
                }
            },
        )
        Text(
            text = Loc.tr("粘贴"),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = ZoneBlueDark,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onPaste)
                .padding(horizontal = 7.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun TestStateLine(testState: AiTestState) {
    when (testState) {
        is AiTestState.Testing -> Row(
            modifier = Modifier.padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.5.dp,
                color = ZoneBlue,
            )
            Spacer(Modifier.width(6.dp))
            Text(Loc.tr("正在测试连接…"), fontSize = 11.5.sp, color = Ink2)
        }
        is AiTestState.Ok -> Text(
            text = "✓ ${testState.message}",
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            color = ZoneGreenDark,
            modifier = Modifier.padding(top = 6.dp),
        )
        is AiTestState.Failed -> Text(
            text = "✕ ${testState.message}",
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            color = ZoneRedDark,
            modifier = Modifier.padding(top = 6.dp),
        )
        AiTestState.Idle -> Unit
    }
}

// ---------------------------------------------------------------------------
// A · First-run setup page (shown while no API key is configured)
// ---------------------------------------------------------------------------

@Composable
fun AiSetupPage(
    keyInput: String,
    onKeyInput: (String) -> Unit,
    testState: AiTestState,
    onSaveAndTest: () -> Unit,
    onPaste: () -> Unit,
    onOpenPlatform: () -> Unit,
) {
    val testing = testState is AiTestState.Testing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LogoTile(size = 32, glyphSize = 15)
            Column(modifier = Modifier.padding(start = 9.dp)) {
                Text(Loc.tr("AI 教练"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Text(Loc.tr("原生对话 · 直连 DeepSeek API"), fontSize = 11.sp, color = Ink2)
            }
        }

        Text(
            text = Loc.tr("先填一个 DeepSeek API Key"),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            modifier = Modifier.padding(top = 14.dp),
        )
        Text(
            text = Loc.tr("AI 分析、定制模板都由 DeepSeek 官方 API 完成，按 token 计费，费用在 DeepSeek 开放平台结算。"),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 4.dp),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(CardBg)
                .padding(11.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                StepBadge("1")
                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(Loc.tr("去开放平台创建 API Key"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink)
                    Text(
                        text = "platform.deepseek.com ↗",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = ZoneBlueDark,
                        modifier = Modifier
                            .padding(top = 3.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onOpenPlatform)
                            .padding(vertical = 2.dp),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 9.dp).height(1.dp).background(Hairline))
            Row(verticalAlignment = Alignment.Top) {
                StepBadge("2")
                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(Loc.tr("粘贴到下面，点保存并测试"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink)
                    Text(
                        text = Loc.tr("在开放平台充值后按量扣费"),
                        fontSize = 11.5.sp,
                        color = Ink2,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }

        Text(
            text = "API Key",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Ink,
            modifier = Modifier.padding(top = 13.dp, bottom = 5.dp),
        )
        AiKeyInput(value = keyInput, onValueChange = onKeyInput, onPaste = onPaste)
        TestStateLine(testState)
        Text(
            text = Loc.tr("默认 deepseek-flash（快、省钱、支持内置联网）；之后可在设置里换 deepseek-v4-pro 或开深度思考。"),
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 6.dp),
        )

        Spacer(Modifier.height(14.dp))
        AiBlueButton(
            text = if (testing) Loc.tr("正在测试连接…") else Loc.tr("保存并测试连接"),
            onClick = onSaveAndTest,
            modifier = Modifier.fillMaxWidth(),
            enabled = !testing,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ZoneBlueBg)
                .padding(horizontal = 11.dp, vertical = 9.dp),
        ) {
            Text(Loc.tr("Key 只保存在这台手机上，不会上传到其他地方。"), fontSize = 11.5.sp, lineHeight = 17.sp, color = ZoneBlueText)
            Text(
                text = Loc.tr("只有你点「发送」后，对应内容才会发给 DeepSeek API。"),
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = ZoneBlueText,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        Text(
            text = Loc.tr("不配 API 也能正常用训练、模板和历史记录；配好后再回来聊。"),
            fontSize = 11.sp,
            color = Ink3,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp),
        )
    }
}

@Composable
private fun StepBadge(n: String) {
    Box(
        modifier = Modifier.size(18.dp).clip(CircleShape).background(ZoneBlueBg),
        contentAlignment = Alignment.Center,
    ) {
        Text(n, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = ZoneBlueDark)
    }
}

// ---------------------------------------------------------------------------
// G · History page
// ---------------------------------------------------------------------------

@Composable
fun AiHistoryPage(
    conversations: List<AiConversation>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClearAll: () -> Unit,
    onNew: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        AiTopBar(
            title = Loc.tr("历史对话"),
            onBack = onBack,
            actions = if (conversations.isEmpty()) emptyList() else listOf(
                (if (editing) Loc.tr("完成") else Loc.tr("编辑")) to { editing = !editing },
            ),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            if (conversations.isEmpty()) {
                Text(
                    text = Loc.tr("还没有对话记录\n完成训练后点「AI 分析」，或在 AI 教练里直接提问"),
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = Ink2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 60.dp),
                )
            } else {
                val grouped = conversations.groupBy { dayGroupLabel(it.updatedAt) }
                grouped.forEach { (label, items) ->
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink3,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp, start = 2.dp),
                    )
                    items.forEach { conv ->
                        HistoryCard(
                            conversation = conv,
                            editing = editing,
                            onOpen = { onOpen(conv.id) },
                            onDelete = { onDelete(conv.id) },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardBg)
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                ) {
                    Text(Loc.tr("· 对话只保存在这台手机上，删 App 会一起清空"), fontSize = 11.sp, lineHeight = 17.sp, color = Ink2)
                    Text(Loc.tr("· 新对话从聊天页右上角「新对话」开始"), fontSize = 11.sp, lineHeight = 17.sp, color = Ink2)
                    Text(Loc.tr("· 点「编辑」后每条右侧出现删除；可一键清空"), fontSize = 11.sp, lineHeight = 17.sp, color = Ink2)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (editing && conversations.isNotEmpty()) {
                AiOutlineButton(
                    text = Loc.tr("清空全部对话"),
                    onClick = { showClearDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    color = ZoneRedDark,
                    borderColor = Color(0x66A32D2D),
                )
            } else {
                AiOutlineButton(
                    text = Loc.tr("＋ 新对话"),
                    onClick = onNew,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showClearDialog) {
        AiSmallConfirmDialog(
            title = Loc.tr("清空全部对话？"),
            message = Loc.tr("本机上保存的 {0} 条 AI 对话会被删除，无法恢复。", conversations.size),
            confirmText = Loc.tr("清空"),
            danger = true,
            onConfirm = {
                showClearDialog = false
                editing = false
                onClearAll()
            },
            onDismiss = { showClearDialog = false },
        )
    }
}

@Composable
private fun HistoryCard(
    conversation: AiConversation,
    editing: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardBg)
            .clickable(enabled = !editing, onClick = onOpen)
            .padding(11.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = conversation.title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            if (editing) {
                Text(
                    text = Loc.tr("删除"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = ZoneRedDark,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onDelete)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            } else {
                Text(formatClockTime(conversation.updatedAt), fontSize = 11.sp, color = Ink3)
            }
        }
        val preview = conversation.previewText()
        if (preview.isNotBlank()) {
            Text(
                text = preview,
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = Ink2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (!editing) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (conversation.importedTemplate) {
                    Pill(Loc.tr("已导入模板"), ZoneGreenDark, ZoneGreenBg)
                } else if (conversation.totalTokens > 0) {
                    Text("${formatTokenCount(conversation.totalTokens)} tokens", fontSize = 11.sp, color = Ink3)
                }
                Spacer(Modifier.weight(1f))
                Text(Loc.tr("继续 ›"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ZoneBlueDark)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// H · AI settings page
// ---------------------------------------------------------------------------

@Composable
fun AiSettingsPage(
    settings: AiSettings,
    usage: AiUsage,
    testState: AiTestState,
    onBack: () -> Unit,
    onSaveKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onRetest: () -> Unit,
    onResetTest: () -> Unit,
    onModel: (String) -> Unit,
    onThinking: (Boolean) -> Unit,
    onConfirmBeforeSend: (Boolean) -> Unit,
    onWebSearch: (Boolean) -> Unit,
    onLocalData: (Boolean) -> Unit,
    onAutoAttach: (Boolean) -> Unit,
    onClearUsage: () -> Unit,
    onOpenPlatform: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var editingKey by remember { mutableStateOf(!settings.hasKey) }
    var keyInput by remember { mutableStateOf("") }
    var showClearKeyDialog by remember { mutableStateOf(false) }

    LaunchedEffect(testState) {
        if (testState is AiTestState.Ok) {
            editingKey = false
            keyInput = ""
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AiTopBar(title = Loc.tr("AI 设置"), onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            // --- API Key card ---
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardBg).padding(11.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("DeepSeek API Key", fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
                    if (settings.hasKey && settings.lastTestOk == true) {
                        Pill(Loc.tr("已连接"), ZoneGreenDark, ZoneGreenBg)
                    } else if (settings.hasKey && settings.lastTestOk == false) {
                        Pill(Loc.tr("测试失败"), ZoneRedDark, Color(0xFFFCEBEB))
                    } else {
                        Pill(if (settings.hasKey) Loc.tr("未测试") else Loc.tr("未配置"), Ink2, CardBg2)
                    }
                }
                if (settings.hasKey && !editingKey) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 7.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(CardBg2)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = maskApiKey(settings.apiKey),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Ink,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = Loc.tr("更换"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = ZoneBlueDark,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    keyInput = ""
                                    onResetTest()
                                    editingKey = true
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        Text(
                            text = Loc.tr("清除"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = ZoneRedDark,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showClearKeyDialog = true }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        text = when {
                            settings.lastTestOk == true ->
                                Loc.tr("上次测试成功 · {0} · Key 只保存在本机", formatHistoryTime(settings.lastTestAt))
                            settings.lastTestOk == false ->
                                Loc.tr("上次测试失败 · {0} · 请检查 Key 或网络", formatHistoryTime(settings.lastTestAt))
                            else -> Loc.tr("尚未测试连接 · Key 只保存在本机")
                        },
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = Ink2,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Text(
                        text = Loc.tr("重新测试连接"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = ZoneBlueDark,
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onRetest)
                            .padding(horizontal = 2.dp, vertical = 3.dp),
                    )
                } else {
                    Spacer(Modifier.height(7.dp))
                    AiKeyInput(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        onPaste = {
                            val pasted = readClipboard(context)
                            if (!pasted.isNullOrBlank()) keyInput = pasted.trim()
                        },
                    )
                    TestStateLine(testState)
                    Spacer(Modifier.height(9.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiBlueButton(
                            text = if (testState is AiTestState.Testing) Loc.tr("正在测试…") else Loc.tr("保存并测试"),
                            onClick = { onSaveKey(keyInput) },
                            modifier = Modifier.weight(1f),
                            enabled = testState !is AiTestState.Testing,
                        )
                        if (settings.hasKey) {
                            AiOutlineButton(
                                text = Loc.tr("取消"),
                                onClick = {
                                    editingKey = false
                                    keyInput = ""
                                    onResetTest()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // --- Model card ---
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardBg).padding(11.dp),
            ) {
                Text(Loc.tr("模型"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Ink)
                Spacer(Modifier.height(5.dp))
                ModelOption(
                    selected = settings.model == AiModels.FLASH,
                    name = AiModels.FLASH,
                    badge = Loc.tr("推荐"),
                    badgeFg = ZoneBlueDark,
                    badgeBg = Paper,
                    trailing = "",
                    description = Loc.tr("快、便宜；支持内置联网搜索与本地查询，日常分析、总结与定制够用"),
                    onClick = { onModel(AiModels.FLASH) },
                )
                Spacer(Modifier.height(4.dp))
                ModelOption(
                    selected = settings.model == AiModels.PRO,
                    name = AiModels.PRO,
                    badge = "",
                    badgeFg = Ink2,
                    badgeBg = CardBg2,
                    trailing = Loc.tr("更强 · 更贵"),
                    description = Loc.tr("复杂计划、需要更强推理时再选；暂不支持内置联网（开着联网时会自动改用 flash 发这一条）"),
                    onClick = { onModel(AiModels.PRO) },
                )
                Box(Modifier.fillMaxWidth().padding(vertical = 9.dp).height(1.dp).background(Hairline))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(Loc.tr("深度思考"), fontSize = 13.sp, color = Ink)
                        Text(
                            text = Loc.tr("先推理再回答：更慢、token 更多；回复里可展开「思考过程」"),
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = Ink2,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    ToggleSwitch(checked = settings.thinkingEnabled, onCheckedChange = onThinking)
                }
                Text(
                    text = Loc.tr("切换后从下一条消息开始生效"),
                    fontSize = 11.sp,
                    color = Ink3,
                    modifier = Modifier.padding(top = 7.dp),
                )
            }

            // --- Web search & local data card ---
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardBg).padding(11.dp),
            ) {
                Text(Loc.tr("联网与本地数据"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Ink)
                Spacer(Modifier.height(5.dp))
                SettingsToggleRow(
                    title = Loc.tr("🌐 联网搜索"),
                    description = Loc.tr("用 DeepSeek 内置搜索：AI 自己决定要不要搜，回答带来源。不需要额外 Key，工具本身不额外收费（搜索内容会多花一点 token）；对定制模板、分析、追问都生效。"),
                    checked = settings.webSearchEnabled,
                    onCheckedChange = onWebSearch,
                )
                Box(Modifier.fillMaxWidth().padding(vertical = 9.dp).height(1.dp).background(Hairline))
                SettingsToggleRow(
                    title = Loc.tr("📊 读取本地训练记录"),
                    description = Loc.tr("默认关闭。开启后允许 AI 查询这台手机上的历史训练与详情（在本地执行，只把查到的文字摘要发给 DeepSeek）。"),
                    checked = settings.localDataEnabled,
                    onCheckedChange = onLocalData,
                )
                Box(Modifier.fillMaxWidth().padding(vertical = 9.dp).height(1.dp).background(Hairline))
                SettingsToggleRow(
                    title = Loc.tr("📎 自动附带档案与最近摘要"),
                    description = Loc.tr("默认关闭。开启后每次提问附带：年龄、最大心率、当前区间、现有模板名、最近 5 次训练一行摘要（约 300–400 tokens）。"),
                    checked = settings.autoAttachEnabled,
                    onCheckedChange = onAutoAttach,
                )
                Text(
                    text = Loc.tr("发送边界：普通聊天默认只发你的消息和当前基础状态；跟练检查点会发当前训练上下文；点「AI 分析」才会发所选记录。"),
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = Ink3,
                    modifier = Modifier.padding(top = 7.dp),
                )
                if (settings.webSearchEnabled && settings.model != AiModels.FLASH) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ZoneAmberBg)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = Loc.tr("内置联网只支持 deepseek-flash"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ZoneAmberText,
                        )
                        Text(
                            text = Loc.tr("当前模型 {0} 不支持内置搜索。开着联网时会自动用 deepseek-flash 发这一条，或直接切到它。", settings.model),
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = ZoneAmberText,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Text(
                            text = Loc.tr("切换到 deepseek-flash"),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = ZoneBlueDark,
                            modifier = Modifier
                                .padding(top = 5.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Paper)
                                .clickable { onModel(AiModels.FLASH) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            // --- Confirm switch ---
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardBg).padding(11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(Loc.tr("发送训练数据前确认"), fontSize = 13.sp, color = Ink)
                    Text(
                        text = Loc.tr("每次点「分析 / 总结 / 定制」先列明将发送的字段与计费提示"),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = Ink2,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                ToggleSwitch(checked = settings.confirmBeforeSend, onCheckedChange = onConfirmBeforeSend)
            }

            // --- Usage card ---
            val now = System.currentTimeMillis()
            val tokens30 = usage.tokensLast30Days(now).toInt()
            val requests30 = usage.requestsLast30Days(now)
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardBg).padding(11.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Loc.tr("本机累计用量"), fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
                    if (usage.requests > 0) {
                        Text(
                            text = Loc.tr("清空"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = ZoneBlueDark,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onClearUsage)
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
                    Text(
                        text = formatTokenCount(tokens30),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                        maxLines = 1,
                    )
                    Text(
                        text = Loc.tr(" tokens · 近 30 天"),
                        fontSize = 11.sp,
                        color = Ink2,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
                Text(
                    text = Loc.tr("{0} 次请求 · 仅本机统计；实际费用以开放平台账单为准", requests30),
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 3.dp),
                )
                Text(
                    text = Loc.tr("打开 DeepSeek 开放平台 ↗"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = ZoneBlueDark,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenPlatform)
                        .padding(vertical = 2.dp),
                )
            }

            // --- Privacy card ---
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardBg).padding(11.dp),
            ) {
                Text(Loc.tr("数据与隐私"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Ink)
                Text(
                    text = Loc.tr("· 对话记录保存在本机，可到「历史对话」删除"),
                    fontSize = 11.5.sp,
                    lineHeight = 18.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = Loc.tr("· API Key 与训练数据只发往 DeepSeek API（api.deepseek.com）"),
                    fontSize = 11.5.sp,
                    lineHeight = 18.sp,
                    color = Ink2,
                )
                Text(
                    text = Loc.tr("· 联网搜索的关键词由 DeepSeek 服务端处理；本地查询在手机上执行，只发送摘要"),
                    fontSize = 11.5.sp,
                    lineHeight = 18.sp,
                    color = Ink2,
                )
                Text(
                    text = Loc.tr("· AI 建议仅供参考，不构成医疗建议"),
                    fontSize = 11.5.sp,
                    lineHeight = 18.sp,
                    color = Ink2,
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showClearKeyDialog) {
        AiSmallConfirmDialog(
            title = Loc.tr("清除 API Key？"),
            message = Loc.tr("清除后 AI 分析和定制模板将不可用，直到重新填写 Key。对话记录不受影响。"),
            confirmText = Loc.tr("清除"),
            danger = true,
            onConfirm = {
                showClearKeyDialog = false
                editingKey = true
                keyInput = ""
                onClearKey()
            },
            onDismiss = { showClearKeyDialog = false },
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 13.sp, color = Ink)
            Text(
                text = description,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = Ink2,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        ToggleSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ModelOption(
    selected: Boolean,
    name: String,
    badge: String,
    badgeFg: Color,
    badgeBg: Color,
    trailing: String,
    description: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Paper else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(modifier = Modifier.padding(top = 1.dp)) { RadioDot(selected = selected) }
        Column(modifier = Modifier.weight(1f).padding(start = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (badge.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Pill(badge, badgeFg, badgeBg)
                }
                if (trailing.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(trailing, fontSize = 11.sp, color = Ink3, maxLines = 1)
                }
            }
            Text(
                text = description,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = Ink2,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
