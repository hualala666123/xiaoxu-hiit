package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.ble.BleUiState
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.GhostButton
import dev.bri.polarbear.ui.components.HrGauge
import dev.bri.polarbear.ui.components.HrLineChart
import dev.bri.polarbear.ui.components.Pill
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.components.XLabel
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.HairlineStrong
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneAmber
import dev.bri.polarbear.ui.theme.ZoneAmberBg
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneBlue
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneBlueText
import dev.bri.polarbear.ui.theme.ZoneGreen
import dev.bri.polarbear.ui.theme.ZoneGreenBg
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.ui.theme.ZoneGray
import dev.bri.polarbear.ui.theme.ZoneRed
import dev.bri.polarbear.ui.theme.ZoneRedBg
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.ui.theme.ZoneTeal
import dev.bri.polarbear.ui.theme.ZoneTealDark
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.viewmodel.AerobicOffer
import dev.bri.polarbear.viewmodel.AiChatItem
import dev.bri.polarbear.viewmodel.AiDecisionUi
import dev.bri.polarbear.viewmodel.BleViewModel
import dev.bri.polarbear.viewmodel.WorkoutExecutionViewModel
import dev.bri.polarbear.viewmodel.WorkoutState
import dev.bri.polarbear.viewmodel.ZoneStatus
import dev.bri.polarbear.viewmodel.nextAiCheckpointHint
import dev.bri.polarbear.workout.AI_RECOVERY_DROP_BPM
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.aiInitialTarget
import dev.bri.polarbear.workout.isTimedShortInterval
import dev.bri.polarbear.workout.aiRecoveryAdjustLimit
import dev.bri.polarbear.workout.aiRecoveryCapFor
import dev.bri.polarbear.workout.aiScaledTarget
import dev.bri.polarbear.workout.buildAerobicBands
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.normalizeZones
import dev.bri.polarbear.workout.smartTargetSeconds
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WorkoutScreen(
    viewModel: WorkoutExecutionViewModel,
    bleVm: BleViewModel,
    templateId: Long,
    onFinished: (Long) -> Unit,
) {
    val workoutState by viewModel.state.collectAsState()
    val bleState by bleVm.state.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val app = context.applicationContext as PolarBearApp
    val voiceEnabled by app.userSettings.voiceEnabled.collectAsState()
    val voiceSpeaking by app.voiceCoach.speaking.collectAsState()

    LaunchedEffect(templateId) { viewModel.start(templateId) }

    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // Android 13+: the foreground-service notification is only shown with this permission.
    var notifDenied by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (!granted) notifDenied = true }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(workoutState) {
        val s = workoutState
        if (s is WorkoutState.Finished) onFinished(s.sessionId)
    }

    when (val state = workoutState) {
        is WorkoutState.Loading -> {
            Box(Modifier.fillMaxSize().background(Paper), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = BtnDark)
            }
        }
        is WorkoutState.Active -> ActiveContent(
            state = state,
            bleState = bleState,
            voiceEnabled = voiceEnabled,
            voiceSpeaking = voiceSpeaking,
            onToggleVoice = viewModel::setVoiceEnabled,
            onPause = viewModel::pause,
            onResume = viewModel::resume,
            onSkip = viewModel::skipPhase,
            onEnd = viewModel::end,
            onSendChat = viewModel::sendChatMessage,
            onConfirmAi = viewModel::confirmAiAction,
            onDeclineAi = viewModel::declineAiAction,
            onChooseAerobicOffer = viewModel::chooseAerobicOffer,
            onChatOpen = viewModel::onChatPanelOpen,
            onChatClose = viewModel::onChatPanelClose,
            onFinishPlan = viewModel::finishPlanEnded,
            onContinuePlan = viewModel::continueAfterPlanEnded,
        )
        is WorkoutState.Finished -> {
            Box(Modifier.fillMaxSize().background(Paper))
        }
        is WorkoutState.SaveFailed -> SaveFailedContent(
            state = state,
            onRetry = viewModel::retrySave,
            onDiscard = viewModel::discardDraft,
        )
    }

    if (notifDenied) {
        AlertDialog(
            onDismissRequest = { notifDenied = false },
            containerColor = Paper,
            title = { Text(Loc.tr("通知权限未开启"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Text(
                    Loc.tr("没有通知权限时，锁屏或切到后台后状态栏不会显示训练通知（计时、语音和心率监测仍会继续，前提是系统没有回收应用）。可以到系统设置里为本应用开启通知；返回后训练会自动继续，不需要重新开始。"),
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = Ink2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    notifDenied = false
                    runCatching {
                        context.startActivity(
                            Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:${context.packageName}"),
                            )
                        )
                    }
                }) { Text(Loc.tr("去设置"), color = Ink, fontWeight = FontWeight.Medium) }
            },
            dismissButton = {
                TextButton(onClick = { notifDenied = false }) { Text(Loc.tr("继续训练"), color = Ink2) }
            },
        )
    }
}

/** Shown when writing the finished workout to Room failed: keep the draft, never auto-navigate. */
@Composable
private fun SaveFailedContent(
    state: WorkoutState.SaveFailed,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        AppCard(background = Paper, border = true, padding = 16.dp) {
            Text(
                text = Loc.tr("训练记录还没有保存"),
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.message,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = Ink2,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = Loc.tr("本次训练数据仍保留在本机内存里。可以重试保存；重试使用同一个事务，不会产生重复记录。也可以明确放弃本次记录。"),
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = Ink2,
            )
            Spacer(Modifier.height(14.dp))
            PrimaryButton(text = Loc.tr("重试保存"), onClick = onRetry)
            Spacer(Modifier.height(8.dp))
            GhostButton(text = Loc.tr("放弃本次记录"), onClick = { confirmDiscard = true }, modifier = Modifier.fillMaxWidth())
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            containerColor = Paper,
            title = { Text(Loc.tr("放弃本次记录？"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Text(
                    Loc.tr("放弃后这次训练不会出现在历史记录里，无法恢复。"),
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = Ink2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onDiscard()
                }) { Text(Loc.tr("放弃记录"), color = ZoneRedDark, fontWeight = FontWeight.Medium) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(Loc.tr("取消"), color = Ink2) }
            },
        )
    }
}

@Composable
private fun ActiveContent(
    state: WorkoutState.Active,
    bleState: BleUiState,
    voiceEnabled: Boolean,
    voiceSpeaking: String?,
    onToggleVoice: (Boolean) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSkip: () -> Unit,
    onEnd: () -> Unit,
    onSendChat: (String) -> Unit,
    onConfirmAi: (Long) -> Unit,
    onDeclineAi: (Long) -> Unit,
    onChooseAerobicOffer: (Boolean) -> Unit,
    onChatOpen: () -> Unit,
    onChatClose: () -> Unit,
    onFinishPlan: () -> Unit,
    onContinuePlan: () -> Unit,
) {
    var showEndDialog by rememberSaveable { mutableStateOf(false) }
    var showAiLog by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (!state.planEnded) showEndDialog = true }
    LaunchedEffect(showAiLog) {
        if (showAiLog) onChatOpen() else onChatClose()
    }

    Box(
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
                .padding(horizontal = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = Loc.tr(state.templateName),
                        fontSize = 13.sp,
                        color = Ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (state.isAdaptive && !state.isAi) {
                        Spacer(Modifier.width(5.dp))
                        Pill(Loc.tr("智能"), Ink2, CardBg2)
                    }
                }
                Text(
                    text = if (voiceEnabled) Loc.tr("语音 开") else Loc.tr("语音 关"),
                    fontSize = 12.sp,
                    color = if (voiceEnabled) Ink2 else Ink3,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onToggleVoice(!voiceEnabled) }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = Loc.tr("结束"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = ZoneRedDark,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showEndDialog = true }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                )
            }

            if (state.isAi) {
                AiStatusStrip(state = state, onOpen = { showAiLog = true })
            }
            if (state.isAi && state.aiPolicy.isActive) {
                Spacer(Modifier.height(6.dp))
                AiPolicyBar(state = state, onOpen = { showAiLog = true })
            }

            if (bleState is BleUiState.Reconnecting) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ZoneAmberBg)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp, color = ZoneAmberText)
                    Spacer(Modifier.width(8.dp))
                    Text(Loc.tr("正在重新连接心率带…"), fontSize = 12.sp, color = ZoneAmberText)
                }
            }

            PhaseCard(state)
            state.aerobicGuidance?.let { guidance ->
                Spacer(Modifier.height(6.dp))
                AppCard(padding = 9.dp) {
                    Text(guidance, fontSize = 12.sp, color = ZoneTealDark)
                }
            }
            state.roundAdjustment?.let { adjustment ->
                Spacer(Modifier.height(6.dp))
                AppCard(padding = 9.dp) {
                    Text(adjustment.title, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        color = if (adjustment.blocked) ZoneAmberText else ZoneBlueDark)
                    Text(adjustment.detail, fontSize = 11.sp, color = Ink2, modifier = Modifier.padding(top = 3.dp))
                    adjustment.blockId?.let { blockId ->
                        val rounds = remember(state.plan, blockId) {
                            state.plan.indices.filter { state.plan[it].blockId == blockId }
                                .groupBy { state.plan[it].roundIndex }
                        }
                        val completed = rounds.count { (_, i) -> i.last() < state.currentIndex }
                        val current = rounds.entries.firstOrNull { state.currentIndex in it.value }?.key
                        val pending = rounds.count { (_, i) -> i.first() > state.currentIndex }
                        if (completed + pending > 0 || current != null) {
                            Text(listOfNotNull(
                                Loc.tr("已过 {0} 轮", completed),
                                current?.let { Loc.tr("进行中：第 {0} 轮", it) },
                                Loc.tr("待开始 {0} 轮", pending),
                            ).joinToString(" · "), fontSize = 11.sp, color = Ink2, modifier = Modifier.padding(top = 3.dp))
                        }
                    }
                }
            }
            state.aiAerobicOffer?.let { offer ->
                Spacer(Modifier.height(8.dp))
                AerobicOfferCard(offer = offer, onChoose = onChooseAerobicOffer)
            }
            if (state.isAi && !state.fixedAerobic && state.aiAerobicOffer == null) {
                Spacer(Modifier.height(8.dp))
                AiMessageBox(
                    state = state,
                    voiceEnabled = voiceEnabled,
                    voiceSpeaking = voiceSpeaking,
                    onOpenLog = { showAiLog = true },
                )
            }
            Spacer(Modifier.height(8.dp))
            HrCard(state = state, bleState = bleState)
            Spacer(Modifier.height(8.dp))
            ChartCard(state)
            Spacer(Modifier.height(8.dp))
            NextRow(state)
            Spacer(Modifier.height(10.dp))
            ControlsRow(state, onPause, onResume, onSkip)
            Spacer(Modifier.height(10.dp))
        }

        if (state.isAi) {
            // Floating entry to the AI coach chat (semi-transparent, above the control row).
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 76.dp)
                    .size(width = 56.dp, height = 60.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(ZoneBlueDark.copy(alpha = 0.86f))
                    .border(2.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                    .clickable { showAiLog = true },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text("✦", fontSize = 17.sp, color = Color.White, lineHeight = 18.sp)
                    Text(Loc.tr("问AI"), fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                }
                if (state.aiUnread > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 4.dp, end = 4.dp)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(ZoneAmber)
                            .border(1.5.dp, Color.White, CircleShape),
                    )
                }
            }
        }
    }

    if (showAiLog && state.isAi) {
        AiCoachSheet(
            state = state,
            voiceEnabled = voiceEnabled,
            voiceSpeaking = voiceSpeaking,
            onDismiss = { showAiLog = false },
            onSend = onSendChat,
            onConfirm = onConfirmAi,
            onDecline = onDeclineAi,
            onChooseAerobicOffer = onChooseAerobicOffer,
            onRequestEnd = {
                showAiLog = false
                showEndDialog = true
            },
        )
    }

    if (showEndDialog) {
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            containerColor = Paper,
            title = { Text(Loc.tr("结束训练？"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Text(
                    Loc.tr("训练将立刻停止，并按「提前结束」保存本次记录。"),
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = Ink2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showEndDialog = false
                    onEnd()
                }) { Text(Loc.tr("结束训练"), color = ZoneRedDark, fontWeight = FontWeight.Medium) }
            },
            dismissButton = {
                TextButton(onClick = { showEndDialog = false }) { Text(Loc.tr("继续"), color = Ink2) }
            },
        )
    }

    // Every mode stops here when the plan is finished: the user decides 结束 or 继续锻炼.
    if (state.planEnded) {
        AlertDialog(
            onDismissRequest = onContinuePlan,
            containerColor = Paper,
            title = { Text(Loc.tr("本次训练计划已完成"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Text(
                    Loc.tr("已完成 {0}，记录还没保存。要结束本次训练，还是继续锻炼？", formatMinSec(state.elapsedSeconds)),
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = Ink2,
                )
            },
            confirmButton = {
                TextButton(onClick = onFinishPlan) {
                    Text(Loc.tr("结束并保存"), color = ZoneRedDark, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = onContinuePlan) {
                    Text(state.planEndContinueText.ifBlank { Loc.tr("继续锻炼") }, color = Ink, fontWeight = FontWeight.Medium)
                }
            },
        )
    }
}

@Composable
private fun PhaseCard(state: WorkoutState.Active) {
    val phase = state.current
    val slot = phase.zone
    val total = state.plan.size
    val info = if (phase.roundIndex != null && phase.totalRounds != null) {
        Loc.tr("第 {0} / {1} 轮 · 阶段 {2} / {3}", phase.roundIndex, phase.totalRounds, state.currentIndex + 1, total)
    } else {
        Loc.tr("阶段 {0} / {1}", state.currentIndex + 1, total)
    }
    val smartHard = state.isAdaptive && slot == ZoneSlot.HARD
    val smartRecovery = state.isAdaptive && slot == ZoneSlot.RECOVERY && state.recoveryEarlyExitAllowed
    val smartAerobic = state.isAdaptive && slot == ZoneSlot.AEROBIC
    val walking = state.aerobicWalkRemaining > 0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(slot.lightBg)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = Loc.tr(phase.name),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = slot.labelText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(info, fontSize = 12.sp, color = slot.labelText, maxLines = 1)
        }
        when {
            walking -> WalkBreakRows(state, slot)
            state.timedShortInterval -> {
                StandardPhaseRows(state, slot)
                Text(Loc.tr("短间歇 · 按时间切段，心率只用于观察和保护"), fontSize = 11.sp, color = slot.labelText)
            }
            smartHard -> SmartHardRows(state, slot)
            smartRecovery -> SmartRecoveryRows(state, slot)
            state.fixedAerobic -> {
                StandardPhaseRows(state, slot)
                Text(Loc.tr("固定时长 · 已在区 {0}", formatMinSec(state.effectiveSeconds)), fontSize = 11.sp, color = slot.labelText)
            }
            smartAerobic -> SmartAerobicRows(state, slot)
            else -> StandardPhaseRows(state, slot)
        }
    }
}

@Composable
private fun StandardPhaseRows(state: WorkoutState.Active, slot: ZoneSlot) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = formatMinSec(state.remainingSeconds),
            fontSize = 36.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.Medium,
            color = slot.mainText,
        )
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(Loc.tr("目标 {0}", state.currentZoneRange.pctHrmax()), fontSize = 12.sp, color = slot.labelText, maxLines = 1)
            Text(
                text = "${state.bpmLow}–${state.bpmHigh} bpm",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = slot.mainText,
                modifier = Modifier.padding(top = 1.dp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SmartHardRows(state: WorkoutState.Active, slot: ZoneSlot) {
    val target = state.targetEffectiveSeconds.coerceAtLeast(1)
    val remaining = (target - state.effectiveSeconds).coerceAtLeast(0)
    val ratio = (state.effectiveSeconds.toFloat() / target).coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = formatMinSec(state.effectiveSeconds),
                fontSize = 36.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight.Medium,
                color = slot.mainText,
            )
            Column(modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)) {
                Text(Loc.tr("已累计"), fontSize = 11.sp, color = slot.labelText, maxLines = 1)
                Text(
                    text = "/ ${formatMinSec(target)}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = slot.mainText,
                    maxLines = 1,
                )
            }
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(
                text = Loc.tr("有效 ≥{0}% HRmax", state.effectiveThresholdPct),
                fontSize = 12.sp,
                color = slot.labelText,
                maxLines = 1,
            )
            Text(
                text = "${state.bpmLow}–${state.bpmHigh} bpm",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = slot.mainText,
                modifier = Modifier.padding(top = 1.dp),
                maxLines = 1,
            )
        }
    }
    SmartProgress(ratio, slot.bandColor)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            state.currentBpm == null -> Pill(Loc.tr("等待心率"), Ink2, CardBg2)
            state.zoneStatus == ZoneStatus.TOO_LOW -> Pill(Loc.tr("⏸ 不计时 · 心率偏低"), ZoneAmberText, ZoneAmberBg)
            state.zoneStatus == ZoneStatus.TOO_HIGH -> Pill(Loc.tr("▲ 偏高 · 仍累计"), ZoneAmberText, ZoneAmberBg)
            state.isAi -> Pill(Loc.tr("● 在有效区 · 继续"), ZoneGreenDark, ZoneGreenBg)
            else -> Pill(Loc.tr("累计中"), ZoneRedDark, ZoneRedBg)
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = if (remaining > 0) Loc.tr("还差 {0}", formatMinSec(remaining)) else Loc.tr("即将进入恢复"),
            fontSize = 11.sp,
            color = slot.labelText,
            maxLines = 1,
        )
    }
    if (state.isAi) {
        val adjust = state.aiAdjustSeconds
        val adjustText = when {
            adjust > 0 -> Loc.tr("较原目标 +{0} 秒", adjust)
            adjust < 0 -> Loc.tr("较原目标 {0} 秒", adjust)
            else -> ""
        }
        Text(
            text = if (adjust != 0) {
                Loc.tr("原目标 {0} → 本轮终点 {1}（AI {2}）", formatMinSec(state.aiInitialSeconds), formatMinSec(target), adjustText)
            } else {
                Loc.tr("本轮目标 {0}（初始 {1} · AI 现场可调）", formatMinSec(target), formatMinSec(state.aiInitialSeconds))
            },
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = slot.labelText,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun SmartRecoveryRows(state: WorkoutState.Active, slot: ZoneSlot) {
    val target = state.recoveryStableTargetSeconds.coerceAtLeast(1)
    val dropNeed = if (state.isAi) AI_RECOVERY_DROP_BPM else state.smart.recoveryDropBpm
    val stable = state.recoveryStableSeconds
    val ratio = (stable.toFloat() / target).coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = formatMinSec(stable),
                fontSize = 36.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight.Medium,
                color = slot.mainText,
            )
            Column(modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)) {
                Text(Loc.tr("连续"), fontSize = 11.sp, color = slot.labelText, maxLines = 1)
                Text(
                    text = "/ ${formatMinSec(target)}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = slot.mainText,
                    maxLines = 1,
                )
            }
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            val dropText = state.recoveryDrop?.let { Loc.tr("已回落 {0} bpm（≥{1}）", it, dropNeed) }
                ?: Loc.tr("等待回落")
            Text(
                text = dropText,
                fontSize = 12.sp,
                color = slot.labelText,
                maxLines = 1,
            )
            Text(
                text = if (state.isAi) {
                    Loc.tr("最长 {0}", formatMinSec(state.aiTargetSeconds))
                } else {
                    Loc.tr("剩余 {0}", formatMinSec(state.remainingSeconds))
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = slot.mainText,
                modifier = Modifier.padding(top = 1.dp),
                maxLines = 1,
            )
        }
    }
    SmartProgress(ratio, slot.bandColor)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            state.currentBpm == null -> Pill(Loc.tr("等待心率"), Ink2, CardBg2)
            state.recoveryMet && stable > 0 -> Pill(Loc.tr("稳定中"), ZoneBlueDark, ZoneBlueBg)
            state.recoveryMet -> Pill(Loc.tr("已回落"), ZoneBlueDark, ZoneBlueBg)
            else -> Pill(Loc.tr("继续回落"), Ink2, CardBg2)
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = Loc.tr("已恢复 {0} · 心率 {1}", formatMinSec(state.phaseElapsedSeconds), state.currentBpm ?: "--"),
            fontSize = 11.sp,
            color = slot.labelText,
            maxLines = 1,
        )
    }
    if (state.isAi) {
        val adjust = state.aiAdjustSeconds
        Text(
            text = if (adjust != 0) {
                Loc.tr("恢复上限 {0} → {1}（AI {2} 秒）", formatMinSec(state.current.durationSeconds), formatMinSec(state.aiTargetSeconds), if (adjust > 0) "+$adjust" else "$adjust")
            } else {
                Loc.tr("恢复上限 {0}（AI 可 ±{1} 秒）", formatMinSec(state.aiTargetSeconds), aiRecoveryAdjustLimit(state.current.durationSeconds, state.aiFollow))
            },
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = slot.labelText,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun SmartAerobicRows(state: WorkoutState.Active, slot: ZoneSlot) {
    val target = state.targetEffectiveSeconds.coerceAtLeast(1)
    val remaining = (target - state.effectiveSeconds).coerceAtLeast(0)
    val ratio = (state.effectiveSeconds.toFloat() / target).coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = formatMinSec(state.effectiveSeconds),
                fontSize = 36.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight.Medium,
                color = slot.mainText,
            )
            Column(modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)) {
                Text(Loc.tr("已累计"), fontSize = 11.sp, color = slot.labelText, maxLines = 1)
                Text(
                    text = "/ ${formatMinSec(target)}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = slot.mainText,
                    maxLines = 1,
                )
            }
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(
                text = Loc.tr("目标 {0}", state.currentZoneRange.pctHrmax()),
                fontSize = 12.sp,
                color = slot.labelText,
                maxLines = 1,
            )
            Text(
                text = "${state.bpmLow}–${state.bpmHigh} bpm",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = slot.mainText,
                modifier = Modifier.padding(top = 1.dp),
                maxLines = 1,
            )
        }
    }
    SmartProgress(ratio, slot.bandColor)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            state.currentBpm == null -> Pill(Loc.tr("等待心率"), Ink2, CardBg2)
            state.zoneStatus == ZoneStatus.TOO_LOW -> Pill(Loc.tr("⏸ 不计时 · 心率偏慢"), ZoneAmberText, ZoneAmberBg)
            state.zoneStatus == ZoneStatus.TOO_HIGH -> Pill(Loc.tr("▲ 偏高 · 不计时"), ZoneAmberText, ZoneAmberBg)
            state.aiAerobicOffer != null && remaining > 0 -> Pill(Loc.tr("⏸ 已到最长 · 等你选择"), ZoneAmberText, ZoneAmberBg)
            else -> Pill(Loc.tr("● 在有效区 · 累计中"), ZoneTealDark, slot.lightBg)
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = when {
                state.aiAerobicOffer != null && remaining > 0 -> Loc.tr("还差 {0}", formatMinSec(remaining))
                state.aiAerobicOffer != null -> Loc.tr("已达标 · 等你选择")
                remaining > 0 -> Loc.tr("还差 {0}", formatMinSec(remaining))
                else -> Loc.tr("已达标，等待检查")
            },
            fontSize = 11.sp,
            color = slot.labelText,
            maxLines = 1,
        )
    }
    val adjust = state.aiAdjustSeconds
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (state.isAi && adjust != 0) {
                Loc.tr("原目标 {0} → {1}（AI 可调）", formatMinSec(state.aiInitialSeconds), formatMinSec(target))
            } else {
                val targetPct = if (state.isAi) state.aiFollow.targetPct else state.smart.targetPct
                Loc.tr("目标 {0}（模板 {1}%） · 最长 {2}", formatMinSec(target), targetPct, formatMinSec(state.aerobicCapNow))
            },
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = slot.labelText,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun WalkBreakRows(state: WorkoutState.Active, slot: ZoneSlot) {
    val total = state.aerobicWalkTotal.coerceAtLeast(1)
    val remain = state.aerobicWalkRemaining
    val ratio = 1f - (remain.toFloat() / total).coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column {
            Text(Loc.tr("🚶 步行恢复"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ZoneBlueDark)
            Text(
                text = formatMinSec(remain),
                fontSize = 36.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.Medium,
                color = ZoneBlueDark,
            )
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(Loc.tr("走慢一点，让心率回落"), fontSize = 12.sp, color = ZoneBlueDark, maxLines = 1)
            Text(
                text = Loc.tr("已走 {0} / {1}", formatMinSec((total - remain).coerceAtLeast(0)), formatMinSec(total)),
                fontSize = 11.sp,
                color = ZoneBlueDark,
                modifier = Modifier.padding(top = 2.dp),
                maxLines = 1,
            )
        }
    }
    SmartProgress(ratio, ZoneBlue)
    Text(
        text = Loc.tr("走完自动回有氧；走步时间不计有效秒"),
        fontSize = 11.sp,
        color = ZoneBlueDark,
        modifier = Modifier.padding(top = 3.dp),
    )
}

private enum class AiLamp { READY, ONLINE, THINKING, OFFLINE, DISABLED }

private fun aiLampOf(state: WorkoutState.Active): AiLamp = when {
    !state.aiReady -> AiLamp.DISABLED
    state.aiThinking -> AiLamp.THINKING
    state.aiOnline == false -> AiLamp.OFFLINE
    state.aiOnline == true -> AiLamp.ONLINE
    else -> AiLamp.READY
}

private fun aiLampTitle(lamp: AiLamp): String = when (lamp) {
    AiLamp.ONLINE -> Loc.tr("AI 在线")
    AiLamp.THINKING -> Loc.tr("AI 判断中…")
    AiLamp.OFFLINE -> Loc.tr("AI 离线 · 本地规则")
    AiLamp.DISABLED -> Loc.tr("AI 未启用 · 本地规则")
    AiLamp.READY -> Loc.tr("AI 就绪")
}

private fun aiLampColor(lamp: AiLamp): Color = when (lamp) {
    AiLamp.ONLINE -> ZoneGreenDark
    AiLamp.THINKING -> ZoneAmberText
    AiLamp.OFFLINE -> ZoneRedDark
    AiLamp.DISABLED -> Ink2
    AiLamp.READY -> Color(0xFF2F5473)
}

private fun aiLampBg(lamp: AiLamp): Color = when (lamp) {
    AiLamp.ONLINE -> Color(0xFFF2F7EA)
    AiLamp.THINKING -> ZoneAmberBg
    AiLamp.OFFLINE -> ZoneRedBg
    AiLamp.DISABLED -> CardBg2
    AiLamp.READY -> Color(0xFFEDF1F4)
}

private fun aiLampDot(lamp: AiLamp): Color = when (lamp) {
    AiLamp.ONLINE -> ZoneGreen
    AiLamp.THINKING -> Color(0xFFE8A33D)
    AiLamp.OFFLINE -> ZoneRed
    AiLamp.DISABLED -> Color(0xFFB8B6AE)
    AiLamp.READY -> Color(0xFF6B8EAD)
}

private fun aiPendingSubtitle(state: WorkoutState.Active): String {
    val zoneName = when (state.current.zone) {
        ZoneSlot.HARD -> Loc.tr("高强度")
        ZoneSlot.AEROBIC -> Loc.tr("有氧")
        else -> Loc.tr("恢复")
    }
    val round = state.current.roundIndex?.let { Loc.tr(" · 第 {0} 轮", it) }.orEmpty()
    return when (state.aiPendingCheckpoint) {
        "near_cap", "recovery_near_cap", "aerobic_cap" -> Loc.tr("{0}{1} · 临近上限", zoneName, round)
        "lagging" -> Loc.tr("{0}{1} · 到目标用时", zoneName, round)
        "aerobic_target" -> Loc.tr("{0}{1} · 目标检查", zoneName, round)
        "aerobic_periodic" -> Loc.tr("{0}{1} · 稳态检查", zoneName, round)
        else -> "$zoneName$round"
    }
}

private fun formatClock(millis: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(millis))

/** Slim status strip under the top bar: makes AI online / thinking / offline visible at a glance. */
@Composable
private fun AiStatusStrip(state: WorkoutState.Active, onOpen: () -> Unit) {
    val lamp = aiLampOf(state)
    val sub = when (lamp) {
        AiLamp.ONLINE -> Loc.tr("上次 %.1f 秒").format(state.aiLatencyMs / 1000.0)
        AiLamp.THINKING -> aiPendingSubtitle(state)
        AiLamp.OFFLINE -> state.aiOfflineReason ?: Loc.tr("请求失败")
        AiLamp.DISABLED -> if (!state.aiFollow.aiEnabled) Loc.tr("AI 调整已关闭") else Loc.tr("未配置 API Key")
        AiLamp.READY -> nextAiCheckpointHint(state) ?: Loc.tr("等待第一个检查点")
    }
    val transition = rememberInfiniteTransition(label = "aiLamp")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "aiLampPulse",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(aiLampBg(lamp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(aiLampDot(lamp).copy(alpha = if (lamp == AiLamp.THINKING) pulse else 1f)),
        )
        Spacer(Modifier.width(6.dp))
        Text(aiLampTitle(lamp), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = aiLampColor(lamp), maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text(
            text = sub,
            fontSize = 11.sp,
            color = Ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(Loc.tr("对话 {0} ›", state.aiChat.size), fontSize = 11.sp, color = Ink2, maxLines = 1)
    }
}

/** Message box showing who is speaking: AI coach, AI thinking, or the local fallback rule. */
@Composable
private fun AiMessageBox(
    state: WorkoutState.Active,
    voiceEnabled: Boolean,
    voiceSpeaking: String?,
    onOpenLog: () -> Unit,
) {
    val decision = state.aiDecision
    when {
        state.aiThinking -> AiThinkingBox(state)
        decision != null -> AiDecisionBox(
            decision = decision,
            voiceEnabled = voiceEnabled,
            voiceSpeaking = voiceSpeaking,
            onOpenLog = onOpenLog,
        )
    }
}

@Composable
private fun AiDecisionBox(
    decision: AiDecisionUi,
    voiceEnabled: Boolean,
    voiceSpeaking: String?,
    onOpenLog: () -> Unit,
) {
    val aiSource = decision.source == "AI"
    val shape = RoundedCornerShape(12.dp)
    val border = if (aiSource) Color(0x66378ADD) else Hairline
    val bg = if (aiSource) Paper else Color(0xFFFBFAF7)
    val bar = if (aiSource) ZoneBlue else Ink3
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .height(IntrinsicSize.Min)
            .clickable(onClick = onOpenLog),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(bar))
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = 9.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (aiSource) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(ZoneBlueDark),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✦", fontSize = 9.sp, color = Paper)
                    }
                    Spacer(Modifier.width(5.dp))
                    Text(Loc.tr("AI 教练"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ZoneBlueText, maxLines = 1)
                } else {
                    Text(
                        text = Loc.tr("本地"),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink2,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(CardBg2)
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(Loc.tr("本地规则"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1)
                }
                if (decision.label.isNotBlank()) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = decision.label,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (aiSource) ZoneBlueDark else Ink2,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (aiSource) ZoneBlueBg else CardBg2)
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (decision.atMillis > 0) {
                    Text(formatClock(decision.atMillis), fontSize = 10.sp, color = Ink3, maxLines = 1)
                }
                if (aiSource && decision.latencyMs > 0) {
                    Spacer(Modifier.width(4.dp))
                    Text(Loc.tr("%.1f 秒").format(decision.latencyMs / 1000.0), fontSize = 10.sp, color = Ink3, maxLines = 1)
                }
            }
            Text(
                text = decision.headline,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 19.sp,
                color = Ink,
            )
            if (aiSource) {
                if (decision.say.isNotBlank()) {
                    Text(
                        text = "“${decision.say}”",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = Ink2,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = Loc.tr("语音"),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ZoneBlueDark,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ZoneBlueBg)
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        val speakingThis = voiceSpeaking != null && voiceSpeaking == decision.say
                        when {
                            !voiceEnabled -> Text(Loc.tr("语音已关"), fontSize = 10.sp, color = Ink3)
                            speakingThis -> {
                                EqualizerBars(color = ZoneBlueDark)
                                Spacer(Modifier.width(5.dp))
                                Text(Loc.tr("正在播报"), fontSize = 10.sp, fontWeight = FontWeight.Medium, color = ZoneBlueDark)
                            }
                            else -> Text(Loc.tr("已播报"), fontSize = 10.sp, color = Ink3)
                        }
                        Spacer(Modifier.weight(1f))
                        Text(Loc.tr("对话 ›"), fontSize = 10.sp, color = Ink3)
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        Text(Loc.tr("对话 ›"), fontSize = 10.sp, color = Ink3)
                    }
                }
            } else {
                if (!decision.reason.isNullOrBlank()) {
                    Text(
                        text = Loc.tr("AI 未返回：{0}。已自动按本地规则执行；下个检查点会自动再问 AI。", decision.reason),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = Ink2,
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Loc.tr("本地规则已执行，不消耗 token"), fontSize = 10.sp, color = Ink3)
                    Spacer(Modifier.weight(1f))
                    Text(Loc.tr("对话 ›"), fontSize = 10.sp, color = Ink3)
                }
            }
        }
    }
}

@Composable
private fun AiThinkingBox(state: WorkoutState.Active) {
    val shape = RoundedCornerShape(12.dp)
    val isHard = state.current.zone == ZoneSlot.HARD
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFFFFFDF8))
            .border(1.dp, Color(0x8CE8A33D), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(16.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFB54708)),
                contentAlignment = Alignment.Center,
            ) {
                Text("✦", fontSize = 9.sp, color = Paper)
            }
            Spacer(Modifier.width(5.dp))
            Text(Loc.tr("AI 教练"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ZoneAmberText, maxLines = 1)
            Spacer(Modifier.width(5.dp))
            Text(
                text = Loc.tr("判断中"),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = ZoneAmberText,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(ZoneAmberBg)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
        Text(
            text = if (isHard) Loc.tr("正在判断这一轮：收下、追加还是提前收…") else Loc.tr("正在判断恢复：继续等、延长还是缩短…"),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 19.sp,
            color = ZoneAmberText,
        )
        val detail = if (isHard) {
            val peak = state.hardPeakBpm?.let { Loc.tr("峰值 {0}", it) } ?: Loc.tr("峰值未知")
            Loc.tr("已累计 {0} · 心率 {1} · {2}；请求已发出，等待返回", formatMinSec(state.effectiveSeconds), state.currentBpm ?: "--", peak)
        } else {
            val drop = state.recoveryDrop?.let { Loc.tr("回落 {0}", it) } ?: Loc.tr("回落未知")
            Loc.tr("已恢复 {0} · 心率 {1} · {2}；请求已发出，等待返回", formatMinSec(state.phaseElapsedSeconds), state.currentBpm ?: "--", drop)
        }
        Text(detail, fontSize = 11.sp, lineHeight = 16.sp, color = Ink2)
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(10.dp), strokeWidth = 1.5.dp, color = ZoneAmberText)
            Spacer(Modifier.width(5.dp))
            Text(Loc.tr("≤3 秒；超时自动用本地规则"), fontSize = 10.sp, color = Ink3)
        }
    }
}

@Composable
private fun EqualizerBars(color: Color) {
    val t = rememberInfiniteTransition(label = "voiceEq")
    val a by t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(380), RepeatMode.Reverse), label = "eq1")
    val b by t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(460), RepeatMode.Reverse), label = "eq2")
    val c by t.animateFloat(0.5f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "eq3")
    Row(
        modifier = Modifier.height(10.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
    ) {
        Box(Modifier.width(2.dp).height((4f * a).dp).clip(RoundedCornerShape(1.dp)).background(color))
        Box(Modifier.width(2.dp).height((9f * b).dp).clip(RoundedCornerShape(1.dp)).background(color))
        Box(Modifier.width(2.dp).height((6f * c).dp).clip(RoundedCornerShape(1.dp)).background(color))
    }
}

/** Short one-line description of the coach's session adjustments (shown in the policy bar). */
private fun aiPolicySummary(state: WorkoutState.Active): String {
    val p = state.aiPolicy
    val parts = mutableListOf<String>()
    if (p.targetScalePct < 100) {
        val later = state.plan.drop(state.currentIndex + 1).filter { it.zone == ZoneSlot.HARD }
        val sample = later.firstOrNull()
        if (sample != null) {
            val firstPending = state.plan.take(state.currentIndex + 1).none { it.zone == ZoneSlot.HARD }
            val base = aiInitialTarget(sample.durationSeconds, state.aiFollow, firstPending)
            val scaled = aiScaledTarget(base, p.targetScalePct)
            parts += if (later.size == 1) Loc.tr("后续目标 {0}", formatMinSec(scaled)) else Loc.tr("后续 {0} 轮目标 {1}", later.size, formatMinSec(scaled))
        } else {
            parts += Loc.tr("后续目标 {0}%", p.targetScalePct)
        }
    }
    if (p.hrLowPct != null || p.hrHighPct != null) {
        val userHigh = state.zones.first { it.slot == ZoneSlot.HARD }.highPct
        val low = minOf(state.aiFollow.effectivePct(state.zones), p.hrLowPct ?: 100)
        val high = p.hrHighPct ?: userHigh
        parts += Loc.tr("强度 {0}–{1}%", low, high)
    }
    if (p.recoveryPct != 100) {
        val recT = state.plan.drop(state.currentIndex + 1).firstOrNull { it.zone == ZoneSlot.RECOVERY }?.durationSeconds
            ?: state.plan.drop(state.currentIndex).firstOrNull { it.zone == ZoneSlot.RECOVERY }?.durationSeconds
        if (recT != null && recT > 0) {
            parts += Loc.tr("恢复 {0}", formatMinSec(aiRecoveryCapFor(recT, 0, state.aiFollow, p.recoveryPct)))
        } else {
            parts += Loc.tr("恢复 {0}%", p.recoveryPct)
        }
    }
    return parts.joinToString(" · ").ifBlank { Loc.tr("已生效，点开看详情") }
}

@Composable
private fun AiPolicyBar(state: WorkoutState.Active, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFFF1F6FB))
            .border(1.dp, Color(0x57378ADD), shape)
            .clickable(onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(ZoneBlueDark),
                contentAlignment = Alignment.Center,
            ) {
                Text("✦", fontSize = 8.5.sp, color = Color.White, lineHeight = 9.sp)
            }
            Spacer(Modifier.width(5.dp))
            Text(
                text = Loc.tr("AI 已调整剩余计划"),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = ZoneBlueDark,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(Loc.tr("看详情 ›"), fontSize = 10.sp, color = Ink3, maxLines = 1)
        }
        Text(
            text = aiPolicySummary(state),
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            color = ZoneBlueText,
            modifier = Modifier.padding(start = 19.dp),
        )
    }
}

/** Aerobic target proposal: the AI/local rule suggests, the user chooses extend or finish. */
@Composable
private fun AerobicOfferCard(offer: AerobicOffer, onChoose: (Boolean) -> Unit) {
    val aiSource = offer.source == "AI"
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (offer.recommendExtend) Color(0x80378ADD) else Color(0x99E8A33D)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Paper)
            .border(1.5.dp, borderColor, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (aiSource) ZoneBlueDark else ZoneAmber),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (aiSource) "✦" else "!", fontSize = 10.sp, color = Paper, lineHeight = 11.sp)
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (aiSource) Loc.tr("AI 教练") else Loc.tr("本地规则"),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (aiSource) ZoneBlueText else ZoneAmberText,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = when {
                    offer.recommendExtend && offer.capOnly -> Loc.tr("建议继续")
                    offer.recommendExtend -> Loc.tr("建议加时")
                    else -> Loc.tr("建议结束")
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (offer.recommendExtend) ZoneBlueDark else ZoneAmberText,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (offer.recommendExtend) ZoneBlueBg else ZoneAmberBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Text(offer.headline, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp, color = Ink)
        if (offer.say.isNotBlank()) {
            Text("“${offer.say}”", fontSize = 12.sp, lineHeight = 18.sp, color = Ink2)
        }
        val question = when {
            offer.capOnly && offer.recommendExtend -> Loc.tr(
                "已到最长时长，有效还差 {0}。继续练到达标（最长延长到 {1}），还是现在结束？",
                formatMinSec(offer.remainingSec), formatMinSec(offer.newCapSec),
            )
            offer.capOnly && offer.canExtend -> Loc.tr(
                "是否结束本段，还是继续练（最长延长到 {0}）？", formatMinSec(offer.newCapSec),
            )
            offer.capOnly -> Loc.tr("已到最长时长，有效还差 {0}。现在结束吗？", formatMinSec(offer.remainingSec))
            offer.recommendExtend -> Loc.tr(
                "是否把有效目标从 {0} 提高到 {1}（模板的 {2}%）？",
                formatMinSec(offer.oldTargetSec), formatMinSec(offer.newTargetSec), offer.newTargetPct,
            )
            offer.canExtend -> Loc.tr("是否结束本次运动，还是再练 {0}？", formatMinSec(offer.extendSec))
            else -> Loc.tr("是否结束本次运动？")
        }
        Text(question, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, color = Ink)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val primaryExtend = offer.recommendExtend
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BtnDark)
                    .clickable { onChoose(primaryExtend) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when {
                        offer.recommendExtend && offer.capOnly -> Loc.tr("继续练")
                        offer.recommendExtend -> Loc.tr("同意，继续")
                        offer.capOnly -> Loc.tr("结束本段")
                        else -> Loc.tr("结束本次")
                    },
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1,
                )
            }
            if (offer.recommendExtend || offer.canExtend) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, HairlineStrong, RoundedCornerShape(10.dp))
                        .background(Paper)
                        .clickable { onChoose(!primaryExtend) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when {
                            offer.recommendExtend && offer.capOnly -> Loc.tr("结束本段")
                            offer.recommendExtend -> Loc.tr("就此结束")
                            offer.capOnly -> Loc.tr("继续练")
                            else -> Loc.tr("再练 {0}", formatMinSec(offer.extendSec))
                        },
                        fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink2, maxLines = 1,
                    )
                }
            }
        }
        Text(
            text = if (offer.capOnly) Loc.tr("不点按钮不会结束本段") else Loc.tr("点按钮前不会加时或结束"),
            fontSize = 10.sp, color = Ink3,
        )
    }
}

/** One entry of the AI coach conversation: user bubble, coach card, checkpoint card or local fallback. */
@Composable
private fun AiChatBubble(
    item: AiChatItem,
    voiceEnabled: Boolean,
    voiceSpeaking: String?,
    onConfirm: (Long) -> Unit,
    onDecline: (Long) -> Unit,
    onRequestEnd: () -> Unit,
) {
    if (item.role == "user") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Column(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .clip(RoundedCornerShape(13.dp, 13.dp, 5.dp, 13.dp))
                    .background(BtnDark)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Loc.tr("我"), fontSize = 10.sp, color = Color.White.copy(alpha = 0.62f))
                    Spacer(Modifier.weight(1f))
                    Text(formatClock(item.atMillis).take(5), fontSize = 10.sp, color = Color.White.copy(alpha = 0.62f))
                }
                Text(item.text, fontSize = 12.5.sp, lineHeight = 18.sp, color = Color.White)
            }
        }
        return
    }
    val aiSource = item.source == "AI"
    val pending = item.pending
    val shape = RoundedCornerShape(13.dp, 13.dp, 13.dp, 5.dp)
    val borderColor = when {
        pending -> Color(0x80E8A33D)
        aiSource -> Color(0x5C378ADD)
        else -> Hairline
    }
    val bg = when {
        pending -> Color(0xFFFFFDF8)
        aiSource -> Paper
        else -> Color(0xFFFBFAF7)
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Column(
            modifier = Modifier
                .widthIn(max = 292.dp)
                .clip(shape)
                .background(bg)
                .border(1.5.dp, borderColor, shape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (aiSource) {
                    Box(
                        modifier = Modifier
                            .size(15.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (item.kind == "proactive") ZoneAmber else ZoneBlueDark),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✦", fontSize = 9.sp, color = Paper, lineHeight = 10.sp)
                    }
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = Loc.tr("AI 教练"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.kind == "proactive") ZoneAmberText else ZoneBlueText,
                        maxLines = 1,
                    )
                } else {
                    Text(
                        text = Loc.tr("本地"),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink2,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(CardBg2)
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (item.kind == "checkpoint") Loc.tr("本地规则") else Loc.tr("本地"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                        maxLines = 1,
                    )
                }
                if (item.label.isNotBlank()) {
                    Spacer(Modifier.width(5.dp))
                    val lbFg = when {
                        pending -> ZoneAmberText
                        aiSource -> ZoneBlueDark
                        else -> Ink2
                    }
                    val lbBg = when {
                        pending -> ZoneAmberBg
                        aiSource -> ZoneBlueBg
                        else -> CardBg2
                    }
                    Text(
                        text = item.label,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = lbFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(5.dp))
                            .background(lbBg)
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(formatClock(item.atMillis).take(5), fontSize = 10.sp, color = Ink3, maxLines = 1)
                if (item.latencyMs > 0L) {
                    Spacer(Modifier.width(4.dp))
                    Text(Loc.tr("%.1f 秒").format(item.latencyMs / 1000.0), fontSize = 10.sp, color = Ink3, maxLines = 1)
                }
            }
            val body = if (item.kind == "checkpoint") item.headline.ifBlank { item.text } else item.text
            Text(
                text = body,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                fontWeight = if (item.kind == "checkpoint") FontWeight.Medium else FontWeight.Normal,
                color = Ink,
            )
            if (item.kind == "checkpoint" && !item.checkpointLabel.isNullOrBlank()) {
                Text(item.checkpointLabel, fontSize = 10.sp, color = Ink3)
            }
            if (item.execLines.isNotEmpty()) {
                val okStyle = item.label.startsWith(Loc.tr("已执行"))
                val listBg = when {
                    pending -> ZoneAmberBg
                    okStyle -> ZoneGreenBg
                    else -> CardBg2
                }
                val listFg = when {
                    pending -> ZoneAmberText
                    okStyle -> ZoneGreenDark
                    else -> Ink2
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(listBg)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = when {
                            pending -> Loc.tr("? 待确认（点按钮才生效）")
                            okStyle -> Loc.tr("✓ 已执行")
                            else -> Loc.tr("说明")
                        },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = listFg,
                    )
                    item.execLines.forEach { line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("·", fontSize = 10.5.sp, lineHeight = 15.sp, color = listFg, fontWeight = FontWeight.SemiBold)
                            Text(line, fontSize = 10.5.sp, lineHeight = 15.sp, color = listFg)
                        }
                    }
                }
            }
            if (pending) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(BtnDark)
                            .clickable { onConfirm(item.id) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(Loc.tr("就按这个改"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .border(1.dp, HairlineStrong, RoundedCornerShape(9.dp))
                            .background(Paper)
                            .clickable { onDecline(item.id) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(Loc.tr("不用，继续"), fontSize = 12.sp, color = Ink2, maxLines = 1)
                    }
                }
            }
            if (item.endOffer) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .border(1.dp, Color(0x66A32D2D), RoundedCornerShape(9.dp))
                        .background(ZoneRedBg)
                        .clickable { onRequestEnd() }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(Loc.tr("结束并保存"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ZoneRedDark, maxLines = 1)
                }
            }
            if (item.say.isNotBlank() && !pending) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = Loc.tr("语音"),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (aiSource) ZoneBlueDark else Ink2,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (aiSource) ZoneBlueBg else CardBg2)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    val speakingThis = voiceSpeaking != null && voiceSpeaking == item.say
                    when {
                        !voiceEnabled -> Text(Loc.tr("语音已关"), fontSize = 10.sp, color = Ink3)
                        speakingThis -> {
                            EqualizerBars(color = ZoneBlueDark)
                            Spacer(Modifier.width(5.dp))
                            Text(Loc.tr("正在播报"), fontSize = 10.sp, fontWeight = FontWeight.Medium, color = ZoneBlueDark)
                        }
                        else -> Text(Loc.tr("已播报"), fontSize = 10.sp, color = Ink3)
                    }
                }
            } else if (pending) {
                Text(
                    text = if (item.say.isNotBlank()) Loc.tr("语音已播报 · 点按钮前不改计划") else Loc.tr("点按钮前不改计划"),
                    fontSize = 10.sp,
                    color = Ink3,
                )
            } else if (!aiSource && !item.reason.isNullOrBlank()) {
                Text(Loc.tr("原因：{0}", item.reason), fontSize = 10.sp, color = ZoneRedDark, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun AiTypingRow() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(ZoneAmberBg)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("● ● ●", fontSize = 6.sp, color = ZoneAmber)
            Spacer(Modifier.width(6.dp))
            Text(Loc.tr("AI 正在回复…（≤10 秒，超时不会改动计划）"), fontSize = 10.5.sp, color = ZoneAmberText, maxLines = 1)
        }
    }
}

/** Live one-line HUD at the top of the chat sheet: phase/round, progress, heart rate. */
@Composable
private fun AiLiveHud(state: WorkoutState.Active) {
    val phase = state.current
    val slot = phase.zone
    val isHard = slot == ZoneSlot.HARD
    val isRec = slot == ZoneSlot.RECOVERY
    val target = state.aiTargetSeconds.coerceAtLeast(1)
    val ratio = when {
        isHard -> (state.effectiveSeconds.toFloat() / target).coerceIn(0f, 1f)
        isRec -> (state.phaseElapsedSeconds.toFloat() / target).coerceIn(0f, 1f)
        else -> 1f - (state.remainingSeconds.toFloat() / phase.durationSeconds.coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    val roundText = phase.roundIndex?.let { r -> Loc.tr(" · 第 {0} / {1} 轮", r, phase.totalRounds ?: r) }.orEmpty()
    val mid = when {
        isHard -> "${formatMinSec(state.effectiveSeconds)} / ${formatMinSec(target)}"
        isRec -> "${formatMinSec(state.phaseElapsedSeconds)} / ${formatMinSec(target)}"
        else -> formatMinSec(state.remainingSeconds)
    }
    val right = when {
        state.currentBpm == null -> Loc.tr("等待心率")
        isHard -> Loc.tr("心率 {0} · 差 {1}", state.currentBpm, formatMinSec((target - state.effectiveSeconds).coerceAtLeast(0)))
        isRec -> Loc.tr("心率 {0} · 回落 {1}", state.currentBpm, state.recoveryDrop ?: "--")
        else -> Loc.tr("心率 {0}", state.currentBpm)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(slot.lightBg)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${Loc.tr(phase.name)}$roundText",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = slot.labelText,
                maxLines = 1,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = mid,
                fontSize = 11.sp,
                color = slot.labelText.copy(alpha = 0.85f),
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(right, fontSize = 11.sp, color = slot.labelText, fontWeight = FontWeight.Medium, maxLines = 1)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.75f)),
        ) {
            if (ratio > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(ratio)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(slot.bandColor),
                )
            }
        }
    }
}

/** Bottom sheet: the AI coach conversation, live HUD, quick chips and text input. */
@Composable
private fun AiCoachSheet(
    state: WorkoutState.Active,
    voiceEnabled: Boolean,
    voiceSpeaking: String?,
    onDismiss: () -> Unit,
    onSend: (String) -> Unit,
    onConfirm: (Long) -> Unit,
    onDecline: (Long) -> Unit,
    onChooseAerobicOffer: (Boolean) -> Unit,
    onRequestEnd: () -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }

    val listState = rememberLazyListState()
    val rowCount = state.aiChat.size + if (state.aiChatBusy) 1 else 0
    LaunchedEffect(rowCount) {
        if (rowCount > 0) runCatching { listState.animateScrollToItem(rowCount - 1) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color(0x33000000)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.88f)
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(Paper)
                    .imePadding(),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 34.dp, height = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x2E000000)),
                    )
                }
                val lamp = aiLampOf(state)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(18.dp).clip(RoundedCornerShape(6.dp)).background(ZoneBlueDark),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✦", fontSize = 11.sp, color = Color.White, lineHeight = 12.sp)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(Loc.tr("AI 教练"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                    Spacer(Modifier.width(6.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(aiLampBg(lamp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(aiLampDot(lamp)))
                        Spacer(Modifier.width(4.dp))
                        Text(aiLampTitle(lamp), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = aiLampColor(lamp), maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = Loc.tr("继续训练"),
                        fontSize = 12.sp,
                        color = Ink2,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .border(1.dp, HairlineStrong, RoundedCornerShape(50))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                AiLiveHud(state)
                state.aiAerobicOffer?.let { offer ->
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.padding(horizontal = 12.dp)) {
                        AerobicOfferCard(offer = offer, onChoose = onChooseAerobicOffer)
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (state.aiChat.isEmpty() && !state.aiChatBusy) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (state.current.zone == ZoneSlot.AEROBIC) {
                                Loc.tr("训练中想问什么、觉得累、想走一走或加时，都可以跟我说。\n我会按你的心率数据当场调整。")
                            } else {
                                Loc.tr("训练中想问什么、觉得累、想加 / 减一轮，都可以跟我说。\n我会按你的心率数据当场调整后面的安排。")
                            },
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            color = Ink3,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.aiChat, key = { it.id }) { item ->
                            AiChatBubble(
                                item = item,
                                voiceEnabled = voiceEnabled,
                                voiceSpeaking = voiceSpeaking,
                                onConfirm = onConfirm,
                                onDecline = onDecline,
                                onRequestEnd = onRequestEnd,
                            )
                        }
                        if (state.aiChatBusy) {
                            item(key = "typing") { AiTypingRow() }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFFCFBF8))
                        .navigationBarsPadding()
                        .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 58.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Quick chips
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Chips follow the current phase, not the template: a mixed plan can be in
                        // its aerobic phase, and HIIT chips like "再加一轮" make no sense there.
                        val chips = if (state.current.zone == ZoneSlot.AEROBIC) {
                            listOf(Loc.tr("有点累"), Loc.tr("还行"), Loc.tr("腿有点酸"), Loc.tr("还有多久"), Loc.tr("直接冷身"))
                        } else {
                            listOf(Loc.tr("太累了"), Loc.tr("还行"), Loc.tr("慢一点"), Loc.tr("直接冷身"), Loc.tr("再加一轮"), Loc.tr("还有几轮"))
                        }
                        chips.forEach { chip ->
                            Text(
                                text = chip,
                                fontSize = 11.sp,
                                color = if (state.aiChatBusy) Ink3 else Ink,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White)
                                    .border(1.dp, HairlineStrong, RoundedCornerShape(50))
                                    .clickable(enabled = !state.aiChatBusy) { onSend(chip) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }

                    Text(
                        text = Loc.tr("快捷短语点一下直接发出 · 也可以直接打字，或点输入框用输入法键盘上的语音键说话"),
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                        color = Ink3,
                    )

                    // Input row: [input field] [send]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val fieldShape = RoundedCornerShape(50)
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it.take(200) },
                            enabled = !state.aiChatBusy,
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.sp, color = Ink),
                            cursorBrush = SolidColor(ZoneBlueDark),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                val t = input.trim()
                                if (t.isNotEmpty() && !state.aiChatBusy) {
                                    onSend(t)
                                    input = ""
                                }
                            }),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(fieldShape)
                                .background(Color.White)
                                .border(1.dp, HairlineStrong, fieldShape)
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (input.isEmpty()) {
                                        Text(Loc.tr("跟 AI 说点什么…"), fontSize = 14.sp, color = Ink3, maxLines = 1)
                                    }
                                    inner()
                                }
                            },
                        )
                        val canSend = input.trim().isNotEmpty() && !state.aiChatBusy
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (canSend) BtnDark else Color(0xFFD8D6CF))
                                .clickable(enabled = canSend) {
                                    onSend(input.trim())
                                    input = ""
                                }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(Loc.tr("发送"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartProgress(ratio: Float, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.75f)),
    ) {
        if (ratio > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(color),
            )
        }
    }
}

@Composable
private fun HrCard(state: WorkoutState.Active, bleState: BleUiState) {
    val connected = bleState as? BleUiState.Connected
    val zones = normalizeZones(state.effectiveZones.ifEmpty { defaultZoneRanges() })
    AppCard(background = Paper, border = true, padding = 10.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = Loc.tr("实时心率 · {0}", connected?.deviceName ?: Loc.tr("未连接")),
                fontSize = 12.sp,
                color = Ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (connected != null) {
                val waitingHr = state.currentBpm == null
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (waitingHr) ZoneAmber else ZoneGreen))
                Spacer(Modifier.width(4.dp))
                Text(
                    if (waitingHr) Loc.tr("等待心率 / 信号中断") else Loc.tr("已连接"),
                    fontSize = 11.sp,
                    color = if (waitingHr) ZoneAmberText else ZoneGreenDark,
                    maxLines = 1,
                )
            } else {
                Text(Loc.tr("未连接"), fontSize = 11.sp, color = ZoneRedDark, maxLines = 1)
            }
        }

        val gaugeText = when {
            state.currentBpm == null -> null
            state.current.zone == ZoneSlot.AEROBIC && state.aerobicWalkRemaining > 0 -> Loc.tr("🚶 步行恢复中")
            state.isAdaptive && state.current.zone == ZoneSlot.AEROBIC && state.zoneStatus == ZoneStatus.TOO_LOW ->
                Loc.tr("▼ 偏慢 · 不计时")
            state.isAdaptive && state.current.zone == ZoneSlot.AEROBIC && state.zoneStatus == ZoneStatus.TOO_HIGH ->
                Loc.tr("▲ 偏高 · 不计时")
            state.isAdaptive && state.current.zone == ZoneSlot.AEROBIC && state.zoneStatus == ZoneStatus.IN_ZONE ->
                Loc.tr("● 在有效区")
            state.isAdaptive && state.current.zone == ZoneSlot.HARD && state.zoneStatus == ZoneStatus.TOO_LOW ->
                Loc.tr("▼ 偏低 · 不计时")
            state.isAdaptive && state.current.zone == ZoneSlot.HARD && state.zoneStatus == ZoneStatus.TOO_HIGH ->
                Loc.tr("▲ 偏高 · 仍累计")
            state.isAi && state.current.zone == ZoneSlot.HARD && state.zoneStatus == ZoneStatus.IN_ZONE ->
                Loc.tr("● 在有效区")
            state.isAdaptive && state.current.zone == ZoneSlot.RECOVERY && state.recoveryEarlyExitAllowed ->
                if (state.recoveryMet) Loc.tr("回落中 ▼") else Loc.tr("继续回落")
            else -> null
        }
        val gaugeColor = when {
            gaugeText == null -> null
            state.current.zone == ZoneSlot.AEROBIC -> if (state.zoneStatus == ZoneStatus.IN_ZONE) ZoneTealDark else ZoneRedDark
            state.current.zone == ZoneSlot.RECOVERY -> ZoneBlueDark
            state.current.zone == ZoneSlot.HARD && state.zoneStatus == ZoneStatus.IN_ZONE -> ZoneGreenDark
            else -> ZoneRedDark
        }
        HrGauge(
            bpm = state.currentBpm,
            maxHr = state.maxHr,
            zones = zones,
            status = if (connected == null) ZoneStatus.UNKNOWN else state.zoneStatus,
            modifier = Modifier.padding(top = 2.dp),
            statusTextOverride = gaugeText,
            statusColorOverride = gaugeColor,
            aerobic = state.current.zone == ZoneSlot.AEROBIC,
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.current.zone == ZoneSlot.AEROBIC) {
                // Only the bands drawn on the aerobic gauge: easy / effective target / above.
                buildAerobicBands(zones, state.maxHr).forEach { band ->
                    when {
                        band.slot == ZoneSlot.EASY -> LegendItem(band.color, Loc.tr("{0} 热身", band.label))
                        band.slot == ZoneSlot.AEROBIC -> LegendItem(band.color, Loc.tr("{0} 有效", band.label))
                        band.color == ZoneGray -> Unit
                        else -> LegendItem(band.color, Loc.tr("{0} 偏高", band.label))
                    }
                }
            } else {
                zones.forEach { zr ->
                    LegendItem(zr.slot.bandColor, zr.pctLabel())
                }
            }
        }
    }
}

@Composable
private fun LegendItem(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 11.sp, color = Ink2)
    }
}

@Composable
private fun ChartCard(state: WorkoutState.Active) {
    AppCard(background = Paper, border = true, padding = 10.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(12.dp).height(2.dp).background(Ink))
            Spacer(Modifier.width(4.dp))
            Text(Loc.tr("实时心率"), fontSize = 11.sp, color = Ink2)
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier.width(15.dp).height(9.dp).clip(RoundedCornerShape(2.dp)),
            ) {
                val planColors = if (state.current.zone == ZoneSlot.AEROBIC) {
                    listOf(ZoneGreen, ZoneTeal, ZoneRed)
                } else {
                    listOf(ZoneGreen, ZoneRed, ZoneBlue)
                }
                planColors.forEach { c ->
                    Box(Modifier.weight(1f).fillMaxHeight().background(c))
                }
            }
            Spacer(Modifier.width(4.dp))
            Text(Loc.tr("计划区间"), fontSize = 11.sp, color = Ink2)
            Spacer(Modifier.weight(1f))
            Text(Loc.tr("最近 8 分钟"), fontSize = 11.sp, color = Ink2, maxLines = 1)
        }
        Spacer(Modifier.height(2.dp))

        val zones = normalizeZones(state.effectiveZones.ifEmpty { defaultZoneRanges() })
        val floorPct = zones.first { it.slot == ZoneSlot.EASY }.lowPct
        val now = state.elapsedSeconds.toFloat()
        val labels = listOf(
            XLabel(now - 480f, Loc.tr("−8 分"), 0),
            XLabel(now - 240f, Loc.tr("−4 分"), 1),
            XLabel(now, Loc.tr("现在"), 1),
        )
        HrLineChart(
            samples = state.samples,
            segments = state.segments,
            windowStartSec = now - 480f,
            windowEndSec = now + 120f,
            nowSec = now,
            maxHr = state.maxHr,
            yFloorPct = floorPct,
            xLabels = labels,
            showNowLine = true,
        )
    }
}

@Composable
private fun NextRow(state: WorkoutState.Active) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(Loc.tr("下一阶段"), fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
        val next = state.next
        val nextIsFirstHard = state.plan.take(state.currentIndex + 1).none { it.zone == ZoneSlot.HARD }
        val text = if (next != null) {
            when {
                state.isAi && next.zone == ZoneSlot.HARD -> {
                    val roundPrefix = next.roundIndex?.let { Loc.tr("第 {0} 轮 · ", it) } ?: ""
                    if (isTimedShortInterval(next)) {
                        Loc.tr("{0}{1} · 计时 {2}", roundPrefix, Loc.tr(next.name), formatMinSec(next.durationSeconds))
                    } else {
                        val target = aiScaledTarget(
                            aiInitialTarget(next.durationSeconds, state.aiFollow, nextIsFirstHard),
                            state.aiPolicy.targetScalePct,
                        )
                        Loc.tr("{0}{1} · 初始目标 {2}", roundPrefix, Loc.tr(next.name), formatMinSec(target))
                    }
                }
                state.isAi && next.zone == ZoneSlot.RECOVERY -> {
                    val cap = aiRecoveryCapFor(next.durationSeconds, 0, state.aiFollow, state.aiPolicy.recoveryPct)
                    Loc.tr("{0} · 上限 {1}（AI 可 ±{2} 秒）", Loc.tr(next.name), formatMinSec(cap), aiRecoveryAdjustLimit(next.durationSeconds, state.aiFollow))
                }
                state.isSmart && next.zone == ZoneSlot.HARD -> {
                    val roundPrefix = next.roundIndex?.let { Loc.tr("第 {0} 轮 · ", it) } ?: ""
                    Loc.tr("{0}{1} · 累计 {2}", roundPrefix, Loc.tr(next.name), formatMinSec(smartTargetSeconds(next.durationSeconds, state.smart.targetPct)))
                }
                state.isSmart && next.zone == ZoneSlot.RECOVERY && state.smart.recoveryEarlyExitEnabled ->
                    Loc.tr("{0} · 最长 {1} · 连续 {2} 秒可提前", Loc.tr(next.name), formatMinSec(next.durationSeconds), state.smart.recoveryStableSeconds)
                else -> {
                    val zr = state.effectiveZones.firstOrNull { it.slot == next.zone }
                        ?: defaultZoneRanges().first { it.slot == next.zone }
                    Loc.tr("{0} {1} · {2}", Loc.tr(next.name), formatMinSec(next.durationSeconds), zr.pctLabel())
                }
            }
        } else {
            Loc.tr("最后阶段 · 即将结束")
        }
        Text(
            text,
            fontSize = if (state.isAdaptive) 12.sp else 13.sp,
            color = Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ControlsRow(
    state: WorkoutState.Active,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSkip: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.weight(2f)) {
            PrimaryButton(
                text = if (state.isPaused) Loc.tr("继续") else Loc.tr("暂停"),
                onClick = if (state.isPaused) onResume else onPause,
            )
        }
        Box(Modifier.weight(1f)) {
            GhostButton(text = Loc.tr("跳过"), onClick = onSkip)
        }
    }
}
