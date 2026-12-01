package com.muezzin.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.ContentResolver
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import java.time.LocalDate

object Notifier {
    const val CH_ADHAN = "adhan"
    const val CH_VIBRATE = "prayer_vibrate"
    const val CH_SILENT = "prayer_silent"
    const val CH_REMINDER = "reminder"
    const val CH_PRAYER_REMINDER = "prayer_reminder"
    const val CH_BAR = "bar"

    const val ID_ADHAN = 1
    const val ID_BAR = 2
    const val ID_FRIDAY = 300
    const val ID_KAHF = 301
    const val ID_SUHOOR = 302

    private const val ACCENT = 0xFF6D4DF6.toInt()
    private val VIBRATION = longArrayOf(0, 600, 300, 600, 300, 600)

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_ADHAN, "الأذان", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null); enableVibration(false)
                },
                NotificationChannel(CH_VIBRATE, "دخول الوقت (اهتزاز)", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null); enableVibration(true); vibrationPattern = VIBRATION
                },
                NotificationChannel(CH_SILENT, "دخول الوقت (صامت)", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null); enableVibration(false)
                },
                NotificationChannel(CH_REMINDER, "التذكيرات", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CH_PRAYER_REMINDER, "اقترب موعد الأذان", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(
                        Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${ctx.packageName}/${R.raw.reminder_soon}"),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                    )
                    enableVibration(false)
                },
                NotificationChannel(CH_BAR, "شريط المواقيت الثابت", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null); enableVibration(false); setShowBadge(false)
                }
            )
        )
    }

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    private fun base(ctx: Context, ch: String) = NotificationCompat.Builder(ctx, ch)
        .setSmallIcon(R.drawable.ic_notif)
        .setColor(ACCENT)
        .setContentIntent(openApp(ctx))

    private fun post(ctx: Context, id: Int, n: Notification) {
        ensureChannels(ctx)
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(id, n) }
    }

    fun adhan(ctx: Context, p: Prayer, soundName: String, volumeStop: Boolean, stop: PendingIntent) =
        base(ctx, CH_ADHAN)
            .setContentTitle("حان الآن موعد أذان ${p.ar}")
            .setContentText(if (volumeStop) "$soundName، زر الصوت يوقفه" else soundName)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(0, "إيقاف", stop)
            .build()

    /** دخول الوقت بدون أذان: اهتزاز أو صامت. */
    fun prayer(ctx: Context, p: Prayer, vibrate: Boolean) = post(
        ctx, 100 + p.ordinal,
        base(ctx, if (vibrate) CH_VIBRATE else CH_SILENT)
            .setContentTitle("حان الآن موعد صلاة ${p.ar}")
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
    )

    fun reminder(ctx: Context, p: Prayer, minutes: Int) = post(
        ctx, 200 + p.ordinal,
        base(ctx, CH_PRAYER_REMINDER)
            .setContentTitle("اقترب موعد صلاة ${p.ar}")
            .setContentText("بعد ${Fmt.ar(minutes)} دقيقة")
            .setAutoCancel(true)
            .build()
    )

    fun friday(ctx: Context, minutes: Int) = post(
        ctx, ID_FRIDAY,
        base(ctx, CH_REMINDER)
            .setContentTitle("جمعة مباركة: صلاة الجمعة")
            .setContentText("الأذان بعد ${Fmt.ar(minutes)} دقيقة، بادر بالذهاب إلى المسجد")
            .setAutoCancel(true)
            .build()
    )

    fun kahf(ctx: Context) {
        fun action(a: String, code: Int) = PendingIntent.getBroadcast(
            ctx, code, Intent(ctx, AlarmReceiver::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE
        )
        post(
            ctx, ID_KAHF,
            base(ctx, CH_REMINDER)
                .setContentTitle("جمعة مباركة: سورة الكهف")
                .setContentText("لا تنسَ قراءة سورة الكهف اليوم")
                .setAutoCancel(true)
                .addAction(0, "تم", action(AlarmReceiver.ACTION_KAHF_DONE, 401))
                .addAction(0, "ذكّرني بعد ساعة", action(AlarmReceiver.ACTION_KAHF_SNOOZE, 402))
                .build()
        )
    }

    fun suhoor(ctx: Context, minutes: Int) = post(
        ctx, ID_SUHOOR,
        base(ctx, CH_REMINDER)
            .setContentTitle("وقت السحور")
            .setContentText("الإمساك بعد ${Fmt.ar(minutes)} دقيقة")
            .setAutoCancel(true)
            .build()
    )

    /** الشريط الثابت: الصلاة القادمة مع عدّاد تنازلي يعمل بدون تحديث، ومواقيت اليوم عند الفتح. */
    fun updateBar(ctx: Context, s: AppSettings) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!s.bar) { nm.cancel(ID_BAR); return }
        val now = System.currentTimeMillis()
        val next = PrayerCalc.next(s, now)
        val today = LocalDate.now()
        val day = PrayerCalc.day(s, today)
        val sub = "${PrayerCalc.hijriShort(today, s.hijriAdjust)} · ${s.place}"
        val title = "${next.prayer.ar} ${Fmt.time(next.time)}"
        val small = RemoteViews(ctx.packageName, R.layout.notif_bar_collapsed)
        val big = RemoteViews(ctx.packageName, R.layout.notif_bar_expanded)
        for (v in listOf(small, big)) {
            v.setTextViewText(R.id.title, title)
            v.setTextViewText(R.id.sub, sub)
            v.setViewVisibility(R.id.countdown, if (s.barCountdown) View.VISIBLE else View.GONE)
            if (s.barCountdown) {
                v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + (next.time - now), null, true)
                v.setChronometerCountDown(R.id.countdown, true)
            }
        }
        big.setProgressBar(R.id.progress, 1000, (next.progress(now) * 1000).toInt(), false)
        val cells = listOf(R.id.cell0, R.id.cell1, R.id.cell2, R.id.cell3, R.id.cell4)
        val names = listOf(R.id.name0, R.id.name1, R.id.name2, R.id.name3, R.id.name4)
        val times = listOf(R.id.time0, R.id.time1, R.id.time2, R.id.time3, R.id.time4)
        Prayer.values().forEachIndexed { i, p ->
            big.setTextViewText(names[i], p.ar)
            big.setTextViewText(times[i], Fmt.time(day.times.getValue(p), false))
            if (p == next.prayer) {
                big.setInt(cells[i], "setBackgroundResource", R.drawable.w_cell_active)
                big.setTextColor(names[i], 0xFFFFFFFF.toInt())
                big.setTextColor(times[i], 0xFFFFFFFF.toInt())
            }
        }
        val n = base(ctx, CH_BAR)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(small)
            .setCustomBigContentView(big)
            .setContentTitle(title)
            .setContentText(sub)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            // من أندرويد ١٤ يقدر المستخدم يسحب الإشعار المثبّت، فنعيد نشره فوراً.
            // لإخفائه نهائياً: إعدادات التطبيق ← المظهر والإشعار الثابت.
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    ctx, 403, Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_BAR_DISMISSED),
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
        post(ctx, ID_BAR, n)
    }
}
