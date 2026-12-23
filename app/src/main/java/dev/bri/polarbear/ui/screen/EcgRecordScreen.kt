package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.ble.BleUiState
import dev.bri.polarbear.ecg.EcgAnalysis
import dev.bri.polarbear.ecg.EcgPhase
import dev.bri.polarbear.ecg.EcgUiState
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.EcgWaveform
import dev.bri.polarbear.ui.components.GhostButton
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.theme.CardBg
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneAmberBg
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneGreen
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.ui.theme.ZoneTeal
import dev.bri.polarbear.ui.theme.ZoneTealBg
import dev.bri.polarbear.ui.theme.ZoneTealDark
import dev.bri.polarbear.viewmodel.EcgRecordViewModel

@Composable
fun EcgRecordScreen(
    viewModel: EcgRecordViewModel,
    onBack: () -> Unit,
    onOpenList: () -> Unit,
    onOpenScan: () -> Unit,
    onSaved: (Long) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val bleState by viewModel.bleState.collectAsState()
    val connected = bleState as? BleUiState.Connected
    var showSaveConfirm by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        viewModel.onEnter()
        onDispose { viewModel.onLeave() }
    }

    LaunchedEffect(state.savedRecordId) {
        val id = state.savedRecordId
        if (id != null) {
            viewModel.clearSaved()
            onSaved(id)
        }
    }

    // If the screen was opened while the strap was still connecting, start the stream as soon
    // as the PMD service is ready instead of asking the user to retry manually.
    LaunchedEffect(connected != null, connected?.pmdReady) {
        if (connected?.pmdReady == true && state.phase == EcgPhase.PREVIEW && state.streamError != null) {
            viewModel.retry()
        }
    }

    val recording = state.phase == EcgPhase.RECORDING || state.phase == EcgPhase.PAUSED
    BackHandler(enabled = recording || state.phase == EcgPhase.SAVING) {
        if (state.phase == EcgPhase.SAVING) return@BackHandler
        showLeaveConfirm = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        EcgTopBar(
            backLabel = Loc.tr("‹ 更多功能"),
            title = Loc.tr("心电图"),
            onBack = { if (recording) showLeaveConfirm = true else onBack() },
            trailing = {
                EcgPillButton(Loc.tr("记录"), onClick = {
                    if (recording) showLeaveConfirm = true else onOpenList()
                })
            },
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ConnectionCard(
                connected = connected,
                state = state,
                onOpenScan = onOpenScan,
            )

            when (state.phase) {
                EcgPhase.PREVIEW -> PreviewContent(state, connected, viewModel, onOpenScan)
                EcgPhase.RECORDING, EcgPhase.PAUSED -> RecordingContent(state)
                EcgPhase.SAVING -> Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 80.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = ZoneTeal, strokeWidth = 3.dp)
                        Spacer(Modifier.height(12.dp))
                        Text(Loc.tr("正在保存并分析波形…"), fontSize = 13.sp, color = Ink2)
                    }
                }
                EcgPhase.IDLE -> Unit
            }
            Spacer(Modifier.height(8.dp))
        }

        // Bottom action bar
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            when (state.phase) {
                EcgPhase.PREVIEW -> {
                    if (state.streamReady) {
                        PrimaryButton(text = Loc.tr("● 开始记录"), onClick = { viewModel.startRecording() })
                    } else {
                        DisabledMainButton(Loc.tr("● 开始记录 · 等待心电数据流"))
                    }
                }
                EcgPhase.RECORDING -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EcgOutlineButton(Loc.tr("‖ 暂停"), onClick = { viewModel.pause() }, modifier = Modifier.weight(1f))
                        EcgRedButton(Loc.tr("■ 结束并保存"), onClick = { showSaveConfirm = true }, modifier = Modifier.weight(1.4f))
                    }
                }
                EcgPhase.PAUSED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EcgOutlineButton(Loc.tr("▶ 继续"), onClick = { viewModel.resume() }, modifier = Modifier.weight(1f))
                        EcgRedButton(Loc.tr("■ 结束并保存"), onClick = { showSaveConfirm = true }, modifier = Modifier.weight(1.4f))
                    }
                }
                else -> Unit
            }
        }
    }

    if (showSaveConfirm) {
        AlertDialog(
            onDismissRequest = { showSaveConfirm = false },
            containerColor = Paper,
            title = { Text(Loc.tr("结束并保存这次心电图记录？"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Text(
                    Loc.tr("已记录 {0} · 约 {1} 个采样点。保存后可查看波形并请 AI 解读。", formatEcgClock(state.elapsedMs), state.sampleCount),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Ink2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSaveConfirm = false
                    viewModel.stopAndSave()
                }) {
                    Text(Loc.tr("结束并保存"), color = Ink, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveConfirm = false }) {
                    Text(Loc.tr("继续记录"), color = Ink2)
                }
            },
        )
    }

    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            containerColor = Paper,
            title = { Text(Loc.tr("正在记录心电图"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink) },
            text = {
                Text(
                    Loc.tr("离开前要结束并保存这次记录吗？已记录 {0}。", formatEcgClock(state.elapsedMs)),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Ink2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showLeaveConfirm = false
                    viewModel.stopAndSave()
                }) {
                    Text(Loc.tr("结束并保存"), color = Ink, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showLeaveConfirm = false
                        viewModel.discard()
                        onBack()
                    }) {
                        Text(Loc.tr("放弃记录"), color = ZoneRedDark)
                    }
                    TextButton(onClick = { showLeaveConfirm = false }) {
                        Text(Loc.tr("继续记录"), color = Ink2)
                    }
                }
            },
        )
    }
}

@Composable
private fun ConnectionCard(
    connected: BleUiState.Connected?,
    state: EcgUiState,
    onOpenScan: () -> Unit,
) {
    AppCard(background = CardBg, padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (connected != null) ZoneGreen else Ink3),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                connected?.deviceName ?: Loc.tr("未连接心率带"),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            if (connected == null) {
                Text(
                    Loc.tr("去连接 ›"),
                    fontSize = 12.sp,
                    color = ZoneTealDark,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenScan)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
            } else {
                val battery = connected.batteryLevel?.let { Loc.tr(" · 电量 {0}%", it) }.orEmpty()
                Text(Loc.tr("已连接{0}", battery), fontSize = 11.sp, color = Ink2)
            }
        }
        if (connected != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!connected.pmdReady) {
                    EcgTag(Loc.tr("不支持 ECG"), ZoneAmberText, ZoneAmberBg)
                    Spacer(Modifier.width(6.dp))
                    Text(Loc.tr("当前心率带不支持心电数据流（仅支持 博能 Polar H10）"), fontSize = 11.sp, color = Ink2)
                } else {
                    QualityPill(state.signalQuality)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when (state.signalQuality) {
                            EcgAnalysis.QUALITY_GOOD -> Loc.tr("电极接触良好")
                            EcgAnalysis.QUALITY_FAIR, EcgAnalysis.QUALITY_POOR -> Loc.tr("保持静止、调整胸带位置")
                            else -> Loc.tr("等待心电信号")
                        },
                        fontSize = 11.sp,
                        color = Ink2,
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewContent(
    state: EcgUiState,
    connected: BleUiState.Connected?,
    viewModel: EcgRecordViewModel,
    onOpenScan: () -> Unit,
) {
    AppCard(background = CardBg, padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Loc.tr("实时波形"), fontSize = 11.5.sp, color = Ink2, modifier = Modifier.weight(1f))
            val starting = connected?.pmdReady == true && !state.streamReady && state.streamError == null
            Text(
                if (starting) Loc.tr("正在启动心电数据流…") else Loc.tr("130 Hz · 未开始记录"),
                fontSize = 10.5.sp,
                color = if (starting) ZoneAmberText else Ink3,
            )
        }
        Spacer(Modifier.height(6.dp))
        EcgWaveform(
            samples = state.liveSamples,
            height = 140.dp,
            scaleMaxAbs = state.liveScaleMicrovolts,
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                state.currentBpm?.toString() ?: "--",
                fontSize = 30.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
            )
            Text(" bpm", fontSize = 11.sp, color = Ink2, modifier = Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(Loc.tr("时长"), fontSize = 10.sp, color = Ink2)
                Text("00:00", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Ink)
            }
            Spacer(Modifier.width(14.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(Loc.tr("采样"), fontSize = 10.sp, color = Ink2)
                Text("130 Hz", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Ink)
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatBox(Loc.tr("当前心率"), state.currentBpm?.toString() ?: "—", "bpm", Modifier.weight(1f))
        StatBox(Loc.tr("RR 间期（开始后显示）"), state.lastRrMs?.toString() ?: "—", "ms", Modifier.weight(1f))
    }

    val err = state.streamError
    if (err != null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ZoneAmberBg)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(err, fontSize = 11.5.sp, lineHeight = 17.sp, color = ZoneAmberText)
            Spacer(Modifier.height(6.dp))
            if (connected == null) {
                Text(
                    Loc.tr("去连接心率带 ›"),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = ZoneAmberText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenScan)
                        .padding(vertical = 2.dp),
                )
            } else if (connected.pmdReady) {
                Text(
                    Loc.tr("重试心电数据流 ›"),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = ZoneAmberText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { viewModel.retry() }
                        .padding(vertical = 2.dp),
                )
            } else {
                Text(
                    Loc.tr("重新连接心率带 ›"),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = ZoneAmberText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenScan)
                        .padding(vertical = 2.dp),
                )
            }
        }
    }

    EcgInfoNote(
        Loc.tr("记录时保持安静、正常呼吸，避免说话或拉扯胸带；建议 30 秒到 5 分钟。数据只保存在本机，之后可把原始数据发给 AI 总结或请 AI 教练解读。心电功能仅支持 博能 Polar H10 胸带。"),
    )
    EcgDisclaimer(
        Loc.tr("心电图仅用于训练恢复参考与 AI 解读，不构成医疗诊断；如有胸痛、心悸、晕厥等不适请及时就医。"),
    )
}

@Composable
private fun RecordingContent(state: EcgUiState) {
    val paused = state.phase == EcgPhase.PAUSED
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (paused) ZoneAmberBg else ZoneTealBg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (paused) ZoneAmberText else ZoneTeal),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            if (paused) Loc.tr("已暂停 · 波形仍在预览但不计入记录") else Loc.tr("正在记录原始波形"),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (paused) ZoneAmberText else ZoneTealDark,
            modifier = Modifier.weight(1f),
        )
        QualityPill(state.signalQuality)
    }

    Text(
        formatEcgClock(state.elapsedMs),
        fontSize = 38.sp,
        fontWeight = FontWeight.Medium,
        color = Ink,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        Loc.tr("已记录 · 约 {0} 个采样点", state.sampleCount),
        fontSize = 11.5.sp,
        color = Ink2,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )

    AppCard(background = CardBg, padding = 10.dp) {
        EcgWaveform(
            samples = state.liveSamples,
            height = 150.dp,
            lineColor = if (paused) Ink3 else ZoneTeal,
            scaleMaxAbs = state.liveScaleMicrovolts,
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                state.currentBpm?.toString() ?: "--",
                fontSize = 30.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
            )
            Text(" bpm", fontSize = 11.sp, color = Ink2, modifier = Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(Loc.tr("采样率"), fontSize = 10.sp, color = Ink2)
                Text("130 Hz", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Ink)
            }
            Spacer(Modifier.width(14.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(Loc.tr("信号"), fontSize = 10.sp, color = Ink2)
                Text(
                    when (state.signalQuality) {
                        EcgAnalysis.QUALITY_GOOD -> Loc.tr("良好")
                        EcgAnalysis.QUALITY_FAIR -> Loc.tr("一般")
                        EcgAnalysis.QUALITY_POOR -> Loc.tr("较差")
                        else -> "—"
                    },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (state.signalQuality == EcgAnalysis.QUALITY_GOOD) ZoneGreenDark else Ink,
                )
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatBox(Loc.tr("实时心率"), state.currentBpm?.toString() ?: "—", "bpm", Modifier.weight(1f))
        StatBox(Loc.tr("最近 RR 间期"), state.lastRrMs?.toString() ?: "—", "ms", Modifier.weight(1f))
    }

    EcgInfoNote(
        Loc.tr("保持静止；如果波形突然变粗/漂移，通常是胸带松动或皮肤太干，可轻按胸带或蘸一点水。"),
        background = ZoneAmberBg,
        textColor = ZoneAmberText,
    )
    EcgDisclaimer(Loc.tr("切后台或锁屏会继续记录（顶部有常驻通知）；最长单次 10 分钟，到上限会自动结束并保存。"))
}

@Composable
private fun StatBox(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CardBg)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Ink)
            Text(" $unit", fontSize = 11.sp, color = Ink2, modifier = Modifier.padding(bottom = 2.dp))
        }
        Text(label, fontSize = 11.sp, color = Ink2, maxLines = 1)
    }
}

@Composable
private fun DisabledMainButton(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardBg2)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Ink3, fontSize = 15.sp)
    }
}
