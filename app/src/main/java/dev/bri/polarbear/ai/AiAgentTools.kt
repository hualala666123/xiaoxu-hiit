package dev.bri.polarbear.ai

import dev.bri.polarbear.data.TemplateStore
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.repository.SessionRepository
import dev.bri.polarbear.util.formatHistoryTime
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.util.sessionStatusText
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.normalizeZones
import dev.bri.polarbear.workout.templateStructureLine
import dev.bri.polarbear.workout.templateTotalSeconds
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tools the AI coach can use in chat.
 *
 * - DeepSeek's built-in server-side tools (`deepseek_web_search`, `deepseek_read_url`) are only
 *   declared in the request; DeepSeek runs the search and returns citations.
 * - The local [query_history] / [get_session_detail] / [get_templates] function tools are
 *   executed here on the phone against the Room database and template store; only the text
 *   result is sent back to the model.
 */
object AiAgentTools {

    /** Maximum function-tool rounds for one user message. */
    const val MAX_TOOL_ROUNDS = 4
    /** Tool results are trimmed so a long history never floods the context window. */
    const val MAX_RESULT_CHARS = 4000

    data class LocalToolResult(
        val text: String,
        /** Short verb shown in the trace: 列记录 / 读详情 / 读模板. */
        val label: String,
        val detail: String,
        val meta: String = "本地",
    )

    /** Request `tools` array, or null when neither kind of tool is enabled. */
    fun buildToolsJson(web: Boolean, local: Boolean): JSONArray? {
        val arr = JSONArray()
        if (web) {
            arr.put(JSONObject().put("type", "deepseek_web_search"))
            arr.put(JSONObject().put("type", "deepseek_read_url"))
        }
        if (local) {
            arr.put(
                fn(
                    name = "query_history",
                    description = "列出这台手机上保存的训练记录摘要（含 HIIT 间歇与稳态有氧，本地执行）。用户问自己的历史、对比、趋势、哪次最好/最差时先用它。",
                    properties = JSONObject()
                        .put(
                            "days",
                            JSONObject()
                                .put("type", "integer")
                                .put("description", "只看最近多少天，1–3650；默认 60，全部记录可用 3650"),
                        )
                        .put(
                            "limit",
                            JSONObject()
                                .put("type", "integer")
                                .put("description", "最多返回多少条，1–50；默认 15"),
                        )
                        .put(
                            "template",
                            JSONObject()
                                .put("type", "string")
                                .put("description", "只看模板名包含该关键词的记录，可省略"),
                        )
                        .put(
                            "sort",
                            JSONObject()
                                .put("type", "string")
                                .put("enum", JSONArray().put("latest").put("oldest").put("completion").put("highest_hr"))
                                .put("description", "排序：最近优先 / 最早优先 / 达标率从高到低 / 最高心率从高到低；默认 latest"),
                        ),
                ),
            )
            arr.put(
                fn(
                    name = "get_session_detail",
                    description = "读取某一次训练的完整数据：训练类型、各阶段、每轮用时、心率区间停留、高强度达标、稳态有氧有效在区、恢复与 AI 调整（本地执行）。用 query_history 返回的 #编号指定，或按条件选一条。",
                    properties = JSONObject()
                        .put(
                            "session_id",
                            JSONObject()
                                .put("type", "integer")
                                .put("description", "query_history 返回里的 #编号；不传则按 which 选"),
                        )
                        .put(
                            "which",
                            JSONObject()
                                .put("type", "string")
                                .put(
                                    "enum",
                                    JSONArray().put("latest").put("best_completion").put("worst_completion")
                                        .put("longest").put("highest_hr"),
                                )
                                .put("description", "session_id 省略时生效：最近一次 / 达标率最高 / 达标率最低 / 时长最长 / 最高心率；默认 latest"),
                        ),
                ),
            )
            arr.put(
                fn(
                    name = "get_templates",
                    description = "读取用户档案（年龄、最大心率、心率区间）与现有全部训练模板的结构（本地执行）。设计或修改模板前可先查。",
                    properties = JSONObject(),
                ),
            )
        }
        return arr.takeIf { it.length() > 0 }
    }

    private fun fn(name: String, description: String, properties: JSONObject): JSONObject {
        val parameters = JSONObject().put("type", "object").put("properties", properties)
        return JSONObject()
            .put("type", "function")
            .put(
                "function",
                JSONObject()
                    .put("name", name)
                    .put("description", description)
                    .put("parameters", parameters),
            )
    }

    /** Run one local function call requested by the model. Never throws. */
    suspend fun execute(
        name: String,
        rawArgs: String?,
        repo: SessionRepository,
        templateStore: TemplateStore,
        age: Int,
        maxHr: Int,
        zones: List<ZoneRange>,
    ): LocalToolResult {
        val args = runCatching {
            JSONObject(rawArgs?.takeIf { it.isNotBlank() } ?: "{}")
        }.getOrDefault(JSONObject())
        return runCatching {
            when (name) {
                "query_history" -> queryHistory(args, repo)
                "get_session_detail" -> getSessionDetail(args, repo, maxHr)
                "get_templates" -> getTemplates(templateStore, age, maxHr, zones)
                else -> LocalToolResult("未知工具：$name", "工具", name, "失败")
            }
        }.getOrElse { e ->
            LocalToolResult("查询出错：${e.message?.take(80) ?: e.javaClass.simpleName}", "工具", name, "失败")
        }
    }

    private fun modeLabel(s: WorkoutSession): String = when (s.mode) {
        "SMART" -> "智能心率"
        "AI" -> "AI 跟练"
        else -> "标准计时"
    }

    private fun completionPct(s: WorkoutSession): Int = when {
        s.highPlannedSeconds > 0 -> Math.round(s.highInZoneSeconds * 100f / s.highPlannedSeconds)
        s.totalPhasesPlanned > 0 -> Math.round(s.totalPhasesCompleted * 100f / s.totalPhasesPlanned)
        else -> 0
    }

    private fun briefLine(s: WorkoutSession): String = buildString {
        append("#${s.id} ${formatHistoryTime(s.startedAt)} · ${s.templateName}（${modeLabel(s)}）· ${formatMinSec(s.durationSeconds)} · ")
        append(sessionStatusText(s))
        if (s.highPlannedSeconds > 0) append(" · 有效达标 ${completionPct(s)}%")
        append(" · 均${s.avgHr ?: "--"}/最高${s.maxHr ?: "--"}")
        if (s.templateSummary.isNotBlank()) append(" · ${s.templateSummary.take(60)}")
    }

    private suspend fun queryHistory(args: JSONObject, repo: SessionRepository): LocalToolResult {
        val days = args.optInt("days", 60).coerceIn(1, 3650)
        val limit = args.optInt("limit", 15).coerceIn(1, 50)
        val template = args.optString("template").trim()
        val sort = args.optString("sort", "latest").lowercase()
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        val all = repo.observeAll().first()
        var rows = all.filter { it.startedAt >= cutoff }
        if (template.isNotBlank()) rows = rows.filter { it.templateName.contains(template, ignoreCase = true) }
        val total = rows.size
        val sorted = when (sort) {
            "oldest" -> rows.sortedBy { it.startedAt }
            "completion" -> rows.sortedByDescending { completionPct(it) }
            "highest_hr" -> rows.sortedByDescending { it.maxHr ?: 0 }
            else -> rows.sortedByDescending { it.startedAt }
        }.take(limit)
        val sortLabel = when (sort) {
            "oldest" -> "最早优先"
            "completion" -> "有效达标率从高到低"
            "highest_hr" -> "最高心率从高到低"
            else -> "最近优先"
        }
        val argText = buildString {
            append("query_history(days=$days, limit=$limit")
            if (template.isNotBlank()) append(", template=$template")
            if (sort != "latest") append(", sort=$sort")
            append(")")
        }
        val text = buildString {
            append("本机训练记录（近 $days 天")
            if (template.isNotBlank()) append("，模板名含「$template」")
            append("）：共 $total 条，按「$sortLabel」显示 ${sorted.size} 条。")
            if (total > sorted.size) append("还有 ${total - sorted.size} 条未显示，可调大 limit 或缩小 days。")
            append("\n")
            if (sorted.isEmpty()) {
                append("（没有符合条件的记录）")
            } else {
                sorted.forEach { append(briefLine(it)); append("\n") }
                append("需要某次的分阶段 / 每轮详情，可再调用 get_session_detail(session_id=#编号)。")
            }
        }
        val meta = "${sorted.size} 条"
        return LocalToolResult(trim(text), "列记录", "$argText → ${total} 条", meta)
    }

    private suspend fun getSessionDetail(args: JSONObject, repo: SessionRepository, maxHr: Int): LocalToolResult {
        val id = args.optLong("session_id", 0L)
        val which = args.optString("which", "latest").lowercase()
        val rows = repo.observeAll().first()
        val target = when {
            id > 0L -> rows.firstOrNull { it.id == id }
            which == "best_completion" -> rows.maxByOrNull { completionPct(it) }
            which == "worst_completion" -> rows.minByOrNull { completionPct(it) }
            which == "longest" -> rows.maxByOrNull { it.durationSeconds }
            which == "highest_hr" -> rows.maxByOrNull { it.maxHr ?: 0 }
            else -> rows.firstOrNull()
        }
        if (target == null) {
            val what = if (id > 0L) "#$id" else which
            return LocalToolResult("没有找到对应的训练记录（$what）。可以先调用 query_history 看有哪些记录。", "读详情", "未找到 $what", "本地")
        }
        val details = repo.observeWithDetails(target.id).first()
        val detailText = if (details != null) {
            AiPromptBuilder.sessionDetailBlock(details, maxHr)
        } else {
            briefLine(target) + "\n（读取完整详情失败，只返回摘要）"
        }
        val text = "训练记录 #${target.id}（来自本机数据库）：\n$detailText"
        val label = "${formatHistoryTime(target.startedAt)} ${target.templateName}"
        return LocalToolResult(trim(text), "读详情", label, "本地")
    }

    private suspend fun getTemplates(
        templateStore: TemplateStore,
        age: Int,
        maxHr: Int,
        zones: List<ZoneRange>,
    ): LocalToolResult {
        val list = templateStore.templates.value
        val safeZones = normalizeZones(zones)
        val text = buildString {
            append("用户档案：年龄 $age 岁；最大心率 $maxHr bpm；心率区间：")
            append(safeZones.joinToString("、") { "${it.pctLabel()}（${it.slot.hint}）" })
            append("\n现有模板（${list.size} 套）：\n")
            if (list.isEmpty()) append("（暂无模板）\n")
            list.forEach { t ->
                append("- ${t.name}：${templateStructureLine(t.items)}（共 ${formatMinSec(templateTotalSeconds(t.items))}）")
                if (t.isDefault) append(" [默认]")
                if (t.isMaxHrTest) append(" [最大心率测试]")
                append("\n")
            }
        }
        return LocalToolResult(trim(text), "读模板", "get_templates → ${list.size} 套", "本地")
    }

    private fun trim(text: String): String =
        if (text.length <= MAX_RESULT_CHARS) text else text.take(MAX_RESULT_CHARS) + "\n…（结果过长已截断）"
}
