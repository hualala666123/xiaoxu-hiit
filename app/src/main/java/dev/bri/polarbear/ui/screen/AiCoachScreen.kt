package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.ai.AiChatMessage
import dev.bri.polarbear.ai.AiConversation
import dev.bri.polarbear.ai.AiModels
import dev.bri.polarbear.ai.AiSettings
import dev.bri.polarbear.ai.AiSource
import dev.bri.polarbear.ai.DeepSeekClient
import dev.bri.polarbear.ai.TemplateImportParser
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.CardBg
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneBlue
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneAmber
import dev.bri.polarbear.ui.theme.ZoneAmberBg
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneBlueText
import dev.bri.polarbear.ui.theme.ZoneGray
import dev.bri.polarbear.ui.theme.ZoneGreen
import dev.bri.polarbear.ui.theme.ZoneGreenBg
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.viewmodel.AiCoachViewModel
import dev.bri.polarbear.viewmodel.AiTestState
import dev.bri.polarbear.workout.ZoneRange
import kotlinx.coroutines.flow.collectLatest

private enum class AiPage { CHAT, HISTORY, SETTINGS }

/**
 * Native AI coach screen: chat with the DeepSeek API (or first-run API key setup), the local
 * conversation history page and the AI settings page are all hosted here.
 */
@Composable
fun AiCoachScreen(
    viewModel: AiCoachViewModel,
    action: String,
    sessionId: Long,
    ecgId: Long = 0L,
    onBack: () -> Unit,
    onOpenTemplateEditor: (Long) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as PolarBearApp

    val settings by viewModel.settings.collectAsState()
    val usage by viewModel.usage.collectAsState()
    val active by viewModel.active.collectAsState()
    val streaming by viewModel.streaming.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val importPreview by viewModel.importPreview.collectAsState()
    val testState by viewModel.testState.collectAsState()
    val message by viewModel.message.collectAsState()
    val conversations by viewModel.conversations.collectAsState()
    val latestSummary by viewModel.latestSummary.collectAsState()
    val hasRecords by viewModel.hasRecords.collectAsState()
    val zones by app.userSettings.zones.collectAsState()
    val maxHr = app.userSettings.maxHr
    val age = app.userSettings.age

    var page by remember { mutableStateOf(AiPage.CHAT) }
    var input by remember { mutableStateOf("") }
    var keyInput by remember { mutableStateOf("") }

    LaunchedEffect(action, sessionId, ecgId) { viewModel.prepareForRoute(action, sessionId, ecgId) }

    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    // First-run setup just succeeded: clear the test state and run the original entry action.
    LaunchedEffect(settings.hasKey, testState, page) {
        if (page == AiPage.CHAT && settings.hasKey && testState is AiTestState.Ok) {
            viewModel.resetTestState()
            viewModel.runInitialActionIfPending()
        }
    }

    BackHandler(enabled = page != AiPage.CHAT) {
        if (page == AiPage.SETTINGS) viewModel.resetTestState()
        page = AiPage.CHAT
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        when (page) {
            AiPage.HISTORY -> AiHistoryPage(
                conversations = conversations,
                onBack = { page = AiPage.CHAT },
                onOpen = { id ->
                    viewModel.openConversation(id)
                    page = AiPage.CHAT
                },
                onDelete = { id -> viewModel.deleteConversation(id) },
                onClearAll = { viewModel.clearConversations() },
                onNew = {
                    viewModel.newConversation()
                    page = AiPage.CHAT
                },
            )

            AiPage.SETTINGS -> AiSettingsPage(
                settings = settings,
                usage = usage,
                testState = testState,
                onBack = {
                    viewModel.resetTestState()
                    page = AiPage.CHAT
                },
                onSaveKey = { key -> viewModel.saveKeyAndTest(key) },
                onClearKey = { viewModel.clearKey() },
                onRetest = { viewModel.testConnection() },
                onResetTest = { viewModel.resetTestState() },
                onModel = { viewModel.setModel(it) },
                onThinking = { viewModel.setThinkingEnabled(it) },
                onConfirmBeforeSend = { viewModel.setConfirmBeforeSend(it) },
                onWebSearch = { viewModel.setWebSearchEnabled(it) },
                onLocalData = { viewModel.setLocalDataEnabled(it) },
                onAutoAttach = { viewModel.setAutoAttachEnabled(it) },
                onClearUsage = { viewModel.clearUsage() },
                onOpenPlatform = { openExternalUrl(context, DeepSeekClient.OPEN_PLATFORM_URL) },
            )

            AiPage.CHAT -> {
                AiTopBar(
                    title = Loc.tr("AI 教练"),
                    onBack = onBack,
                    actions = listOf(
                        Loc.tr("新对话") to {
                            input = ""
                            viewModel.newConversation()
                        },
                        Loc.tr("历史") to { page = AiPage.HISTORY },
                        Loc.tr("设置") to { page = AiPage.SETTINGS },
                    ),
                )
                if (!settings.hasKey) {
                    AiSetupPage(
                        keyInput = keyInput,
                        onKeyInput = { keyInput = it },
                        testState = testState,
                        onSaveAndTest = { viewModel.saveKeyAndTest(keyInput) },
                        onPaste = {
                            val pasted = readClipboard(context)
                            if (!pasted.isNullOrBlank()) {
                                keyInput = pasted.trim()
                            } else {
                                Toast.makeText(context, Loc.tr("剪贴板是空的"), Toast.LENGTH_SHORT).show()
                            }
                        },
                        onOpenPlatform = { openExternalUrl(context, DeepSeekClient.OPEN_PLATFORM_URL) },
                    )
                } else {
                    ChatBody(
                        viewModel = viewModel,
                        settings = settings,
                        active = active,
                        streaming = streaming,
                        input = input,
                        onInput = { input = it },
                        latestSummary = latestSummary,
                        hasRecords = hasRecords,
                        maxHr = maxHr,
                        age = age,
                        zones = zones,
                        onOpenSettings = { page = AiPage.SETTINGS },
                        onToggleWeb = { viewModel.setWebSearchEnabled(it) },
                        onTemplateChip = { based -> viewModel.prepareTemplateInChat(based) },
                        onSendText = { text -> viewModel.sendText(text) },
                    )
                }
            }
        }
    }

    pending?.let { prompt ->
        AiConfirmDialog(
            prompt = prompt,
            confirmEnabled = settings.confirmBeforeSend,
            onToggleConfirm = { viewModel.setConfirmBeforeSend(it) },
            onCancel = { viewModel.dismissPending() },
            onConfirm = { viewModel.confirmPending() },
        )
    }

    importPreview?.let { parsed ->
        AiImportPreviewDialog(
            parsed = parsed,
            maxHr = maxHr,
            zones = zones,
            onCancel = { viewModel.dismissImport() },
            onSave = { applyGlobalZones ->
                val id = viewModel.saveImported(applyGlobalZones)
                if (id != null) onOpenTemplateEditor(id)
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Chat page
// ---------------------------------------------------------------------------

@Composable
private fun ColumnScope.ChatBody(
    viewModel: AiCoachViewModel,
    settings: AiSettings,
    active: AiConversation?,
    streaming: Boolean,
    input: String,
    onInput: (String) -> Unit,
    latestSummary: String?,
    hasRecords: Boolean,
    maxHr: Int,
    age: Int,
    zones: List<ZoneRange>,
    onOpenSettings: () -> Unit,
    onToggleWeb: (Boolean) -> Unit,
    onTemplateChip: (Boolean) -> Unit,
    onSendText: (String) -> Unit,
) {
    val conv = active
    val scroll = rememberScrollState()
    val hasSessionContext = conv?.messages?.any { it.dataTitle == "分析这次训练" } == true
    LaunchedEffect(conv?.id) {
        snapshotFlow { scroll.maxValue }.collectLatest { max ->
            if (max > 0) scroll.animateScrollTo(max)
        }
    }

    Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
        // Meta row: connection / model info and conversation tokens.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(ZoneGreen))
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (conv == null) {
                    Loc.tr("API 已连接 · {0} · 深度思考{1}", settings.model, if (settings.thinkingEnabled) Loc.tr("开") else Loc.tr("关"))
                } else {
                    "${settings.model} · ${AiModels.shortLabel(settings.model)}"
                },
                fontSize = 11.sp,
                color = Ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val tokens = conv?.totalTokens ?: 0
            if (tokens > 0) {
                Text(Loc.tr("本对话约 {0} tokens", formatTokenCount(tokens)), fontSize = 11.sp, color = Ink3, maxLines = 1)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(horizontal = 14.dp),
        ) {
            if (conv == null) {
                WelcomeContent(
                    latestSummary = latestSummary,
                    hasRecords = hasRecords,
                    maxHr = maxHr,
                    age = age,
                    onAnalyzeLatest = { viewModel.analyzeRecent(1) },
                    onSummary5 = { viewModel.analyzeRecent(5) },
                    onCustomTemplate = { viewModel.prepareCustomTemplate() },
                )
            } else {
                conv.messages.forEachIndexed { index, msg ->
                    val isLast = index == conv.messages.lastIndex
                    if (msg.role == "user") {
                        UserBubble(msg)
                    } else {
                        AssistantBubble(
                            message = msg,
                            isLast = isLast,
                            streaming = streaming && isLast,
                            maxHr = maxHr,
                            zones = zones,
                            fallback = if (streaming && isLast) null else templateFallbackFor(conv, msg, index),
                            onRetry = { viewModel.retryLast() },
                            onOpenSettings = onOpenSettings,
                            onOpenImport = { content -> viewModel.openImportPreview(content) },
                            onSendText = onSendText,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        if (conv != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 1.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AiQuickChip(
                    text = Loc.tr("✦ 设计模板"),
                    primary = true,
                    enabled = !streaming,
                    onClick = { onTemplateChip(false) },
                )
                if (hasSessionContext) {
                    AiQuickChip(
                        text = Loc.tr("基于这次训练"),
                        primary = false,
                        enabled = !streaming,
                        onClick = { onTemplateChip(true) },
                    )
                }
                AiQuickChip(
                    text = Loc.tr("改心率区间"),
                    primary = false,
                    enabled = true,
                    onClick = { onInput(ZONE_EDIT_PREFILL) },
                )
            }
        }
        AiComposer(
            value = input,
            onValueChange = onInput,
            streaming = streaming,
            hint = if (conv == null) {
                Loc.tr("每次调用 API 按 token 计费；发送训练数据前会先确认")
            } else {
                Loc.tr("AI 建议仅供参考，不替代医生或教练的面对面评估")
            },
            webEnabled = settings.webSearchEnabled,
            onToggleWeb = onToggleWeb,
            onSend = { if (viewModel.sendText(input)) onInput("") },
            onStop = { viewModel.stopStreaming() },
        )
    }
}

@Composable
private fun WelcomeContent(
    latestSummary: String?,
    hasRecords: Boolean,
    maxHr: Int,
    age: Int,
    onAnalyzeLatest: () -> Unit,
    onSummary5: () -> Unit,
    onCustomTemplate: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(ZoneBlue),
            contentAlignment = Alignment.Center,
        ) {
            Text("✦", fontSize = 16.sp, color = Paper)
        }
        Text(
            text = Loc.tr("今天想练点什么？"),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = Loc.tr("根据你的训练记录、最大心率和区间，帮你分析、总结和定制方案"),
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            color = Ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 3.dp, start = 22.dp, end = 22.dp),
        )
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AiQuickCard(
                title = Loc.tr("分析最近一次"),
                subtitle = latestSummary ?: Loc.tr("还没有训练记录，先完成一次训练"),
                enabled = hasRecords,
                onClick = onAnalyzeLatest,
            )
            AiQuickCard(
                title = Loc.tr("总结最近 5 次"),
                subtitle = Loc.tr("近 5 次的平均心率、恢复和完成度趋势"),
                enabled = hasRecords,
                onClick = onSummary5,
            )
            AiQuickCard(
                title = Loc.tr("定制训练模板"),
                subtitle = Loc.tr("按年龄 {0}、最大心率 {1} 和现有模板生成新方案", age, maxHr),
                enabled = true,
                onClick = onCustomTemplate,
            )
        }
        Text(
            text = Loc.tr("也可以直接在下面输入问题，比如「这周练几次合适？」"),
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = Ink3,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun AiQuickCard(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(13.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardBg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("✦", fontSize = 11.sp, color = if (enabled) ZoneBlueDark else Ink3)
                Spacer(Modifier.width(5.dp))
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) Ink else Ink3,
                    maxLines = 1,
                )
            }
            Text(
                text = subtitle,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = if (enabled) Ink2 else Ink3,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        Text("›", fontSize = 18.sp, color = Ink3)
    }
}

@Composable
private fun UserBubble(message: AiChatMessage) {
    var expanded by remember(message.id) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 290.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ZoneBlueBg)
                .padding(horizontal = 11.dp, vertical = 9.dp),
        ) {
            if (message.dataTitle != null) {
                Text(
                    text = message.dataTitle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ZoneBlueText,
                )
                val lines = (message.dataLine ?: "").split("\n").filter { it.isNotBlank() }
                lines.forEachIndexed { i, line ->
                    Text(
                        text = line,
                        fontSize = if (i == 0) 13.sp else 11.5.sp,
                        lineHeight = if (i == 0) 19.sp else 17.sp,
                        fontWeight = if (i == 0) FontWeight.Medium else FontWeight.Normal,
                        color = if (i == 0) ZoneBlueText else ZoneBlueDark,
                        modifier = Modifier.padding(top = if (i == 0) 3.dp else 2.dp),
                    )
                }
                if (message.dataFull != null) {
                    Text(
                        text = if (expanded) Loc.tr("收起完整数据 ▴") else Loc.tr("查看完整数据 ▾"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = ZoneBlueDark,
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { expanded = !expanded }
                            .padding(vertical = 2.dp),
                    )
                    if (expanded) {
                        Text(
                            text = message.dataFull,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = ZoneBlueDark,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            } else {
                Text(
                    text = message.content,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = ZoneBlueText,
                )
            }
        }
    }
}

@Composable
private fun AssistantBubble(
    message: AiChatMessage,
    isLast: Boolean,
    streaming: Boolean,
    maxHr: Int,
    zones: List<ZoneRange>,
    fallback: TemplateFallback?,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenImport: (String) -> Unit,
    onSendText: (String) -> Unit,
) {
    val context = LocalContext.current
    var showJson by remember(message.id) { mutableStateOf(false) }
    var reasoningExpanded by remember(message.id) { mutableStateOf(false) }
    var traceExpanded by remember(message.id) { mutableStateOf(false) }

    val parsed = remember(message.content) {
        if (message.content.isBlank()) null else TemplateImportParser.parse(message.content).getOrNull()
    }
    val waiting = streaming && message.error == null && message.content.isBlank()
    val hasContent = message.content.isNotBlank()

    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardBg)
                .padding(11.dp),
        ) {
            // Thinking section (thinking mode only)
            if (!message.reasoning.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { reasoningExpanded = !reasoningExpanded }
                        .padding(vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Loc.tr("思考过程"), fontSize = 11.sp, fontWeight = FontWeight.Medium, color = ZoneBlueDark)
                    Spacer(Modifier.width(4.dp))
                    Text(if (reasoningExpanded) "▴" else "▾", fontSize = 11.sp, color = ZoneBlueDark)
                    if (waiting) {
                        Spacer(Modifier.width(8.dp))
                        Text(Loc.tr("思考中…"), fontSize = 11.sp, color = Ink2)
                    }
                }
                if (reasoningExpanded) {
                    Text(
                        text = message.reasoning,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = Ink2,
                        modifier = Modifier.padding(top = 5.dp, bottom = 2.dp),
                    )
                }
                if (hasContent) Spacer(Modifier.height(6.dp))
            }

            if (message.traceSteps.isNotEmpty() || message.traceTitle.isNotBlank()) {
                AiToolTrace(
                    message = message,
                    expanded = traceExpanded,
                    streaming = streaming,
                    onToggle = { traceExpanded = !traceExpanded },
                )
                if (hasContent || waiting) Spacer(Modifier.height(7.dp))
            }

            if (hasContent) {
                val bodyText = if (parsed != null) templateTextWithoutJson(message.content) else message.content
                if (bodyText.isNotBlank()) AiMarkdown(bodyText)
                if (parsed != null) {
                    AiTemplateCard(
                        parsed = parsed,
                        maxHr = maxHr,
                        zones = zones,
                        onPreview = { onOpenImport(message.content) },
                        onShowJson = { showJson = true },
                    )
                }
            } else if (waiting) {
                Text(
                    text = if (message.traceTitle.isNotBlank()) message.traceTitle else if (!message.reasoning.isNullOrBlank()) Loc.tr("正在生成…") else Loc.tr("正在思考…"),
                    fontSize = 12.5.sp,
                    color = Ink2,
                )
            }

            if (message.sources.isNotEmpty() && !streaming) {
                AiSourceList(sources = message.sources)
            }

            if (fallback != null && !streaming) {
                AiFallbackCard(fallback = fallback, onSendText = onSendText)
            }

            if (message.error != null) {
                if (hasContent) Spacer(Modifier.height(6.dp))
                Text(
                    text = message.error,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = ZoneRedDark,
                )
                val actionLabel = when (message.errorAction) {
                    "settings" -> Loc.tr("去设置")
                    "billing" -> Loc.tr("打开开放平台")
                    else -> Loc.tr("重试")
                }
                Spacer(Modifier.height(7.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ZoneBlueBg)
                        .clickable {
                            when (message.errorAction) {
                                "settings" -> onOpenSettings()
                                "billing" -> openExternalUrl(context, DeepSeekClient.OPEN_PLATFORM_URL)
                                else -> onRetry()
                            }
                        }
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                ) {
                    Text(actionLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ZoneBlueDark)
                }
            }

            if (message.stopped) {
                Text(
                    text = Loc.tr("已停止生成"),
                    fontSize = 11.sp,
                    color = Ink3,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            if (!streaming && !waiting && (hasContent || message.error != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasContent) {
                        Text(
                            text = Loc.tr("复制"),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Ink2,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .clickable {
                                    copyToClipboard(context, Loc.tr("AI 回复"), message.content)
                                    Toast.makeText(context, Loc.tr("已复制"), Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    if (isLast && !streaming && message.error == null) {
                        Text(
                            text = Loc.tr("重试"),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Ink2,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .clickable(onClick = onRetry)
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    val tokens = message.tokens
                    if (tokens != null && tokens > 0) {
                        Text("${formatTokenCount(tokens)} tokens", fontSize = 11.sp, color = Ink3)
                    }
                }
            }
        }
    }

    if (showJson) {
        TemplateJsonDialog(
            json = extractTemplateJson(message.content),
            onDismiss = { showJson = false },
        )
    }
}

private data class TemplateFallback(val title: String, val sub: String, val action: String, val message: String)

private const val ZONE_EDIT_PREFILL = "把高强度心率区间改成 75–100%，然后按新区间帮我设计一个训练模板"

/**
 * When an assistant reply looks like a template suggestion but carries no importable template JSON
 * (free-typed request, old conversation, or a JSON that failed validation), offer a one-tap resend.
 */
private fun templateFallbackFor(conv: AiConversation, msg: AiChatMessage, index: Int): TemplateFallback? {
    if (msg.role != "assistant" || msg.error != null || msg.content.isBlank()) return null
    if (TemplateImportParser.parse(msg.content).isSuccess) return null
    val content = msg.content
    val looksLikeJson = content.contains("```json") || content.contains("\"items\"")
    if (looksLikeJson) {
        val reason = TemplateImportParser.parse(content).exceptionOrNull()?.message ?: Loc.tr("模板 JSON 校验失败")
        return TemplateFallback(
            title = Loc.tr("模板格式有误：{0}", reason),
            sub = Loc.tr("不改方案内容，只让 AI 把 JSON 字段补齐"),
            action = Loc.tr("让 AI 修正格式"),
            message = Loc.tr("上面回复里的模板 JSON 校验没通过（{0}）。请不要改方案内容，按可导入格式重新输出完整模板 JSON（回复最后附一个 ```json 代码块，格式与规则同系统说明）。", reason),
        )
    }
    val prevUser = conv.messages.subList(0, index).lastOrNull { it.role == "user" }
    val templateTitle = conv.title.contains("定制") || conv.title.contains("模板") || conv.title.contains("设计模板")
    val intent = if (prevUser == null) {
        false
    } else if (prevUser.dataTitle != null) {
        // Prepared actions: only the template chips count (analysis / summary replies never do).
        prevUser.dataTitle.contains("模板") || prevUser.dataTitle.contains("设计")
    } else {
        val askWords = listOf(Loc.tr("设计"), Loc.tr("定制"), Loc.tr("生成"), Loc.tr("做个"), Loc.tr("做一个"), Loc.tr("排一个"), Loc.tr("排个"), Loc.tr("改一下"), Loc.tr("修改"), Loc.tr("优化"), Loc.tr("调整"), Loc.tr("来一个"), Loc.tr("给我"), Loc.tr("写一个"), Loc.tr("安排"), Loc.tr("重新"))
        val objWords = listOf(Loc.tr("模板"), Loc.tr("计划"), Loc.tr("方案"), Loc.tr("课表"), Loc.tr("训练安排"), Loc.tr("训练计划"))
        askWords.any { prevUser.content.contains(it) } && objWords.any { prevUser.content.contains(it) }
    }
    if (!templateTitle && !intent) return null
    return TemplateFallback(
        title = Loc.tr("这条回复里没有可导入的模板"),
        sub = Loc.tr("让 AI 把上面的方案原样整理成模板 JSON，接着这条对话继续"),
        action = Loc.tr("让 AI 按可导入格式重发"),
        message = Loc.tr("请把你上面的方案整理成可导入的模板 JSON：不要改动方案内容，只在回复最后附一个 ```json 代码块（格式与规则同系统说明）。"),
    )
}

@Composable
private fun AiQuickChip(text: String, primary: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val alpha = if (enabled) 1f else 0.45f
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (primary) ZoneBlueBg.copy(alpha = alpha) else CardBg.copy(alpha = alpha))
            .border(
                1.dp,
                if (primary) ZoneBlue.copy(alpha = 0.45f) else Ink3.copy(alpha = 0.35f),
                RoundedCornerShape(999.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
            color = if (primary) ZoneBlueDark else Ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun AiToolTrace(
    message: AiChatMessage,
    expanded: Boolean,
    streaming: Boolean,
    onToggle: () -> Unit,
) {
    val hasWeb = message.traceSteps.any { !it.kind.startsWith("db") }
    val hasDb = message.traceSteps.any { it.kind.startsWith("db") }
    val dbOnly = hasDb && !hasWeb
    val bg = if (dbOnly) ZoneGreenBg else ZoneBlueBg
    val fg = if (dbOnly) ZoneGreenDark else ZoneBlueDark
    val running = streaming && (message.traceSteps.any { it.running } || message.traceTitle.contains("中") || message.traceTitle.contains("…"))
    val maxSteps = 8
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(bg)
                .clickable(onClick = onToggle)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (hasWeb) "🌐" else "📊", fontSize = 11.sp, color = fg)
            Spacer(Modifier.width(5.dp))
            Text(
                text = message.traceTitle.ifBlank { if (hasDb) Loc.tr("正在查本地记录…") else Loc.tr("正在联网搜索…") },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (message.traceSteps.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (expanded) Loc.tr("收起 ▴") else Loc.tr("展开 ▾"),
                    fontSize = 10.5.sp,
                    color = fg.copy(alpha = 0.85f),
                    maxLines = 1,
                )
            }
        }
        if (expanded && message.traceSteps.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 5.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(CardBg2)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                message.traceSteps.take(maxSteps).forEach { step ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (step.running) ZoneAmber else ZoneGreen),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(step.label, fontSize = 10.5.sp, color = Ink2, maxLines = 1)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = step.detail.ifBlank { step.label },
                            fontSize = 10.5.sp,
                            color = Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (step.meta.isNotBlank()) {
                            Spacer(Modifier.width(5.dp))
                            Text(step.meta, fontSize = 10.sp, color = Ink2, maxLines = 1)
                        }
                    }
                }
                if (message.traceSteps.size > maxSteps) {
                    Text(
                        text = Loc.tr("还有 {0} 步未显示", message.traceSteps.size - maxSteps),
                        fontSize = 10.sp,
                        color = Ink3,
                    )
                }
            }
        }
    }
}

@Composable
private fun AiSourceList(sources: List<AiSource>) {
    val context = LocalContext.current
    val shown = sources.take(8)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 7.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(CardBg2)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        shown.forEach { src ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { openExternalUrl(context, src.url) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${src.index}", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = ZoneBlueDark, modifier = Modifier.width(16.dp))
                Text(
                    text = src.title.ifBlank { src.url },
                    fontSize = 10.5.sp,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val meta = listOf(src.site, src.date).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.width(5.dp))
                    Text(meta, fontSize = 10.sp, color = Ink3, maxLines = 1)
                }
            }
        }
        if (sources.size > shown.size) {
            Text(Loc.tr("还有 {0} 个来源未列出", sources.size - shown.size), fontSize = 10.sp, color = Ink3)
        }
    }
}

@Composable
private fun AiFallbackCard(fallback: TemplateFallback, onSendText: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 7.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(ZoneAmberBg)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(fallback.title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ZoneAmberText)
        Text(
            text = fallback.sub,
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            color = ZoneAmberText.copy(alpha = 0.9f),
            modifier = Modifier.padding(top = 2.dp),
        )
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Paper)
                .border(1.dp, ZoneAmberText.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                .clickable { onSendText(fallback.message) }
                .padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
            Text(fallback.action, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ZoneAmberText)
        }
    }
}

@Composable
private fun TemplateJsonDialog(json: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AiDialogCard(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = Loc.tr("模板 JSON"),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = Loc.tr("复制"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = ZoneBlueDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        copyToClipboard(context, Loc.tr("模板 JSON"), json)
                        Toast.makeText(context, Loc.tr("已复制"), Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(CardBg)
                .horizontalScroll(rememberScrollState())
                .padding(9.dp),
        ) {
            Text(
                text = json,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = Ink,
            )
        }
        AiOutlineButton(
            text = Loc.tr("关闭"),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
    }
}

@Composable
private fun AiComposer(
    value: String,
    onValueChange: (String) -> Unit,
    streaming: Boolean,
    hint: String,
    webEnabled: Boolean,
    onToggleWeb: (Boolean) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val canSend = value.isNotBlank() && !streaming
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(CardBg)
                .padding(start = 6.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (webEnabled) ZoneBlueBg else CardBg2)
                    .border(
                        1.dp,
                        if (webEnabled) ZoneBlue.copy(alpha = 0.45f) else Ink3.copy(alpha = 0.25f),
                        RoundedCornerShape(999.dp),
                    )
                    .clickable { onToggleWeb(!webEnabled) }
                    .padding(horizontal = 7.dp, vertical = 5.dp),
            ) {
                Text(
                    text = if (webEnabled) Loc.tr("🌐 联网") else Loc.tr("🌐 关"),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (webEnabled) ZoneBlueDark else Ink3,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(6.dp))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                textStyle = TextStyle(fontSize = 13.sp, color = Ink, lineHeight = 18.sp),
                cursorBrush = SolidColor(ZoneBlue),
                maxLines = 4,
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(Loc.tr("给 AI 教练发消息…"), fontSize = 13.sp, color = Ink3, maxLines = 1)
                        }
                        inner()
                    }
                },
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            streaming -> BtnDark
                            canSend -> ZoneBlue
                            else -> ZoneGray
                        },
                    )
                    .clickable(enabled = streaming || canSend) {
                        if (streaming) onStop() else onSend()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (streaming) "■" else "↑",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Paper,
                )
            }
        }
        Text(
            text = hint,
            fontSize = 10.5.sp,
            color = Ink3,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}
