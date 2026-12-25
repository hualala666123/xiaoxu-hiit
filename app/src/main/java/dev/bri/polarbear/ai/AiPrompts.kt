package dev.bri.polarbear.ai

import dev.bri.polarbear.data.model.EcgRecord
import dev.bri.polarbear.ecg.EcgAnalysis
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.data.model.WorkoutSessionWithDetails
import dev.bri.polarbear.util.formatDateTimeFull
import dev.bri.polarbear.util.formatHistoryTime
import dev.bri.polarbear.util.Loc
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.util.sessionStatusText
import dev.bri.polarbear.workout.HrPoint
import dev.bri.polarbear.workout.TEMPLATE_PHASE_MAX_SECONDS
import dev.bri.polarbear.workout.TEMPLATE_PHASE_MIN_SECONDS
import dev.bri.polarbear.workout.WorkoutTemplate
import dev.bri.polarbear.workout.ZoneBand
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.isFinishedPhaseStatus
import dev.bri.polarbear.workout.buildBands
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.normalizeZones
import dev.bri.polarbear.workout.zoneStaySeconds

/** One row shown in the "send to DeepSeek API?" confirmation dialog. */
data class AiConfirmField(val label: String, val value: String)

/**
 * Everything the UI needs before sending: the dialog fields plus the actual prompt text that will
 * be sent to the DeepSeek API. Nothing leaves the phone until the user confirms.
 */
data class AiPreparedPrompt(
    val actionLabel: String,
    val fields: List<AiConfirmField>,
    val prompt: String,
    /** Append to the open conversation instead of starting a fresh one (in-chat quick buttons). */
    val appendToCurrent: Boolean = false,
)

object AiPromptBuilder {

    private const val TEMPLATE_JSON_SAMPLE =
        "{\"name\":\"稳态有氧示例\",\"items\":[{\"type\":\"phase\",\"name\":\"热身\",\"durationSec\":300,\"zone\":\"easy\"},{\"type\":\"phase\",\"name\":\"有氧\",\"durationSec\":1800,\"zone\":\"aerobic\"},{\"type\":\"phase\",\"name\":\"冷身\",\"durationSec\":300,\"zone\":\"easy\"}]}"

    private fun modeLabel(s: WorkoutSession): String = when (s.mode) {
        "SMART" -> "智能心率模式"
        "AI" -> "AI 跟练模式"
        else -> "标准计时"
    }

    private fun isAdaptive(s: WorkoutSession): Boolean = s.mode == "SMART" || s.mode == "AI"

    private fun zonesOf(details: WorkoutSessionWithDetails): List<ZoneRange> {
        val fromSnapshots = details.zoneSnapshots
            .sortedBy { it.sortOrder }
            .mapNotNull { snap ->
                val slot = ZoneSlot.fromKey(snap.name)
                if (slot != null && snap.highPct > snap.lowPct) ZoneRange(slot, snap.lowPct, snap.highPct) else null
            }
            .sortedBy { it.slot.ordinal }
        return if (fromSnapshots.size == ZoneSlot.entries.size) normalizeZones(fromSnapshots) else defaultZoneRanges()
    }

    private fun staysOf(details: WorkoutSessionWithDetails, bands: List<ZoneBand>): List<Int> {
        val samples = details.hrSamples
            .sortedBy { it.elapsedMs }
            .map { HrPoint((it.elapsedMs / 1000L).toInt(), it.bpm) }
        if (samples.isEmpty()) return emptyList()
        return zoneStaySeconds(samples, bands)
    }

    private fun effectiveMaxHr(s: WorkoutSession, settingMaxHr: Int): Int =
        s.maxHrUsed.takeIf { it > 0 } ?: settingMaxHr.takeIf { it > 0 } ?: 180

    /** "hiit" (hard/recovery intervals) | "aerobic" (steady-state only) | "mixed" | "easy". */
    private fun sessionKindOf(d: WorkoutSessionWithDetails): String {
        val zones = d.phaseRecords.mapNotNull { ZoneSlot.fromKey(it.zoneKey) }
        val hasHard = zones.any { it == ZoneSlot.HARD }
        val hasAerobic = zones.any { it == ZoneSlot.AEROBIC }
        return when {
            hasHard && hasAerobic -> "mixed"
            hasHard -> "hiit"
            hasAerobic -> "aerobic"
            else -> "easy"
        }
    }

    private fun sessionKindLabel(kind: String): String = when (kind) {
        "hiit" -> "HIIT 间歇训练"
        "aerobic" -> "稳态有氧训练"
        "mixed" -> "混合训练（HIIT 间歇 + 稳态有氧）"
        else -> "轻松训练（热身 / 冷身）"
    }

    private fun recentKindLabel(list: List<WorkoutSessionWithDetails>): String {
        val kinds = list.map { sessionKindOf(it) }.toSet()
        return when {
            kinds == setOf("hiit") -> " HIIT 训练"
            kinds == setOf("aerobic") -> "稳态有氧训练"
            kinds.any { it == "hiit" || it == "mixed" } && kinds.any { it == "aerobic" || it == "mixed" } ->
                "训练（含 HIIT 间歇与稳态有氧）"
            else -> "训练"
        }
    }

    fun analyzeSession(details: WorkoutSessionWithDetails, settingMaxHr: Int): AiPreparedPrompt {
        val kind = sessionKindOf(details)
        val prompt = buildString {
            append("请分析我这次训练记录（训练类型：${sessionKindLabel(kind)}），用中文回答。\n")
            append("【训练记录】\n")
            append(sessionBlock(details, settingMaxHr))
            append("\n请给出：\n")
            append(
                when (kind) {
                    "aerobic" -> "1) 这次稳态有氧的完成质量：有效在区时长、目标达成和心率控制是否合适；\n2) 哪个阶段需要调整（目标、最长时长、心率偏高或偏低）；\n3) 下一次训练的具体建议（模板、时长或心率区间怎么改）。\n"
                    "hiit" -> "1) 这次 HIIT 的完成质量、高强度强度是否合适；\n2) 哪几轮或哪个阶段需要调整（每轮用时、恢复、心率达标）；\n3) 下一次训练的具体建议（模板、时长或区间怎么改）。\n"
                    else -> "1) 这次训练（按记录里的训练类型分开看 HIIT 间歇与稳态有氧）完成质量、强度是否合适；\n2) 哪几轮或哪个阶段需要调整；\n3) 下一次训练的具体建议（模板、时长或区间怎么改）。\n"
                },
            )
            append("要求：简洁、分点回答，不做医学诊断。")
        }
        return AiPreparedPrompt("分析这次训练", sessionFields(details), prompt)
    }

    fun analyzeRecent(
        detailsList: List<WorkoutSessionWithDetails>,
        settingMaxHr: Int,
        age: Int,
    ): AiPreparedPrompt? {
        if (detailsList.isEmpty()) return null
        val list = detailsList.sortedByDescending { it.session.startedAt }
        val count = list.size
        val from = formatHistoryTime(list.last().session.startedAt)
        val to = formatHistoryTime(list.first().session.startedAt)
        val fields = listOf(
            AiConfirmField("记录数", "最近 $count 次（$from – $to）"),
            AiConfirmField("每次内容", "模板、结果、心率、区间停留、高强度达标、每轮用时"),
            AiConfirmField("个人参数", "年龄 $age 岁 · 最大心率 $settingMaxHr bpm"),
        )
        val prompt = buildString {
            append("请帮我总结我最近 $count 次${recentKindLabel(list)}（按时间从新到旧），用中文回答。\n")
            append("【个人参数】年龄 $age 岁，当前最大心率设置 $settingMaxHr bpm。\n")
            list.forEachIndexed { idx, d ->
                append("\n[${idx + 1}]\n")
                append(sessionBlock(d, settingMaxHr))
            }
            append("\n请给出：\n")
            append("1) 整体趋势（按每条记录的训练类型分别看：HIIT 看完成度、每轮用时与恢复，稳态有氧看有效在区达成与心率控制）；\n")
            append("2) 训练量和强度是否合适、有没有过度训练迹象；\n")
            append("3) 下一步建议（模板选择、每周频率、区间或恢复参数调整）。\n")
            append("要求：简洁、分点回答，不做医学诊断。")
        }
        return AiPreparedPrompt("总结最近 $count 次训练", fields, prompt)
    }

    private const val ECG_WAVEFORM_SECONDS = 20
    private const val ECG_WAVEFORM_MAX_POINTS = 1300
    private const val ECG_RR_MAX = 600

    /** First N seconds of the raw waveform, decimated to ~65 Hz, one line per second (µV). */
    private fun buildEcgWaveformText(samples: IntArray, sampleRate: Int): String {
        if (samples.isEmpty() || sampleRate <= 0) return ""
        val secs = (samples.size / sampleRate).coerceIn(1, ECG_WAVEFORM_SECONDS)
        val window = (secs * sampleRate).coerceAtMost(samples.size)
        val stride = ((window + ECG_WAVEFORM_MAX_POINTS - 1) / ECG_WAVEFORM_MAX_POINTS).coerceAtLeast(1)
        val effRate = sampleRate.toDouble() / stride
        val sb = StringBuilder()
        sb.append("前 $secs 秒原始波形，每 $stride 个采样点取 1 点（约 ${String.format(java.util.Locale.US, "%.0f", effRate)} Hz），单位 µV，每行 1 秒：\n")
        for (sec in 0 until secs) {
            val from = sec * sampleRate
            val to = ((sec + 1) * sampleRate).coerceAtMost(window)
            sb.append(sec).append("s: ")
            var first = true
            var i = from
            while (i < to) {
                if (!first) sb.append(',')
                sb.append(samples[i])
                first = false
                i += stride
            }
            sb.append('\n')
        }
        return sb.toString().trimEnd()
    }

    private fun buildEcgRrText(rr: IntArray): String {
        if (rr.isEmpty()) return "未能从波形中稳定检出逐拍间期。"
        val shown = if (rr.size > ECG_RR_MAX) rr.copyOfRange(rr.size - ECG_RR_MAX, rr.size) else rr
        val header = if (rr.size > ECG_RR_MAX) {
            "共检出 ${rr.size} 个，以下为最近 $ECG_RR_MAX 个（按时间顺序，ms）：\n"
        } else {
            "共检出 ${rr.size} 个（按时间顺序，ms）：\n"
        }
        return header + shown.joinToString(",")
    }

    private fun ecgQualityText(quality: String): String = when (quality) {
        "GOOD" -> "信号良好"
        "FAIR" -> "信号一般"
        "POOR" -> "信号较差"
        else -> "未知"
    }

    /**
     * Raw-data payload shared by the one-shot AI summary and the conversational AI coach: local
     * metrics, the first 20 s of the raw waveform (decimated to ~65 Hz, µV) and beat-to-beat RR
     * intervals. The full 130 Hz file stays on the phone.
     */
    fun ecgRawDataBlock(record: EcgRecord, samples: IntArray = IntArray(0)): String {
        val duration = formatMinSec((record.durationMs / 1000L).toInt().coerceAtLeast(0))
        val avg = record.avgHr?.toString() ?: "—"
        val min = record.minHr?.toString() ?: "—"
        val max = record.maxHr?.toString() ?: "—"
        val rmssd = record.rmssdMs?.let { String.format(java.util.Locale.US, "%.0f", it) } ?: "—"
        val sdnn = record.sdnnMs?.let { String.format(java.util.Locale.US, "%.0f", it) } ?: "—"
        val noise = record.noisePct?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—"
        val irregular = record.irregularPct?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—"
        val quality = ecgQualityText(record.quality)
        val timeText = formatHistoryTime(record.startedAt)
        val waveformText = buildEcgWaveformText(samples, record.sampleRate)
        val rrText = buildEcgRrText(EcgAnalysis.rrIntervals(samples, record.sampleRate))
        return buildString {
            append("【记录信息】\n")
            append("- 时间：$timeText；时长：$duration；采样率 ${record.sampleRate} Hz；采样点 ${record.sampleCount}；检出心搏 ${record.beatCount} 次\n")
            append("- 信号质量：$quality；噪声/伪差占比 $noise%；节律不齐比例 $irregular%\n")
            append("- 心率：平均 $avg bpm；最低 $min bpm；最高 $max bpm\n")
            append("- HRV（参考）：RMSSD $rmssd ms；SDNN $sdnn ms\n")
            append("以上指标由 App 在本地从原始波形计算得出。下面附上从原始数据整理的逐点波形与逐拍 RR 间期，请结合它们分析节律、波形形态（如 QRS 是否规整、有无明显伪差/基线漂移）与心率变异；完整的 130 Hz 原始文件保存在手机上，未上传。\n")
            append("\n【原始波形（µV）】\n")
            append(if (waveformText.isBlank()) "原始波形文件缺失，无法附上逐点波形。\n" else waveformText + "\n")
            append("\n【逐拍 RR 间期（ms，已剔除明显伪差）】\n")
            append(rrText).append("\n")
        }
    }

    /** Initial message for a conversational ECG interpretation with the AI coach. */
    fun analyzeEcg(record: EcgRecord, samples: IntArray = IntArray(0)): AiPreparedPrompt {
        val duration = formatMinSec((record.durationMs / 1000L).toInt().coerceAtLeast(0))
        val avg = record.avgHr?.toString() ?: "—"
        val min = record.minHr?.toString() ?: "—"
        val max = record.maxHr?.toString() ?: "—"
        val rmssd = record.rmssdMs?.let { String.format(java.util.Locale.US, "%.0f", it) } ?: "—"
        val sdnn = record.sdnnMs?.let { String.format(java.util.Locale.US, "%.0f", it) } ?: "—"
        val noise = record.noisePct?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—"
        val irregular = record.irregularPct?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—"
        val quality = ecgQualityText(record.quality)
        val timeText = formatHistoryTime(record.startedAt)
        val waveformSecs = if (samples.isEmpty()) 0 else (samples.size / record.sampleRate).coerceIn(1, ECG_WAVEFORM_SECONDS)
        val fields = listOf(
            AiConfirmField("记录时间", timeText),
            AiConfirmField("时长与采样", "$duration · ${record.sampleRate} Hz · ${record.sampleCount} 个采样点 · 检出 ${record.beatCount} 次心搏"),
            AiConfirmField("信号质量", "$quality · 噪声/伪差 $noise% · 节律不齐 $irregular%"),
            AiConfirmField("心率", "平均 $avg · 最低 $min · 最高 $max bpm"),
            AiConfirmField("HRV", "RMSSD $rmssd ms · SDNN $sdnn ms"),
            AiConfirmField(
                "上传内容",
                if (samples.isEmpty()) "本地指标（原始波形文件缺失，无法附波形）"
                else "本地指标 + 前 $waveformSecs 秒原始波形（约 65 Hz 抽取）+ 逐拍 RR 间期；不上传完整 130 Hz 原始文件",
            ),
        )
        val prompt = buildString {
            append("请解读我这段安静状态下用 Polar H10 胸带记录的单导联心电图（ECG），用中文回答。\n")
            append(ecgRawDataBlock(record, samples))
            append("\n请先给出整体解读：\n")
            append("1) 信号是否可靠、这段记录整体是否平稳；\n")
            append("2) 心率与 HRV 指标在安静状态下说明什么；\n")
            append("3) 有没有需要留意的地方（例如节律不齐、噪声偏高、心率偏快/偏慢），建议复测还是咨询医生；\n")
            append("4) 用一句话说明这只是训练与恢复参考，不构成医疗诊断。\n")
            append("之后我会继续追问，请结合这次记录回答。要求：结论先行、分点简洁回答，不做医学诊断。")
        }
        return AiPreparedPrompt(Loc.tr("分析这次心电图"), fields, prompt)
    }

    fun customTemplate(
        age: Int,
        maxHr: Int,
        zones: List<ZoneRange>,
        templates: List<WorkoutTemplate>,
        recent: List<WorkoutSessionWithDetails>,
        followUp: Boolean = false,
    ): AiPreparedPrompt {
        val safeZones = normalizeZones(zones)
        val zoneText = safeZones.joinToString("、") { "${it.pctLabel()}（${it.slot.hint}）" }
        val templateNames = templates.joinToString("、") { it.name }.ifBlank { "暂无" }
        val recentList = recent.sortedByDescending { it.session.startedAt }.take(5)
        val fields = listOf(
            AiConfirmField("个人参数", "年龄 $age 岁 · 最大心率 $maxHr bpm"),
            AiConfirmField("心率区间", safeZones.joinToString(" / ") { it.pctLabel() }),
            AiConfirmField("现有模板", templateNames),
            AiConfirmField("最近训练", if (recentList.isEmpty()) "暂无记录" else "最近 ${recentList.size} 次摘要"),
        )
        val prompt = buildString {
            if (followUp) {
                append("请结合我们上面的对话和我的情况，帮我设计一个训练模板。")
            } else {
                append("请根据我的情况帮我定制一个训练模板。")
            }
            append("训练类型以我的要求为准；如果信息不足，先问我想做稳态有氧还是 HIIT，再生成。生成时先用 3–5 条说明设计思路，然后在回复最后附一个 json 代码块，字段名保持不变：\n")
            append(templateFormatRules())
            append("\n【我的情况】\n")
            append("年龄：$age 岁；最大心率：$maxHr bpm；心率区间：$zoneText。\n")
            append("现有模板：$templateNames\n")
            if (recentList.isEmpty()) {
                append("最近训练：暂无记录。\n")
            } else {
                append("最近训练：\n")
                recentList.forEachIndexed { idx, d ->
                    append("[${idx + 1}]\n")
                    append(sessionBlock(d, maxHr))
                }
            }
            append("我的目标是减脂和提升心肺，每周能练 2–3 次，每次 30–45 分钟。如果我还需要补充关节或运动基础信息，你可以先问我 1–2 个问题，再给出模板。")
        }
        return AiPreparedPrompt("定制训练模板", fields, prompt, appendToCurrent = followUp)
    }

    /** In-chat quick button "基于这次训练": continue the open conversation with the analysed session. */
    fun basedOnSessionTemplate(
        details: WorkoutSessionWithDetails,
        age: Int,
        maxHr: Int,
        zones: List<ZoneRange>,
        templates: List<WorkoutTemplate>,
        recent: List<WorkoutSessionWithDetails>,
    ): AiPreparedPrompt {
        val s = details.session
        val safeZones = normalizeZones(zones)
        val zoneText = safeZones.joinToString("、") { "${it.pctLabel()}（${it.slot.hint}）" }
        val templateNames = templates.joinToString("、") { it.name }.ifBlank { "暂无" }
        val recentList = recent.sortedByDescending { it.session.startedAt }.take(5)
        val fields = listOf(
            AiConfirmField("本次训练", "${s.templateName} · ${formatHistoryTime(s.startedAt)} · ${formatMinSec(s.durationSeconds)}"),
            AiConfirmField("个人参数", "年龄 $age 岁 · 最大心率 $maxHr bpm"),
            AiConfirmField("心率区间", safeZones.joinToString(" / ") { it.pctLabel() }),
            AiConfirmField("现有模板", templateNames),
            AiConfirmField("最近训练", if (recentList.isEmpty()) "暂无记录" else "最近 ${recentList.size} 次摘要"),
        )
        val prompt = buildString {
            append("请基于上面这次训练的分析，结合我的情况，帮我设计下一次适合的训练模板。先用 3–5 条说明为什么这样排，然后在回复最后附上一个可导入的 json 代码块（格式与规则见系统说明，字段名保持不变）：\n")
            append(templateFormatRules())
            append("\n【本次训练】\n")
            append(sessionBlock(details, maxHr))
            append("\n【我的情况】年龄 $age 岁；最大心率 $maxHr bpm；心率区间：$zoneText。\n")
            append("现有模板：$templateNames\n")
            if (recentList.isNotEmpty()) {
                append("最近训练（旧→新，简表）：\n")
                recentList.sortedBy { it.session.startedAt }.forEach { d -> append("- ${sessionBriefLine(d, maxHr)}\n") }
            }
            append("目标：减脂和提升心肺，每周 2–3 次、每次 30–45 分钟。")
        }
        return AiPreparedPrompt("基于这次训练设计模板", fields, prompt, appendToCurrent = true)
    }

    /** Rules & JSON shape for an importable template; shared by the template prompt and chat system prompt. */
    fun templateFormatRules(): String = buildString {
        append("```json\n")
        append(TEMPLATE_JSON_SAMPLE)
        append("\n```\n")
        append("规则：\n")
        append("- zone 只能是 easy（热身/冷身）、aerobic（稳态有氧）、recovery（间歇恢复）、hard（高强度）。用户要稳态有氧时用 easy → aerobic → easy，不自动加入高强度或间歇恢复；HIIT 则可用重复块，例如 {\"type\":\"block\",\"repeat\":4,\"phases\":[{\"name\":\"高强度\",\"durationSec\":60,\"zone\":\"hard\"},{\"name\":\"恢复\",\"durationSec\":120,\"zone\":\"recovery\"}]}。示例只展示结构，不代表用户必须选这类训练或照抄时长。\n")
        append("- durationSec 为整数秒（$TEMPLATE_PHASE_MIN_SECONDS–$TEMPLATE_PHASE_MAX_SECONDS），是单阶段的计划时长，不是智能/AI 跟练保证达到的有效在区时长；总时长含热身和冷身。repeat 为 1–60；items 最多 48 项、一个重复块最多 10 个阶段、至少一个阶段；总时长 3–180 分钟。\n")
        append("- 默认沿用用户当前心率区间，省略 zones；只有用户明确要求改区间时，才填写需要变更的区间，例如 \"zones\":{\"aerobic\":{\"low\":65,\"high\":75}}。easy/recovery/hard 使用 30–100 的整数百分比，low < high，合并后按 easy → recovery → hard 不交叉；aerobic 独立，允许与 recovery 重叠，范围 40–90。区间是全局设置，只有用户在导入时主动开启才会应用。\n")
        append("- 只要我的要求（时长、轮数、阶段结构、强度区间等）与常规不同，以我的要求为准，只要在规则范围内就照做；\n")
        append("- 阶段和模板名称使用当前回复语言；生成模板时，在说明之后仅附一个 json 代码块。")
    }

    /**
     * System prompt for the chat page. Built per request: includes the importable-template format,
     * the user's profile and a short recent-training digest so the model can design templates in
     * any conversation, use DeepSeek's built-in web search and query local training history.
     */
    fun chatSystemPrompt(
        age: Int,
        maxHr: Int,
        zones: List<ZoneRange>,
        templates: List<WorkoutTemplate>,
        recent: List<WorkoutSessionWithDetails>,
        totalSessions: Int,
        webEnabled: Boolean,
        localEnabled: Boolean,
        autoAttach: Boolean,
        today: String,
    ): String = buildString {
        append("你是「小栩HIIT」App 里的 AI 教练，擅长分析间歇训练和稳态有氧记录、总结趋势，以及按用户目标定制和调整训练模板。")
        append("分析或讨论某次训练时，先看记录里的「训练类型」：HIIT 间歇训练看高强度有效达标、每轮用时、恢复回落与 AI 调整；稳态有氧训练看有效在区时长 / 目标达成、心率控制与心率变化（只有心率、没有配速 / 功率时不要断定生理性心率漂移）；混合训练把 HIIT 间歇和稳态有氧两部分分开评价。不要把稳态有氧记录说成 HIIT，也不要用高强度轮次的标准评价有氧阶段。")
        append("请始终用 " + Loc.aiLanguageName() + " 回复用户，简洁回答、分点表述、结论先行（包括分析结论与模板说明；模板 JSON 的字段名保持英文）。不要做医学诊断；涉及疾病、胸痛、头晕等情况时建议就医。")
        append("今天是 $today。\n")

        append("\n【心电图记录（ECG）】\n")
        append("当用户发来心电图记录或讨论 ECG 时：首条消息会附上本地从单导联波形提取的指标（平均/最低/最高心率、RMSSD、SDNN、噪声/伪差占比、节律不齐比例、信号质量），以及从原始波形整理的逐点波形（µV，前 20 秒、约 65 Hz 抽取）和逐拍 RR 间期（ms）。请结合这些原始数据与指标分析节律、波形形态（如 QRS 是否规整、有无明显伪差/基线漂移）和心率变异；不要编造数据里没有的内容。单导联 ECG 与 AI 解读仅用于训练与恢复参考，不构成医疗诊断，不能替代医生或医院心电图检查；用户提到胸痛、心悸、晕厥等不适时，明确建议及时就医。\n")

        append("\n【可导入模板】\n")
        append("当用户要求你设计 / 定制 / 修改训练模板，或你给出一个完整可练的模板方案时，必须在回复最后附一个 ```json 代码块（格式与规则见下），App 会把它渲染成可导入的模板卡片；只讨论思路、给建议时不用附。在任何对话里都可以这样做（包括训练分析之后）。\n")
        append(templateFormatRules())
        append("\n")

        append("\n【工具】\n")
        if (webEnabled) {
            append("- 联网搜索：你可以使用内置联网搜索（deepseek_web_search）与阅读链接（deepseek_read_url）。遇到最新研究、指南、事实不确定、用户要求查资料或发来链接时，先搜索 / 阅读再回答；普通训练建议、闲聊不需要搜索。基于搜索回答时不要编造链接或来源；系统会自动在正文标注来源序号。\n")
        } else {
            append("- 联网搜索未开启：不要声称联网搜索过，也不要编造研究或来源。\n")
        }
        if (localEnabled) {
            append("- 本地训练数据：你可以调用工具读取用户手机上的训练记录——query_history（按天数 / 模板列出历史摘要）、get_session_detail（读取某一次训练的完整分阶段数据）、get_templates（用户档案与现有模板结构）。用户问自己的历史、对比、趋势、哪次最好 / 最差、某次为什么没达标时，先调用工具查真实记录再回答，不要编造；已经附在下面的数据不要重复查。\n")
        } else {
            append("- 本地训练记录查询未开启：你看不到用户的历史记录，被问到时直接说明。\n")
        }

        if (autoAttach) {
            val safeZones = normalizeZones(zones)
            append("\n【用户档案】\n")
            append("年龄 $age 岁；最大心率 $maxHr bpm；当前心率区间：")
            append(safeZones.joinToString("、") { "${it.pctLabel()}（${it.slot.hint}）" })
            append("。\n")
            append("现有模板：${templates.joinToString("、") { it.name }.ifBlank { "暂无" }}\n")
            append("训练记录：共 $totalSessions 条")
            if (recent.isNotEmpty()) {
                append("；最近 ${recent.size} 次（旧→新）：\n")
                recent.sortedBy { it.session.startedAt }.forEach { d -> append("- ${sessionBriefLine(d, maxHr)}\n") }
            } else {
                append("（暂无记录）。\n")
            }
        }
    }.trimEnd()

    /** Short one-line summary of a session for digests and tool results. */
    fun sessionBriefLine(d: WorkoutSessionWithDetails, settingMaxHr: Int): String {
        val s = d.session
        val date = formatHistoryTime(s.startedAt)
        val pct = if (s.highPlannedSeconds > 0) Math.round(s.highInZoneSeconds * 100f / s.highPlannedSeconds) else -1
        return buildString {
            append("$date ${s.templateName}（${modeLabel(s)}）${formatMinSec(s.durationSeconds)} ${sessionStatusText(s)}")
            if (pct >= 0) append(" 达标${pct}%")
            append(" 均${s.avgHr ?: "--"}/最高${s.maxHr ?: "--"}")
        }
    }

    /** Full multi-line data block for one session (same text used inside analysis prompts). */
    fun sessionDetailBlock(d: WorkoutSessionWithDetails, settingMaxHr: Int): String = sessionBlock(d, settingMaxHr)

    private fun sessionFields(d: WorkoutSessionWithDetails): List<AiConfirmField> {
        val s = d.session
        val maxHrTest = s.templateName.contains("最大心率测试")
        val planned = s.highPlannedSeconds
        val inZone = s.highInZoneSeconds
        val pct = if (planned > 0) Math.round(inZone * 100f / planned) else 0
        val fields = mutableListOf(
            AiConfirmField("模板", "${s.templateName}（${modeLabel(s)}）"),
            AiConfirmField("结果", "总时长 ${formatMinSec(s.durationSeconds)} · ${sessionStatusText(s)}"),
            AiConfirmField("心率", "平均 ${s.avgHr ?: "--"} · 最高 ${s.maxHr ?: "--"} bpm"),
            AiConfirmField("区间", "${buildBands(zonesOf(d), effectiveMaxHr(s, s.maxHrUsed)).size} 段停留时间与占比"),
        )
        if (maxHrTest) {
            fields += AiConfirmField("测试", "最大心率测试 · 本次最高 ${s.maxHr ?: "--"} bpm")
        } else if (planned > 0) {
            fields += AiConfirmField(
                "高强度",
                (if (isAdaptive(s)) "有效达标 " else "区间达标 ") +
                    "${formatMinSec(inZone)} / ${formatMinSec(planned)} · $pct%",
            )
        }
        if (isAdaptive(s)) {
            val hard = d.phaseRecords.filter {
                ZoneSlot.fromKey(it.zoneKey) == ZoneSlot.HARD && isFinishedPhaseStatus(it.completionStatus)
            }.sortedBy { it.sortOrder }
            val recovery = d.phaseRecords.filter {
                ZoneSlot.fromKey(it.zoneKey) == ZoneSlot.RECOVERY && isFinishedPhaseStatus(it.completionStatus)
            }
            val early = recovery.count { r ->
                val cap = if (r.targetEffectiveSeconds > 0) r.targetEffectiveSeconds else r.plannedDurationSeconds
                r.actualDurationSeconds < cap
            }
            if (hard.isNotEmpty()) {
                fields += AiConfirmField(
                    "每轮",
                    "${hard.size} 轮实际用时" +
                        if (recovery.isNotEmpty()) "、恢复提前 $early 次" else "",
                )
            }
            if (s.mode == "AI") {
                val adjusted = d.phaseRecords.count { it.aiAdjustSeconds != 0 }
                fields += AiConfirmField("AI 调整", "本次共 $adjusted 次（每轮目标 / 恢复上限）")
            }
            val aerobic = d.phaseRecords.filter {
                ZoneSlot.fromKey(it.zoneKey) == ZoneSlot.AEROBIC && isFinishedPhaseStatus(it.completionStatus)
            }
            if (aerobic.isNotEmpty()) {
                aerobic.groupBy { s.mode == "AI" && it.targetEffectiveSeconds == 0 }.forEach { (fixed, phases) ->
                    val eff = phases.sumOf { it.effectiveSeconds }
                    val target = phases.sumOf { it.targetEffectiveSeconds.takeIf { sec -> sec > 0 } ?: it.plannedDurationSeconds }
                    val actual = phases.sumOf { it.actualDurationSeconds }
                    fields += AiConfirmField("有氧", if (fixed) {
                        "固定时长 ${formatMinSec(actual)} / ${formatMinSec(target)} · 在区 ${formatMinSec(eff)}（仅复盘）"
                    } else {
                        "有效在区 ${formatMinSec(eff)} / 目标 ${formatMinSec(target)} · 实际用时 ${formatMinSec(actual)}"
                    })
                }
            }
        }
        return fields
    }

    /** Multi-line plain-text block for one session; used inside the prompts. */
    private fun sessionBlock(d: WorkoutSessionWithDetails, settingMaxHr: Int): String {
        val s = d.session
        val maxHrTest = s.templateName.contains("最大心率测试")
        val zones = zonesOf(d)
        val usedMaxHr = effectiveMaxHr(s, settingMaxHr)
        val bands = buildBands(zones, usedMaxHr)
        val stays = staysOf(d, bands)
        return buildString {
            append("模板：${s.templateName}（${modeLabel(s)}）\n")
            append("训练类型：${sessionKindLabel(sessionKindOf(d))}\n")
            if (s.templateSummary.isNotBlank()) append("结构：${s.templateSummary}\n")
            append("时间：${formatDateTimeFull(s.startedAt)}\n")
            append("完成：${sessionStatusText(s)} · 总时长 ${formatMinSec(s.durationSeconds)}\n")
            append("心率：平均 ${s.avgHr ?: "--"} bpm，最高 ${s.maxHr ?: "--"} bpm（当前最大心率设置 $settingMaxHr bpm）\n")
            if (stays.isNotEmpty() && stays.any { it > 0 } && s.durationSeconds > 0) {
                val parts = bands.indices.map { i ->
                    val sec = stays.getOrElse(i) { 0 }
                    val pct = Math.round(sec * 100f / s.durationSeconds)
                    "${bands[i].label} ${formatMinSec(sec)}（$pct%）"
                }
                append("各区间停留时间：${parts.joinToString("；")}\n")
            } else {
                append("各区间停留时间：无心率采样\n")
            }
            if (maxHrTest) {
                append("最大心率测试：本次最高心率 ${s.maxHr ?: "--"} bpm（这是场地测试记录，不用高强度区间达标率评价）\n")
            } else if (s.highPlannedSeconds > 0) {
                val pct = Math.round(s.highInZoneSeconds * 100f / s.highPlannedSeconds)
                append(
                    (if (isAdaptive(s)) "高强度有效达标：" else "高强度区间达标：") +
                        "${formatMinSec(s.highInZoneSeconds)} / ${formatMinSec(s.highPlannedSeconds)}（$pct%）\n",
                )
            }
            if (isAdaptive(s)) {
                val hard = d.phaseRecords.filter {
                    ZoneSlot.fromKey(it.zoneKey) == ZoneSlot.HARD && isFinishedPhaseStatus(it.completionStatus)
                }.sortedBy { it.sortOrder }
                if (hard.isNotEmpty()) {
                    val chips = hard.mapIndexed { i, r ->
                        "${r.blockRepIndex ?: (i + 1)}轮 ${formatMinSec(r.actualDurationSeconds)}"
                    }.joinToString("、")
                    append("每轮高强度实际用时（含等待补时）：$chips\n")
                }
                if (s.mode == "AI") {
                    val adjusted = hard.filter { it.aiAdjustSeconds != 0 }
                    if (adjusted.isNotEmpty()) {
                        val text = adjusted.joinToString("、") { r ->
                            val round = r.blockRepIndex ?: 1
                            if (r.aiAdjustSeconds > 0) "第${round}轮 +${r.aiAdjustSeconds}秒（追加）"
                            else "第${round}轮 ${r.aiAdjustSeconds}秒（提前收）"
                        }
                        append("AI 现场调整（高强度）：$text\n")
                    }
                }
                val recovery = d.phaseRecords.filter {
                    ZoneSlot.fromKey(it.zoneKey) == ZoneSlot.RECOVERY && isFinishedPhaseStatus(it.completionStatus)
                }
                if (recovery.isNotEmpty()) {
                    val early = recovery.filter {
                        val cap = if (it.targetEffectiveSeconds > 0) it.targetEffectiveSeconds else it.plannedDurationSeconds
                        it.actualDurationSeconds < cap
                    }
                    val avg = if (early.isNotEmpty()) {
                        "（平均 ${formatMinSec(early.sumOf { it.actualDurationSeconds } / early.size)}）"
                    } else {
                        ""
                    }
                    append("恢复：${early.size}/${recovery.size} 次提前结束$avg，${recovery.size - early.size} 次到上限自动开始\n")
                }
                val aerobic = d.phaseRecords.filter {
                    ZoneSlot.fromKey(it.zoneKey) == ZoneSlot.AEROBIC && isFinishedPhaseStatus(it.completionStatus)
                }
                if (aerobic.isNotEmpty()) {
                    aerobic.groupBy { s.mode == "AI" && it.targetEffectiveSeconds == 0 }.forEach { (fixed, phases) ->
                        val eff = phases.sumOf { it.effectiveSeconds }
                        val target = phases.sumOf { it.targetEffectiveSeconds.takeIf { sec -> sec > 0 } ?: it.plannedDurationSeconds }
                        val actual = phases.sumOf { it.actualDurationSeconds }
                        if (fixed) {
                            append("稳态有氧：固定时长 ${formatMinSec(actual)} / ${formatMinSec(target)}；在区 ${formatMinSec(eff)}，仅用于复盘。\n")
                        } else {
                            val pctA = if (target > 0) Math.round(eff * 100f / target) else 0
                            append("稳态有氧：有效在区 ${formatMinSec(eff)} / 目标 ${formatMinSec(target)}（$pctA%），实际用时 ${formatMinSec(actual)}；有氧与高强分开统计。\n")
                        }
                    }
                }
            }
        }
    }
}
