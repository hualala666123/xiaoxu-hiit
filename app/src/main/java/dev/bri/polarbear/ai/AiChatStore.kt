package dev.bri.polarbear.ai

import dev.bri.polarbear.util.Loc

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One web source cited by an assistant reply (numbered from 1 in [AiSource.index]). */
data class AiSource(
    val index: Int,
    val url: String,
    val title: String,
    val site: String = "",
    val date: String = "",
)

/** One step shown in the tool trace of an assistant reply (web search / page read / local query). */
data class AiTraceStep(
    /** "search" | "read" | "db_list" | "db_detail" | "db_templates". */
    val kind: String,
    /** Short verb shown first, e.g. 搜索 / 阅读 / 列记录 / 读详情. */
    val label: String,
    val detail: String,
    /** Right-hand tag: "6 条" / "已读" / "本地". */
    val meta: String = "",
    /** True while the step is still running (streaming only, never persisted). */
    val running: Boolean = false,
)

/** One message in a local AI conversation. */
data class AiChatMessage(
    val id: String,
    /** "user" or "assistant". */
    val role: String,
    /** For user messages sent from a quick action this is the full prompt; otherwise what was typed. */
    val content: String,
    /** Reasoning text when thinking mode is on (DeepSeek `reasoning_content`). */
    val reasoning: String? = null,
    /** Quick-action label, e.g. "分析这次训练". */
    val dataTitle: String? = null,
    /** Compact one-line summary shown on the user data bubble. */
    val dataLine: String? = null,
    /** Full text that was sent, shown when the user expands the bubble. */
    val dataFull: String? = null,
    /** Total tokens (prompt + completion) reported for this assistant reply. */
    val tokens: Int? = null,
    /** Error message shown on the assistant bubble. */
    val error: String? = null,
    /** "settings" | "billing" | "retry" — which action button the error card shows. */
    val errorAction: String? = null,
    /** True when the user pressed stop while the reply was streaming. */
    val stopped: Boolean = false,
    val model: String? = null,
    /** Summary line of the tool trace, e.g. "已联网搜索 · 2 次 · 8 个来源". */
    val traceTitle: String = "",
    val traceSteps: List<AiTraceStep> = emptyList(),
    /** Web sources cited in [content] as [1] [2] … */
    val sources: List<AiSource> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

data class AiConversation(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<AiChatMessage>,
    /** True when a template from this conversation was imported into "我的模板". */
    val importedTemplate: Boolean = false,
) {
    val totalTokens: Int get() = messages.sumOf { it.tokens ?: 0 }

    /** Short preview of the latest assistant text (or the first user text if none yet). */
    fun previewText(): String {
        val lastAi = messages.lastOrNull { it.role == "assistant" && it.content.isNotBlank() }
        val raw = lastAi?.content ?: messages.lastOrNull { it.role == "user" }?.let {
            it.dataTitle ?: it.content
        } ?: ""
        return raw.replace(Regex("\\s+"), " ").trim()
    }
}

/**
 * Local conversation history for the native AI coach. Stored as one JSON blob in
 * SharedPreferences; kept to [MAX_CONVERSATIONS] most recent conversations.
 */
class AiChatStore(context: Context) {

    private val prefs = context.getSharedPreferences("hiit_ai_chats", Context.MODE_PRIVATE)

    private val _conversations = MutableStateFlow(load())
    val conversations: StateFlow<List<AiConversation>> = _conversations.asStateFlow()

    fun get(id: String): AiConversation? = _conversations.value.firstOrNull { it.id == id }

    /** Insert or replace, newest first, trimming the oldest beyond the cap. */
    fun upsert(conversation: AiConversation) {
        val others = _conversations.value.filter { it.id != conversation.id }
        val list = (listOf(conversation) + others)
            .sortedByDescending { it.updatedAt }
            .take(MAX_CONVERSATIONS)
        _conversations.value = list
        persist(list)
    }

    fun markImported(id: String) {
        val conv = get(id) ?: return
        if (conv.importedTemplate) return
        upsert(conv.copy(importedTemplate = true))
    }

    fun delete(id: String) {
        val list = _conversations.value.filter { it.id != id }
        _conversations.value = list
        persist(list)
    }

    fun clear() {
        _conversations.value = emptyList()
        persist(emptyList())
    }

    private fun persist(list: List<AiConversation>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY_CONVERSATIONS, arr.toString()).apply()
    }

    private fun load(): List<AiConversation> {
        val raw = prefs.getString(KEY_CONVERSATIONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = mutableListOf<AiConversation>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val messagesArr = o.optJSONArray("messages") ?: JSONArray()
                val messages = mutableListOf<AiChatMessage>()
                for (j in 0 until messagesArr.length()) {
                    val m = messagesArr.optJSONObject(j) ?: continue
                    val id = m.optString("id")
                    val role = m.optString("role")
                    if (id.isBlank() || (role != "user" && role != "assistant")) continue
                    messages += AiChatMessage(
                        id = id,
                        role = role,
                        content = m.optString("content"),
                        reasoning = m.optString("reasoning").takeIf { it.isNotBlank() },
                        dataTitle = m.optString("dataTitle").takeIf { it.isNotBlank() },
                        dataLine = m.optString("dataLine").takeIf { it.isNotBlank() },
                        dataFull = m.optString("dataFull").takeIf { it.isNotBlank() },
                        tokens = if (m.has("tokens") && !m.isNull("tokens")) m.optInt("tokens") else null,
                        error = m.optString("error").takeIf { it.isNotBlank() },
                        errorAction = m.optString("errorAction").takeIf { it.isNotBlank() },
                        stopped = m.optBoolean("stopped", false),
                        model = m.optString("model").takeIf { it.isNotBlank() },
                        traceTitle = m.optString("traceTitle"),
                        traceSteps = parseTraceSteps(m.optJSONArray("traceSteps")),
                        sources = parseSources(m.optJSONArray("sources")),
                        createdAt = m.optLong("createdAt"),
                    )
                }
                out += AiConversation(
                    id = o.optString("id"),
                    title = o.optString("title").ifBlank { Loc.tr("AI 对话") },
                    createdAt = o.optLong("createdAt"),
                    updatedAt = o.optLong("updatedAt"),
                    messages = messages,
                    importedTemplate = o.optBoolean("imported", false),
                )
            }
            out.filter { it.id.isNotBlank() }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    private fun toJson(c: AiConversation): JSONObject {
        val messages = JSONArray()
        c.messages.forEach { m ->
            val o = JSONObject()
                .put("id", m.id)
                .put("role", m.role)
                .put("content", m.content)
                .put("createdAt", m.createdAt)
            m.reasoning?.let { o.put("reasoning", it) }
            m.dataTitle?.let { o.put("dataTitle", it) }
            m.dataLine?.let { o.put("dataLine", it) }
            m.dataFull?.let { o.put("dataFull", it) }
            m.tokens?.let { o.put("tokens", it) }
            m.error?.let { o.put("error", it) }
            m.errorAction?.let { o.put("errorAction", it) }
            if (m.stopped) o.put("stopped", true)
            m.model?.let { o.put("model", it) }
            if (m.traceTitle.isNotBlank()) o.put("traceTitle", m.traceTitle)
            if (m.traceSteps.isNotEmpty()) {
                val steps = JSONArray()
                m.traceSteps.forEach { st ->
                    steps.put(
                        JSONObject()
                            .put("k", st.kind)
                            .put("l", st.label)
                            .put("d", st.detail)
                            .put("m", st.meta),
                    )
                }
                o.put("traceSteps", steps)
            }
            if (m.sources.isNotEmpty()) {
                val src = JSONArray()
                m.sources.forEach { sc ->
                    src.put(
                        JSONObject()
                            .put("i", sc.index)
                            .put("u", sc.url)
                            .put("t", sc.title)
                            .put("sn", sc.site)
                            .put("dt", sc.date),
                    )
                }
                o.put("sources", src)
            }
            messages.put(o)
        }
        return JSONObject()
            .put("id", c.id)
            .put("title", c.title)
            .put("createdAt", c.createdAt)
            .put("updatedAt", c.updatedAt)
            .put("imported", c.importedTemplate)
            .put("messages", messages)
    }

    private fun parseTraceSteps(arr: JSONArray?): List<AiTraceStep> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val kind = o.optString("k")
            if (kind.isBlank()) return@mapNotNull null
            AiTraceStep(
                kind = kind,
                label = o.optString("l"),
                detail = o.optString("d"),
                meta = o.optString("m"),
            )
        }
    }

    private fun parseSources(arr: JSONArray?): List<AiSource> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("u")
            if (url.isBlank()) return@mapNotNull null
            AiSource(
                index = o.optInt("i", i + 1),
                url = url,
                title = o.optString("t"),
                site = o.optString("sn"),
                date = o.optString("dt"),
            )
        }
    }

    companion object {
        private const val KEY_CONVERSATIONS = "conversations_v1"
        const val MAX_CONVERSATIONS = 20
    }
}
