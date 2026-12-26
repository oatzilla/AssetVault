package com.assetvault.app.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.assetvault.app.AssetVaultApp
import com.assetvault.app.MainActivity
import com.assetvault.app.R
import com.assetvault.app.data.model.UrgencyLevel
import com.assetvault.app.widget.AssetVaultWidgetProvider
import java.util.concurrent.TimeUnit

class ReminderWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val CHANNEL_ID = "assetvault_reminders_v1"
        private const val WORK_NAME = "assetvault_daily_reminder_check"

        fun schedulePeriodic(context: Context) {
            val req = PeriodicWorkRequestBuilder<ReminderWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.NONE)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun runNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<ReminderWorker>().build()
            WorkManager.getInstance(context).enqueue(req)
        }

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "แจ้งเตือนบ้าน รถ และบัตรหมดอายุ",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "แจ้งเตือนรอบบำรุงรักษา พ.ร.บ. ประกันภัย และวันหมดอายุบัตรสำคัญ"
            }
            nm.createNotificationChannel(ch)
        }
    }

    override suspend fun doWork(): Result {
        ensureChannel(appContext)
        val uiPrefs = appContext.getSharedPreferences("assetvault_ui_prefs", Context.MODE_PRIVATE)
        if (!uiPrefs.getBoolean("notifications_enabled", true)) {
            AssetVaultWidgetProvider.updateAll(appContext)
            return Result.success()
        }
        val app = appContext.applicationContext as? AssetVaultApp ?: return Result.success()
        val upcoming = app.repository.buildUpcomingItems()
        val urgent = upcoming.filter {
            it.urgency == UrgencyLevel.OVERDUE ||
                it.urgency == UrgencyLevel.URGENT_7D ||
                it.urgency == UrgencyLevel.SOON_30D
        }

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            appContext,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        urgent.take(5).forEachIndexed { idx, item ->
            val prefix = when (item.urgency) {
                UrgencyLevel.OVERDUE -> "⚠️ เกินกำหนด: "
                UrgencyLevel.URGENT_7D -> "🔴 ใกล้ถึงกำหนด: "
                else -> "🟠 เตรียมตัวล่วงหน้า: "
            }
            val notif = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_fg)
                .setContentTitle("$prefix${item.title}")
                .setContentText(item.subtitle)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .build()
            nm.notify(2000 + idx, notif)
        }

        // Keep Home Screen Widget fresh
        AssetVaultWidgetProvider.updateAll(appContext)
        return Result.success()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ReminderWorker.schedulePeriodic(context)
            AssetVaultWidgetProvider.updateAll(context)
        }
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AssetVaultWidgetProvider.updateAll(context)
    }
}
