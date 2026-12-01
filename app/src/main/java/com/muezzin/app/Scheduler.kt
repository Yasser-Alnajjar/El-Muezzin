package com.muezzin.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDate

object Scheduler {
    const val EXTRA_PRAYER = "prayer"
    const val EXTRA_KIND = "kind"
    const val KIND_ADHAN = 0
    const val KIND_REMINDER = 1

    private fun pi(ctx: Context, p: Prayer, kind: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, p.ordinal * 2 + kind,
            Intent(ctx, AlarmReceiver::class.java).putExtra(EXTRA_PRAYER, p.name).putExtra(EXTRA_KIND, kind),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** يجدول أقرب أذان وأقرب تذكير لكل صلاة، ويُعاد استدعاؤه بعد كل إطلاق/إقلاع/تغيير إعدادات. */
    fun scheduleAll(ctx: Context, s: AppSettings) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        val open = PendingIntent.getActivity(
            ctx, 100, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val exactOk = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        for (p in Prayer.values()) {
            val ps = s.prayers.getValue(p)
            val times = PrayerCalc.occurrences(s, p, LocalDate.now())

            am.cancel(pi(ctx, p, KIND_ADHAN))
            am.cancel(pi(ctx, p, KIND_REMINDER))

            if (ps.adhanOn) {
                times.firstOrNull { it > now }?.let {
                    // setAlarmClock: الأدق، ويعمل في Doze ولا يحتاج صلاحية خاصة
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(it, open), pi(ctx, p, KIND_ADHAN))
                }
            }
            if (ps.reminder > 0) {
                times.map { it - ps.reminder * 60_000L }.firstOrNull { it > now }?.let {
                    if (exactOk) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it, pi(ctx, p, KIND_REMINDER))
                    else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it, pi(ctx, p, KIND_REMINDER))
                }
            }
        }
    }
}
