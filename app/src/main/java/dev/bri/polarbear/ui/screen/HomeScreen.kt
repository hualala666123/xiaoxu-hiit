package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.ble.BleUiState
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.Pill
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneAmberBg
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneBlueText
import dev.bri.polarbear.ui.theme.ZoneGreenBg
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.ui.theme.ZoneRedBg
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.ui.theme.ZoneRedDeep
import dev.bri.polarbear.ui.theme.ZoneTealDark
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.viewmodel.BleViewModel
import dev.bri.polarbear.workout.SmartSettings
import dev.bri.polarbear.workout.TemplateItem
import dev.bri.polarbear.workout.TemplatePhase
import dev.bri.polarbear.workout.WorkoutMode
import dev.bri.polarbear.workout.WorkoutTemplate
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.buildBands
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.flattenTemplate
import dev.bri.polarbear.workout.normalizeZones
import dev.bri.polarbear.workout.smartTargetSeconds
import dev.bri.polarbear.workout.AiFollowSettings
import dev.bri.polarbear.workout.aiHardCapSeconds
import dev.bri.polarbear.workout.aiInitialTarget
import dev.bri.polarbear.workout.aiMinRecoverySeconds
import dev.bri.polarbear.workout.aiRecoveryAdjustLimit
import dev.bri.polarbear.workout.isTimedShortInterval
import dev.bri.polarbear.workout.templateSummaryLine
import kotlinx.coroutines.delay

private enum class StartIssue { NONE, NO_BELT, CONNECTED_NO_HR, MAXHR_NO_HR }

private const val HOME_HR_FRESH_WINDOW_MS = 3_000L

@Composable
fun HomeScreen(
    bleVm: BleViewModel,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMore: () -> Unit,
    onOpenScan: () -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenSmartSettings: () -> Unit,
    onOpenAiFollowSettings: () -> Unit,
    onOpenAiCoach: () -> Unit,
    onEditTemplate: (Long) -> Unit,
    onStartWorkout: (Long) -> Unit,
) {
    val bleState by bleVm.state.collectAsState()
    val app = LocalContext.current.applicationContext as PolarBearApp
    val maxHr = app.userSettings.maxHr
    val zones by app.userSettings.zones.collectAsState()
    val templates by app.templateStore.templates.collectAsState()
    val currentId by app.templateStore.currentId.collectAsState()
    val workoutMode by app.userSettings.workoutMode.collectAsState()
    val smartSettings by app.userSettings.smartSettings.collectAsState()
    val aiFollowSettings by app.userSettings.aiFollowSettings.collectAsState()
    val aiSettings by app.aiSettings.settings.collectAsState()
    val template = templates.firstOrNull { it.id == currentId } ?: templates.firstOrNull()
    val connected = bleState as? BleUiState.Connected
    val isMaxHrTest = template?.isMaxHrTest == true
    var startIssue by remember { mutableStateOf(StartIssue.NONE) }
    // Tick once a second while connected so "waiting for HR" turns stale even without new packets.
    var nowTick by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(connected != null) {
        while (connected != null) {
            nowTick = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    // nowTick can be up to 1 s behind a packet timestamp, so a negative difference is still fresh.
    val hrFresh = connected?.bpm != null && connected.lastReadingAt > 0L &&
        nowTick - connected.lastReadingAt <= HOME_HR_FRESH_WINDOW_MS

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
                .padding(horizontal = 16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(Loc.tr("HIIT 训练"), fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
                Text(
                    text = Loc.tr("历史"),
                    fontSize = 14.sp,
                    color = Ink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenHistory)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Text(
                    text = Loc.tr("设置"),
                    fontSize = 14.sp,
                    color = Ink2,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenSettings)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Text(
                    text = Loc.tr("更多"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(CardBg2)
                        .clickable(onClick = onOpenMore)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }

            DeviceCard(bleState = bleState, hrFresh = hrFresh, onClick = onOpenScan)
            Spacer(Modifier.height(8.dp))
            CurrentHrRow(bleState = bleState, hrFresh = hrFresh, maxHr = maxHr, zones = zones)
            Spacer(Modifier.height(8.dp))
            if (template != null) {
                TemplateCard(
                    template = template,
                    zones = zones,
                    maxHr = maxHr,
                    onSwitch = onOpenTemplates,
                    onEdit = { onEditTemplate(template.id) },
                )
            }
            Spacer(Modifier.height(8.dp))
            ModeCard(
                mode = workoutMode,
                smart = smartSettings,
                aiFollow = aiFollowSettings,
                hasAiKey = aiSettings.hasKey,
                template = template,
                isMaxHrTest = isMaxHrTest,
                onModeChange = { app.userSettings.setWorkoutMode(it) },
                onOpenSmartSettings = onOpenSmartSettings,
                onOpenAiFollowSettings = onOpenAiFollowSettings,
            )
            Spacer(Modifier.height(8.dp))
            AiCoachCard(onClick = onOpenAiCoach)
            Spacer(Modifier.height(16.dp))

            PrimaryButton(
                text = when {
                    isMaxHrTest -> Loc.tr("开始最大心率测试")
                    workoutMode == WorkoutMode.SMART -> Loc.tr("用智能模式开始")
                    workoutMode == WorkoutMode.AI -> Loc.tr("用 AI 跟练开始")
                    else -> Loc.tr("开始训练")
                },
                onClick = {
                    val t = template ?: return@PrimaryButton
                    startIssue = when {
                        isMaxHrTest && !hrFresh -> StartIssue.MAXHR_NO_HR
                        connected == null -> StartIssue.NO_BELT
                        !hrFresh -> StartIssue.CONNECTED_NO_HR
                        else -> StartIssue.NONE
                    }
                    if (startIssue == StartIssue.NONE) onStartWorkout(t.id)
                },
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    if (startIssue != StartIssue.NONE) {
        val mustHaveHr = startIssue == StartIssue.MAXHR_NO_HR
        AlertDialog(
            onDismissRequest = { startIssue = StartIssue.NONE },
            containerColor = Paper,
            title = {
                Text(
                    when (startIssue) {
                        StartIssue.MAXHR_NO_HR -> Loc.tr("还没有实时心率读数")
                        StartIssue.CONNECTED_NO_HR -> Loc.tr("心率带已连接，但还没收到心率")
                        else -> Loc.tr("尚未连接心率带")
                    },
                    fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink,
                )
            },
            text = {
                Text(
                    when (startIssue) {
                        StartIssue.MAXHR_NO_HR ->
                            Loc.tr("最大心率测试必须有实时心率读数才能进行，否则测不出最高心率。请确认心率带贴紧并已开始发送数据。")
                        StartIssue.CONNECTED_NO_HR ->
                            when (workoutMode) {
                                WorkoutMode.SMART ->
                                    Loc.tr("智能模式需要新鲜心率：没有读数时高强度不会累计有效时间。可以先等读数出现，或仍然开始（仅计时 / 到上限进入恢复）。")
                                WorkoutMode.AI ->
                                    Loc.tr("AI 跟练需要新鲜心率：没有读数时不会累计有效时间，AI 也只能按本地规则处理。可以先等读数出现，或仍然开始。")
                                else ->
                                    Loc.tr("已连接心率带但暂时没有新读数。可以等待读数出现，或仍然开始计时训练（实时心率和提醒会等读数恢复后才生效）。")
                            }
                        else ->
                            when {
                                isMaxHrTest ->
                                    Loc.tr("最大心率测试需要实时心率数据：未连接心率设备时只会计时，测不出最高心率。请先去连接心率带。")
                                workoutMode == WorkoutMode.SMART ->
                                    Loc.tr("智能模式需要心率数据：未连接时高强度阶段不会累计有效时间，只会到上限后自动进入恢复。也可以先去连接心率带。")
                                workoutMode == WorkoutMode.AI ->
                                    Loc.tr("AI 跟练需要心率数据来判断时间和调整；未连接时高强度不会累计，AI 也看不到心率，只能按本地规则等到上限。建议先去连接。")
                                else ->
                                    Loc.tr("连接后可以实时看到心率，并在偏高或偏低时收到提醒。也可以先开始计时训练，之后再连接心率带。")
                            }
                    },
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = Ink2,
                )
            },
            confirmButton = {
                if (!mustHaveHr) {
                    TextButton(onClick = {
                        startIssue = StartIssue.NONE
                        template?.let { onStartWorkout(it.id) }
                    }) { Text(Loc.tr("仍然开始"), color = Ink, fontWeight = FontWeight.Medium) }
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        startIssue = StartIssue.NONE
                        onOpenScan()
                    }) { Text(Loc.tr("去连接"), color = ZoneBlueDark, fontWeight = FontWeight.Medium) }
                    TextButton(onClick = { startIssue = StartIssue.NONE }) { Text(Loc.tr("取消"), color = Ink2) }
                }
            },
        )
    }
}

@Composable
private fun DeviceCard(bleState: BleUiState, hrFresh: Boolean, onClick: () -> Unit) {
    val name = when (bleState) {
        is BleUiState.Connected -> bleState.deviceName
        is BleUiState.Connecting -> bleState.deviceName
        is BleUiState.Reconnecting -> bleState.deviceName
        else -> Loc.tr("未连接心率带")
    }
    val subtitle = when (bleState) {
        is BleUiState.Connected -> when {
            !hrFresh -> Loc.tr("心率带 · 等待心率读数")
            bleState.batteryLevel != null -> Loc.tr("心率带 · 电量 {0}%", bleState.batteryLevel)
            else -> Loc.tr("心率带 · 已连接")
        }
        is BleUiState.Connecting -> Loc.tr("正在连接…")
        is BleUiState.Reconnecting -> Loc.tr("正在重新连接…")
        is BleUiState.Scanning -> Loc.tr("正在搜索心率带…")
        is BleUiState.Error -> Loc.tr("连接异常 · 点此重试")
        else -> Loc.tr("点击搜索并连接蓝牙心率带")
    }

    AppCard(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        padding = 12.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(ZoneRedBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Favorite, contentDescription = null, tint = ZoneRedDark, modifier = Modifier.size(19.dp))
            }
            Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                Text(name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(top = 2.dp), maxLines = 1)
            }
            when (bleState) {
                is BleUiState.Connected ->
                    if (hrFresh) Pill(Loc.tr("已连接"), ZoneGreenDark, ZoneGreenBg)
                    else Pill(Loc.tr("等待心率"), ZoneAmberText, ZoneAmberBg)
                is BleUiState.Connecting, is BleUiState.Reconnecting, is BleUiState.Scanning ->
                    Pill(Loc.tr("连接中"), ZoneAmberText, ZoneAmberBg)
                is BleUiState.Error -> Pill(Loc.tr("点击重试"), ZoneRedDark, ZoneRedBg)
                else -> Pill(Loc.tr("去连接"), Ink2, CardBg2)
            }
        }
    }
}

@Composable
private fun CurrentHrRow(bleState: BleUiState, hrFresh: Boolean, maxHr: Int, zones: List<ZoneRange>) {
    val connected = bleState as? BleUiState.Connected
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(Loc.tr("当前心率"), fontSize = 13.sp, color = Ink2, modifier = Modifier.weight(1f))
        if (connected == null) {
            Text(Loc.tr("未连接"), fontSize = 13.sp, color = Ink3)
        } else {
            val bpm = connected.bpm
            if (bpm == null || !hrFresh) {
                Text(
                    text = if (bpm == null) "-- bpm" else Loc.tr("{0} bpm · 信号中断", bpm),
                    fontSize = 13.sp,
                    color = Ink3,
                )
            } else {
                Text(bpm.toString(), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = bandTextColor(bpm, maxHr, zones))
                Text(" bpm", fontSize = 12.sp, color = Ink2)
            }
        }
    }
}

@Composable
private fun TemplateCard(
    template: WorkoutTemplate,
    zones: List<ZoneRange>,
    maxHr: Int,
    onSwitch: () -> Unit,
    onEdit: () -> Unit,
) {
    AppCard(padding = 12.dp) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = Loc.tr(template.name),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = Loc.tr("切换 ▾"),
                fontSize = 12.sp,
                color = Ink2,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onSwitch)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
            Text(
                text = Loc.tr("编辑"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = ZoneBlueDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onEdit)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
        Text(
            text = templateSummaryLine(template.items),
            fontSize = 12.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
        )

        if (template.items.isEmpty()) {
            Text(Loc.tr("这个模板还没有阶段，点「编辑」添加。"), fontSize = 13.sp, color = Ink2)
        } else {
            template.items.forEachIndexed { index, item ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                when (item) {
                    is TemplateItem.PhaseItem -> PhaseBlock(item.phase, zones, maxHr)
                    is TemplateItem.BlockItem -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Hairline, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(Loc.tr("重复循环"), fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
                            Pill(Loc.tr("×{0} 轮", item.repeatCount), Ink, CardBg2)
                        }
                        item.phases.forEach { phase ->
                            Spacer(Modifier.height(8.dp))
                            PhaseBlock(phase, zones, maxHr)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhaseBlock(phase: TemplatePhase, zones: List<ZoneRange>, maxHr: Int) {
    val safeZones = zones.ifEmpty { defaultZoneRanges() }
    val zr = safeZones.firstOrNull { it.slot == phase.zone } ?: defaultZoneRanges().first { it.slot == phase.zone }
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .width(3.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(phase.zone.bandColor),
        )
        Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = Loc.tr(phase.name),
                    fontSize = 14.sp,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(formatMinSec(phase.durationSeconds), fontSize = 13.sp, color = Ink2)
            }
            Text(
                text = "${zr.pctHrmax()} · ${zr.bpmRange(maxHr)} bpm",
                fontSize = 12.sp,
                color = Ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun ModeCard(
    mode: WorkoutMode,
    smart: SmartSettings,
    aiFollow: AiFollowSettings,
    hasAiKey: Boolean,
    template: WorkoutTemplate?,
    isMaxHrTest: Boolean,
    onModeChange: (WorkoutMode) -> Unit,
    onOpenSmartSettings: () -> Unit,
    onOpenAiFollowSettings: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as PolarBearApp
    val zones by app.userSettings.zones.collectAsState()
    val maxHr = app.userSettings.maxHr
    AppCard(background = Paper, border = true, padding = 12.dp) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(Loc.tr("训练模式"), fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
            Text(
                text = if (mode == WorkoutMode.AI) Loc.tr("AI 设置 ›") else Loc.tr("智能设置 ›"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = ZoneBlueDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = if (mode == WorkoutMode.AI) onOpenAiFollowSettings else onOpenSmartSettings)
                    .padding(horizontal = 4.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardBg2)
                .padding(3.dp),
        ) {
            ModeSegment(Loc.tr("标准计时"), mode == WorkoutMode.STANDARD, Modifier.weight(1f)) {
                onModeChange(WorkoutMode.STANDARD)
            }
            ModeSegment(Loc.tr("智能心率"), mode == WorkoutMode.SMART, Modifier.weight(1f)) {
                onModeChange(WorkoutMode.SMART)
            }
            ModeSegment(Loc.tr("AI 跟练"), mode == WorkoutMode.AI, Modifier.weight(1f)) {
                onModeChange(WorkoutMode.AI)
            }
        }
        Spacer(Modifier.height(7.dp))
        if (isMaxHrTest) {
            Text(
                Loc.tr("当前是最大心率测试模板：热身 2 分钟后全力 3 分钟；中途可随时点「结束」，也会保存已测到的最高心率。测试固定按标准计时，关闭心率偏高/偏低提醒。"),
                fontSize = 11.sp,
                lineHeight = 17.sp,
                color = ZoneAmberText,
            )
        } else if (mode == WorkoutMode.AI) {
            val flat = template?.let { flattenTemplate(it.items) }.orEmpty()
            val hard = flat.firstOrNull { it.zone == ZoneSlot.HARD }
            val recovery = flat.firstOrNull { it.zone == ZoneSlot.RECOVERY }
            val aerobicPhase = flat.firstOrNull { it.zone == ZoneSlot.AEROBIC }
            if (hard == null && aerobicPhase != null) {
                val aeroZone = zones.firstOrNull { it.slot == ZoneSlot.AEROBIC } ?: defaultZoneRanges().first { it.slot == ZoneSlot.AEROBIC }
                val tpl = aerobicPhase.durationSeconds
                val target = Math.round(tpl * aiFollow.targetPct / 100.0).toInt()
                Text(
                    Loc.tr("稳态有氧巡航：心率平稳时保持安静，持续偏高或接近上沿且仍在上升时才提示放慢。"),
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
                Text(
                    if (aiFollow.aerobicFixedDuration) Loc.tr("固定时长按模板完成；即使提前达到在区目标，也不会自动收尾。")
                    else Loc.tr("在区累计模式继续保留 AI 检查点；后半段心率上升只作为变化趋势。"),
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
                Text(
                    if (aiFollow.aerobicFixedDuration) Loc.tr("有氧目标：固定 {0} · 区间 {1}。", formatMinSec(tpl), aeroZone.pctLabel())
                    else Loc.tr("有氧目标：有效 {0}（模板 {1} 的 {2}%）· 区间 {3} · 最长 {4}。", formatMinSec(target), formatMinSec(tpl), aiFollow.targetPct, aeroZone.pctLabel(), formatMinSec(tpl + 60)),
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = ZoneTealDark,
                )
                if (!hasAiKey || !aiFollow.aiEnabled) {
                    Text(
                        Loc.tr("当前未启用 AI 判断（未配置 API Key 或已关闭）：训练中改用本地稳态规则（偏低/偏高/走步提醒），点击右上「AI 设置」可调整。"),
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = ZoneAmberText,
                    )
                }
            } else if (hard == null) {
                Text(
                    Loc.tr("当前模板没有高强度阶段，AI 跟练按固定计时执行。"),
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
            } else {
                val previewText = if (isTimedShortInterval(hard)) {
                    Loc.tr("短间歇 {0}：按模板计时切段，不设有效目标、不追加时长；心率只用于观察和保护。", formatMinSec(hard.durationSeconds))
                } else {
                    val targetSec = aiInitialTarget(hard.durationSeconds, aiFollow, isFirstHard = false)
                    val cap = aiHardCapSeconds(hard.durationSeconds, aiFollow)
                    Loc.tr("高强度每轮目标 {0}（模板 {1} 的 {2}%），单段最长 {3}。", formatMinSec(targetSec), formatMinSec(hard.durationSeconds), aiFollow.targetPct, formatMinSec(cap))
                }
                Text(
                    previewText,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
                if (recovery != null) {
                    Text(
                        Loc.tr("恢复上限 {0}（AI 可 ±{1} 秒），最短 {2} 后回落可提前。", formatMinSec(recovery.durationSeconds), aiRecoveryAdjustLimit(recovery.durationSeconds, aiFollow), formatMinSec(aiMinRecoverySeconds(recovery.durationSeconds, aiFollow))),
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = Ink2,
                    )
                }
                Text(
                    Loc.tr("训练中 AI 现场判断：到达目标 → 收下或再追加；偏高或掉速 → 提前收；恢复回落慢 → 延长或缩短。语音 {0}。", Loc.tr(aiFollow.voiceLevel.label)),
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
                if (!hasAiKey || !aiFollow.aiEnabled) {
                    Text(
                        Loc.tr("当前未启用 AI 判断（未配置 API Key 或已关闭）：训练中改用本地规则，点击右上「AI 设置」可调整。"),
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = ZoneAmberText,
                    )
                }
            }
        } else if (mode == WorkoutMode.SMART) {
            val flat = template?.let { flattenTemplate(it.items) }.orEmpty()
            val hard = flat.firstOrNull { it.zone == ZoneSlot.HARD }
            val recovery = flat.firstOrNull { it.zone == ZoneSlot.RECOVERY }
            val aerobicPhase = flat.firstOrNull { it.zone == ZoneSlot.AEROBIC }
            if (hard == null && aerobicPhase != null) {
                val aeroZone = zones.firstOrNull { it.slot == ZoneSlot.AEROBIC } ?: defaultZoneRanges().first { it.slot == ZoneSlot.AEROBIC }
                val tpl = aerobicPhase.durationSeconds
                val target = smartTargetSeconds(tpl, smart.targetPct)
                val cap = tpl + smart.maxExtendSeconds
                Text(
                    Loc.tr("有氧 · 智能心率：心率进入 {0}（{1} bpm）才开始累计有效时间；累计满 {2} 算达标，最长 {3}。", aeroZone.pctLabel(), aeroZone.bpmRange(maxHr), formatMinSec(target), formatMinSec(cap)),
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
                Text(
                    Loc.tr("心率偏低会提醒加快、偏高提醒放慢；不提前结束、不套用 HIIT 的恢复回落规则。"),
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
            } else if (hard == null) {
                Text(
                    Loc.tr("当前模板没有高强度阶段，智能模式按固定计时执行。"),
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
            } else {
                val target = smartTargetSeconds(hard.durationSeconds, smart.targetPct)
                val cap = hard.durationSeconds + smart.maxExtendSeconds
                Text(
                    Loc.tr("高强度：≥{0}% 累计 {1}（模板 {2}），最长 {3}。", smart.thresholdPct, formatMinSec(target), formatMinSec(hard.durationSeconds), formatMinSec(cap)),
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
                if (recovery != null) {
                    Text(
                        if (smart.recoveryEarlyExitEnabled) {
                            Loc.tr("恢复：最短 {0} 后，回落 ≥{1} bpm 连续 {2} 秒可提前；{3} 必走。", formatMinSec(smart.minRecoverySeconds), smart.recoveryDropBpm, smart.recoveryStableSeconds, formatMinSec(recovery.durationSeconds))
                        } else {
                            Loc.tr("恢复：按模板时长 {0} 执行（提前结束已关闭）。", formatMinSec(recovery.durationSeconds))
                        },
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = Ink2,
                    )
                }
            }
        } else {
            Text(
                Loc.tr("按模板固定时长执行，各阶段到点自动切换。"),
                fontSize = 11.sp,
                lineHeight = 17.sp,
                color = Ink2,
            )
        }
    }
}

@Composable
private fun ModeSegment(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) BtnDark else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            color = if (selected) Paper else Ink2,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@Composable
private fun AiCoachCard(onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ZoneBlueBg)
            .border(1.dp, Color(0x4D378ADD), shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ZoneBlueDark),
                contentAlignment = Alignment.Center,
            ) {
                Text("✦", fontSize = 11.sp, color = Paper)
            }
            Spacer(Modifier.width(6.dp))
            Text(
                Loc.tr("AI 教练"),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = ZoneBlueText,
                modifier = Modifier.weight(1f),
            )
            Pill("DeepSeek API", ZoneBlueDark, Paper)
        }
        Text(
            Loc.tr("定制训练模板 · 分析训练记录 · 总结最近趋势"),
            fontSize = 12.sp,
            color = ZoneBlueText,
            modifier = Modifier.padding(top = 5.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                Loc.tr("只在你确认发送时才发给 DeepSeek API"),
                fontSize = 11.sp,
                color = ZoneBlueDark,
                modifier = Modifier.weight(1f),
            )
            Text(Loc.tr("打开 ›"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ZoneBlueDark)
        }
    }
}

fun bandTextColor(bpm: Int, maxHr: Int, zones: List<ZoneRange>): Color {
    if (maxHr <= 0) return Ink
    val bands = buildBands(normalizeZones(zones), maxHr)
    val idx = bands.indexOfFirst { bpm <= it.bpmMax }.let { if (it < 0) bands.lastIndex else it }
    val band = bands[idx]
    return when (band.slot) {
        ZoneSlot.EASY -> ZoneGreenDark
        ZoneSlot.AEROBIC -> ZoneTealDark
        ZoneSlot.RECOVERY -> ZoneBlueDark
        ZoneSlot.HARD -> ZoneRedDark
        null -> if (band.highPct >= 100) ZoneRedDeep else Ink2
    }
}
