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
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import java.time.LocalDate

object Notifier {
    const val CH_ADHAN = "adhan"
    const val CH_VIBRATE = "prayer_vibrate"
    const val CH_SILENT = "prayer_silent"
    const val CH_REMINDER = "reminder"
    /** The hourly blessing on the Prophet ﷺ: low importance, so no sound and no pop-up, even at night. */
    const val CH_SALAWAT = "salawat"
    /**
     * Fixed rule: the channel sound is stored by name (raw/reminder_soon), not by resource id, because the id changes with every build.
     * A channel can't be modified after creation (and recreating it with the same ID restores the old settings), so the ID is derived from its settings:
     * Any change in sound or importance produces a new ID automatically and the old channel is deleted.
     */
    const val REMINDER_SOUND = "reminder_soon"
    private const val REMINDER_PREFIX = "prayer_reminder"
    val CH_PRAYER_REMINDER = "${REMINDER_PREFIX}_" +
        "${REMINDER_SOUND}|${NotificationManager.IMPORTANCE_HIGH}".hashCode().toUInt().toString(16)
    // "bar_lock": a channel's importance can't change after creation, and a LOW (silent) channel is shown as a tiny icon on the
    // lock screen. DEFAULT importance with no sound or vibration is still quiet, but gets the full card there. The old "bar" is deleted.
    const val CH_BAR = "bar_lock"
    private const val CH_BAR_OLD = "bar"
    const val CH_QUIET = "quiet"
    private const val CH_UPDATE = "update" // removed channel, deleted on upgrade

    const val ID_ADHAN = 1
    const val ID_BAR = 2
    const val ID_FRIDAY = 300
    const val ID_KAHF = 301
    const val ID_SUHOOR = 302
    const val ID_QIYAM = 304
    const val ID_AZKAR_MORNING = 305
    const val ID_AZKAR_EVENING = 306
    const val ID_SALAWAT = 307

    private const val ACCENT = 0xFF6D4DF6.toInt()
    private val VIBRATION = longArrayOf(0, 600, 300, 600, 300, 600)

    fun reminderSoundUri(ctx: Context): Uri =
        Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${ctx.packageName}/raw/$REMINDER_SOUND")

    /** true if the sound URI uses the name (.../raw/name), not a resource id (.../2131296256). */
    fun isStableSoundUri(uri: String?): Boolean =
        uri != null && Regex("""^android\.resource://[^/]+/raw/[A-Za-z_][A-Za-z0-9_]*$""").matches(uri)

    private fun oldBarBlocked(nm: NotificationManager) =
        nm.getNotificationChannel(CH_BAR_OLD)?.importance == NotificationManager.IMPORTANCE_NONE

    /** The channel the pinned bar posts to: the new one, or the old one if the user had blocked it. */
    private fun barChannel(ctx: Context) =
        if (oldBarBlocked(ctx.getSystemService(NotificationManager::class.java))) CH_BAR_OLD else CH_BAR

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        // Migrate away from the old silent channel unless the user blocked it on purpose: then we keep respecting that choice
        val migrateBar = !oldBarBlocked(nm)
        if (migrateBar) nm.deleteNotificationChannel(CH_BAR_OLD)
        // Updates come only from Google Play now: the old update-notification channel is removed
        nm.deleteNotificationChannel(CH_UPDATE)
        nm.notificationChannels
            .filter { it.id.startsWith(REMINDER_PREFIX) && it.id != CH_PRAYER_REMINDER }
            .forEach { nm.deleteNotificationChannel(it.id) }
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
                NotificationChannel(CH_SALAWAT, "الصلاة على النبي ﷺ (كل ساعة)", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null); enableVibration(false)
                },
                NotificationChannel(CH_PRAYER_REMINDER, "اقترب موعد الأذان", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(
                        reminderSoundUri(ctx),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                    )
                    enableVibration(false)
                },
                NotificationChannel(CH_QUIET, "كتم الموبايل", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null); enableVibration(false); setShowBadge(false)
                },
            )
        )
        if (migrateBar) nm.createNotificationChannel(
            NotificationChannel(CH_BAR, "شريط المواقيت الثابت", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null); enableVibration(false); setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, LauncherIcon.activityClass(ctx)), PendingIntent.FLAG_IMMUTABLE
    )

    /** Opens the app straight on one azkar category (its reader), e.g. "morning". */
    private fun openAzkar(ctx: Context, catId: String, code: Int) = PendingIntent.getActivity(
        ctx, code, Intent(ctx, LauncherIcon.activityClass(ctx)).putExtra(EXTRA_OPEN_AZKAR, catId), PendingIntent.FLAG_IMMUTABLE
    )

    const val EXTRA_OPEN_AZKAR = "open_azkar"

    private fun base(ctx: Context, ch: String) = NotificationCompat.Builder(ctx, ch)
        .setSmallIcon(R.drawable.ic_notif)
        .setColor(ACCENT)
        .setContentIntent(openApp(ctx))

    fun prayerId(p: Prayer) = 100 + p.ordinal

    /** The "I prayed" button: logs the prayer from the notification. */
    private fun prayedAction(ctx: Context, p: Prayer) = NotificationCompat.Action(
        0, "صليت",
        PendingIntent.getBroadcast(
            ctx, 420 + p.ordinal,
            Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_PRAYED)
                .putExtra(Scheduler.EXTRA_PRAYER, p.name)
                .putExtra(AlarmReceiver.EXTRA_DATE, LocalDate.now().toString()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    )

    /**
     * The "Silent for <chosen duration>" button. Without Do Not Disturb access it puts the phone on vibrate instead;
     * it never asks for the access (that is only offered in settings).
     */
    private fun quietAction(ctx: Context) = NotificationCompat.Action(
        0, "صامت ${Quiet.label(Quiet.minutes(ctx))}",
        PendingIntent.getBroadcast(
            ctx, 410 + 1, Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_QUIET),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    )

    /** Shown for the moment QuietService needs to be a foreground service while it changes the ringer. */
    fun quietWorking(ctx: Context): Notification {
        ensureChannels(ctx)
        return base(ctx, CH_QUIET).setContentTitle("كتم الموبايل").setSilent(true).build()
    }

    /** Active silence notification, with a button to cancel it before the time is up. */
    fun quiet(ctx: Context, until: Long) = post(
        ctx, Quiet.ID_QUIET,
        base(ctx, CH_QUIET)
            .setContentTitle("الموبايل صامت حتى ${Fmt.time(until)}")
            .setContentText("سيرجع الصوت تلقائياً")
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(0, "إلغاء الصمت", PendingIntent.getBroadcast(
                ctx, 413, Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_QUIET_END),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            ))
            .build()
    )

    /** The adhan notification disappears when it ends, so we leave this one to keep the log and silence buttons. */
    fun afterAdhan(ctx: Context, p: Prayer) = post(
        ctx, prayerId(p),
        base(ctx, CH_SILENT)
            .setContentTitle("هل صلّيت ${p.ar}؟")
            .setContentText("سجّلها في سجلك")
            .setAutoCancel(true)
            .setTimeoutAfter(3 * 60 * 60_000L)
            .addAction(prayedAction(ctx, p))
            .addAction(quietAction(ctx))
            .build()
    )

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
            .addAction(quietAction(ctx))
            .build()

    /**
     * The adhan time arrived during a phone call (or a call started while it played): no adhan audio, only this notification.
     * The silent channel has no sound or vibration, and setSilent also keeps it quiet if the user changed that channel.
     */
    fun duringCall(ctx: Context, p: Prayer) = post(
        ctx, prayerId(p),
        base(ctx, CH_SILENT)
            .setContentTitle(if (p.fard) "حان الآن موعد أذان ${p.ar}" else "حان الآن وقت ${p.ar}")
            .setContentText("بدون صوت الأذان بسبب المكالمة")
            .setSilent(true)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setTimeoutAfter(3 * 60 * 60_000L)
            .addAction(prayedAction(ctx, p))
            .addAction(quietAction(ctx)) // "صامت <duration>": only changes the ringer when the user taps it
            .build()
    )

    /** Prayer time without adhan: vibrate or silent. */
    fun prayer(ctx: Context, p: Prayer, vibrate: Boolean) = post(
        ctx, prayerId(p),
        base(ctx, if (vibrate) CH_VIBRATE else CH_SILENT)
            .setContentTitle("حان الآن موعد صلاة ${p.ar}")
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(prayedAction(ctx, p))
            .addAction(quietAction(ctx))
            .build()
    )

    fun reminder(ctx: Context, p: Prayer, minutes: Int) = post(
        ctx, 200 + p.ordinal,
        base(ctx, CH_PRAYER_REMINDER)
            .setContentTitle("اقترب موعد صلاة ${p.ar}")
            .setContentText("بعد ${Fmt.ar(minutes)} دقيقة")
            .setAutoCancel(true)
            .addAction(quietAction(ctx))
            .build()
    )

    /** Test notification on the reminder channel itself, from the checkup page. */
    fun testReminder(ctx: Context) = post(
        ctx, 299,
        base(ctx, CH_PRAYER_REMINDER)
            .setContentTitle("تجربة: اقترب موعد الأذان")
            .setContentText("لو سمعت الصوت يبقى التنبيه شغال")
            .setAutoCancel(true)
            .build()
    )

    fun friday(ctx: Context, minutes: Int) = post(
        ctx, ID_FRIDAY,
        base(ctx, CH_REMINDER)
            .setContentTitle("جمعة مباركة: صلاة الجمعة")
            .setContentText("الأذان بعد ${Fmt.ar(minutes)} دقيقة، بادر بالذهاب إلى المسجد")
            .setAutoCancel(true)
            .addAction(quietAction(ctx))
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

    /** [fajr]: the Fajr time this Suhoor precedes. */
    fun suhoor(ctx: Context, fajr: Long) = post(
        ctx, ID_SUHOOR,
        base(ctx, CH_REMINDER)
            .setContentTitle("وقت السحور")
            .setContentText("الإمساك ${Fmt.time(fajr - PrayerCalc.IMSAK_MINUTES * 60_000L)}، والفجر ${Fmt.time(fajr)}")
            .setAutoCancel(true)
            .build()
    )

    fun qiyam(ctx: Context) = post(
        ctx, ID_QIYAM,
        base(ctx, CH_REMINDER)
            .setContentTitle("قيام الليل")
            .setContentText("حان وقت قيام الليل، ولو بركعتين")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setTimeoutAfter(3 * 60 * 60_000L)
            .build()
    )

    /** Wird reminder: one notification per wird (a later reminder replaces the earlier), opening the app on the wird list. */
    fun wird(ctx: Context, wirdId: Long, title: String, text: String) = post(
        ctx, wirdNotifId(wirdId),
        base(ctx, CH_REMINDER)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openAzkar(ctx, "wird", 440))
            .setAutoCancel(true)
            .setTimeoutAfter(3 * 60 * 60_000L)
            .build()
    )

    fun cancelWird(ctx: Context, wirdId: Long) {
        runCatching { ctx.getSystemService(NotificationManager::class.java).cancel(wirdNotifId(wirdId)) }
    }

    private const val ID_WIRD_BASE = 10_000
    private fun wirdNotifId(wirdId: Long) = ID_WIRD_BASE + (wirdId % 1_000_000).toInt()

    /** Hourly blessing on the Prophet ﷺ; each one replaces the previous (same id) and goes away by itself after an hour. */
    fun salawat(ctx: Context) = post(
        ctx, ID_SALAWAT,
        base(ctx, CH_SALAWAT)
            .setContentTitle("صلِّ على النبي ﷺ")
            .setContentText(Salawat.TEXT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setTimeoutAfter(60 * 60_000L)
            .build()
    )

    fun azkar(ctx: Context, k: AzkarReminder.Kind) {
        val morning = k == AzkarReminder.Kind.MORNING
        post(
            ctx, if (morning) ID_AZKAR_MORNING else ID_AZKAR_EVENING,
            base(ctx, CH_REMINDER)
                .setContentTitle(k.ar)
                .setContentText(if (morning) "ابدأ يومك بذكر الله: حان وقت أذكار الصباح" else "اختم يومك بذكر الله: حان وقت أذكار المساء")
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentIntent(openAzkar(ctx, if (morning) "morning" else "evening", if (morning) 430 else 431))
                .setAutoCancel(true)
                .setTimeoutAfter(3 * 60 * 60_000L)
                .build()
        )
    }

    /** Pinned bar: next prayer with a countdown that runs without updates, and today's times when expanded. */
    fun updateBar(ctx: Context, s: AppSettings) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!s.bar) { nm.cancel(ID_BAR); return }
        val now = System.currentTimeMillis()
        val st = PrayerDisplay.of(s, now)
        val next = st.next
        val today = LocalDate.now()
        val day = PrayerCalc.day(s, today)
        val sub = "${PrayerCalc.hijriShort(today, s)} · ${s.place}"
        val title = if (st.showElapsed) st.elapsedTitle else "${next.prayer.ar} ${Fmt.time(next.time)}"
        val small = RemoteViews(ctx.packageName, R.layout.notif_bar_collapsed)
        val big = RemoteViews(ctx.packageName, R.layout.notif_bar_expanded)
        for (v in listOf(small, big)) {
            v.setTextViewText(R.id.title, title)
            v.setTextViewText(R.id.sub, sub)
            v.setViewVisibility(R.id.countdown, if (s.barCountdown) View.VISIBLE else View.GONE)
            if (s.barCountdown) {
                // During the first 20 minutes it counts up from the prayer's start, otherwise down to the next prayer
                if (st.showElapsed) {
                    v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() - st.elapsedMs, null, true)
                    v.setChronometerCountDown(R.id.countdown, false)
                } else {
                    v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + (next.time - now), null, true)
                    v.setChronometerCountDown(R.id.countdown, true)
                }
            }
        }
        // Text sizes are fixed in dp (they don't follow the system font) and scaled by the in-app font size instead
        val fs = s.fontScale
        fun size(v: RemoteViews, id: Int, dp: Float) = v.setTextViewTextSize(id, android.util.TypedValue.COMPLEX_UNIT_DIP, dp * fs)
        for (v in listOf(small, big)) { size(v, R.id.title, 15f); size(v, R.id.countdown, 15f); size(v, R.id.sub, 13f) }
        big.setProgressBar(R.id.progress, 1000, (next.progress(now) * 1000).toInt(), false)
        val th = WTheme(ctx, s)
        for (v in listOf(small, big)) th.text(v, R.id.countdown) { it.accentText }
        if (android.os.Build.VERSION.SDK_INT >= 31)
            big.setColorStateList(R.id.progress, "setProgressTintList",
                android.content.res.ColorStateList.valueOf(th.cur.accent.toArgb()),
                android.content.res.ColorStateList.valueOf(th.cur.accent.toArgb()))
        val cells = listOf(R.id.cell0, R.id.cell1, R.id.cell2, R.id.cell3, R.id.cell4, R.id.cell5)
        val names = listOf(R.id.name0, R.id.name1, R.id.name2, R.id.name3, R.id.name4, R.id.name5)
        val times = listOf(R.id.time0, R.id.time1, R.id.time2, R.id.time3, R.id.time4, R.id.time5)
        Prayer.values().forEachIndexed { i, p ->
            big.setTextViewText(names[i], p.ar)
            big.setTextViewText(times[i], Fmt.time(day.times.getValue(p), false))
            size(big, names[i], 12f); size(big, times[i], 13f)
            if (p == st.focus) {
                big.setInt(cells[i], "setBackgroundResource", R.drawable.w_cell)
                th.tint(big, cells[i]) { it.accent }
                th.text(big, names[i]) { it.on }
                th.text(big, times[i]) { it.on }
            }
        }
        val n = base(ctx, barChannel(ctx))
            .setColor(th.cur.accent.toArgb())
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(small)
            .setCustomBigContentView(big)
            .setContentTitle(title)
            .setContentText(sub)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC) // full content on the lock screen
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            // From Android 14 the user can swipe away the pinned notification, so we repost it immediately.
            // To hide it permanently: app settings -> Appearance and pinned notification.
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
