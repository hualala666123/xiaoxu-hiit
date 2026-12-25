package dev.bri.polarbear

import dev.bri.polarbear.util.Loc

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.bri.polarbear.util.formatMinSec
import dev.bri.polarbear.viewmodel.WorkoutState
import dev.bri.polarbear.viewmodel.ZoneStatus
import dev.bri.polarbear.workout.ZoneSlot

/**
 * Status-bar presentation of a running workout:
 *  - one silent, ongoing notification with the current phase, bpm and remaining time
 *  - short heads-up alerts on phase change and when leaving the target zone
 */
object WorkoutNotifier {
    const val ONGOING_ID = 1
    private const val ALERT_ID = 1002
    private const val CHANNEL_ONGOING = "workout_ongoing"
    private const val CHANNEL_ALERT = "workout_alert"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ONGOING, Loc.tr("训练状态"), NotificationManager.IMPORTANCE_LOW)
                .apply { description = Loc.tr("当前阶段、心率和剩余时间") }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERT, Loc.tr("训练提醒"), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = Loc.tr("阶段切换与心率区间提醒") }
        )
    }

    fun buildOngoing(context: Context, state: WorkoutState.Active? = null): Notification {
        ensureChannels(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_workout)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent(context))
        if (state == null) {
            return builder
                .setContentTitle(Loc.tr("训练进行中"))
                .setContentText(Loc.tr("阶段计时和心率监测正在运行。"))
                .build()
        }
        val phase = state.current
        val time = formatMinSec(state.remainingSeconds) + if (state.isPaused) Loc.tr("（已暂停）") else ""
        val bpm = state.currentBpm?.let { "$it bpm" } ?: "-- bpm"
        val nextText = state.next?.let { Loc.tr("下一阶段：{0}", Loc.tr(it.name)) } ?: Loc.tr("最后阶段")
        if (state.isAdaptive && phase.zone == ZoneSlot.HARD && !state.timedShortInterval) {
            return builder
                .setContentTitle(
                    Loc.tr("{0} · 已累计 {1} / ", Loc.tr(phase.name), formatMinSec(state.effectiveSeconds)) +
                        formatMinSec(state.targetEffectiveSeconds) +
                        (if (state.isPaused) Loc.tr("（已暂停）") else "")
                )
                .setContentText(Loc.tr("{0} · 有效 {1}–{2} bpm · {3}", bpm, state.bpmLow, state.bpmHigh, nextText))
                .setSubText(Loc.tr(state.templateName))
                .build()
        }
        if (state.isAdaptive && phase.zone == ZoneSlot.RECOVERY && state.recoveryEarlyExitAllowed) {
            return builder
                .setContentTitle(
                    Loc.tr("{0} · 连续 {1} / ", Loc.tr(phase.name), formatMinSec(state.recoveryStableSeconds)) +
                        formatMinSec(state.recoveryStableTargetSeconds) +
                        (if (state.isPaused) Loc.tr("（已暂停）") else "")
                )
                .setContentText(Loc.tr("{0} · 剩余 {1} · {2}", bpm, formatMinSec(state.remainingSeconds), nextText))
                .setSubText(Loc.tr(state.templateName))
                .build()
        }
        return builder
            .setContentTitle(Loc.tr("{0} · 剩余 {1}", Loc.tr(phase.name), time))
            .setContentText(Loc.tr("{0} · 目标 {1}–{2} bpm · {3}", bpm, state.bpmLow, state.bpmHigh, nextText))
            .setSubText(Loc.tr(state.templateName))
            .build()
    }

    fun update(context: Context, state: WorkoutState.Active) {
        notify(context, ONGOING_ID, buildOngoing(context, state))
    }

    fun phaseChanged(
        context: Context,
        phaseName: String,
        durationSeconds: Int,
        lowBpm: Int,
        highBpm: Int,
        nextName: String?,
    ) {
        val text = buildString {
            append(Loc.tr("目标 {0}–{1} bpm · {2}", lowBpm, highBpm, formatMinSec(durationSeconds)))
            if (nextName != null) append(Loc.tr(" — 然后 {0}", nextName))
        }
        alert(context, Loc.tr("当前：{0}", Loc.tr(phaseName)), text)
    }

    fun outOfZone(context: Context, status: ZoneStatus, lowBpm: Int, highBpm: Int) {
        val title = if (status == ZoneStatus.TOO_HIGH) Loc.tr("▲ 心率偏高") else Loc.tr("▼ 心率偏低")
        alert(context, title, Loc.tr("目标区间：{0}–{1} bpm", lowBpm, highBpm))
    }

    fun cancelAll(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.cancel(ONGOING_ID)
        nm.cancel(ALERT_ID)
    }

    private fun alert(context: Context, title: String, text: String) {
        ensureChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_workout)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setTimeoutAfter(8_000)
            .setContentIntent(openAppIntent(context))
            .build()
        notify(context, ALERT_ID, n)
    }

    private fun notify(context: Context, id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        context.getSystemService(NotificationManager::class.java).notify(id, notification)
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
