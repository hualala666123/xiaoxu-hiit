package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.components.StepperButton
import dev.bri.polarbear.ui.components.ToggleSwitch
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.util.HrMath
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.workout.SmartSettings
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.effectiveThresholdBounds
import dev.bri.polarbear.workout.smartTargetSeconds

/**
 * Editable smart-mode parameters. One global set shared by all templates; saved to
 * UserSettings and picked up by the next workout.
 */
@Composable
fun SmartSettingsScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as PolarBearApp
    val settings = app.userSettings
    val zones by settings.zones.collectAsState()
    val saved by settings.smartSettings.collectAsState()
    val maxHr = settings.maxHr

    val safeZones = zones.ifEmpty { defaultZoneRanges() }
    val hardZone = safeZones.firstOrNull { it.slot == ZoneSlot.HARD }
        ?: defaultZoneRanges().first { it.slot == ZoneSlot.HARD }
    val recZone = safeZones.firstOrNull { it.slot == ZoneSlot.RECOVERY }
        ?: defaultZoneRanges().first { it.slot == ZoneSlot.RECOVERY }
    val thresholdBounds = effectiveThresholdBounds(safeZones)
    val thMin = thresholdBounds.first
    val thMax = thresholdBounds.last

    var threshold by rememberSaveable { mutableIntStateOf(saved.effectivePct(safeZones)) }
    var target by rememberSaveable { mutableIntStateOf(saved.targetPct) }
    var maxExtend by rememberSaveable { mutableIntStateOf(saved.maxExtendSeconds) }
    var earlyExit by rememberSaveable { mutableStateOf(saved.recoveryEarlyExitEnabled) }
    var minRecovery by rememberSaveable { mutableIntStateOf(saved.minRecoverySeconds) }
    var drop by rememberSaveable { mutableIntStateOf(saved.recoveryDropBpm) }
    var stable by rememberSaveable { mutableIntStateOf(saved.recoveryStableSeconds) }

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
                    text = Loc.tr("智能模式设置"),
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
                            settings.resetSmartSettings()
                            val d = SmartSettings.DEFAULT.normalized(safeZones)
                            threshold = d.thresholdPct
                            target = d.targetPct
                            maxExtend = d.maxExtendSeconds
                            earlyExit = d.recoveryEarlyExitEnabled
                            minRecovery = d.minRecoverySeconds
                            drop = d.recoveryDropBpm
                            stable = d.recoveryStableSeconds
                        }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                )
            }
            Text(
                text = Loc.tr("全局参数，所有模板共用；保存后下一场训练生效。"),
                fontSize = 12.sp,
                color = Ink2,
                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )

            // High-intensity accumulation
            AppCard(padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Loc.tr("高强度累计"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
                    Text(Loc.tr("按有效心率计"), fontSize = 12.sp, color = Ink2)
                }
                Spacer(Modifier.height(8.dp))
                SettingRow(
                    title = Loc.tr("有效心率下限"),
                    sub = Loc.tr("红区 {0}–{1}%", hardZone.lowPct, hardZone.highPct),
                ) {
                    SettingStepper(
                        value = "$threshold%",
                        onMinus = { threshold = (threshold - 1).coerceAtLeast(thMin) },
                        onPlus = { threshold = (threshold + 1).coerceAtMost(thMax) },
                    )
                }
                Text(
                    text = Loc.tr("{0} bpm（最大心率 {1}）；仅 ≥ 此值才累计", HrMath.bpm(maxHr, threshold), maxHr),
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 2.dp),
                )
                SettingDivider()
                SettingRow(
                    title = Loc.tr("达标线（模板时长）"),
                    sub = "1:00 → ${formatMinSec(smartTargetSeconds(60, target))}",
                ) {
                    SettingStepper(
                        value = "$target%",
                        onMinus = { target = (target - 5).coerceAtLeast(60) },
                        onPlus = { target = (target + 5).coerceAtMost(100) },
                    )
                }
                Text(
                    text = Loc.tr("100% 为满时长；文献 4×4 实际约 81% 在区"),
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 2.dp),
                )
                SettingDivider()
                SettingRow(
                    title = Loc.tr("单段最长"),
                    sub = Loc.tr("1:00 → 最长 {0}", formatMinSec(60 + maxExtend)),
                ) {
                    SettingStepper(
                        value = Loc.tr("+{0} 秒", maxExtend),
                        onMinus = { maxExtend = (maxExtend - 15).coerceAtLeast(0) },
                        onPlus = { maxExtend = (maxExtend + 15).coerceAtMost(120) },
                    )
                }
                Text(
                    text = Loc.tr("到上限仍未达标，按「未达标」结束"),
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            // Recovery early exit
            AppCard(padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(Loc.tr("恢复提前"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink)
                        Text(Loc.tr("回落够了就开下一轮"), fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(top = 1.dp))
                    }
                    ToggleSwitch(checked = earlyExit, onCheckedChange = { earlyExit = it })
                }
                SettingDivider()
                SettingRow(title = Loc.tr("最短恢复"), sub = Loc.tr("之后才允许提前")) {
                    SettingStepper(
                        value = Loc.tr("{0} 秒", minRecovery),
                        onMinus = { minRecovery = (minRecovery - 10).coerceAtLeast(0) },
                        onPlus = { minRecovery = (minRecovery + 10).coerceAtMost(60) },
                    )
                }
                SettingDivider()
                SettingRow(title = Loc.tr("回落阈值"), sub = Loc.tr("较本轮峰值")) {
                    SettingStepper(
                        value = "$drop bpm",
                        onMinus = { drop = (drop - 5).coerceAtLeast(15) },
                        onPlus = { drop = (drop + 5).coerceAtMost(40) },
                    )
                }
                SettingDivider()
                SettingRow(title = Loc.tr("连续稳定"), sub = Loc.tr("不是累计")) {
                    SettingStepper(
                        value = Loc.tr("{0} 秒", stable),
                        onMinus = { stable = (stable - 5).coerceAtLeast(5) },
                        onPlus = { stable = (stable + 5).coerceAtMost(30) },
                    )
                }
                Text(
                    text = if (earlyExit) {
                        Loc.tr("满足「回落 ≥{0} bpm 或 ≤{1} bpm（蓝区上限 {2}%）且连续 {3} 秒 → 提前；模板恢复时长仍是上限。", drop, HrMath.bpm(maxHr, recZone.highPct), recZone.highPct, stable)
                    } else {
                        Loc.tr("已关闭提前结束：恢复段跑满模板时长；模板恢复时长仍是上限。")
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
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = Ink, fontWeight = FontWeight.Medium)) {
                            append(Loc.tr("固定规则："))
                        }
                        append(Loc.tr("高于 {0}% 照常累计 + 偏高提醒；热身 / 冷身固定计时；未连接时高强度暂停累计。", hardZone.highPct))
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Ink2,
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            PrimaryButton(
                text = Loc.tr("保存设置"),
                onClick = {
                    settings.updateSmartSettings(
                        SmartSettings(
                            thresholdPct = threshold,
                            targetPct = target,
                            maxExtendSeconds = maxExtend,
                            recoveryEarlyExitEnabled = earlyExit,
                            minRecoverySeconds = minRecovery,
                            recoveryDropBpm = drop,
                            recoveryStableSeconds = stable,
                        )
                    )
                    onBack()
                },
            )
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    sub: String,
    control: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = Ink)
            Text(sub, fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(top = 1.dp))
        }
        control()
    }
}

@Composable
private fun SettingStepper(
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepperButton("−", onClick = onMinus, size = 30.dp)
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Ink,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.width(64.dp),
        )
        StepperButton("+", onClick = onPlus, size = 30.dp)
    }
}

@Composable
private fun SettingDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .height(1.dp)
            .background(Hairline),
    )
}
