package dev.bri.polarbear.workout

import dev.bri.polarbear.util.Loc
import dev.bri.polarbear.util.formatMinSec

/** Shared template limits used by both the AI import parser and the manual editor. */
const val TEMPLATE_MAX_ITEMS = 48
const val TEMPLATE_MAX_BLOCK_PHASES = 10
const val TEMPLATE_NAME_MAX_CHARS = 32
val TEMPLATE_REPEAT_RANGE = 1..60
val TEMPLATE_TOTAL_DURATION_RANGE = (3 * 60)..(180 * 60)

/**
 * Validate an editable template without silently clamping values. Returns human-readable
 * problems (empty when valid); the first problem is shown before saving.
 */
fun validateTemplate(items: List<TemplateItem>): List<String> {
    val errors = mutableListOf<String>()
    if (items.isEmpty()) {
        errors += Loc.tr("模板至少需要一个阶段")
        return errors
    }
    if (items.size > TEMPLATE_MAX_ITEMS) {
        errors += Loc.tr("模板阶段/重复块太多（最多 {0} 个）", TEMPLATE_MAX_ITEMS)
    }
    var phaseCount = 0
    items.forEachIndexed { index, item ->
        when (item) {
            is TemplateItem.PhaseItem -> {
                phaseCount++
                validatePhase(item.phase, Loc.tr("第 {0} 个阶段", index + 1), errors)
            }
            is TemplateItem.BlockItem -> {
                if (item.repeatCount !in TEMPLATE_REPEAT_RANGE) {
                    errors += Loc.tr(
                        "第 {0} 项重复次数需在 {1}–{2}（当前 {3}）",
                        index + 1, TEMPLATE_REPEAT_RANGE.first, TEMPLATE_REPEAT_RANGE.last, item.repeatCount,
                    )
                }
                if (item.phases.isEmpty()) {
                    errors += Loc.tr("第 {0} 项重复块里没有阶段", index + 1)
                }
                if (item.phases.size > TEMPLATE_MAX_BLOCK_PHASES) {
                    errors += Loc.tr("一个重复块最多 {0} 个阶段", TEMPLATE_MAX_BLOCK_PHASES)
                }
                item.phases.forEachIndexed { j, phase ->
                    phaseCount++
                    validatePhase(phase, Loc.tr("重复块第 {0} 个阶段", j + 1), errors)
                }
            }
        }
    }
    if (phaseCount == 0) {
        errors += Loc.tr("模板至少需要一个阶段")
        return errors
    }
    val total = templateTotalSeconds(items)
    if (total !in TEMPLATE_TOTAL_DURATION_RANGE) {
        if (total < TEMPLATE_TOTAL_DURATION_RANGE.first) {
            errors += Loc.tr("总时长太短（{0}），至少 3 分钟", formatMinSec(total))
        } else {
            errors += Loc.tr("总时长太长（{0}），最多 180 分钟", formatMinSec(total))
        }
    }
    return errors
}

fun validateTemplateName(rawName: String): String? {
    val name = rawName.trim()
    return if (name.length > TEMPLATE_NAME_MAX_CHARS) {
        Loc.tr("模板名称最多 {0} 个字", TEMPLATE_NAME_MAX_CHARS)
    } else {
        null
    }
}

private fun validatePhase(phase: TemplatePhase, where: String, errors: MutableList<String>) {
    if (phase.name.isBlank()) {
        errors += Loc.tr("{0} 缺少名称", where)
    }
    if (phase.durationSeconds !in TEMPLATE_PHASE_DURATION_RANGE) {
        errors += Loc.tr(
            "{0} 的时长需在 {1}–{2} 秒（当前 {3}）",
            where, TEMPLATE_PHASE_DURATION_RANGE.first, TEMPLATE_PHASE_DURATION_RANGE.last, phase.durationSeconds,
        )
    }
}
