package dev.bri.polarbear.ui.screen

import dev.bri.polarbear.util.Loc

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bri.polarbear.PolarBearApp
import dev.bri.polarbear.ui.components.AppCard
import dev.bri.polarbear.ui.components.Pill
import dev.bri.polarbear.ui.components.PrimaryButton
import dev.bri.polarbear.ui.theme.BtnDark
import dev.bri.polarbear.ui.theme.Hairline
import dev.bri.polarbear.ui.theme.Ink
import dev.bri.polarbear.ui.theme.Ink2
import dev.bri.polarbear.ui.theme.Ink3
import dev.bri.polarbear.ui.theme.Paper
import dev.bri.polarbear.ui.theme.ZoneBlueDark
import dev.bri.polarbear.ui.theme.ZoneGreenBg
import dev.bri.polarbear.ui.theme.ZoneGreenDark
import dev.bri.polarbear.workout.PresetTemplates
import dev.bri.polarbear.workout.WorkoutTemplate
import dev.bri.polarbear.workout.templateStructureLine
import dev.bri.polarbear.workout.templateSummaryLine

@Composable
fun TemplatesScreen(
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onNew: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as PolarBearApp
    val store = app.templateStore
    val templates by store.templates.collectAsState()
    val currentId by store.currentId.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Text(
            text = Loc.tr("‹ 返回"),
            fontSize = 14.sp,
            color = Ink2,
            modifier = Modifier
                .padding(start = 12.dp, top = 6.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 6.dp, vertical = 6.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(Loc.tr("我的模板"), fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
            Text(Loc.tr("共 {0} 个", templates.size), fontSize = 13.sp, color = Ink2)
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(templates, key = { it.id }) { template ->
                TemplateListCard(
                    template = template,
                    isCurrent = template.id == currentId,
                    onSetCurrent = { store.setCurrent(template.id) },
                    onEdit = { onEdit(template.id) },
                    onDuplicate = { store.duplicate(template.id) },
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            PrimaryButton(text = Loc.tr("＋ 新建模板"), onClick = onNew)
            Text(
                text = Loc.tr("「入门」为内置模板，可修改、不能删除；其余模板都可编辑、可删除"),
                fontSize = 12.sp,
                color = Ink3,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TemplateListCard(
    template: WorkoutTemplate,
    isCurrent: Boolean,
    onSetCurrent: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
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
            if (isCurrent) {
                Pill(Loc.tr("使用中"), ZoneGreenDark, ZoneGreenBg)
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(BtnDark)
                        .clickable(onClick = onSetCurrent)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(Loc.tr("设为当前"), color = Paper, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Text(
            text = templateSummaryLine(template.items),
            fontSize = 12.sp,
            color = Ink2,
            modifier = Modifier.padding(top = 3.dp),
        )
        Text(
            text = templateStructureLine(template.items),
            fontSize = 12.sp,
            color = Ink2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
        PresetTemplates.tip(template.name)?.let { tip ->
            Text(
                text = tip,
                fontSize = 12.sp,
                color = Ink3,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(1.dp).background(Hairline))
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (template.isDefault) Loc.tr("内置模板 · 不可删除") else Loc.tr("可编辑 · 可删除"),
                fontSize = 12.sp,
                color = Ink2,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = Loc.tr("复制"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Ink2,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDuplicate)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            )
            Text(
                text = Loc.tr("编辑模板 ›"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = ZoneBlueDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onEdit)
                    .padding(horizontal = 4.dp, vertical = 3.dp),
            )
        }
    }
}
