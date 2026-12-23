package dev.bri.polarbear.viewmodel

import dev.bri.polarbear.util.Loc

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.ai.AiAgentTools
import dev.bri.polarbear.ai.AiChatMessage
import dev.bri.polarbear.ai.AiConversation
import dev.bri.polarbear.ai.AiModels
import dev.bri.polarbear.ai.AiPreparedPrompt
import dev.bri.polarbear.ai.AiPromptBuilder
import dev.bri.polarbear.ai.AiSettings
import dev.bri.polarbear.ai.AiSource
import dev.bri.polarbear.ai.AiTraceStep
import dev.bri.polarbear.ai.AiUsage
import dev.bri.polarbear.ai.DeepSeekClient
import dev.bri.polarbear.ai.DeepSeekException
import dev.bri.polarbear.ai.TemplateImportParser
import dev.bri.polarbear.util.formatHistoryTime
import dev.bri.polarbear.util.formatMinSec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale

/** Connection test state shown on the first-run / settings key card. */
sealed interface AiTestState {
    data object Idle : AiTestState
    data object Testing : AiTestState
    data class Ok(val message: String) : AiTestState
    data class Failed(val message: String) : AiTestState
}

/**
 * Native AI coach backed by the DeepSeek API. Prompts are built locally, shown in a confirmation
 * dialog first (unless the user turned that off), then streamed into a local conversation.
 */
class AiCoachViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PolarBearApp
    private val repo = app.sessionRepository
    private val profile = app.userSettings
    private val templateStore = app.templateStore
    private val aiPrefs = app.aiSettings
    private val chatStore = app.aiChatStore

    val settings: StateFlow<AiSettings> = aiPrefs.settings
    val usage: StateFlow<AiUsage> = aiPrefs.usage
    val conversations: StateFlow<List<AiConversation>> = chatStore.conversations

    private val _active = MutableStateFlow<AiConversation?>(null)
    /** Conversation currently open in the chat page; null shows the welcome / quick actions. */
    val active: StateFlow<AiConversation?> = _active.asStateFlow()

    private val _streaming = MutableStateFlow(false)
    val streaming: StateFlow<Boolean> = _streaming.asStateFlow()

    private val _pending = MutableStateFlow<AiPreparedPrompt?>(null)
    val pending: StateFlow<AiPreparedPrompt?> = _pending.asStateFlow()

    private val _importPreview = MutableStateFlow<TemplateImportParser.ParsedTemplate?>(null)
    val importPreview: StateFlow<TemplateImportParser.ParsedTemplate?> = _importPreview.asStateFlow()

    private val _testState = MutableStateFlow<AiTestState>(AiTestState.Idle)
    val testState: StateFlow<AiTestState> = _testState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _latestSummary = MutableStateFlow<String?>(null)
    /** e.g. "入门 · 8×1 间歇 · 昨天 19:20 · 38:26" for the "分析最近一次" quick card. */
    val latestSummary: StateFlow<String?> = _latestSummary.asStateFlow()

    private val _hasRecords = MutableStateFlow(false)
    val hasRecords: StateFlow<Boolean> = _hasRecords.asStateFlow()

    private var streamJob: Job? = null
    private var runSeq = 0
    private var routeHandled = false
    private var initialAction = "home"
    private var initialSessionId = 0L
    private var initialEcgId = 0L
    private var seq = 0L
    /** Last session opened for analysis; "基于这次训练" prefers it. */
    private var lastAnalyzedSessionId: Long? = null

    init {
        viewModelScope.launch {
            repo.observeAll().collect { rows ->
                val latest = rows.firstOrNull()
                _hasRecords.value = latest != null
                _latestSummary.value = latest?.let {
                    "${it.templateName} · ${formatHistoryTime(it.startedAt)} · ${formatMinSec(it.durationSeconds)}"
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Routing from home / history / finish / detail
    // -----------------------------------------------------------------------

    /**
     * Called once when the screen opens. Without an API key the action is remembered and runs
     * automatically after the key is saved and tested.
     */
    fun prepareForRoute(action: String, sessionId: Long, ecgId: Long = 0L) {
        if (routeHandled) return
        if (!aiPrefs.settings.value.hasKey) {
            initialAction = action
            initialSessionId = sessionId
            initialEcgId = ecgId
            return
        }
        routeHandled = true
        runAction(action, sessionId, ecgId)
    }

    /** Called after the first-run key was saved and tested successfully. */
    fun runInitialActionIfPending() {
        if (routeHandled) return
        routeHandled = true
        if (initialAction != "home") runAction(initialAction, initialSessionId, initialEcgId)
    }

    private fun runAction(action: String, sessionId: Long, ecgId: Long = 0L) {
        when (action) {
            "session" -> if (sessionId > 0L) analyzeSession(sessionId)
            "recent1" -> analyzeRecent(1)
            "summary5" -> analyzeRecent(5)
            "template" -> prepareCustomTemplate()
            "ecg" -> if (ecgId > 0L) analyzeEcg(ecgId)
        }
    }

    fun analyzeSession(id: Long) {
        lastAnalyzedSessionId = id
        viewModelScope.launch {
            val details = repo.observeWithDetails(id).first()
            if (details == null) {
                _message.value = Loc.tr("找不到这条训练记录，可能已经被删除。")
            } else {
                submitPending(AiPromptBuilder.analyzeSession(details, profile.maxHr))
            }
        }
    }

    /** Opens a conversational interpretation for one ECG record in the AI coach. */
    fun analyzeEcg(id: Long) {
        viewModelScope.launch {
            val rec = runCatching { app.database.ecgRecordDao().getById(id) }.getOrNull()
            if (rec == null) {
                _message.value = Loc.tr("找不到这条心电图记录，可能已经被删除。")
            } else {
                // Attach the raw waveform + RR intervals so the model actually sees the recording.
                val samples = runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        dev.bri.polarbear.ecg.EcgFiles.readSamples(rec.filePath)
                    }
                }.getOrDefault(IntArray(0))
                submitPending(AiPromptBuilder.analyzeEcg(rec, samples))
            }
        }
    }

    fun analyzeRecent(count: Int) {
        viewModelScope.launch {
            val rows = repo.observeAll().first().take(count.coerceIn(1, 20))
            if (rows.isEmpty()) {
                _message.value = Loc.tr("还没有训练记录，先完成一次训练再来分析。")
                return@launch
            }
            if (count == 1) {
                lastAnalyzedSessionId = rows.first().id
                val details = repo.observeWithDetails(rows.first().id).first()
                if (details != null) {
                    submitPending(AiPromptBuilder.analyzeSession(details, profile.maxHr))
                } else {
                    _message.value = Loc.tr("读不到这条训练记录，可能已经被删除。")
                }
                return@launch
            }
            val details = rows.mapNotNull { repo.observeWithDetails(it.id).first() }
            val prepared = AiPromptBuilder.analyzeRecent(details, profile.maxHr, profile.age)
            if (prepared == null) {
                _message.value = Loc.tr("还没有训练记录，先完成一次训练再来分析。")
            } else {
                submitPending(prepared)
            }
        }
    }

    fun prepareCustomTemplate() {
        viewModelScope.launch {
            val recentRows = repo.observeAll().first().take(5)
            val recent = recentRows.mapNotNull { repo.observeWithDetails(it.id).first() }
            submitPending(
                AiPromptBuilder.customTemplate(
                    age = profile.age,
                    maxHr = profile.maxHr,
                    zones = profile.zones.value,
                    templates = templateStore.templates.value,
                    recent = recent,
                ),
            )
        }
    }

    /**
     * In-chat quick buttons: "设计模板" (followUp=false) and "基于这次训练" (basedOnSession=true).
     * Sent into the open conversation so the model can build on what was already discussed.
     */
    fun prepareTemplateInChat(basedOnSession: Boolean) {
        if (_streaming.value) {
            _message.value = Loc.tr("上一条回复还在生成，请稍候或先点停止")
            return
        }
        if (!aiPrefs.settings.value.hasKey) {
            _message.value = Loc.tr("请先到 AI 设置里填写 DeepSeek API Key")
            return
        }
        viewModelScope.launch {
            val recentRows = repo.observeAll().first().take(5)
            val recent = recentRows.mapNotNull { repo.observeWithDetails(it.id).first() }
            val zones = profile.zones.value
            val templates = templateStore.templates.value
            val basedDetails = if (basedOnSession) {
                val sid = lastAnalyzedSessionId ?: recentRows.firstOrNull()?.id
                if (sid != null) repo.observeWithDetails(sid).first() else null
            } else {
                null
            }
            val prepared = if (basedDetails != null) {
                AiPromptBuilder.basedOnSessionTemplate(
                    details = basedDetails,
                    age = profile.age,
                    maxHr = profile.maxHr,
                    zones = zones,
                    templates = templates,
                    recent = recent,
                )
            } else {
                AiPromptBuilder.customTemplate(
                    age = profile.age,
                    maxHr = profile.maxHr,
                    zones = zones,
                    templates = templates,
                    recent = recent,
                    followUp = true,
                )
            }
            submitPending(prepared)
        }
    }

    /** Show the confirmation dialog, or send immediately when the user turned it off. */
    private fun submitPending(prompt: AiPreparedPrompt) {
        _pending.value = prompt
        val s = aiPrefs.settings.value
        if (s.hasKey && !s.confirmBeforeSend && !_streaming.value) confirmPending()
    }

    // -----------------------------------------------------------------------
    // Sending / streaming
    // -----------------------------------------------------------------------

    fun dismissPending() {
        _pending.value = null
    }

    /** User confirmed the send dialog: start a fresh conversation with this prepared prompt. */
    fun confirmPending() {
        val p = _pending.value ?: return
        _pending.value = null
        if (!aiPrefs.settings.value.hasKey) {
            _message.value = Loc.tr("请先填写 DeepSeek API Key")
            return
        }
        val now = System.currentTimeMillis()
        val existing = _active.value
        if (p.appendToCurrent && existing != null) {
            val conv = existing.copy(messages = existing.messages + userMessageFor(p, now), updatedAt = now)
            _active.value = conv
            runCompletion(conv)
            return
        }
        val conv = AiConversation(
            id = newId(),
            title = titleFor(p),
            createdAt = now,
            updatedAt = now,
            messages = listOf(userMessageFor(p, now)),
        )
        _active.value = conv
        runCompletion(conv)
    }

    /** User typed a message in the composer. Returns false when it was not sent. */
    fun sendText(raw: String): Boolean {
        val text = raw.trim()
        if (text.isEmpty()) return false
        if (_streaming.value) {
            _message.value = Loc.tr("上一条回复还在生成，请稍候或先点停止")
            return false
        }
        if (!aiPrefs.settings.value.hasKey) {
            _message.value = Loc.tr("请先到 AI 设置里填写 DeepSeek API Key")
            return false
        }
        val now = System.currentTimeMillis()
        val current = _active.value ?: AiConversation(
            id = newId(),
            title = titleFromText(text),
            createdAt = now,
            updatedAt = now,
            messages = emptyList(),
        )
        val user = AiChatMessage(id = newId(), role = "user", content = text, createdAt = now)
        val conv = current.copy(messages = current.messages + user, updatedAt = now)
        _active.value = conv
        runCompletion(conv)
        return true
    }

    fun stopStreaming() {
        streamJob?.cancel()
    }

    /** Re-send the last user message (drops whatever assistant reply came after it). */
    fun retryLast() {
        if (_streaming.value) return
        val conv = _active.value ?: return
        val lastUserIdx = conv.messages.indexOfLast { it.role == "user" }
        if (lastUserIdx < 0) return
        if (!aiPrefs.settings.value.hasKey) {
            _message.value = Loc.tr("请先填写 DeepSeek API Key")
            return
        }
        val trimmed = conv.copy(messages = conv.messages.take(lastUserIdx + 1), updatedAt = System.currentTimeMillis())
        _active.value = trimmed
        runCompletion(trimmed)
    }

    private fun runCompletion(conv: AiConversation) {
        val prefs = aiPrefs.settings.value
        if (!prefs.hasKey) {
            _message.value = Loc.tr("请先填写 DeepSeek API Key")
            return
        }
        streamJob?.cancel()
        // Built-in web tools require deepseek-flash; fall back to it for this request.
        val model = if (prefs.webSearchEnabled && !AiModels.supportsWebTools(prefs.model)) AiModels.FLASH else AiModels.safe(prefs.model)
        val thinking = prefs.thinkingEnabled
        val assistantId = newId()

        val placeholder = AiChatMessage(id = assistantId, role = "assistant", content = "", model = model)
        val withPlaceholder = conv.copy(messages = conv.messages + placeholder, updatedAt = System.currentTimeMillis())
        _active.value = withPlaceholder
        // Persist the user message right away so an interrupted generation is not lost entirely.
        chatStore.upsert(conv)

        val runId = ++runSeq
        _streaming.value = true
        streamJob = viewModelScope.launch {
            val content = StringBuilder()
            val reasoning = StringBuilder()
            val allSteps = mutableListOf<AiTraceStep>()
            val sourceList = mutableListOf<AiSource>()
            val urlIndex = LinkedHashMap<String, Int>()
            var curTrace: List<AiTraceStep> = emptyList()
            var curTitle = ""
            var curSources: List<AiSource> = emptyList()

            fun pushState() {
                updateStreaming(conv.id, assistantId, content.toString(), reasoning.toString(), curTrace, curTitle, curSources)
            }

            fun addRawSources(raw: List<RawSource>) {
                raw.forEach { r ->
                    if (r.url.isBlank() || urlIndex.containsKey(r.url)) return@forEach
                    val idx = sourceList.size + 1
                    urlIndex[r.url] = idx
                    sourceList += AiSource(index = idx, url = r.url, title = r.title, site = r.site, date = r.date)
                }
            }

            var usageTotal: DeepSeekClient.Usage? = null
            try {
                val system = buildChatSystemPrompt(prefs)
                // DeepSeek requires every assistant message to follow a user message and the
                // conversation to end with a user turn. A plain takeLast(16) can start on an
                // assistant reply (HTTP 400 "an assistant message must follow a user message"),
                // and consecutive / orphan assistant turns must be dropped.
                val rawHistory = conv.messages
                    .filter { it.role == "user" || (it.role == "assistant" && it.content.isNotBlank() && it.error == null) }
                    .takeLast(16)
                val history = mutableListOf<DeepSeekClient.Message>()
                for (m in rawHistory) {
                    if (m.role == "assistant") {
                        if (history.isNotEmpty() && history.last().role == "user") {
                            history.add(DeepSeekClient.Message("assistant", m.content))
                        }
                    } else if (history.isNotEmpty() && history.last().role == "user") {
                        val prev = history.removeAt(history.lastIndex)
                        history.add(DeepSeekClient.Message("user", prev.content + "\n" + m.content))
                    } else {
                        history.add(DeepSeekClient.Message("user", m.content))
                    }
                }
                // Drop a trailing assistant turn (retry / stale placeholder) so the last message is the user.
                while (history.isNotEmpty() && history.last().role != "user") history.removeAt(history.lastIndex)
                var messages = listOf(DeepSeekClient.Message("system", system)) + history
                val tools = AiAgentTools.buildToolsJson(web = prefs.webSearchEnabled, local = prefs.localDataEnabled)
                var finalAnnotations: JSONArray? = null
                var applied = false

                var activeTools = tools
                for (round in 1..AiAgentTools.MAX_TOOL_ROUNDS) {
                    val webAcc = LinkedHashMap<String, WebCallAcc>()
                    val callStream: suspend (JSONArray?) -> DeepSeekClient.StreamResult = { reqTools ->
                        DeepSeekClient.streamChat(
                        apiKey = prefs.apiKey,
                        model = model,
                        thinking = thinking,
                        messages = messages,
                        tools = reqTools,
                        onDelta = { delta ->
                            content.append(delta)
                            pushState()
                        },
                        onReasoning = { chunk ->
                            reasoning.append(chunk)
                            pushState()
                        },
                        onServerEvent = { ev ->
                            val call = ev.call
                            if (call != null) {
                                val cid = call.optString("id").ifBlank { "${round}_${ev.step}_${call.optInt("index", 0)}" }
                                val acc = webAcc.getOrPut(cid) { WebCallAcc(cid) }
                                if (ev.type == "call_started") {
                                    describeCall(call, acc)
                                    acc.running = true
                                    acc.meta = when (acc.kind) {
                                        "search" -> Loc.tr("搜索中…")
                                        "read" -> Loc.tr("读取中…")
                                        else -> Loc.tr("进行中…")
                                    }
                                } else if (ev.type == "call_completed") {
                                    describeCall(call, acc)
                                    val page = call.optJSONObject("page")
                                    if (page != null && acc.kind != "search") {
                                        acc.kind = "read"
                                        acc.label = Loc.tr("阅读")
                                        val title = page.optString("title").trim()
                                        if (title.isNotEmpty()) acc.detail = title.take(40)
                                        else if (acc.detail.isBlank()) acc.detail = prettyUrl(page.optString("url"))
                                    }
                                    val src = call.optJSONArray("sources")
                                    val status = call.optString("status")
                                    acc.running = false
                                    acc.ok = status != "failed" && call.optJSONObject("error") == null
                                    acc.meta = when {
                                        !acc.ok -> Loc.tr("失败")
                                        acc.kind == "search" -> Loc.tr("{0} 条", src?.length() ?: 0)
                                        acc.kind == "read" -> Loc.tr("已读")
                                        else -> if (status == "completed") Loc.tr("完成") else Loc.tr("进行中…")
                                    }
                                }
                                val live = webAcc.values.map {
                                    AiTraceStep(kind = it.kind, label = it.label, detail = it.detail, meta = it.meta, running = it.running)
                                }
                                curTrace = (allSteps + live).toList()
                                val anyRunning = webAcc.values.any { it.running }
                                curTitle = when {
                                    anyRunning && thinking -> Loc.tr("深度思考搜索中 · 已搜 {0} 次", webAcc.count { it.value.kind == "search" })
                                    anyRunning -> Loc.tr("正在联网搜索…")
                                    webAcc.isNotEmpty() -> buildTraceTitle(allSteps + live, sourceList.size)
                                    else -> curTitle
                                }
                                pushState()
                            }
                        },
                        )
                    }
                    val res = try {
                        callStream(activeTools)
                    } catch (e: DeepSeekException) {
                        // If the API refuses mixing function tools with built-in web tools, retry
                        // the first round with only the server-side tools.
                        val msg = e.userMessage.lowercase(Locale.ROOT)
                        val canRetry = round == 1 && content.isEmpty() && activeTools != null &&
                            prefs.localDataEnabled && (e.code == 400 || e.code == 422) &&
                            msg.contains("tool") && !msg.contains("model")
                        if (canRetry) {
                            activeTools = AiAgentTools.buildToolsJson(web = prefs.webSearchEnabled, local = false)
                            callStream(activeTools)
                        } else {
                            throw e
                        }
                    }
                    usageTotal = addUsage(usageTotal, res.usage)

                    // Authoritative web steps of this round (only sent in the final chunk).
                    val outSteps = stepsFromServerCalls(res.serverToolCalls)
                    if (outSteps.isNotEmpty()) {
                        outSteps.forEach { out ->
                            allSteps += out.step
                            addRawSources(out.sources)
                        }
                    } else if (webAcc.isNotEmpty()) {
                        webAcc.values.forEach { acc ->
                            allSteps += AiTraceStep(kind = acc.kind, label = acc.label, detail = acc.detail, meta = acc.meta)
                        }
                    }
                    curSources = sourceList.toList()

                    if (res.toolCalls.isNotEmpty()) {
                        if (round == AiAgentTools.MAX_TOOL_ROUNDS) {
                            // Last allowed round still wants more tools: stop here and explain.
                            if (content.isBlank()) {
                                content.append(Loc.tr("查询步骤已达上限，没能完成这次回答。可以把问题拆小一点再问，比如先问「最近 30 天有哪几次训练」。"))
                            }
                            curTrace = allSteps.toList()
                            curTitle = buildTraceTitle(allSteps, sourceList.size)
                            pushState()
                            applied = true
                            break
                        }
                        curTitle = Loc.tr("正在查本地记录…")
                        curTrace = allSteps.toList()
                        pushState()
                        val toolCallsJson = JSONArray()
                        val toolMessages = mutableListOf<DeepSeekClient.Message>()
                        res.toolCalls.forEach { tc ->
                            val result = AiAgentTools.execute(
                                name = tc.name,
                                rawArgs = tc.arguments,
                                repo = repo,
                                templateStore = templateStore,
                                age = profile.age,
                                maxHr = profile.maxHr,
                                zones = profile.zones.value,
                            )
                            val kind = when (tc.name) {
                                "query_history" -> "db_list"
                                "get_session_detail" -> "db_detail"
                                "get_templates" -> "db_templates"
                                else -> "db_other"
                            }
                            allSteps += AiTraceStep(kind = kind, label = result.label, detail = result.detail, meta = result.meta)
                            toolCallsJson.put(
                                JSONObject()
                                    .put("id", tc.id)
                                    .put("type", "function")
                                    .put("function", JSONObject().put("name", tc.name).put("arguments", tc.arguments)),
                            )
                            toolMessages += DeepSeekClient.Message(role = "tool", content = result.text, toolCallId = tc.id)
                        }
                        curTrace = allSteps.toList()
                        curTitle = buildTraceTitle(allSteps, sourceList.size)
                        pushState()
                        messages = messages + DeepSeekClient.Message(
                            role = "assistant",
                            content = "",
                            toolCalls = toolCallsJson,
                        ) + toolMessages
                        continue
                    }

                    // Final answer of this request.
                    finalAnnotations = res.annotations
                    curTrace = allSteps.toList()
                    curTitle = buildTraceTitle(allSteps, sourceList.size)
                    curSources = sourceList.toList()
                    applied = true
                    break
                }

                if (runId == runSeq) {
                    val raw = content.toString()
                    val withCitations = insertCitations(raw, finalAnnotations, urlIndex)
                    finishMessage(
                        convId = conv.id,
                        assistantId = assistantId,
                        content = withCitations,
                        reasoning = reasoning.toString(),
                        usage = usageTotal,
                        error = null,
                        errorAction = null,
                        stopped = false,
                        model = model,
                        traceTitle = curTitle.takeIf { applied } ?: "",
                        traceSteps = curTrace,
                        sources = curSources,
                    )
                }
            } catch (e: CancellationException) {
                if (runId == runSeq) {
                    finishMessage(
                        conv.id, assistantId, content.toString(), reasoning.toString(), usageTotal, null, null, true, model,
                        traceTitle = curTitle, traceSteps = curTrace, sources = curSources,
                    )
                }
                throw e
            } catch (e: Exception) {
                if (runId == runSeq) {
                    val code = (e as? DeepSeekException)?.code
                    val userMessage = (e as? DeepSeekException)?.userMessage
                        ?: Loc.tr("请求失败：{0}", e.message?.take(80) ?: e.javaClass.simpleName)
                    val action = when (code) {
                        401 -> "settings"
                        402 -> "billing"
                        else -> "retry"
                    }
                    finishMessage(
                        conv.id, assistantId, content.toString(), reasoning.toString(),
                        usageTotal, userMessage, action, false, model,
                        traceTitle = curTitle, traceSteps = curTrace, sources = curSources,
                    )
                }
            } finally {
                if (runId == runSeq) {
                    _streaming.value = false
                    streamJob = null
                }
            }
        }
    }

    /** System prompt with template format, profile digest and tool rules; built per request. */
    private suspend fun buildChatSystemPrompt(prefs: AiSettings): String {
        val rows = runCatching { repo.observeAll().first() }.getOrDefault(emptyList())
        val recent = rows.take(5).mapNotNull { row ->
            runCatching { repo.observeWithDetails(row.id).first() }.getOrNull()
        }
        return AiPromptBuilder.chatSystemPrompt(
            age = profile.age,
            maxHr = profile.maxHr,
            zones = profile.zones.value,
            templates = templateStore.templates.value,
            recent = recent,
            totalSessions = rows.size,
            webEnabled = prefs.webSearchEnabled,
            localEnabled = prefs.localDataEnabled,
            autoAttach = prefs.autoAttachEnabled,
            today = LocalDate.now().toString(),
        )
    }

    private fun updateStreaming(
        convId: String,
        assistantId: String,
        content: String,
        reasoning: String,
        traceSteps: List<AiTraceStep> = emptyList(),
        traceTitle: String = "",
        sources: List<AiSource> = emptyList(),
    ) {
        val conv = _active.value ?: return
        if (conv.id != convId) return
        val updated = conv.copy(
            messages = conv.messages.map { m ->
                if (m.id == assistantId) {
                    m.copy(
                        content = content,
                        reasoning = reasoning.takeIf { it.isNotEmpty() },
                        traceSteps = traceSteps,
                        traceTitle = traceTitle,
                        sources = sources,
                    )
                } else {
                    m
                }
            },
        )
        _active.value = updated
    }

    private fun finishMessage(
        convId: String,
        assistantId: String,
        content: String,
        reasoning: String,
        usage: DeepSeekClient.Usage?,
        error: String?,
        errorAction: String?,
        stopped: Boolean,
        model: String,
        traceTitle: String = "",
        traceSteps: List<AiTraceStep> = emptyList(),
        sources: List<AiSource> = emptyList(),
    ) {
        val base = _active.value?.takeIf { it.id == convId } ?: chatStore.get(convId) ?: return
        val updated = base.copy(
            messages = base.messages.map { m ->
                if (m.id == assistantId) {
                    m.copy(
                        content = content,
                        reasoning = reasoning.takeIf { it.isNotBlank() },
                        tokens = usage?.total ?: m.tokens,
                        error = error,
                        errorAction = errorAction,
                        stopped = stopped && content.isNotBlank(),
                        model = model,
                        traceTitle = traceTitle,
                        traceSteps = traceSteps,
                        sources = sources,
                    )
                } else {
                    m
                }
            },
            updatedAt = System.currentTimeMillis(),
        )
        // A stopped reply with no text at all is not worth keeping.
        val stripped = if (stopped && content.isBlank() && error == null) {
            updated.copy(messages = updated.messages.filterNot { it.id == assistantId })
        } else {
            updated
        }
        if (_active.value?.id == convId) _active.value = stripped
        chatStore.upsert(stripped)
        if (usage != null) aiPrefs.recordUsage(usage.promptTokens, usage.completionTokens, model)
        if (stopped) _message.value = Loc.tr("已停止生成")
    }

    // -----------------------------------------------------------------------
    // Tool trace helpers
    // -----------------------------------------------------------------------

    private data class RawSource(val url: String, val title: String, val site: String, val date: String)

    private data class WebStepOut(val step: AiTraceStep, val sources: List<RawSource>)

    private class WebCallAcc(val id: String) {
        var kind: String = "search"
        var label: String = Loc.tr("搜索")
        var detail: String = ""
        var meta: String = Loc.tr("搜索中…")
        var running: Boolean = true
        var ok: Boolean = true
    }

    private fun addUsage(a: DeepSeekClient.Usage?, b: DeepSeekClient.Usage): DeepSeekClient.Usage {
        if (a == null) return b
        return DeepSeekClient.Usage(a.promptTokens + b.promptTokens, a.completionTokens + b.completionTokens)
    }

    private fun prettyUrl(url: String): String {
        if (url.isBlank()) return ""
        return runCatching {
            val u = java.net.URI(url)
            val path = (u.rawPath ?: "").trimEnd('/')
            ((u.host ?: url) + path).take(48).ifBlank { url.take(48) }
        }.getOrDefault(url.take(48))
    }

    /** Fill label/detail of a web tool call from its kind & action. */
    private fun describeCall(call: JSONObject, acc: WebCallAcc) {
        val kind = call.optString("kind").ifBlank { call.optString("type") }
        val action = call.optJSONObject("action")
        val actionType = action?.optString("type").orEmpty()
        if (kind.contains("search", true) || actionType == "search") {
            acc.kind = "search"
            acc.label = Loc.tr("搜索")
            val qs = action?.optJSONArray("queries")
            val q = if (qs != null && qs.length() > 0) {
                (0 until qs.length()).joinToString(" / ") { qs.optString(it) }
            } else {
                action?.optString("query").orEmpty()
            }
            if (q.isNotBlank()) acc.detail = q.take(70)
        } else if (kind.contains("read", true) || kind.contains("open", true) || kind.contains("find", true) ||
            actionType == "read_link" || actionType == "open_page" || actionType == "find_in_page"
        ) {
            acc.kind = "read"
            acc.label = Loc.tr("阅读")
            val url = action?.optString("url").orEmpty()
                .ifBlank { call.optJSONObject("page")?.optString("url").orEmpty() }
            if (url.isNotBlank() && acc.detail.isBlank()) acc.detail = prettyUrl(url)
            val title = call.optJSONObject("page")?.optString("title").orEmpty().trim()
            if (title.isNotEmpty()) acc.detail = title.take(44)
        } else {
            acc.kind = "web"
            acc.label = Loc.tr("联网")
        }
    }

    /** Authoritative steps + sources from the final chunk's `server_tool_calls`. */
    private fun stepsFromServerCalls(arr: JSONArray?): List<WebStepOut> {
        if (arr == null) return emptyList()
        val out = mutableListOf<WebStepOut>()
        for (i in 0 until arr.length()) {
            val stepObj = arr.optJSONObject(i) ?: continue
            val calls = stepObj.optJSONArray("calls") ?: continue
            for (j in 0 until calls.length()) {
                val call = calls.optJSONObject(j) ?: continue
                val kind = call.optString("kind").ifBlank { call.optString("type") }
                val action = call.optJSONObject("action")
                val status = call.optString("status")
                val page = call.optJSONObject("page")
                val srcArr = call.optJSONArray("sources")
                val raw = mutableListOf<RawSource>()
                if (srcArr != null) {
                    for (k in 0 until srcArr.length()) {
                        val so = srcArr.optJSONObject(k) ?: continue
                        val url = so.optString("url")
                        if (url.isBlank()) continue
                        raw += RawSource(
                            url = url,
                            title = so.optString("title").trim(),
                            site = so.optString("site_name").trim(),
                            date = so.optString("published_at").trim().take(10),
                        )
                    }
                }
                val step = if (kind.contains("search", true) || action?.optString("type") == "search") {
                    val qs = action?.optJSONArray("queries")
                    val q = if (qs != null && qs.length() > 0) {
                        (0 until qs.length()).joinToString(" / ") { qs.optString(it) }
                    } else {
                        ""
                    }
                    val ok = status != "failed" && call.optJSONObject("error") == null
                    AiTraceStep(
                        kind = "search",
                        label = Loc.tr("搜索"),
                        detail = q.take(70).ifBlank { Loc.tr("网页搜索") },
                        meta = if (ok) Loc.tr("{0} 条", raw.size) else Loc.tr("失败"),
                    )
                } else if (kind.contains("read", true) || kind.contains("open", true) || kind.contains("find", true) ||
                    page != null
                ) {
                    val title = page?.optString("title").orEmpty().trim()
                    val url = page?.optString("url").orEmpty().ifBlank { action?.optString("url").orEmpty() }
                    val ok = status != "failed" && call.optJSONObject("error") == null
                    AiTraceStep(
                        kind = "read",
                        label = Loc.tr("阅读"),
                        detail = (title.ifBlank { prettyUrl(url) }).take(44).ifBlank { Loc.tr("网页") },
                        meta = if (ok) Loc.tr("已读") else Loc.tr("失败"),
                    )
                } else {
                    AiTraceStep(kind = "web", label = Loc.tr("联网"), detail = kind.take(24), meta = status.take(12))
                }
                out += WebStepOut(step, raw)
            }
        }
        return out
    }

    /** Summary line for the trace bar, e.g. "已联网搜索 · 2 次 · 8 个来源". */
    private fun buildTraceTitle(steps: List<AiTraceStep>, sourcesCount: Int): String {
        val search = steps.count { it.kind == "search" }
        val read = steps.count { it.kind == "read" }
        val list = steps.count { it.kind == "db_list" }
        val detail = steps.count { it.kind == "db_detail" || it.kind == "db_templates" }
        val parts = mutableListOf<String>()
        if (search > 0) {
            val sb = StringBuilder(Loc.tr("已联网搜索 · {0} 次", search))
            if (sourcesCount > 0) sb.append(Loc.tr(" · {0} 个来源", sourcesCount))
            parts += sb.toString()
        }
        if (read > 0) parts += Loc.tr("已读 {0} 个网页", read)
        if (list > 0 || detail > 0) {
            val db = mutableListOf<String>()
            if (list > 0) db += Loc.tr("{0} 次查询", list)
            if (detail > 0) db += Loc.tr("读 {0} 次详情", detail)
            parts += Loc.tr("本地记录 · ") + db.joinToString(" · ")
        }
        return parts.joinToString(" ｜ ")
    }

    /**
     * Insert [1] [2] markers into the answer at each `url_citation` annotation position (code-point
     * indexes), using the global source numbering in [urlIndex].
     */
    private fun insertCitations(content: String, annotations: JSONArray?, urlIndex: Map<String, Int>): String {
        if (annotations == null || annotations.length() == 0 || content.isEmpty() || urlIndex.isEmpty()) return content
        val cps = content.codePoints().toArray()
        val markerAt = HashMap<Int, MutableList<Int>>()
        for (i in 0 until annotations.length()) {
            val a = annotations.optJSONObject(i) ?: continue
            if (a.optString("type") != "url_citation") continue
            val c = a.optJSONObject("url_citation") ?: continue
            val idx = urlIndex[c.optString("url")] ?: continue
            val end = c.optInt("end_index", -1)
            if (end < 0) continue
            val pos = end.coerceIn(0, cps.size)
            markerAt.getOrPut(pos) { mutableListOf() }.add(idx)
        }
        if (markerAt.isEmpty()) return content
        val sb = StringBuilder(content.length + markerAt.size * 4)
        for (i in 0..cps.size) {
            markerAt[i]?.let { list ->
                list.distinct().sorted().forEach { sb.append('[').append(it).append(']') }
            }
            if (i < cps.size) sb.appendCodePoint(cps[i])
        }
        return sb.toString()
    }

    // -----------------------------------------------------------------------
    // Conversations
    // -----------------------------------------------------------------------

    /** Chat page header "新对话": leave the current conversation (kept in history). */
    fun newConversation() {
        if (streamJob?.isActive == true) streamJob?.cancel()
        _active.value = null
    }

    fun openConversation(id: String) {
        if (streamJob?.isActive == true) streamJob?.cancel()
        _active.value = chatStore.get(id)
    }

    fun deleteConversation(id: String) {
        if (_active.value?.id == id) {
            if (streamJob?.isActive == true) streamJob?.cancel()
            _active.value = null
        }
        chatStore.delete(id)
        _message.value = Loc.tr("已删除这条对话")
    }

    fun clearConversations() {
        if (streamJob?.isActive == true) streamJob?.cancel()
        _active.value = null
        chatStore.clear()
        _message.value = Loc.tr("已清空全部对话")
    }

    // -----------------------------------------------------------------------
    // Template import
    // -----------------------------------------------------------------------

    /** Parse a template JSON out of an assistant reply and show the preview dialog. */
    fun openImportPreview(content: String) {
        TemplateImportParser.parse(content).fold(
            onSuccess = { _importPreview.value = it },
            onFailure = { _message.value = it.message ?: Loc.tr("没有找到模板 JSON") },
        )
    }

    fun dismissImport() {
        _importPreview.value = null
    }

    /**
     * Save the previewed template into "我的模板" (does not switch the current template). Heart-rate
     * zone overrides proposed by the AI JSON are only merged if the user opts in.
     */
    fun saveImported(applyGlobalZones: Boolean): Long? {
        val parsed = _importPreview.value ?: return null
        val created = templateStore.addCustom(parsed.name, parsed.items)
        val before = profile.zones.value
        val merged = if (applyGlobalZones) TemplateImportParser.applyZones(before, parsed.zones) else before
        val zonesChanged = merged != before
        if (zonesChanged) profile.updateZones(merged)
        _importPreview.value = null
        _active.value?.let { chatStore.markImported(it.id) }
        _message.value = Loc.tr("已保存为我的模板：{0}", created.name) + if (zonesChanged) Loc.tr("，心率区间已按 AI 方案更新") else ""
        return created.id
    }

    // -----------------------------------------------------------------------
    // Settings
    // -----------------------------------------------------------------------

    /**
     * Tests the pasted key first and only stores it on success, so a typo never replaces a
     * working key and the first-run page stays visible with the error.
     */
    fun saveKeyAndTest(rawKey: String) {
        val key = rawKey.trim()
        if (key.isEmpty()) {
            _testState.value = AiTestState.Failed(Loc.tr("请先粘贴 API Key"))
            return
        }
        val current = aiPrefs.settings.value
        if (current.hasKey && key == current.apiKey) {
            testConnection()
            return
        }
        if (_testState.value is AiTestState.Testing) return
        _testState.value = AiTestState.Testing
        val model = current.model
        viewModelScope.launch {
            val result = DeepSeekClient.testConnection(key, model)
            result.fold(
                onSuccess = { okModel ->
                    aiPrefs.saveKey(key)
                    aiPrefs.setTestResult(true)
                    _testState.value = AiTestState.Ok(Loc.tr("连接成功 · {0} 可用", okModel))
                },
                onFailure = { e ->
                    _testState.value = AiTestState.Failed(e.message ?: Loc.tr("连接失败"))
                },
            )
        }
    }

    fun testConnection() {
        val s = aiPrefs.settings.value
        if (!s.hasKey) {
            _testState.value = AiTestState.Failed(Loc.tr("请先填写 API Key"))
            return
        }
        _testState.value = AiTestState.Testing
        viewModelScope.launch {
            val result = DeepSeekClient.testConnection(s.apiKey, s.model)
            result.fold(
                onSuccess = { model ->
                    aiPrefs.setTestResult(true)
                    _testState.value = AiTestState.Ok(Loc.tr("连接成功 · {0} 可用", model))
                },
                onFailure = { e ->
                    aiPrefs.setTestResult(false)
                    _testState.value = AiTestState.Failed(e.message ?: Loc.tr("连接失败"))
                },
            )
        }
    }

    fun clearKey() {
        if (streamJob?.isActive == true) streamJob?.cancel()
        aiPrefs.clearKey()
        _testState.value = AiTestState.Idle
        _message.value = Loc.tr("已清除 API Key")
    }

    fun setModel(model: String) {
        aiPrefs.setModel(model)
        _testState.value = AiTestState.Idle
    }

    fun setThinkingEnabled(enabled: Boolean) {
        aiPrefs.setThinkingEnabled(enabled)
    }

    fun setConfirmBeforeSend(enabled: Boolean) {
        aiPrefs.setConfirmBeforeSend(enabled)
    }

    fun setWebSearchEnabled(enabled: Boolean) {
        aiPrefs.setWebSearchEnabled(enabled)
    }

    fun setLocalDataEnabled(enabled: Boolean) {
        aiPrefs.setLocalDataEnabled(enabled)
    }

    fun setAutoAttachEnabled(enabled: Boolean) {
        aiPrefs.setAutoAttachEnabled(enabled)
    }

    fun resetTestState() {
        _testState.value = AiTestState.Idle
    }

    fun clearUsage() {
        aiPrefs.clearUsage()
        _message.value = Loc.tr("已清空本机用量统计")
    }

    fun consumeMessage() {
        _message.value = null
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private fun newId(): String = "m_${System.currentTimeMillis()}_${(++seq)}"

    private fun titleFor(p: AiPreparedPrompt): String {
        val template = p.fields.firstOrNull { it.label == "模板" }?.value?.substringBefore("（")?.trim()
        return when {
            p.actionLabel.startsWith("分析这次心电图") -> Loc.tr("心电图解读")
            p.actionLabel.startsWith("分析") && !template.isNullOrBlank() -> Loc.tr("分析：{0}", template)
            p.actionLabel.startsWith("总结最近 1") -> Loc.tr("分析最近一次训练")
            p.actionLabel.startsWith("总结") -> p.actionLabel
            p.actionLabel.startsWith("定制") -> Loc.tr("定制训练模板")
            else -> p.actionLabel
        }
    }

    private fun titleFromText(text: String): String {
        val flat = text.replace(Regex("\\s+"), " ").trim()
        return if (flat.length <= 18) flat else flat.take(18) + "…"
    }

    private fun userMessageFor(p: AiPreparedPrompt, now: Long): AiChatMessage {
        val template = p.fields.firstOrNull { it.label == "模板" }?.value
        val result = p.fields.firstOrNull { it.label == "结果" }?.value
        val heartRate = p.fields.firstOrNull { it.label == "心率" }?.value
        val ecgLine = if (p.actionLabel.startsWith("分析这次心电图")) {
            listOfNotNull(
                p.fields.firstOrNull { it.label == "记录时间" }?.value,
                heartRate,
                p.fields.firstOrNull { it.label == "HRV" }?.value,
            ).joinToString("\n").takeIf { it.isNotBlank() }
        } else {
            null
        }
        val line = if (template != null) {
            listOfNotNull(template, listOfNotNull(result, heartRate).joinToString(" · ").takeIf { it.isNotBlank() })
                .joinToString("\n")
        } else if (ecgLine != null) {
            ecgLine
        } else {
            val attached = p.fields.joinToString("、") { it.label }
            val profileLine = p.fields.firstOrNull { it.label == "个人参数" }?.value.orEmpty()
            listOfNotNull(Loc.tr("已附带：{0}", attached), profileLine.takeIf { it.isNotBlank() }).joinToString("\n")
        }
        return AiChatMessage(
            id = newId(),
            role = "user",
            content = p.prompt,
            dataTitle = p.actionLabel,
            dataLine = line.takeIf { it.isNotBlank() },
            dataFull = p.prompt,
            createdAt = now,
        )
    }

    companion object {
        private const val SYSTEM_PROMPT =
            "你是「HIIT 心率训练」App 里的 AI 教练，擅长分析 HIIT 训练记录、总结训练趋势、根据用户情况定制 HIIT 训练模板。" +
                "请用简体中文简洁回答，分点表述，结论先行。不要做医学诊断；涉及疾病、胸痛、头晕等情况时建议就医。"
    }
}
