package com.muezzin.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

object Notifier {
    const val CH_ADHAN = "adhan"
    const val CH_REMINDER = "reminder"

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_ADHAN, "الأذان", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_REMINDER, "التذكير قبل الصلاة", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    fun adhan(ctx: Context, p: Prayer, stop: PendingIntent) =
        NotificationCompat.Builder(ctx, CH_ADHAN)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("حان الآن موعد أذان ${p.ar}")
            .setContentText("اضغط إيقاف لإيقاف الأذان")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setContentIntent(openApp(ctx))
            .addAction(0, "إيقاف", stop)
            .build()

    fun reminder(ctx: Context, p: Prayer, minutes: Int) {
        ensureChannels(ctx)
        val n = NotificationCompat.Builder(ctx, CH_REMINDER)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("اقترب موعد صلاة ${p.ar}")
            .setContentText("بعد $minutes دقيقة")
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx))
            .build()
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(200 + p.ordinal, n) }
    }
}
