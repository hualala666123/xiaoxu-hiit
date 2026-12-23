package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.GhostButton
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.components.StepperButton
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.CardBg
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.HairlineStrong
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.viewmodel.PhaseTarget
import dev.bri.polarbear.viewmodel.TemplateEditorViewModel
import dev.bri.polarbear.workout.TEMPLATE_PHASE_DURATION_RANGE
import dev.bri.polarbear.workout.TemplateItem
import dev.bri.polarbear.workout.TemplatePhase
import dev.bri.polarbear.workout.ZoneRange
import dev.bri.polarbear.workout.ZoneSlot
import dev.bri.polarbear.workout.adjustZoneRange
import dev.bri.polarbear.workout.defaultZoneRanges
import dev.bri.polarbear.workout.normalizeZones
import dev.bri.polarbear.workout.resetZoneRange
import dev.bri.polarbear.workout.templateSummaryLine

@Composable
fun TemplateEditorScreen(
    viewModel: TemplateEditorViewModel,
    templateId: Long,
    onBack: () -> Unit,
    onSaved: (isNew: Boolean) -> Unit,
    onDeleted: () -> Unit,
) {
    LaunchedEffect(templateId) { viewModel.load(templateId) }

    val app = LocalContext.current.applicationContext as PolarBearApp
    val name by viewModel.name.collectAsState()
    val items by viewModel.items.collectAsState()
    val zones by app.userSettings.zones.collectAsState()
    val maxHr = app.userSettings.maxHr

    var editingTarget by remember { mutableStateOf<PhaseTarget?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var starterChosen by rememberSaveable(templateId) { mutableStateOf(templateId > 0L) }
    var showBlockMenu by remember { mutableStateOf(false) }
    val requestBack: () -> Unit = {
        if (viewModel.dirty) showDiscardDialog = true else onBack()
    }
    BackHandler(onBack = requestBack)

    val target = editingTarget
    if (target != null) {
        val existing = viewModel.phaseFor(target)
        val isAdd = existing == null
        PhaseEditScreen(
            title = if (isAdd) Loc.tr("添加阶段") else Loc.tr("编辑阶段"),
            isNew = isAdd,
            initial = existing ?: TemplatePhase("新阶段", 60, ZoneSlot.EASY),
            zones = zones,
            maxHr = maxHr,
            onCancel = { editingTarget = null },
            onDone = { phase, updatedZones ->
                if (updatedZones != app.userSettings.zones.value) {
                    app.userSettings.updateZones(updatedZones)
                }
                viewModel.commitPhase(target, phase)
                editingTarget = null
            },
            onDelete = if (existing != null) {
                {
                    viewModel.deletePhase(target)
                    editingTarget = null
                }
            } else null,
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = Loc.tr("‹ 取消"),
                fontSize = 14.sp,
                color = Ink2,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = requestBack)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
            Text(
                text = if (viewModel.isNew) Loc.tr("新建模板") else Loc.tr("编辑模板"),
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )

            // Template name
            Text(Loc.tr("模板名称"), fontSize = 12.sp, color = Ink2)
            Spacer(Modifier.height(4.dp))
            AppTextField(
                value = name,
                onChange = { viewModel.onNameChange(it) },
                placeholder = Loc.tr("我的模板"),
            )
            Text(
                text = templateSummaryLine(items),
                fontSize = 12.sp,
                color = Ink2,
                modifier = Modifier.padding(start = 2.dp, top = 6.dp, bottom = 8.dp),
            )

            // Items
            items.forEachIndexed { index, item ->
                when (item) {
                    is TemplateItem.PhaseItem -> PhaseCardRow(
                        phase = item.phase,
                        zones = zones,
                        maxHr = maxHr,
                        onClick = { editingTarget = PhaseTarget.EditTopLevel(index) },
                    )
                    is TemplateItem.BlockItem -> BlockCard(
                        block = item,
                        zones = zones,
                        maxHr = maxHr,
                        onChangeRepeat = { delta -> viewModel.changeRepeat(index, delta) },
                        onRemoveBlock = { viewModel.removeBlock(index) },
                        onEditPhase = { phaseIndex ->
                            editingTarget = PhaseTarget.EditInBlock(index, phaseIndex)
                        },
                        onAddPhase = { editingTarget = PhaseTarget.AddInBlock(index) },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    GhostButton(Loc.tr("＋ 添加阶段"), onClick = { editingTarget = PhaseTarget.AddTopLevel })
                }
                Box(Modifier.weight(1f)) {
                    GhostButton(Loc.tr("＋ 添加重复块"), onClick = {
                        error = null
                        showBlockMenu = true
                    })
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            val err = error
            if (err != null) {
                Text(
                    text = err,
                    fontSize = 12.sp,
                    color = ZoneRedDark,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                )
            }
            PrimaryButton(
                text = Loc.tr("保存模板"),
                onClick = {
                    val wasNew = viewModel.isNew
                    if (viewModel.save()) {
                        error = null
                        onSaved(wasNew)
                    } else {
                        error = viewModel.lastError ?: Loc.tr("至少保留一个阶段")
                    }
                },
            )
            if (viewModel.canDeleteTemplate) {
                Text(
                    text = Loc.tr("删除模板"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = ZoneRedDark,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showDeleteDialog = true }
                        .padding(vertical = 10.dp),
                )
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            containerColor = Paper,
            title = { Text(Loc.tr("放弃未保存的修改？"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = { Text(Loc.tr("当前模板有尚未保存的修改，返回后会丢失。"), fontSize = 14.sp, color = Ink2) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onBack()
                }) { Text(Loc.tr("放弃并返回"), color = ZoneRedDark, fontWeight = FontWeight.Medium) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text(Loc.tr("继续编辑"), color = Ink2) }
            },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = Paper,
            title = { Text(Loc.tr("删除这个模板？"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = { Text(Loc.tr("删除后无法恢复。"), fontSize = 14.sp, color = Ink2) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    if (viewModel.delete()) onDeleted()
                }) { Text(Loc.tr("删除"), color = ZoneRedDark, fontWeight = FontWeight.Medium) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(Loc.tr("取消"), color = Ink2) }
            },
        )
    }

    if (viewModel.isNew && !starterChosen) {
        AlertDialog(
            onDismissRequest = { starterChosen = true },
            containerColor = Paper,
            title = { Text(Loc.tr("从哪种模板开始？"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Column {
                    StarterOption(Loc.tr("HIIT 间歇"), Loc.tr("默认 8×1：8 轮 高强度 1:00 + 恢复 2:00")) {
                        viewModel.applyStarter("hiit"); starterChosen = true
                    }
                    Spacer(Modifier.height(6.dp))
                    StarterOption(Loc.tr("稳态有氧"), Loc.tr("热身 5:00 → 有氧 30:00（60–75%）→ 冷身 5:00")) {
                        viewModel.applyStarter("aerobic"); starterChosen = true
                    }
                    Spacer(Modifier.height(6.dp))
                    StarterOption(Loc.tr("空白"), Loc.tr("只放一个热身阶段，自己往里加")) {
                        viewModel.applyStarter("blank"); starterChosen = true
                    }
                }
            },
            confirmButton = {},
        )
    }

    if (showBlockMenu) {
        AlertDialog(
            onDismissRequest = { showBlockMenu = false },
            containerColor = Paper,
            title = { Text(Loc.tr("添加哪种重复块？"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Column {
                    StarterOption(Loc.tr("HIIT 块"), Loc.tr("高强度 1:00 + 恢复 2:00，默认 4 轮")) {
                        viewModel.addBlock(); showBlockMenu = false
                    }
                    Spacer(Modifier.height(6.dp))
                    StarterOption(Loc.tr("有氧块"), Loc.tr("有氧 5:00 + 恢复 2:00，默认 4 轮（有氧间歇）")) {
                        viewModel.addAerobicBlock(); showBlockMenu = false
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showBlockMenu = false }) { Text(Loc.tr("取消"), color = Ink2) }
            },
        )
    }
}

@Composable
private fun StarterOption(title: String, sub: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, HairlineStrong, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
        Text(sub, fontSize = 11.5.sp, lineHeight = 16.sp, color = Ink2, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun PhaseCardRow(
    phase: TemplatePhase,
    zones: List<ZoneRange>,
    maxHr: Int,
    onClick: () -> Unit,
) {
    val safeZones = zones.ifEmpty { defaultZoneRanges() }
    val zr = safeZones.firstOrNull { it.slot == phase.zone }
        ?: defaultZoneRanges().first { it.slot == phase.zone }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardBg)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(phase.zone.bandColor),
        )
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
        Text("›", fontSize = 18.sp, color = Ink3, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

@Composable
private fun BlockCard(
    block: TemplateItem.BlockItem,
    zones: List<ZoneRange>,
    maxHr: Int,
    onChangeRepeat: (Int) -> Unit,
    onRemoveBlock: () -> Unit,
    onEditPhase: (Int) -> Unit,
    onAddPhase: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, HairlineStrong, RoundedCornerShape(12.dp))
            .padding(9.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(Loc.tr("重复循环"), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepperButton("−", onClick = { onChangeRepeat(-1) }, size = 24.dp)
                Text(
                    text = Loc.tr("{0} 轮", block.repeatCount),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                StepperButton("＋", onClick = { onChangeRepeat(1) }, size = 24.dp)
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(CardBg2)
                        .clickable(onClick = onRemoveBlock),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✕", fontSize = 12.sp, color = Ink2)
                }
            }
        }
        block.phases.forEachIndexed { phaseIndex, phase ->
            Spacer(Modifier.height(7.dp))
            PhaseCardRow(
                phase = phase,
                zones = zones,
                maxHr = maxHr,
                onClick = { onEditPhase(phaseIndex) },
            )
        }
        Text(
            text = Loc.tr("＋ 添加块内阶段"),
            fontSize = 12.sp,
            color = Ink2,
            modifier = Modifier
                .padding(top = 4.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onAddPhase)
                .padding(horizontal = 4.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun AppTextField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
) {
    val focusManager = LocalFocusManager.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(fontSize = 15.sp, color = Ink, fontWeight = FontWeight.Normal),
        cursorBrush = SolidColor(BtnDark),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Paper)
                    .border(1.dp, HairlineStrong, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
            ) {
                if (value.isEmpty()) {
                    Text(placeholder, fontSize = 15.sp, color = Ink3)
                }
                inner()
            }
        },
    )
}

@Composable
private fun SelectChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) Paper else Ink,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) BtnDark else CardBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
    )
}

/**
 * Phase edit screen (name, duration, target zone + global zone percentage steppers).
 * Zone percentage edits are kept local until "完成" is pressed; back discards them.
 */
@Composable
private fun PhaseEditScreen(
    title: String,
    isNew: Boolean,
    initial: TemplatePhase,
    zones: List<ZoneRange>,
    maxHr: Int,
    onCancel: () -> Unit,
    onDone: (TemplatePhase, List<ZoneRange>) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var name by remember { mutableStateOf(initial.name) }
    var total by remember { mutableIntStateOf(initial.durationSeconds.coerceIn(TEMPLATE_PHASE_DURATION_RANGE)) }
    var selectedZone by remember { mutableStateOf(initial.zone) }
    var localZones by remember { mutableStateOf(normalizeZones(zones)) }
    val focusManager = LocalFocusManager.current

    BackHandler(onBack = onCancel)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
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
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
            Text(
                text = title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )

            // Name
            Text(Loc.tr("名称"), fontSize = 12.sp, color = Ink2)
            Spacer(Modifier.height(4.dp))
            AppTextField(value = name, onChange = { name = it }, placeholder = Loc.tr("阶段名称"))
            Row(
                modifier = Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("热身", "有氧", "慢跑", "快走", "恢复", "冷身", "高强度").forEach { preset ->
                    SelectChip(text = Loc.tr(preset), selected = name == preset, onClick = { name = preset })
                }
            }

            // Duration
            Text(Loc.tr("时长"), fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            AppCard(padding = 10.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(Loc.tr("分"), fontSize = 12.sp, color = Ink2)
                        Spacer(Modifier.weight(1f))
                        StepperButton("−", onClick = { total = (total - 60).coerceIn(TEMPLATE_PHASE_DURATION_RANGE) }, size = 26.dp)
                        Text(
                            text = (total / 60).toString(),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = Ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(28.dp),
                        )
                        StepperButton("＋", onClick = { total = (total + 60).coerceIn(TEMPLATE_PHASE_DURATION_RANGE) }, size = 26.dp)
                    }
                    Box(Modifier.width(1.dp).height(22.dp).background(Hairline))
                    Row(
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(Loc.tr("秒"), fontSize = 12.sp, color = Ink2)
                        Spacer(Modifier.weight(1f))
                        StepperButton("−", onClick = { total = (total - 5).coerceIn(TEMPLATE_PHASE_DURATION_RANGE) }, size = 26.dp)
                        Text(
                            text = "%02d".format(total % 60),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = Ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(28.dp),
                        )
                        StepperButton("＋", onClick = { total = (total + 5).coerceIn(TEMPLATE_PHASE_DURATION_RANGE) }, size = 26.dp)
                    }
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(30, 60, 120, 300, 480).forEach { sec ->
                    SelectChip(
                        text = formatMinSec(sec),
                        selected = total == sec,
                        onClick = { total = sec },
                    )
                }
            }

            // Target HR zone
            Text(Loc.tr("目标心率区间"), fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            ZoneSlot.entries.forEach { slot ->
                val zr = localZones.first { it.slot == slot }
                val selected = slot == selectedZone
                val shape = RoundedCornerShape(12.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(shape)
                        .background(if (selected) slot.lightBg else CardBg)
                        .then(if (selected) Modifier.border(1.dp, slot.bandColor, shape) else Modifier)
                        .clickable { selectedZone = slot }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(slot.bandColor))
                    Column(Modifier.weight(1f).padding(start = 9.dp, end = 6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = zr.pctHrmax(),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (selected) slot.mainText else Ink,
                                maxLines = 1,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${zr.bpmRange(maxHr)} bpm",
                                fontSize = 12.sp,
                                color = if (selected) slot.labelText else Ink2,
                                maxLines = 1,
                            )
                        }
                        Text(
                            text = slot.hint,
                            fontSize = 12.sp,
                            color = if (selected) slot.labelText else Ink2,
                            modifier = Modifier.padding(top = 1.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, if (selected) slot.bandColor else Ink3, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Box(Modifier.size(9.dp).clip(CircleShape).background(slot.bandColor))
                        }
                    }
                }
            }

            // Zone percentage editor (applies to the selected zone, globally)
            val zr = localZones.first { it.slot == selectedZone }
            AppCard(padding = 10.dp, modifier = Modifier.padding(top = 2.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = Loc.tr("调整这个区间的百分比"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = Loc.tr("恢复预设"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = ZoneBlueDark,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { localZones = resetZoneRange(localZones, selectedZone) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PercentStepper(
                        label = Loc.tr("下限"),
                        value = zr.lowPct,
                        modifier = Modifier.weight(1f),
                        onMinus = {
                            localZones = adjustZoneRange(localZones, selectedZone, zr.lowPct - 1, zr.highPct)
                        },
                        onPlus = {
                            localZones = adjustZoneRange(localZones, selectedZone, zr.lowPct + 1, zr.highPct)
                        },
                    )
                    Box(
                        Modifier
                            .padding(horizontal = 8.dp)
                            .width(1.dp)
                            .height(24.dp)
                            .background(Hairline),
                    )
                    PercentStepper(
                        label = Loc.tr("上限"),
                        value = zr.highPct,
                        modifier = Modifier.weight(1f),
                        onMinus = {
                            localZones = adjustZoneRange(localZones, selectedZone, zr.lowPct, zr.highPct - 1)
                        },
                        onPlus = {
                            localZones = adjustZoneRange(localZones, selectedZone, zr.lowPct, zr.highPct + 1)
                        },
                    )
                }
                Row(
                    modifier = Modifier.padding(top = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Loc.tr("按最大心率 {0} bpm 换算：", maxHr), fontSize = 12.sp, color = Ink2)
                    Text(
                        text = "${zr.bpmRange(maxHr)} bpm",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = selectedZone.labelText,
                    )
                }
            }
            Text(
                text = Loc.tr("改动同步到所有用这个区间的阶段、主页模板和训练表盘；三个区间按绿→蓝→红排列，不能交叉。"),
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = Ink3,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp),
            )
            Spacer(Modifier.height(12.dp))
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            PrimaryButton(
                text = Loc.tr("完成"),
                onClick = {
                    focusManager.clearFocus()
                    val finalName = name.trim().ifBlank { Loc.tr("阶段") }
                    onDone(
                        TemplatePhase(
                            name = finalName,
                            durationSeconds = total.coerceIn(TEMPLATE_PHASE_DURATION_RANGE),
                            zone = selectedZone,
                        ),
                        localZones,
                    )
                },
            )
            if (onDelete != null) {
                Text(
                    text = Loc.tr("删除这个阶段"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = ZoneRedDark,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDelete)
                        .padding(vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun PercentStepper(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Column(modifier = modifier) {
        Text(label, fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(bottom = 4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StepperButton("−", onClick = onMinus, size = 26.dp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value.toString(), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink)
                Text(" %", fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(bottom = 2.dp))
            }
            StepperButton("＋", onClick = onPlus, size = 26.dp)
        }
    }
}
