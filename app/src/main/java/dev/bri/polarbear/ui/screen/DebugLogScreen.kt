package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.ble.BleLog
import dev.bri.polarbear.ui.theme.CardBg
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper

@Composable
fun DebugLogScreen(onBack: () -> Unit) {
    val lines by BleLog.lines.collectAsState()
    val context = LocalContext.current
    val listState = rememberLazyListState()

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.scrollToItem(lines.size - 1)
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
            title = Loc.tr("传感器调试日志"),
            onBack = onBack,
            trailing = {
                EcgPillButton(Loc.tr("复制"), onClick = {
                    if (lines.isNotEmpty()) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("ble-log", lines.joinToString("\n")))
                        Toast.makeText(context, Loc.tr("日志已复制"), Toast.LENGTH_SHORT).show()
                    }
                })
                EcgPillButton(Loc.tr("清空"), onClick = { BleLog.clear() })
            },
        )

        if (lines.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    Loc.tr("暂无日志。连接心率带、进入心电图或重试后，这里会记录 BLE 连接、PMD 命令与数据帧情况。"),
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    color = Ink3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 10.dp),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
            ) {
                items(lines) { line ->
                    Text(
                        text = line,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                        fontFamily = FontFamily.Monospace,
                        color = Ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CardBg)
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }
        }

        Text(
            Loc.tr("日志只保存在内存中（最多 400 条），重启应用后清空；不会上传。用于排查心率带连接与心电数据流问题。"),
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            color = Ink2,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
