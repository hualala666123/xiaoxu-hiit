package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.ecg.EcgAnalysis
import dev.bri.polarbear.ui.theme.CardBg2
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneAmberBg
import dev.bri.polarbear.ui.theme.ZoneAmberText
import dev.bri.polarbear.ui.theme.ZoneGreenBg
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.ui.theme.ZoneTealBg
import dev.bri.polarbear.ui.theme.ZoneTealDark

internal fun formatEcgClock(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(s / 60, s % 60)
}

internal fun formatDurationCn(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    val m = s / 60
    val sec = s % 60
    return if (m > 0) Loc.tr("{0} 分 {1} 秒", m, sec) else Loc.tr("{0} 秒", sec)
}

internal fun qualityText(quality: String): String = when (quality) {
    EcgAnalysis.QUALITY_GOOD -> Loc.tr("信号良好")
    EcgAnalysis.QUALITY_FAIR -> Loc.tr("信号一般")
    EcgAnalysis.QUALITY_POOR -> Loc.tr("信号较差")
    else -> Loc.tr("等待信号")
}

@Composable
internal fun QualityPill(quality: String, modifier: Modifier = Modifier) {
    val (fg, bg, label) = when (quality) {
        EcgAnalysis.QUALITY_GOOD -> Triple(ZoneGreenDark, ZoneGreenBg, Loc.tr("● 信号良好"))
        EcgAnalysis.QUALITY_FAIR -> Triple(ZoneAmberText, ZoneAmberBg, Loc.tr("信号一般"))
        EcgAnalysis.QUALITY_POOR -> Triple(ZoneAmberText, ZoneAmberBg, Loc.tr("信号较差"))
        else -> Triple(Ink2, CardBg2, Loc.tr("等待信号"))
    }
    Text(
        text = label,
        color = fg,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
internal fun EcgTag(text: String, fg: Color, bg: Color) {
    Text(
        text = text,
        color = fg,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
internal fun EcgTopBar(
    backLabel: String,
    title: String,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = backLabel,
            fontSize = 14.sp,
            color = Ink2,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 4.dp, vertical = 6.dp),
        )
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
internal fun EcgInfoNote(text: String, background: Color = Color(0xFFE6F1FB), textColor: Color = Color(0xFF185FA5)) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(text, fontSize = 11.5.sp, lineHeight = 17.sp, color = textColor)
    }
}

@Composable
internal fun EcgDisclaimer(text: String) {
    Text(
        text = text,
        fontSize = 10.5.sp,
        lineHeight = 15.sp,
        color = Ink3,
    )
}

@Composable
internal fun EcgPillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = Ink,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
    )
}

@Composable
internal fun EcgRedButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFFA32D2D))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun EcgOutlineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .border(1.dp, Color(0x38000000), shape)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Ink, fontSize = 15.sp)
    }
}

@Composable
internal fun EcgTealButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(ZoneTealBg)
            .border(1.dp, Color(0x66185FA5), shape)
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = ZoneTealDark, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
