package dev.bri.polarbear.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.CardBg
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.HairlineStrong
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneBlueBg
import dev.bri.polarbear.ui.theme.ZoneBlueDark

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    background: Color = CardBg,
    border: Boolean = false,
    padding: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(if (border) Modifier.border(1.dp, Hairline, shape) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun Pill(text: String, fg: Color, bg: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = fg,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BtnDark)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, HairlineStrong, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Ink, fontSize = 15.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun AiActionButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ZoneBlueBg)
            .border(1.dp, Color(0x4D378ADD), shape)
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = ZoneBlueDark, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
fun StepperButton(text: String, onClick: () -> Unit, size: Dp = 36.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .border(1.dp, HairlineStrong, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = (size.value * 0.48f).sp, color = Ink, fontWeight = FontWeight.Normal)
    }
}

@Composable
fun StatCard(label: String, value: String, unit: String? = null, modifier: Modifier = Modifier) {
    AppCard(modifier = modifier, padding = 10.dp) {
        Text(label, fontSize = 12.sp, color = Ink2)
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.padding(top = 3.dp),
        ) {
            Text(
                text = value,
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
                maxLines = 1,
            )
            if (unit != null) {
                Text(
                    text = " $unit",
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier.padding(bottom = 2.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun ToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(width = 46.dp, height = 27.dp)
            .clip(RoundedCornerShape(50))
            .background(if (checked) BtnDark else androidx.compose.ui.graphics.Color(0xFFD3D1C7))
            .clickable { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(21.dp)
                .clip(CircleShape)
                .background(Paper),
        )
    }
}

@Composable
fun TopRow(
    title: String,
    modifier: Modifier = Modifier,
    titleSize: Int = 17,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = titleSize.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
        trailing()
    }
}