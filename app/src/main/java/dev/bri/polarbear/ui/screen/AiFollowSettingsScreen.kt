package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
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
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.components.StepperButton
import dev.bri.polarbear.ui.components.ToggleSwitch
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneBlueText
import dev.bri.polarbear.util.HrMath
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.workout.AI_AEROBIC_EXTEND_MAX_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_EXTEND_MIN_SECONDS
import dev.bri.polarbear.workout.AI_AEROBIC_WALKS_PER_PHASE
import dev.bri.polarbear.workout.AI_RECOVERY_DROP_BPM
import dev.bri.polarbear.workout.AiFollowSettings
import dev.bri.polarbear.workout.AiVoiceLevel
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.aiAerobicInitialTarget
import dev.bri.polarbear.workout.aiHardCapSeconds
import dev.bri.polarbear.workout.aiInitialTarget
import dev.bri.polarbear.workout.aiMinRecoverySeconds
import dev.bri.polarbear.workout.aiRecoveryAdjustLimit
import dev.bri.polarbear.workout.aiTargetPctFor
import dev.bri.polarbear.workout.aiWorkAdjustLimit
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.effectiveThresholdBounds
import dev.bri.polarbear.workout.flattenTemplate
import dev.bri.polarbear.workout.isTimedShortInterval
import dev.bri.polarbear.workout.recoveryCapBounds
import dev.bri.polarbear.workout.templateStructureLine
import dev.bri.polarbear.workout.templateTotalRounds

/**
 * AI follow settings: baseline targets / limits and how far AI may adjust a phase live during a
 * workout. One global set shared by all templates; saved to UserSettings.
 */
@Composable
fun AiFollowSettingsScreen(
    onBack: () -> Unit,
    onOpenAiCoach: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as PolarBearApp
    val settings = app.userSettings
    val zones by settings.zones.collectAsState()
    val saved by settings.aiFollowSettings.collectAsState()
    val aiSettings by app.aiSettings.settings.collectAsState()
    val templates by app.templateStore.templates.collectAsState()
    val currentId by app.templateStore.currentId.collectAsState()
    val maxHr = settings.maxHr

    val safeZones = zones.ifEmpty { defaultZoneRanges() }
    val thresholdBounds = effectiveThresholdBounds(safeZones)
    val template = templates.firstOrNull { it.id == currentId } ?: templates.firstOrNull()
    val flat = template?.let { flattenTemplate(it.items) }.orEmpty()
    val hard = flat.firstOrNull { it.zone == ZoneSlot.HARD }
    val recovery = flat.firstOrNull { it.zone == ZoneSlot.RECOVERY }
    val aerobic = flat.firstOrNull { it.zone == ZoneSlot.AEROBIC }
    val hasHard = hard != null
    val hasRecovery = recovery != null
    val hasAerobic = aerobic != null
    // Fallback numbers only feed stepper previews when the current template has no such phase;
    // the UI explicitly tells the user when the preview does not apply to this template.
    val hardSec = hard?.durationSeconds ?: 60
    val recSec = recovery?.durationSeconds ?: 120
    val rounds = template?.let { templateTotalRounds(it.items) } ?: 0

    var targetPct by rememberSaveable { mutableIntStateOf(saved.targetPct) }
    var thresholdPct by rememberSaveable { mutableIntStateOf(saved.thresholdPct.coerceIn(thresholdBounds.first, thresholdBounds.last)) }
    var maxExtend by rememberSaveable { mutableIntStateOf(saved.maxExtendSeconds) }
    var workAdjust by rememberSaveable { mutableIntStateOf(saved.workAdjustSeconds) }
    var recoveryAdjust by rememberSaveable { mutableIntStateOf(saved.recoveryAdjustSeconds) }
    var minRecovery by rememberSaveable { mutableIntStateOf(saved.minRecoverySeconds) }
    var voiceLevel by rememberSaveable { mutableStateOf(saved.voiceLevel) }
    var aiEnabled by rememberSaveable { mutableStateOf(saved.aiEnabled) }
    var aerobicFixedDuration by rememberSaveable { mutableStateOf(saved.aerobicFixedDuration) }
    var dynamicWarmup by rememberSaveable { mutableStateOf(saved.dynamicWarmup) }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = Loc.tr("‹ 返回"),
                fontSize = 14.sp,
                color = Ink2,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = Loc.tr("AI 跟练设置"),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = Loc.tr("恢复默认"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = ZoneBlueDark,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            settings.resetAiFollowSettings()
                            val d = AiFollowSettings.DEFAULT.normalized(safeZones)
                            targetPct = d.targetPct
                            thresholdPct = d.thresholdPct
                            maxExtend = d.maxExtendSeconds
                            workAdjust = d.workAdjustSeconds
                            recoveryAdjust = d.recoveryAdjustSeconds
                            minRecovery = d.minRecoverySeconds
                            voiceLevel = d.voiceLevel
                            aiEnabled = d.aiEnabled
                            aerobicFixedDuration = d.aerobicFixedDuration
                            dynamicWarmup = d.dynamicWarmup
                        }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                )
            }
            Text(
                text = Loc.tr("全局参数，所有模板共用；训练中 AI 只在这些边界内改时间。"),
                fontSize = 12.sp,
                color = Ink2,
                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )

            // Intro card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ZoneBlueBg)
                    .border(1.dp, Color(0x4D378ADD), RoundedCornerShape(14.dp))
                    .padding(12.dp),
            ) {
                Text(Loc.tr("✦ 训练中 AI 现场改时间"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ZoneBlueText)
                Text(
                    text = Loc.tr("到达目标、临近上限、恢复 20 秒后这些检查点，把当前心率、本轮累计、峰值、回落发给 DeepSeek，由它给出继续 / 追加 / 提前收 / 延长或缩短恢复的建议，并说一句原因。有氧到目标后的加时或结束会先给你两个选项，由你点按钮确认。训练中聊天还能让 AI 加减未开始的轮次、改后续目标 / 强度带 / 恢复。"),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = ZoneBlueText,
                    modifier = Modifier.padding(top = 5.dp),
                )
                Text(
                    text = Loc.tr("检查点请求最多等 3 秒，不暂停计时；超时、失败或没配 Key 时自动用本地规则。聊天回复最多等 10 秒。"),
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = ZoneBlueDark,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            // Baseline parameters
            AppCard(padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Loc.tr("基线"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
                    Text(
                        text = Loc.tr("模板：{0}", Loc.tr(template?.name ?: "未选择")),
                        fontSize = 12.sp,
                        color = Ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (template != null) {
                    Text(
                        text = Loc.tr("当前模板：{0}", templateStructureLine(template.items)),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = Ink2,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                AiSettingRow(
                    title = Loc.tr("稳态有氧按固定时长"),
                    sub = Loc.tr("开启：按模板时长收尾，在区时间只用于复盘；关闭：按有效在区达标。两种模式都保留本地心率提醒。"),
                ) {
                    ToggleSwitch(checked = aerobicFixedDuration, onCheckedChange = { aerobicFixedDuration = it })
                }
                Spacer(Modifier.height(8.dp))
                AiSettingRow(
                    title = Loc.tr("动态热身"),
                    sub = Loc.tr("仅开场热身。达到模板时间仍偏离热身区时，可按原节奏多热一会儿；最多额外 60 秒，不催加速。"),
                ) {
                    ToggleSwitch(checked = dynamicWarmup, onCheckedChange = { dynamicWarmup = it })
                }
                Spacer(Modifier.height(8.dp))
                if (hasAerobic) {
                    val aeroSec = aerobic?.durationSeconds ?: 0
                    val aeroTarget = Math.round(aeroSec * targetPct / 100.0).toInt().coerceAtLeast(1)
                    val aeroCap = aeroSec + 60
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardBg2)
                            .padding(10.dp),
                    ) {
                        Text(
                            if (aerobicFixedDuration) Loc.tr("有氧阶段 · 固定时长") else Loc.tr("有氧阶段 · 有效在区达标"),
                            fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Ink,
                        )
                        Text(
                            text = if (aerobicFixedDuration) Loc.tr("按模板练满 {0}；不会因在区达标而提前结束，也不会自动加时。", formatMinSec(aeroSec)) else Loc.tr(
                                "计划 {0}；有效目标 {1}（{2}%）；最长 {3}（模板 + 60 秒）；允许自动走步：是（每阶段最多 {4} 次、间隔 5 分钟、每次 30–120 秒）；AI 可建议加时 {5}–{6} 秒（本场最多 +15 分钟），加时或结束都由你点按钮确认。",
                                formatMinSec(aeroSec),
                                formatMinSec(aeroTarget),
                                targetPct,
                                formatMinSec(aeroCap),
                                AI_AEROBIC_WALKS_PER_PHASE,
                                AI_AEROBIC_EXTEND_MIN_SECONDS,
                                AI_AEROBIC_EXTEND_MAX_SECONDS,
                            ),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = Ink2,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (!hasHard) {
                    Text(
                        text = Loc.tr("当前模板没有高强度阶段：下面的高强度基线只对含高强度的模板生效。"),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = ZoneAmberText,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                val previewSettings = AiFollowSettings(targetPct = targetPct, thresholdPct = thresholdPct)
                val firstPct = aiTargetPctFor(hardSec, previewSettings, isFirstHard = true)
                val laterPct = aiTargetPctFor(hardSec, previewSettings, isFirstHard = false)
                val firstTargetSec = aiInitialTarget(hardSec, previewSettings, isFirstHard = true)
                val laterTargetSec = aiInitialTarget(hardSec, previewSettings, isFirstHard = false)
                val aerobicPreview = aerobic?.let {
                    Loc.tr("；有氧 {0}% → {1}", targetPct, formatMinSec(aiAerobicInitialTarget(it.durationSeconds, previewSettings)))
                }.orEmpty()
                AiSettingRow(
                    title = Loc.tr("初始目标"),
                    sub = if (hard?.let(::isTimedShortInterval) == true) Loc.tr("当前首个高强段为短间歇，按模板时间切段；下列达标参数只用于较长的高强段。")
                        else Loc.tr("模板 {0}：首轮 {1}% → {2}；之后 {3}% → {4}{5}", formatMinSec(hardSec), firstPct, formatMinSec(firstTargetSec), laterPct, formatMinSec(laterTargetSec), aerobicPreview),
                ) {
                    AiSettingStepper(
                        value = "$targetPct%",
                        onMinus = { targetPct = (targetPct - 5).coerceAtLeast(60) },
                        onPlus = { targetPct = (targetPct + 5).coerceAtMost(100) },
                    )
                }
                Text(
                    text = Loc.tr("首个高强度轮次心率升得慢，目标自动低 10%；短于 2 分钟的间歇自动用 75% 目标。AI 再按现场表现加减。"),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 2.dp),
                )
                AiSettingDivider()
                AiSettingRow(
                    title = Loc.tr("有效心率下限"),
                    sub = Loc.tr("{0} bpm · 低于此不累计", HrMath.bpm(maxHr, thresholdPct)),
                ) {
                    AiSettingStepper(
                        value = "$thresholdPct%",
                        onMinus = { thresholdPct = (thresholdPct - 1).coerceAtLeast(thresholdBounds.first) },
                        onPlus = { thresholdPct = (thresholdPct + 1).coerceAtMost(thresholdBounds.last) },
                    )
                }
                Text(
                    text = Loc.tr("最大心率 {0} bpm；只累计 ≥ 此值时的秒数（{1} 红区内）。短于 2 分钟的高强度段自动用 80%，不靠加时凑有效时间。", maxHr, 
                        safeZones.first { it.slot == ZoneSlot.HARD }.pctLabel()
                    ),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 2.dp),
                )
                AiSettingDivider()
                AiSettingRow(
                    title = Loc.tr("单段最长"),
                    sub = Loc.tr("模板 + 最多 {0} 秒（按段长 25% 收紧 → 当前 {1}）", maxExtend, formatMinSec(aiHardCapSeconds(hardSec, AiFollowSettings(maxExtendSeconds = maxExtend)))),
                ) {
                    AiSettingStepper(
                        value = formatMinSec(aiHardCapSeconds(hardSec, AiFollowSettings(maxExtendSeconds = maxExtend))),
                        onMinus = { maxExtend = (maxExtend - 15).coerceAtLeast(15) },
                        onPlus = { maxExtend = (maxExtend + 15).coerceAtMost(120) },
                    )
                }
                Text(
                    text = Loc.tr("到上限还没达标，按「时间到」结束本轮并进入恢复。"),
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 2.dp),
                )
                AiSettingDivider()
                AiSettingRow(
                    title = Loc.tr("最短恢复"),
                    sub = Loc.tr("模板一半与 {0} 秒取较大：当前 {1}", minRecovery, formatMinSec(aiMinRecoverySeconds(recSec, AiFollowSettings(minRecoverySeconds = minRecovery)))),
                ) {
                    AiSettingStepper(
                        value = Loc.tr("{0} 秒", minRecovery),
                        onMinus = { minRecovery = (minRecovery - 10).coerceAtLeast(0) },
                        onPlus = { minRecovery = (minRecovery + 10).coerceAtMost(60) },
                    )
                }
                Text(
                    text = Loc.tr("恢复以模板 {0} 为上限基准；回落 ≥{1} bpm 或 ≤蓝区上限并连续 15 秒，且不早于最短恢复，才可提前。", formatMinSec(recSec), AI_RECOVERY_DROP_BPM),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            // AI adjustment limits
            AppCard(padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Loc.tr("AI 现场可改的幅度"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
                    Text(Loc.tr("本地硬限幅"), fontSize = 12.sp, color = Ink2)
                }
                Spacer(Modifier.height(8.dp))
                val workLimitNow = aiWorkAdjustLimit(hardSec, AiFollowSettings(workAdjustSeconds = workAdjust))
                val recLimitNow = aiRecoveryAdjustLimit(recSec, AiFollowSettings(recoveryAdjustSeconds = recoveryAdjust))
                AiSettingRow(
                    title = Loc.tr("高强度：追加 / 提前收"),
                    sub = Loc.tr("每次最多 ±{0} 秒；按段长 25% 收紧 → 当前模板 ±{1} 秒", workAdjust, workLimitNow),
                ) {
                    AiSettingStepper(
                        value = Loc.tr("±{0} 秒", workAdjust),
                        onMinus = { workAdjust = (workAdjust - 5).coerceAtLeast(10) },
                        onPlus = { workAdjust = (workAdjust + 5).coerceAtMost(90) },
                    )
                }
                AiSettingDivider()
                val bounds = recoveryCapBounds(recSec, AiFollowSettings(recoveryAdjustSeconds = recoveryAdjust))
                AiSettingRow(
                    title = Loc.tr("恢复：延长 / 缩短"),
                    sub = Loc.tr("每次最多 ±{0} 秒；按恢复 35% → 当前 ±{1} 秒，总范围 {2}–{3}", recoveryAdjust, recLimitNow, formatMinSec(bounds.first), formatMinSec(bounds.last)),
                ) {
                    AiSettingStepper(
                        value = Loc.tr("±{0} 秒", recoveryAdjust),
                        onMinus = { recoveryAdjust = (recoveryAdjust - 5).coerceAtLeast(15) },
                        onPlus = { recoveryAdjust = (recoveryAdjust + 5).coerceAtMost(90) },
                    )
                }
                Text(
                    text = Loc.tr("每轮最多追加 4 次、最后一轮不追加；本场高强度总时长（加时 + 加轮）≤ 原计划 200%；恢复提前放行需新鲜心率回落 ≥{0} bpm（或 ≤蓝区上限）并连续 15 秒，且不早于模板一半；AI 缩短恢复只改上限，不能绕过回落判断。", AI_RECOVERY_DROP_BPM),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 6.dp),
                )
                AiSettingDivider()
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(Loc.tr("训练中使用 AI 调整"), fontSize = 13.sp, color = Ink)
                        Text(
                            text = Loc.tr("关掉或没有 Key 时，训练中改用本地规则（行为接近智能心率）"),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = Ink2,
                            modifier = Modifier.padding(top = 1.dp),
                        )
                    }
                    ToggleSwitch(checked = aiEnabled, onCheckedChange = { aiEnabled = it })
                }
                if (!aiSettings.hasKey) {
                    Text(
                        text = Loc.tr("还没有配置 DeepSeek API Key，训练中会使用本地规则。"),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = ZoneAmberText,
                        modifier = Modifier.padding(top = 7.dp),
                    )
                    Text(
                        text = Loc.tr("去 AI 教练设置 ›"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = ZoneBlueDark,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onOpenAiCoach)
                            .padding(horizontal = 2.dp, vertical = 4.dp),
                    )
                }
                Text(
                    text = Loc.tr("轮数默认跟随模板（{0} 轮）；训练中 AI 可通过聊天加减未开始的轮次（单次最多 5 轮，本场最多 +100% 轮数，且高强总时长含加时与加轮 ≤ 原计划 200%），也能改当前轮时长、后续目标/强度带/恢复；提前结束整场只作建议，需你确认。峰值 ≥97% HRmax 持续 5 秒本地强制提前收并延长恢复 15 秒。", rounds),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 7.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            // Voice
            AppCard(padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Loc.tr("语音教练"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
                    Text(
                        text = when (voiceLevel) {
                            AiVoiceLevel.QUIET -> Loc.tr("只报安全与越界")
                            AiVoiceLevel.STANDARD -> Loc.tr("每 45 秒报心率")
                            AiVoiceLevel.DETAILED -> Loc.tr("每 30 秒报心率")
                        },
                        fontSize = 12.sp,
                        color = Ink2,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardBg2)
                        .padding(3.dp),
                ) {
                    AiVoiceLevel.entries.forEach { level ->
                        val selected = voiceLevel == level
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) BtnDark else Color.Transparent)
                                .clickable { voiceLevel = level }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = Loc.tr(level.label),
                                fontSize = 12.sp,
                                color = if (selected) Paper else Ink2,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            )
                        }
                    }
                }
                Text(
                    text = when (voiceLevel) {
                        AiVoiceLevel.QUIET -> Loc.tr("只在心率偏高/偏低、安全闸和阶段切换时说话；不报 AI 调整原因。")
                        AiVoiceLevel.STANDARD -> Loc.tr("AI 每次调整说一句原因；每 45 秒报一次心率；偏高、偏低、接近极限立即提醒（本地，不等 AI）。")
                        AiVoiceLevel.DETAILED -> Loc.tr("AI 每次调整说一句原因；每 30 秒报一次心率，并报已累计 / 还差多久。")
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            AppCard(background = CardBg2, padding = 12.dp) {
                Text(
                    text = Loc.tr("开始后每个检查点会把当前心率、本轮累计、峰值与回落发给 DeepSeek（4×4 约 10–14 次请求，按 token 计费；检查点固定用 deepseek-flash、不思考、超时 3 秒）；无 Key、关闭 AI 或超时用本地规则。"),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
                Text(
                    text = Loc.tr("高强度只在到目标、临近上限时判断；恢复在开始约 60 秒（短恢复为一半）和临近上限时判断；以最近心率读数和近 60 秒趋势为准。"),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            PrimaryButton(
                text = Loc.tr("保存设置"),
                onClick = {
                    settings.updateAiFollowSettings(
                        AiFollowSettings(
                            targetPct = targetPct,
                            thresholdPct = thresholdPct,
                            maxExtendSeconds = maxExtend,
                            workAdjustSeconds = workAdjust,
                            recoveryAdjustSeconds = recoveryAdjust,
                            minRecoverySeconds = minRecovery,
                            voiceLevel = voiceLevel,
                            aiEnabled = aiEnabled,
                            aerobicFixedDuration = aerobicFixedDuration,
                            dynamicWarmup = dynamicWarmup,
                        )
                    )
                    onBack()
                },
            )
        }
    }
}

@Composable
private fun AiSettingRow(
    title: String,
    sub: String,
    control: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontSize = 13.sp, color = Ink)
            Text(sub, fontSize = 12.sp, lineHeight = 17.sp, color = Ink2, modifier = Modifier.padding(top = 1.dp))
        }
        control()
    }
}

@Composable
private fun AiSettingStepper(
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepperButton("−", onClick = onMinus, size = 32.dp)
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Ink,
            modifier = Modifier.width(62.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1,
        )
        StepperButton("+", onClick = onPlus, size = 32.dp)
    }
}

@Composable
private fun AiSettingDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp)
            .height(1.dp)
            .background(Hairline),
    )
}
