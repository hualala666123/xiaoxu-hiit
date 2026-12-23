package dev.bri.polarbear.util

import dev.bri.polarbear.data.model.WorkoutSession

/** A session counts as completed when it reached the end or finished all planned rounds. */
fun isSessionComplete(s: WorkoutSession): Boolean =
    s.endReason == "COMPLETED" || (s.totalRounds > 0 && s.completedRounds >= s.totalRounds)

/** "8/8 轮" when the template has repeat blocks, otherwise "18/18 阶段". */
fun sessionProgressText(s: WorkoutSession): String =
    if (s.totalRounds > 0) Loc.tr("{0}/{1} 轮", s.completedRounds, s.totalRounds)
    else Loc.tr("{0}/{1} 阶段", s.totalPhasesCompleted, s.totalPhasesPlanned)

/** "完成 8/8 轮" or "提前结束 6/8 轮". */
fun sessionStatusText(s: WorkoutSession): String =
    (if (isSessionComplete(s)) Loc.tr("完成 ") else Loc.tr("提前结束 ")) + sessionProgressText(s)

fun sessionRoundsLabel(s: WorkoutSession): String =
    if (s.totalRounds > 0) Loc.tr("完成轮数") else Loc.tr("完成阶段")

/** Human label for a phase record's completionStatus. */
fun phaseStatusText(status: String, timed: Boolean = false): String = when (status) {
    "COMPLETED" -> if (timed) Loc.tr("按时完成") else Loc.tr("达标")
    "TIME_UP" -> Loc.tr("到点")
    "EARLY_FINISH" -> Loc.tr("提前结束")
    "SAFETY_CUT" -> Loc.tr("安全收尾")
    "SKIPPED" -> Loc.tr("跳过")
    "INTERRUPTED" -> Loc.tr("中断")
    else -> status
}

/** Value and unit for the stat card, e.g. "8" to "/ 8 轮". */
fun sessionRoundsSplit(s: WorkoutSession): Pair<String, String> =
    if (s.totalRounds > 0) {
        s.completedRounds.toString() to Loc.tr("/ {0} 轮", s.totalRounds)
    } else {
        s.totalPhasesCompleted.toString() to Loc.tr("/ {0} 阶段", s.totalPhasesPlanned)
    }
