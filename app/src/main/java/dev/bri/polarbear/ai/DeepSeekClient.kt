package dev.bri.polarbear.ai

import dev.bri.polarbear.util.Loc

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlin.coroutines.coroutineContext

/** Error that already carries a user-facing Chinese message. code 0 means transport failure. */
class DeepSeekException(val code: Int, val userMessage: String) : Exception(userMessage)

/**
 * Minimal DeepSeek chat client (OpenAI-compatible: POST https://api.deepseek.com/chat/completions)
 * using HttpURLConnection + manual SSE parsing, so no extra dependency is needed.
 */
object DeepSeekClient {

    private const val CHAT_URL = "https://api.deepseek.com/chat/completions"
    const val OPEN_PLATFORM_URL = "https://platform.deepseek.com/"

    data class Message(
        val role: String,
        val content: String,
        /** Assistant tool calls (OpenAI-style raw JSON array) for function-tool turns. */
        val toolCalls: JSONArray? = null,
        /** Set for role == "tool" messages: which call this result answers. */
        val toolCallId: String? = null,
    )

    /** One function call requested by the model (executed locally, e.g. local DB lookups). */
    data class ToolCall(val id: String, val name: String, val arguments: String)

    /** Progress event of a server-side tool (DeepSeek built-in web search / URL reading). */
    data class ServerToolEvent(val type: String, val step: Int, val call: JSONObject?)

    /** Everything a streamed reply produced, including tool traces and web citations. */
    data class StreamResult(
        val usage: Usage,
        val finishReason: String? = null,
        val toolCalls: List<ToolCall> = emptyList(),
        val annotations: JSONArray? = null,
        val serverToolCalls: JSONArray? = null,
        val searchCount: Int = 0,
        val fetchCount: Int = 0,
    )

    data class Usage(
        val promptTokens: Int,
        val completionTokens: Int,
        val estimated: Boolean = false,
    ) {
        val total: Int get() = promptTokens + completionTokens
    }

    /** Non-streaming reply used by AI follow checkpoints (short JSON answers). */
    data class Completion(val content: String, val usage: Usage)

    /**
     * One short non-streaming completion. Cancelling the coroutine disconnects the request so
     * `withTimeoutOrNull(2000)` in the workout can fall back to local rules on time.
     */
    suspend fun complete(
        apiKey: String,
        model: String,
        messages: List<Message>,
        maxTokens: Int = 200,
        connectTimeoutMs: Int = 1_500,
        readTimeoutMs: Int = 2_500,
    ): Completion = withContext(Dispatchers.IO) {
        var sendThinkingOff = true
        var attempt = 0
        while (true) {
            attempt++
            val body = JSONObject().apply {
                put("model", model)
                put("messages", messages.toJson())
                put("stream", false)
                put("max_tokens", maxTokens)
                // Checkpoints must answer fast without reasoning tokens.
                if (sendThinkingOff) put("thinking", JSONObject().put("type", "disabled"))
            }
            val conn = openConnection(apiKey, body.toString(), connectTimeoutMs, readTimeoutMs)
            val job = coroutineContext[Job]
            val disconnectHandle = job?.invokeOnCompletion { runCatching { conn.disconnect() } }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    val raw = readError(conn)
                    // Some models/endpoints reject the `thinking` field: retry once without it.
                    if (sendThinkingOff && attempt == 1 && (code == 400 || code == 422) && mentionsThinking(raw)) {
                        sendThinkingOff = false
                        continue
                    }
                    throw mapError(code, raw)
                }
                val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                val obj = runCatching { JSONObject(text) }.getOrNull()
                    ?: throw DeepSeekException(0, Loc.tr("AI 返回格式异常"))
                val first = obj.optJSONArray("choices")?.optJSONObject(0)
                val content = first?.optJSONObject("message")?.str("content").orEmpty()
                val usageObj = obj.optJSONObject("usage")
                val usage = if (usageObj != null) {
                    Usage(usageObj.optInt("prompt_tokens", 0), usageObj.optInt("completion_tokens", 0))
                } else {
                    estimateUsage(messages, content.length)
                }
                return@withContext Completion(content, usage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DeepSeekException) {
                throw e
            } catch (e: IOException) {
                throw DeepSeekException(0, networkMessage(e))
            } finally {
                disconnectHandle?.dispose()
                runCatching { conn.disconnect() }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        throw DeepSeekException(0, Loc.tr("请求失败"))
    }

    /**
     * Streams one chat completion. [onDelta] receives answer text chunks, [onReasoning] receives
     * thinking chunks when thinking mode is on. Cancelling the calling coroutine aborts the HTTP
     * connection (the caller keeps whatever was received so far).
     *
     * [tools] may contain DeepSeek server-side tools (`deepseek_web_search`, `deepseek_read_url`)
     * and app-provided function tools. Function calls are returned in [StreamResult.toolCalls];
     * web-search progress is reported through [onServerEvent]; the final chunk's citations and
     * complete tool steps come back in [StreamResult].
     */
    suspend fun streamChat(
        apiKey: String,
        model: String,
        thinking: Boolean,
        messages: List<Message>,
        tools: JSONArray? = null,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onServerEvent: ((ServerToolEvent) -> Unit)? = null,
    ): StreamResult = withContext(Dispatchers.IO) {
        var useThinking = thinking
        var attempt = 0
        while (true) {
            attempt++
            val body = JSONObject().apply {
                put("model", model)
                put("messages", messages.toJson())
                put("stream", true)
                put("stream_options", JSONObject().put("include_usage", true))
                if (useThinking) put("thinking", JSONObject().put("type", "enabled"))
                if (tools != null && tools.length() > 0) put("tools", tools)
            }
            val conn = openConnection(apiKey, body.toString())
            val job = coroutineContext[Job]
            val disconnectHandle = job?.invokeOnCompletion { runCatching { conn.disconnect() } }
            var receivedChars = 0
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    val raw = readError(conn)
                    // Some models/endpoints reject thinking mode: silently retry without it so the
                    // message still goes through instead of failing with a "depth thinking" error.
                    if (useThinking && attempt == 1 && (code == 400 || code == 422) && mentionsThinking(raw)) {
                        useThinking = false
                        continue
                    }
                    throw mapError(code, raw)
                }
                var usage: Usage? = null
                var finishReason: String? = null
                var annotations: JSONArray? = null
                var serverToolCalls: JSONArray? = null
                var searchCount = 0
                var fetchCount = 0
                val toolAcc = LinkedHashMap<Int, ToolCallBuilder>()
                BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val payload = line.substring(5).trim()
                        if (payload.isEmpty()) continue
                        if (payload == "[DONE]") break
                        val obj = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                        obj.optJSONObject("error")?.let { err ->
                            val msg = err.str("message").ifBlank { Loc.tr("未知错误") }
                            throw DeepSeekException(0, Loc.tr("DeepSeek 返回错误：{0}", msg))
                        }
                        obj.optJSONObject("usage")?.let { u ->
                            val p = u.optInt("prompt_tokens", 0)
                            val c = u.optInt("completion_tokens", 0)
                            if (p > 0 || c > 0) usage = Usage(p, c, estimated = false)
                            u.optJSONObject("server_tool_use")?.let { stu ->
                                searchCount = stu.optInt("tool_search", searchCount)
                                fetchCount = stu.optInt("tool_fetch", fetchCount)
                            }
                        }
                        val choices = obj.optJSONArray("choices")
                        val first = if (choices != null && choices.length() > 0) choices.optJSONObject(0) else null
                        first?.optString("finish_reason")?.takeIf { it.isNotBlank() && it != "null" }?.let { finishReason = it }
                        first?.optJSONObject("server_tool_event")?.let { ev ->
                            val type = ev.optString("type")
                            if (type.isNotBlank()) {
                                onServerEvent?.invoke(
                                    ServerToolEvent(
                                        type = type,
                                        step = ev.optInt("step", 0),
                                        call = ev.optJSONObject("call"),
                                    ),
                                )
                            }
                        }
                        val delta = first?.optJSONObject("delta") ?: first?.optJSONObject("message")
                        if (delta != null) {
                            val reasoning = delta.str("reasoning_content")
                            if (reasoning.isNotEmpty()) onReasoning(reasoning)
                            val content = delta.str("content")
                            if (content.isNotEmpty()) {
                                receivedChars += content.length
                                onDelta(content)
                            }
                            delta.optJSONArray("tool_calls")?.let { arr ->
                                for (i in 0 until arr.length()) {
                                    val item = arr.optJSONObject(i) ?: continue
                                    val idx = item.optInt("index", i)
                                    val b = toolAcc.getOrPut(idx) { ToolCallBuilder(idx) }
                                    item.str("id").takeIf { it.isNotEmpty() }?.let { b.id = it }
                                    val fn = item.optJSONObject("function")
                                    if (fn != null) {
                                        fn.str("name").takeIf { it.isNotEmpty() }?.let { b.name = it }
                                        val args = fn.str("arguments")
                                        if (args.isNotEmpty()) b.arguments.append(args)
                                    }
                                }
                            }
                            delta.optJSONArray("annotations")?.let { if (it.length() > 0) annotations = it }
                            delta.optJSONArray("server_tool_calls")?.let { if (it.length() > 0) serverToolCalls = it }
                        }
                    }
                }
                return@withContext StreamResult(
                    usage = usage ?: estimateUsage(messages, receivedChars),
                    finishReason = finishReason,
                    toolCalls = toolAcc.toSortedMap().values.mapNotNull { it.build() },
                    annotations = annotations,
                    serverToolCalls = serverToolCalls,
                    searchCount = searchCount,
                    fetchCount = fetchCount,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: DeepSeekException) {
                throw e
            } catch (e: IOException) {
                throw DeepSeekException(0, networkMessage(e))
            } finally {
                disconnectHandle?.dispose()
                runCatching { conn.disconnect() }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        throw DeepSeekException(0, Loc.tr("请求失败"))
    }

    private class ToolCallBuilder(val index: Int) {
        var id: String = ""
        var name: String = ""
        val arguments = StringBuilder()

        fun build(): ToolCall? =
            if (name.isBlank()) null else ToolCall(id.ifBlank { "call_$index" }, name, arguments.toString())
    }

    /** Sends a 1-token request to check whether the key and model actually work. */
    suspend fun testConnection(apiKey: String, model: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject()
                .put("model", model)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "ping")))
                .put("stream", false)
                .put("max_tokens", 1)
            val conn = openConnection(apiKey, body.toString())
            try {
                val code = conn.responseCode
                if (code in 200..299) {
                    conn.inputStream.use { it.readBytes() }
                    Result.success(model)
                } else {
                    Result.failure(mapError(code, readError(conn)))
                }
            } finally {
                runCatching { conn.disconnect() }
            }
        } catch (e: IOException) {
            Result.failure(DeepSeekException(0, networkMessage(e)))
        }
    }

    private fun List<Message>.toJson(): JSONArray {
        val arr = JSONArray()
        forEach { m ->
            val o = JSONObject().put("role", m.role)
            when {
                m.role == "tool" -> {
                    o.put("tool_call_id", m.toolCallId.orEmpty())
                    o.put("content", m.content)
                }
                m.toolCalls != null && m.toolCalls.length() > 0 -> {
                    o.put("content", m.content)
                    o.put("tool_calls", m.toolCalls)
                }
                else -> o.put("content", m.content)
            }
            arr.put(o)
        }
        return arr
    }

    private fun openConnection(
        apiKey: String,
        body: String,
        connectTimeoutMs: Int = 20_000,
        readTimeoutMs: Int = 120_000,
    ): HttpURLConnection {
        val conn = URL(CHAT_URL).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.setRequestProperty("Accept", "text/event-stream, application/json")
        conn.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
        val bytes = body.toByteArray(Charsets.UTF_8)
        conn.setFixedLengthStreamingMode(bytes.size)
        conn.outputStream.use { it.write(bytes) }
        return conn
    }

    private fun JSONObject.str(key: String): String =
        if (!has(key) || isNull(key)) "" else optString(key, "")

    private fun readError(conn: HttpURLConnection): String = runCatching {
        val stream = conn.errorStream ?: return@runCatching ""
        stream.use { input ->
            val text = input.readBytes().toString(Charsets.UTF_8)
            text.take(4_096)
        }
    }.getOrDefault("")

    private fun mentionsThinking(rawBody: String): Boolean {
        val lower = rawBody.lowercase()
        return lower.contains("thinking") || lower.contains("reasoning") || rawBody.contains("深度思考") || rawBody.contains("思考")
    }

    private fun mapError(code: Int, rawBody: String): DeepSeekException {
        val apiMsg = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message")
        }.getOrNull()?.takeIf { it.isNotBlank() }
        val message = when {
            code == 401 -> Loc.tr("API Key 无效或已失效，请到 AI 设置里检查并更换")
            code == 402 -> Loc.tr("DeepSeek 账户余额不足，请到开放平台充值后再试")
            code == 429 -> Loc.tr("请求太频繁或已达到限额，请稍后再试")
            code == 400 && apiMsg?.contains("model", ignoreCase = true) == true ->
                Loc.tr("当前模型不可用（{0}），请在 AI 设置里切换模型", apiMsg)
            code == 400 && apiMsg?.contains("thinking", ignoreCase = true) == true ->
                Loc.tr("DeepSeek 拒绝了这次请求（{0}）", apiMsg.take(80))
            code in 500..599 -> Loc.tr("DeepSeek 服务暂时不可用（HTTP {0}），请稍后再试", code)
            apiMsg != null -> Loc.tr("请求失败（HTTP {0}）：{1}", code, apiMsg)
            else -> Loc.tr("请求失败（HTTP {0}）", code)
        }
        return DeepSeekException(code, message)
    }

    private fun networkMessage(e: IOException): String = when (e) {
        is UnknownHostException -> Loc.tr("网络连接失败，请检查网络后重试")
        is SocketTimeoutException -> Loc.tr("连接超时，请检查网络后重试")
        else -> Loc.tr("网络异常：{0}", e.message?.take(80) ?: e.javaClass.simpleName)
    }

    /** Rough fallback when the stream ends without a usage chunk (about 1 token per 1.4 chars). */
    private fun estimateUsage(messages: List<Message>, receivedChars: Int): Usage {
        val promptChars = messages.sumOf { it.content.length }
        val prompt = (promptChars / 1.4).toInt().coerceAtLeast(1)
        val completion = (receivedChars / 1.4).toInt().coerceAtLeast(0)
        return Usage(prompt, completion, estimated = true)
    }
}
