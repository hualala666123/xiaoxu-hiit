package dev.bri.polarbear.util

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun formatMinSec(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** 2220 s -> "37 分钟"; 24:48 -> "25 分钟" (rounded). */
fun formatMinutesLabel(totalSeconds: Int): String =
    Loc.tr("{0} 分钟", ((totalSeconds.coerceAtLeast(0) + 30) / 60))

/** "2026年12月20日 周日 07:32" */
fun formatDateTimeFull(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val dt = Instant.ofEpochMilli(millis).atZone(zone)
    val d = dt.toLocalDate()
    val week = Loc.tr(WEEKDAY_NAMES[d.dayOfWeek.value - 1])
    val time = "%02d:%02d".format(dt.hour, dt.minute)
    return Loc.tr("{0}年{1}月{2}日 {3} {4}", d.year, d.monthValue, d.dayOfMonth, week, time)
}

/** "今天 07:32" / "昨天 18:05" / "12月18日 18:05" / "2025年12月18日 18:05" */
fun formatHistoryTime(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val dt = Instant.ofEpochMilli(millis).atZone(zone)
    val date = dt.toLocalDate()
    val today = LocalDate.now(zone)
    val time = "%02d:%02d".format(dt.hour, dt.minute)
    return when {
        date == today -> Loc.tr("今天 {0}", time)
        date == today.minusDays(1) -> Loc.tr("昨天 {0}", time)
        date.year == today.year -> Loc.tr("{0}月{1}日 {2}", date.monthValue, date.dayOfMonth, time)
        else -> Loc.tr("{0}年{1}月{2}日 {3}", date.year, date.monthValue, date.dayOfMonth, time)
    }
}

private val WEEKDAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
