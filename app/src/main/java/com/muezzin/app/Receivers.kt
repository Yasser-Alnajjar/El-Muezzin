package com.muezzin.app

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

fun BroadcastReceiver.async(ctx: Context, block: suspend (AppSettings) -> Unit) {
    val result = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            block(Store(ctx).get())
        } finally {
            result.finish()
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACTION_KAHF_DONE -> {
                ctx.getSystemService(NotificationManager::class.java).cancel(Notifier.ID_KAHF); return
            }
            ACTION_BAR_DISMISSED -> {
                async(ctx) { Notifier.updateBar(ctx, it) }; return
            }
            ACTION_PRAYED -> {
                val p = intent.getStringExtra(Scheduler.EXTRA_PRAYER)?.let { runCatching { Prayer.valueOf(it) }.getOrNull() }
                val date = intent.getStringExtra(EXTRA_DATE)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                    ?: java.time.LocalDate.now()
                if (p != null) {
                    ctx.stopService(Intent(ctx, AdhanService::class.java))
                    ctx.getSystemService(NotificationManager::class.java).cancel(Notifier.prayerId(p))
                    val result = goAsync()
                    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                        try { Store(ctx).markPrayer(date, p) } finally { result.finish() }
                    }
                }
                return
            }
            ACTION_QUIET -> {
                ctx.stopService(Intent(ctx, AdhanService::class.java))
                QuietService.start(ctx); return
            }
            ACTION_QUIET_END -> { QuietService.end(ctx); return }
            ACTION_KAHF_SNOOZE -> {
                ctx.getSystemService(NotificationManager::class.java).cancel(Notifier.ID_KAHF)
                Scheduler.snoozeKahf(ctx); return
            }
        }
        Quiet.restoreIfExpired(ctx)
        val prayer = intent.getStringExtra(Scheduler.EXTRA_PRAYER)
            ?.let { runCatching { Prayer.valueOf(it) }.getOrNull() }
        val kind = intent.getIntExtra(Scheduler.EXTRA_KIND, Scheduler.KIND_PRAYER)
        if (kind == Scheduler.KIND_PRAYER || kind == Scheduler.KIND_REMINDER) Health.recordFired(ctx)

        // If the clock changed and the alarm arrives long after or before its time, don't play an adhan or reminder retroactively
        val at = intent.getLongExtra(Scheduler.EXTRA_AT, 0L)
        var stale = at > 0 && kotlin.math.abs(System.currentTimeMillis() - at) > Scheduler.MAX_OFF_MS

        // The same alert (same kind, prayer and time) must never fire twice. An alarm that arrives a few ms before its time
        // makes scheduleAll pick the same time again, which would play the adhan / reminder a second time.
        if (!stale && at > 0) {
            val key = "last_$kind${prayer ?: ""}"
            val prefs = ctx.getSharedPreferences("fired", Context.MODE_PRIVATE)
            if (kotlin.math.abs(prefs.getLong(key, 0L) - at) < DUPLICATE_WINDOW_MS) stale = true
            else prefs.edit().putLong(key, at).commit()
        }

        async(ctx) { s ->
            if (!stale) when (kind) {
                Scheduler.KIND_PRAYER -> if (prayer != null) {
                    when (s.prayers.getValue(prayer).mode) {
                        // During a phone call: a silent notification only, and no adhan afterwards when the call ends
                        AlertMode.ADHAN -> when (CallGuard.atPrayerTime(CallGuard.inCall(ctx))) {
                            CallGuard.Start.PLAY_ADHAN -> ContextCompat.startForegroundService(
                                ctx, Intent(ctx, AdhanService::class.java).putExtra(Scheduler.EXTRA_PRAYER, prayer.name)
                            )
                            CallGuard.Start.SILENT_NOTICE -> Notifier.duringCall(ctx, prayer)
                        }
                        AlertMode.VIBRATE -> Notifier.prayer(ctx, prayer, vibrate = true)
                        AlertMode.SILENT -> Notifier.prayer(ctx, prayer, vibrate = false)
                    }
                }
                Scheduler.KIND_REMINDER -> if (prayer != null)
                    Notifier.reminder(ctx, prayer, s.prayers.getValue(prayer).reminder)
                Scheduler.KIND_FRIDAY -> Notifier.friday(ctx, s.fridayMinutes)
                Scheduler.KIND_KAHF -> Notifier.kahf(ctx)
                Scheduler.KIND_SUHOOR -> if (s.suhoorOn) {
                    val fajr = PrayerCalc.occurrences(s, Prayer.FAJR).first { it > System.currentTimeMillis() }
                    // Only before a Ramadan fast (never the night before Eid), even if the Ramadan dates changed since it was set
                    if (Ramadan.isRamadan(PrayerCalc.dateOf(fajr), s)) Notifier.suhoor(ctx, fajr)
                }
                Scheduler.KIND_QIYAM -> if (s.qiyamOn) Notifier.qiyam(ctx)
                Scheduler.KIND_AZKAR_MORNING -> if (s.morningOn) Notifier.azkar(ctx, AzkarReminder.Kind.MORNING)
                Scheduler.KIND_AZKAR_EVENING -> if (s.eveningOn) Notifier.azkar(ctx, AzkarReminder.Kind.EVENING)
                Scheduler.KIND_SALAWAT -> if (s.salawatOn) Notifier.salawat(ctx)
            }
            Scheduler.scheduleAll(ctx, s)
        }
    }

    companion object {
        const val ACTION_KAHF_DONE = "com.muezzin.app.KAHF_DONE"
        const val ACTION_KAHF_SNOOZE = "com.muezzin.app.KAHF_SNOOZE"
        const val ACTION_BAR_DISMISSED = "com.muezzin.app.BAR_DISMISSED"
        const val ACTION_PRAYED = "com.muezzin.app.PRAYED"
        const val ACTION_QUIET = "com.muezzin.app.QUIET"
        const val ACTION_QUIET_END = "com.muezzin.app.QUIET_END"
        const val EXTRA_DATE = "date"
        /** The computed prayer time shifts by a few ms between calls, so the same alert is matched by a window, not an exact time. */
        private const val DUPLICATE_WINDOW_MS = 60_000L
    }
}

/** Reschedules after a reboot, a time/timezone change, or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Health.onReset(ctx)
        Quiet.onBoot(ctx)
        async(ctx) { Scheduler.scheduleAll(ctx, it); WirdRepository.of(ctx).syncAll() }
    }
}
