package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import android.Manifest
import android.os.Build
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.MultiplePermissionsState
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import dev.bri.polarbear.ble.BleUiState
import dev.bri.polarbear.ble.ScannedDevice
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.GhostButton
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.HairlineStrong
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneRedDark
import dev.bri.polarbear.viewmodel.BleViewModel

/**
 * Same BLE scanning/connection flow as the original app (BleViewModel + BleUiState),
 * only restyled to match the new UI.
 */
@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun ScanScreen(
    viewModel: BleViewModel,
    onBack: () -> Unit,
    onConnected: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    var wasConnected by remember { mutableStateOf(state is BleUiState.Connected) }
    LaunchedEffect(state) {
        val isConnected = state is BleUiState.Connected
        if (isConnected && !wasConnected) onConnected()
        wasConnected = isConnected
    }

    val blePermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        rememberMultiplePermissionsState(
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        )
    } else {
        rememberMultiplePermissionsState(listOf(Manifest.permission.ACCESS_FINE_LOCATION))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = Loc.tr("‹ 返回"),
                fontSize = 14.sp,
                color = Ink2,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(Loc.tr("连接心率带"), fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Ink)
        }

        Box(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            if (!blePermissions.allPermissionsGranted) {
                PermissionContent(
                    shouldShowRationale = blePermissions.shouldShowRationale,
                    onRequest = { blePermissions.launchMultiplePermissionRequest() },
                )
            } else {
                BleContent(
                    state = state,
                    onScan = { viewModel.startScan() },
                    onStopScan = { viewModel.stopScan() },
                    onConnect = { device -> viewModel.connect(device) },
                    onDisconnect = { viewModel.disconnect() },
                    onBack = onBack,
                )
            }
        }
    }
}

@Composable
private fun PermissionContent(shouldShowRationale: Boolean, onRequest: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = if (shouldShowRationale) Loc.tr("连接心率带需要蓝牙权限。") else Loc.tr("扫描并连接心率带需要蓝牙权限。"),
            fontSize = 15.sp,
            color = Ink2,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Box(Modifier.width(200.dp)) {
            PrimaryButton(Loc.tr("授予权限"), onRequest)
        }
    }
}

@Composable
private fun BleContent(
    state: BleUiState,
    onScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnect: (ScannedDevice) -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit,
) {
    when (state) {
        is BleUiState.Idle -> IdleContent(onScan)
        is BleUiState.Scanning -> ScanningContent(state.devices, onStopScan, onConnect)
        is BleUiState.DevicesFound -> DevicesFoundContent(state.devices, onScan, onConnect)
        is BleUiState.Connecting -> ConnectingContent(state.deviceName)
        is BleUiState.Reconnecting -> ConnectingContent(state.deviceName)
        is BleUiState.Connected -> ConnectedContent(
            deviceName = state.deviceName,
            bpm = state.bpm,
            batteryLevel = state.batteryLevel,
            onDisconnect = onDisconnect,
            onBack = onBack,
        )
        is BleUiState.Error -> ErrorContent(state.message, onScan)
    }
}

@Composable
private fun IdleContent(onScan: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(Loc.tr("准备连接心率带"), fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text(
            text = Loc.tr("打开心率带并让它贴近胸口，然后搜索附近的蓝牙设备。\n支持标准蓝牙心率服务（0x180D）的心率带，如 Polar H10。"),
            fontSize = 13.sp,
            lineHeight = 21.sp,
            color = Ink2,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Box(Modifier.width(200.dp)) {
            PrimaryButton(Loc.tr("搜索设备"), onScan)
        }
    }
}

@Composable
private fun ScanningContent(
    devices: List<ScannedDevice>,
    onStop: () -> Unit,
    onConnect: (ScannedDevice) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(Loc.tr("正在搜索…"), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
            SmallGhostButton(Loc.tr("停止"), onStop)
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().height(3.dp),
            color = BtnDark,
            trackColor = CardBg2,
        )
        Spacer(Modifier.height(14.dp))
        DeviceList(devices, onConnect)
    }
}

@Composable
private fun DevicesFoundContent(
    devices: List<ScannedDevice>,
    onScan: () -> Unit,
    onConnect: (ScannedDevice) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(Loc.tr("找到 {0} 台设备", devices.size), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
            SmallGhostButton(Loc.tr("重新搜索"), onScan)
        }
        Spacer(Modifier.height(14.dp))
        if (devices.isEmpty()) {
            Text(
                text = Loc.tr("附近未发现心率设备。\n请确认心率带已佩戴并处于活动状态。"),
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = Ink2,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
            )
        } else {
            DeviceList(devices, onConnect)
        }
    }
}

@Composable
private fun DeviceList(devices: List<ScannedDevice>, onConnect: (ScannedDevice) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        devices.forEach { device ->
            AppCard(padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(device.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink, maxLines = 1)
                        Text(
                            text = "${device.address}  ·  ${device.rssi} dBm",
                            fontSize = 12.sp,
                            color = Ink2,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(BtnDark)
                            .clickable { onConnect(device) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(Loc.tr("连接"), color = Paper, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectingContent(deviceName: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = BtnDark, strokeWidth = 3.dp)
        Spacer(Modifier.height(16.dp))
        Text(Loc.tr("正在连接 {0}…", deviceName), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Ink)
    }
}

@Composable
private fun ConnectedContent(
    deviceName: String,
    bpm: Int?,
    batteryLevel: Int?,
    onDisconnect: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(bpm?.toString() ?: "--", fontSize = 76.sp, fontWeight = FontWeight.Medium, color = Ink)
        Text(if (bpm != null) "bpm" else Loc.tr("等待数据…"), fontSize = 15.sp, color = Ink2)
        Spacer(Modifier.height(12.dp))
        Text(deviceName, fontSize = 14.sp, color = Ink)
        if (batteryLevel != null) {
            Text(Loc.tr("电量 {0}%", batteryLevel), fontSize = 12.sp, color = Ink2, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(32.dp))
        Box(Modifier.width(200.dp)) {
            GhostButton(Loc.tr("断开连接"), onDisconnect)
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.width(200.dp)) {
            PrimaryButton(Loc.tr("完成"), onBack)
        }
    }
}

@Composable
private fun ErrorContent(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(Loc.tr("连接出错"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = ZoneRedDark)
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            color = Ink2,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Box(Modifier.width(200.dp)) {
            PrimaryButton(Loc.tr("重试"), onRetry)
        }
    }
}

@Composable
private fun SmallGhostButton(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(text, fontSize = 13.sp, color = Ink2)
    }
}
