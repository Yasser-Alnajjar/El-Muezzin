package com.muezzin.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The wird's alarms on Android. One alarm per (wird, reminder number): the pair is the alarm's identity (it is in the
 * intent's data), so setting it again replaces it and a wird can never have two alarms for the same reminder.
 * It uses the app's existing exact-alarm path ([Scheduler.exact]: setAlarmClock, which needs no exact-alarm permission).
 */
class AndroidWirdAlarms(private val ctx: Context) : WirdAlarmBackend {
    private fun intent(wirdId: Long, slot: Int, at: Long = 0L) =
        Intent(ctx, WirdAlarmReceiver::class.java)
            .setData(Uri.parse("muezzin-wird://$wirdId/$slot"))
            .putExtra(WirdAlarmReceiver.EXTRA_ID, wirdId)
            .putExtra(WirdAlarmReceiver.EXTRA_SLOT, slot)
            .putExtra(Scheduler.EXTRA_AT, at)

    override fun set(wirdId: Long, slot: Int, at: Long) {
        Scheduler.exact(ctx, at, PendingIntent.getBroadcast(ctx, 0, intent(wirdId, slot, at), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    override fun cancel(wirdId: Long, slot: Int) {
        // NO_CREATE: only an alarm that exists is found (and cancelled); nothing is created just to be cancelled
        val pi = PendingIntent.getBroadcast(ctx, 0, intent(wirdId, slot), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        ctx.getSystemService(AlarmManager::class.java).cancel(pi)
        pi.cancel()
    }
}

/** The wording of a wird reminder. */
object WirdTexts {
    fun reminder(w: WirdEntity, done: Int): String {
        val left = WirdProgress.remaining(done, w.target)
        return when (w.kind) {
            WirdKind.QURAN -> "ورد اليوم: ${WirdUnits.label(w.unit, w.target)}. المتبقي ${WirdUnits.label(w.unit, left)}"
            WirdKind.ADHKAR -> "المتبقي ${Fmt.ar(left)} من ${Fmt.ar(w.target)} مرة"
        }
    }
}

/** A wird reminder fired. It posts one notification per wird (a later reminder replaces the earlier one) unless the wird is done for today. */
class WirdAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id < 0) return
        val slot = intent.getIntExtra(EXTRA_SLOT, 0)
        val at = intent.getLongExtra(Scheduler.EXTRA_AT, 0L)

        // Same rules as the other alerts: ignore an alarm that arrives long after or before its time (the clock changed),
        // and never fire the same reminder twice. The key includes the wird, so two wirds at the same time both fire.
        var skip = at > 0 && kotlin.math.abs(System.currentTimeMillis() - at) > Scheduler.MAX_OFF_MS
        if (!skip && at > 0) {
            val prefs = ctx.getSharedPreferences("wird_fired", Context.MODE_PRIVATE)
            val key = "w${id}_$slot"
            if (kotlin.math.abs(prefs.getLong(key, 0L) - at) < DUPLICATE_WINDOW_MS) skip = true
            else prefs.edit().putLong(key, at).commit()
        }

        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = WirdRepository.of(ctx)
                val w = repo.get(id)
                if (w != null && !skip && !w.paused) {
                    val done = repo.progressToday(id)?.done ?: 0
                    if (!WirdProgress.isComplete(done, w.target)) Notifier.wird(ctx, w.id, w.title, WirdTexts.reminder(w, done))
                }
                repo.syncAfterFire(id, at)
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        const val EXTRA_ID = "wird_id"
        const val EXTRA_SLOT = "wird_slot"
        private const val DUPLICATE_WINDOW_MS = 60_000L
    }
}
