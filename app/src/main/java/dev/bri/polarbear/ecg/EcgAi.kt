package dev.bri.polarbear.ecg

import dev.bri.polarbear.ai.AiModels
import dev.bri.polarbear.ai.AiPromptBuilder
import dev.bri.polarbear.ai.DeepSeekClient
import dev.bri.polarbear.data.model.EcgRecord
import dev.bri.polarbear.util.Loc
import org.json.JSONObject

/**
 * One-shot AI summary of a single ECG record, stored on the record itself (title / body / basis).
 * Sends the same raw-data payload as the conversational AI coach: local metrics, the first 20 s
 * of the waveform (decimated to ~65 Hz) and beat-to-beat RR intervals. Independent from the AI
 * coach conversation; users can still tap "问 AI 教练" to ask follow-up questions.
 */
object EcgAi {

    data class Result(val title: String, val body: String, val basis: List<String>)

    private const val SYSTEM_PROMPT =
        "你是「小栩HIIT」App 里的心电数据分析助手。你会收到一段用 Polar H10 胸带记录的单导联心电图原始数据（本地指标、前 20 秒逐点波形 µV、逐拍 RR 间期）。" +
            "请只根据给出的数据做一次简洁总结，用简体中文，结论先行，分点表述。单导联心电与你的总结仅用于训练与恢复参考，不构成医疗诊断，不能替代医生或医院心电图检查；如数据提示明显异常或用户提到胸痛、心悸、晕厥等不适，明确建议及时就医。" +
            "只返回一个 JSON 对象，不要输出其他文字：{\"title\":\"不超过 16 字的标题\",\"body\":\"2–4 句总体结论\",\"basis\":[\"依据/留意点 1\",\"依据/留意点 2\",\"建议 1\"]}。" +
            "basis 为 2–5 条短句（每条不超过 40 字），可包含信号可靠性、心率/HRV 解读、需要留意的地方和建议。"

    fun buildMessages(record: EcgRecord, samples: IntArray): List<DeepSeekClient.Message> {
        val prompt = buildString {
            append("请总结下面这次心电图记录，按系统要求只返回 JSON。\n\n")
            append(AiPromptBuilder.ecgRawDataBlock(record, samples))
        }
        return listOf(
            DeepSeekClient.Message("system", SYSTEM_PROMPT),
            DeepSeekClient.Message("user", prompt),
        )
    }

    /** Runs one non-streaming completion and parses the JSON summary. Throws [DeepSeekException]. */
    suspend fun interpret(
        apiKey: String,
        model: String,
        record: EcgRecord,
        samples: IntArray,
    ): Pair<Result, DeepSeekClient.Usage> {
        val res = DeepSeekClient.complete(
            apiKey = apiKey,
            model = AiModels.safe(model),
            messages = buildMessages(record, samples),
            maxTokens = 900,
            connectTimeoutMs = 15_000,
            readTimeoutMs = 60_000,
        )
        return parseReply(res.content) to res.usage
    }

    /** Parses the model reply; accepts plain JSON, fenced JSON, or falls back to plain text. */
    fun parseReply(raw: String): Result {
        val text = raw.trim()
        val json = extractJsonObject(text)
        if (json != null) {
            val title = json.optString("title").trim()
            val body = json.optString("body").trim()
            val basis = mutableListOf<String>()
            val arr = json.optJSONArray("basis")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) basis += s
                }
            } else {
                json.optString("basis")
                    .split('\n', '；', ';')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { basis += it }
            }
            if (body.isNotEmpty()) {
                return Result(title.ifEmpty { Loc.tr("AI 解读") }, body, basis)
            }
            if (basis.isNotEmpty()) {
                return Result(title.ifEmpty { Loc.tr("AI 解读") }, basis.joinToString("\n"), basis)
            }
        }
        return Result(Loc.tr("AI 解读"), stripCodeFence(text).ifEmpty { Loc.tr("AI 没有返回内容") }, emptyList())
    }

    private fun stripCodeFence(text: String): String {
        val trimmed = text.trim()
        val fence = Regex("^```[a-zA-Z]*\\s*\\n?([\\s\\S]*?)\\n?```$")
        return fence.find(trimmed)?.groupValues?.get(1)?.trim() ?: trimmed
    }

    private fun extractJsonObject(text: String): JSONObject? {
        val candidate = stripCodeFence(text)
        val start = candidate.indexOf('{')
        val end = candidate.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(candidate.substring(start, end + 1)) }.getOrNull()
    }
}
