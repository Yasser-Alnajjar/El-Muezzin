package com.muezzin.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

object Scheduler {
    const val EXTRA_PRAYER = "prayer"
    const val EXTRA_KIND = "kind"
    /** The time the alert is scheduled for. If the alarm arrives long after or before it (clock change) we ignore it. */
    const val EXTRA_AT = "at"
    const val MAX_OFF_MS = 15 * 60_000L

    const val KIND_PRAYER = 0
    const val KIND_REMINDER = 1
    const val KIND_FRIDAY = 2
    const val KIND_KAHF = 3
    const val KIND_SUHOOR = 4
    const val KIND_REFRESH = 5
    const val KIND_QIYAM = 6
    const val KIND_AZKAR_MORNING = 7
    const val KIND_AZKAR_EVENING = 8
    const val KIND_SALAWAT = 9

    private const val RC_FRIDAY = 20
    private const val RC_KAHF = 21
    private const val RC_SUHOOR = 22
    private const val RC_REFRESH = 23
    const val RC_KAHF_SNOOZE = 24
    private const val RC_QIYAM = 25
    private const val RC_AZKAR_MORNING = 26
    private const val RC_AZKAR_EVENING = 27
    private const val RC_SALAWAT = 28

    fun intent(ctx: Context, kind: Int, p: Prayer? = null, at: Long = 0L) =
        Intent(ctx, AlarmReceiver::class.java).putExtra(EXTRA_KIND, kind).apply {
            if (p != null) putExtra(EXTRA_PRAYER, p.name)
            if (at > 0) putExtra(EXTRA_AT, at)
        }

    private fun pi(ctx: Context, code: Int, kind: Int, p: Prayer? = null, at: Long = 0L): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code, intent(ctx, kind, p, at),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun prayerPi(ctx: Context, p: Prayer, kind: Int, at: Long = 0L) = pi(ctx, p.ordinal * 2 + kind, kind, p, at)

    /** An exact alarm that works in Doze via setAlarmClock and needs none of the restricted exact-alarm permissions on Google Play. */
    fun exact(ctx: Context, at: Long, pi: PendingIntent) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val open = PendingIntent.getActivity(
            ctx, 100, Intent(ctx, LauncherIcon.activityClass(ctx)), PendingIntent.FLAG_IMMUTABLE
        )
        alarmClock(am, at, open, pi)
    }

    /** If the system rejects the exact alarm don't crash the app; fall back to an inexact alarm. */
    private fun alarmClock(am: AlarmManager, at: Long, open: PendingIntent, pi: PendingIntent) {
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, open), pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun atMinute(date: LocalDate, minute: Int): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + minute * 60_000L

    /**
     * Schedules the nearest time for each alert; called again after every firing, on boot, and on time or settings changes.
     * Also refreshes the pinned bar and the widgets.
     */
    fun scheduleAll(ctx: Context, s: AppSettings) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val open = PendingIntent.getActivity(
            ctx, 100, Intent(ctx, LauncherIcon.activityClass(ctx)), PendingIntent.FLAG_IMMUTABLE
        )

        Health.checkMissed(ctx)
        var earliest = Long.MAX_VALUE
        for (p in Prayer.values()) {
            val ps = s.prayers.getValue(p)
            val times = PrayerCalc.occurrences(s, p, today)
            val prayerPi = prayerPi(ctx, p, KIND_PRAYER)
            val remPi = prayerPi(ctx, p, KIND_REMINDER)
            am.cancel(prayerPi); am.cancel(remPi)

            times.firstOrNull { it > now }?.let {
                earliest = minOf(earliest, it)
                // Adhan and vibration: setAlarmClock is the most precise and needs no special permission
                val timed = prayerPi(ctx, p, KIND_PRAYER, it)
                if (ps.mode == AlertMode.SILENT) exact(ctx, it, timed)
                else alarmClock(am, it, open, timed)
            }
            if (ps.reminder > 0) {
                times.map { it - ps.reminder * 60_000L }.firstOrNull { it > now }
                    ?.let { earliest = minOf(earliest, it); exact(ctx, it, prayerPi(ctx, p, KIND_REMINDER, it)) }
            }
        }
        if (earliest != Long.MAX_VALUE) Health.recordNext(ctx, earliest)

        // Friday: prayer reminder before the Dhuhr adhan
        val fridayPi = pi(ctx, RC_FRIDAY, KIND_FRIDAY)
        am.cancel(fridayPi)
        if (s.fridayOn) {
            (0L..7L).map { today.plusDays(it) }.filter { it.dayOfWeek == DayOfWeek.FRIDAY }
                .map { PrayerCalc.day(s, it).times.getValue(Prayer.DHUHR) - s.fridayMinutes * 60_000L }
                .firstOrNull { it > now }?.let { exact(ctx, it, pi(ctx, RC_FRIDAY, KIND_FRIDAY, at = it)) }
        }

        // Surah Al-Kahf
        val kahfPi = pi(ctx, RC_KAHF, KIND_KAHF)
        am.cancel(kahfPi)
        if (s.kahfOn) {
            (0L..7L).map { today.plusDays(it) }.filter { it.dayOfWeek == DayOfWeek.FRIDAY }
                .map { atMinute(it, s.kahfMinute) }
                .firstOrNull { it > now }?.let { exact(ctx, it, pi(ctx, RC_KAHF, KIND_KAHF, at = it)) }
        }

        // Suhoor: on Ramadan nights (with the user's start correction), before Fajr or at the chosen time.
        // Recomputed on every call, so the automatic time follows Fajr as it changes.
        val suhoorPi = pi(ctx, RC_SUHOOR, KIND_SUHOOR)
        am.cancel(suhoorPi)
        Suhoor.next(s, now)?.let { exact(ctx, it, pi(ctx, RC_SUHOOR, KIND_SUHOOR, at = it)) }

        // Qiyam al-Layl: recomputed on every call, so the automatic time follows each night's Maghrib and Fajr.
        // One request code means a new time replaces the old alarm instead of adding a second one.
        val qiyamPi = pi(ctx, RC_QIYAM, KIND_QIYAM)
        am.cancel(qiyamPi)
        if (s.qiyamOn) Qiyam.next(s, now).let { exact(ctx, it, pi(ctx, RC_QIYAM, KIND_QIYAM, at = it)) }

        // Morning / evening azkar: recomputed on every call, so the automatic time follows Fajr and Asr.
        for ((k, rc, kind) in listOf(
            Triple(AzkarReminder.Kind.MORNING, RC_AZKAR_MORNING, KIND_AZKAR_MORNING),
            Triple(AzkarReminder.Kind.EVENING, RC_AZKAR_EVENING, KIND_AZKAR_EVENING)
        )) {
            am.cancel(pi(ctx, rc, kind))
            AzkarReminder.next(s, k, now)?.let { exact(ctx, it, pi(ctx, rc, kind, at = it)) }
        }

        // Blessings on the Prophet ﷺ every hour: one request code, so each new time replaces the old alarm
        val salawatPi = pi(ctx, RC_SALAWAT, KIND_SALAWAT)
        am.cancel(salawatPi)
        if (s.salawatOn) Salawat.next(now).let { exact(ctx, it, pi(ctx, RC_SALAWAT, KIND_SALAWAT, at = it)) }

        // Refresh the date in the bar and widgets after midnight
        val refreshPi = pi(ctx, RC_REFRESH, KIND_REFRESH)
        // Time of the automatic appearance switch (dark/light) so widgets and the bar switch on time
        val switches = if (s.autoTheme) listOf(today, today.plusDays(1))
            .flatMap { d -> listOf(atMinute(d, s.darkFrom), atMinute(d, s.darkTo)) }.filter { it > now } else emptyList()
        // End of the 20-minute "time since the adhan" display, so the bar and widgets go back to the countdown then.
        // (Its start needs nothing extra: every prayer's own alarm already refreshes them when the time begins.)
        val elapsedEnd = listOfNotNull(PrayerDisplay.of(s, now).elapsedEndsAt)
        val refreshAt = (switches + elapsedEnd + atMinute(today.plusDays(1), 1) + (now + 15 * 60_000L)).min()
        // The system may deliver this inexact alarm up to ~10 minutes late, which is fine for the date and theme but would leave
        // the elapsed display running well past 20 minutes; so only that refresh (at most once per prayer) is exact.
        if (elapsedEnd.firstOrNull() == refreshAt) {
            try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, refreshAt, refreshPi) }
            catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, refreshAt, refreshPi) }
        } else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, refreshAt, refreshPi)

        Notifier.updateBar(ctx, s)
        Widgets.updateAll(ctx, s)
    }

    fun snoozeKahf(ctx: Context) {
        val at = System.currentTimeMillis() + 60 * 60_000L
        exact(ctx, at, pi(ctx, RC_KAHF_SNOOZE, KIND_KAHF, at = at))
    }
}
