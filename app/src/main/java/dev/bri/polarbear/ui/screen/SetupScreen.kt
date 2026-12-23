package dev.bri.polarbear.ui.screen

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.components.StepperButton
import dev.bri.polarbear.ui.components.ToggleSwitch
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.HairlineStrong
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.util.AppLanguage
import dev.bri.polarbear.util.HrMath
import dev.bri.polarbear.util.Loc
import dev.bri.polarbear.workout.AEROBIC_ZONE_MAX_PCT
import dev.bri.polarbear.workout.AEROBIC_ZONE_MIN_PCT
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.adjustZoneRange
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.resetZoneRange
import dev.bri.polarbear.workout.zoneRangeOf

/**
 * First-run onboarding (asks age -> Tanaka max HR -> shows the three training zones)
 * and the same form reused as the settings page.
 */
@Composable
fun SetupScreen(
    isFirstRun: Boolean,
    initialAge: Int,
    initialMaxHr: Int,
    onSave: (age: Int, maxHr: Int) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    var age by rememberSaveable { mutableIntStateOf(initialAge) }
    var maxHr by rememberSaveable { mutableIntStateOf(initialMaxHr) }
    var manual by rememberSaveable { mutableStateOf(initialMaxHr != HrMath.tanaka(initialAge)) }
    var showLanguage by rememberSaveable { mutableStateOf(false) }
    var expandedZone by rememberSaveable { mutableStateOf(-1) }
    val app = LocalContext.current.applicationContext as PolarBearApp
    val savedZones by app.userSettings.zones.collectAsState()
    val zones = savedZones.ifEmpty { defaultZoneRanges() }
    fun zoneOf(slot: ZoneSlot): ZoneRange =
        zones.firstOrNull { it.slot == slot } ?: defaultZoneRanges().first { it.slot == slot }

    fun changeAge(delta: Int) {
        val next = (age + delta).coerceIn(14, 80)
        if (next == age) return
        age = next
        maxHr = HrMath.tanaka(next)
        manual = false
    }

    fun changeMaxHr(delta: Int) {
        maxHr = (maxHr + delta).coerceIn(120, 230)
        manual = maxHr != HrMath.tanaka(age)
    }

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
            if (!isFirstRun && onBack != null) {
                Text(
                    text = Loc.tr("‹ 返回"),
                    fontSize = 14.sp,
                    color = Ink2,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onBack)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                )
            } else {
                Spacer(Modifier.height(10.dp))
            }

            Text(Loc.tr("设置最大心率"), fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text(
                text = Loc.tr("你今年多少岁？输入后自动估算最大心率，再按百分比切分训练区间。"),
                fontSize = 13.sp,
                lineHeight = 21.sp,
                color = Ink2,
            )
            Spacer(Modifier.height(14.dp))

            // Age
            AppCard {
                Text(Loc.tr("年龄"), fontSize = 12.sp, color = Ink2)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StepperButton("−", onClick = { changeAge(-1) })
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(age.toString(), fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium, color = Ink)
                        Text(Loc.tr("岁"), fontSize = 13.sp, color = Ink2, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
                    }
                    StepperButton("+", onClick = { changeAge(1) })
                }
            }
            Spacer(Modifier.height(10.dp))

            // Estimated max HR
            AppCard(background = CardBg2) {
                Text(Loc.tr("估算最大心率 · Tanaka 公式"), fontSize = 12.sp, color = Ink2)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StepperButton("−", onClick = { changeMaxHr(-1) }, size = 30.dp)
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(maxHr.toString(), fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium, color = Ink)
                        Text(" bpm", fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(bottom = 3.dp))
                    }
                    StepperButton("+", onClick = { changeMaxHr(1) }, size = 30.dp)
                }
                Text(
                    text = "208 − 0.7 × $age = ${HrMath.tanaka(age)}",
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = if (manual) Loc.tr("已手动修正 · 点此恢复估算") else Loc.tr("数值可手动修正"),
                    fontSize = 12.sp,
                    color = ZoneBlueDark,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = manual) {
                            maxHr = HrMath.tanaka(age)
                            manual = false
                        },
                )
            }
            Spacer(Modifier.height(10.dp))

            // Three training zones
            AppCard(padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Loc.tr("你的训练区间（bpm）"), fontSize = 12.sp, color = Ink2, modifier = Modifier.weight(1f))
                    Text(Loc.tr("点任意一行展开调整"), fontSize = 10.sp, color = Ink3, maxLines = 1)
                }
                ZoneSlot.entries.forEach { slot ->
                    val zr = zoneRangeOf(zones, slot)
                    val expanded = expandedZone == slot.ordinal
                    ZoneEditRow(
                        slot = slot,
                        zone = zr,
                        maxHr = maxHr,
                        expanded = expanded,
                        onToggle = { expandedZone = if (expanded) -1 else slot.ordinal },
                        onAdjust = { low, high ->
                            app.userSettings.updateZones(adjustZoneRange(zones, slot, low, high))
                        },
                        onReset = { app.userSettings.updateZones(resetZoneRange(zones, slot)) },
                    )
                }
                Text(
                    text = Loc.tr("有氧区间独立（40–90%），允许和「恢复」重叠，不影响 HIIT 三区间规则。"),
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = Ink3,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }

            if (!isFirstRun) {
                Spacer(Modifier.height(10.dp))
                val voiceEnabled by app.userSettings.voiceEnabled.collectAsState()
                AppCard(padding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(Loc.tr("语音提示"), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
                            Text(
                                text = Loc.tr("切换阶段时播报：开始热身、进入高强度、进入恢复、开始冷身、训练完成；心率偏低或偏高时也会提醒；暂停和继续会说一句。"),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = Ink2,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        if (voiceEnabled) {
                            Text(
                                text = Loc.tr("试听"),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = ZoneBlueDark,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { app.voiceCoach.announce(Loc.tr("第 3 轮，进入高强度，1 分钟")) }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        ToggleSwitch(
                            checked = voiceEnabled,
                            onCheckedChange = { enabled ->
                                app.userSettings.setVoiceEnabled(enabled)
                                if (!enabled) app.voiceCoach.stop()
                            },
                        )
                    }
                    Text(
                        text = Loc.tr("用系统语音引擎播报，离线可用；播报时自动压低正在播放的音乐。手机没有对应语言的语音引擎时会安静跳过。"),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = Ink3,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                // Language: follows the system by default; 7 languages can be picked explicitly.
                Spacer(Modifier.height(10.dp))
                val currentLabel = Loc.current.nativeName
                AppCard(padding = 0.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showLanguage = true }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(CardBg2),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("🌐", fontSize = 18.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(Loc.tr("语言"), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
                            Text(
                                text = Loc.tr("界面语言 · 当前：{0}", currentLabel),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = Ink2,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("›", fontSize = 18.sp, color = Ink3)
                    }
                }
            }
        }

        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            PrimaryButton(
                text = if (isFirstRun) Loc.tr("用入门模板开始") else Loc.tr("保存"),
                onClick = { onSave(age, maxHr) },
            )
        }
    }

    if (showLanguage) {
        val context = LocalContext.current
        LanguageDialog(
            selected = Loc.current,
            onDismiss = { showLanguage = false },
            onPick = { lang ->
                showLanguage = false
                if (lang != Loc.current) {
                    Loc.setLanguage(lang)
                    (context as? Activity)?.recreate()
                }
            },
        )
    }
}

/** Language picker: follow-system plus English, German, French, Simplified/Traditional Chinese, Japanese, Korean. */
@Composable
private fun LanguageDialog(
    selected: AppLanguage,
    onDismiss: () -> Unit,
    onPick: (AppLanguage) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Paper)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = Loc.tr("语言"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = Loc.tr("关闭"),
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            Text(
                text = Loc.tr("选择界面显示语言（默认简体中文）。"),
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = Ink2,
                modifier = Modifier.padding(top = 3.dp, bottom = 6.dp),
            )
            AppLanguage.OPTIONS.forEach { lang ->
                val isSelected = lang == selected
                val label = lang.nativeName
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (isSelected) CardBg2 else Color.Transparent)
                        .border(1.dp, if (isSelected) BtnDark else HairlineStrong, RoundedCornerShape(11.dp))
                        .clickable { onPick(lang) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = Ink,
                        modifier = Modifier.weight(1f),
                    )
                    if (isSelected) {
                        Text("✓", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = BtnDark)
                    }
                }
            }
        }
    }
}

/** One editable zone row: tap to expand low/high steppers (applies immediately to settings). */
@Composable
private fun ZoneEditRow(
    slot: ZoneSlot,
    zone: ZoneRange,
    maxHr: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onAdjust: (low: Int, high: Int) -> Unit,
    onReset: () -> Unit,
) {
    val name = Loc.tr(slot.hint)
    val shape = RoundedCornerShape(11.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(shape)
            .background(if (expanded) slot.lightBg.copy(alpha = 0.55f) else androidx.compose.ui.graphics.Color.Transparent)
            .border(1.dp, if (expanded) slot.bandColor.copy(alpha = 0.45f) else androidx.compose.ui.graphics.Color.Transparent, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(slot.bandColor))
            Text(
                text = name,
                fontSize = 13.sp,
                fontWeight = if (expanded) FontWeight.SemiBold else FontWeight.Medium,
                color = if (expanded) slot.mainText else Ink,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp).weight(1f),
            )
            Text(
                text = zone.pctLabel(),
                fontSize = 12.5.sp,
                color = if (expanded) slot.labelText else Ink2,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.width(58.dp),
            )
            Text(
                text = zone.bpmRange(maxHr),
                fontSize = 12.5.sp,
                color = Ink2,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.width(64.dp),
            )
            Text(
                text = if (expanded) "⌄" else "›",
                fontSize = 14.sp,
                color = Ink3,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .border(1.dp, HairlineStrong, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                val isAero = slot == ZoneSlot.AEROBIC
                val minPct = if (isAero) AEROBIC_ZONE_MIN_PCT else 30
                val maxPct = if (isAero) AEROBIC_ZONE_MAX_PCT else 100
                ZonePctStepper(
                    label = Loc.tr("下限"),
                    value = zone.lowPct,
                    onChange = { onAdjust(it, zone.highPct) },
                )
                Spacer(Modifier.height(6.dp))
                ZonePctStepper(
                    label = Loc.tr("上限"),
                    value = zone.highPct,
                    onChange = { onAdjust(zone.lowPct, it) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = Loc.tr("{0} bpm · 允许 {1}–{2}%", zone.bpmRange(maxHr), minPct, maxPct),
                        fontSize = 10.5.sp,
                        color = Ink3,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = Loc.tr("恢复默认"),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = ZoneBlueDark,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onReset)
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ZonePctStepper(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$label $value%", fontSize = 12.sp, color = Ink, modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Paper)
                .border(1.dp, HairlineStrong, RoundedCornerShape(8.dp))
                .clickable { onChange(value - 1) },
            contentAlignment = Alignment.Center,
        ) { Text("−", fontSize = 14.sp, color = Ink) }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Paper)
                .border(1.dp, HairlineStrong, RoundedCornerShape(8.dp))
                .clickable { onChange(value + 1) },
            contentAlignment = Alignment.Center,
        ) { Text("+", fontSize = 14.sp, color = Ink) }
    }
}

@Composable
private fun ZoneRow(label: String, zone: ZoneRange, maxHr: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(zone.slot.bandColor))
        Text(
            text = label,
            fontSize = 13.sp,
            color = Ink,
            maxLines = 1,
            modifier = Modifier.padding(start = 8.dp).weight(1f),
        )
        Text(
            text = zone.pctLabel(),
            fontSize = 12.sp,
            color = Ink2,
            textAlign = TextAlign.End,
            modifier = Modifier.width(64.dp),
        )
        Text(
            text = zone.bpmRange(maxHr),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Ink,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(76.dp),
        )
    }
}
