package dev.bri.polarbear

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
import dev.bri.polarbear.util.Loc
import dev.bri.polarbear.util.formatMinSec

/** Status-bar notification shown while an ECG recording is running in the background. */
object EcgNotifier {
    const val ONGOING_ID = 2
    private const val CHANNEL = "ecg_record"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, Loc.tr("心电图记录"), NotificationManager.IMPORTANCE_LOW)
                .apply { description = Loc.tr("正在记录心率带原始心电波形") }
        )
    }

    fun build(context: Context, elapsedMs: Long = 0L, paused: Boolean = false): Notification {
        ensureChannel(context)
        val time = formatMinSec((elapsedMs / 1000L).toInt())
        val title = if (paused) Loc.tr("心电图记录已暂停") else Loc.tr("正在记录心电图 · {0}", time)
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_workout)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentTitle(title)
            .setContentText(Loc.tr("返回应用可查看波形并结束保存"))
            .setContentIntent(openAppIntent(context))
            .build()
    }

    fun update(context: Context, elapsedMs: Long, paused: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        context.getSystemService(NotificationManager::class.java)
            .notify(ONGOING_ID, build(context, elapsedMs, paused))
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ONGOING_ID)
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(
            context, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
