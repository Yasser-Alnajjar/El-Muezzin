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
            ACTION_KAHF_SNOOZE -> {
                ctx.getSystemService(NotificationManager::class.java).cancel(Notifier.ID_KAHF)
                Scheduler.snoozeKahf(ctx); return
            }
        }
        val prayer = intent.getStringExtra(Scheduler.EXTRA_PRAYER)
            ?.let { runCatching { Prayer.valueOf(it) }.getOrNull() }
        val kind = intent.getIntExtra(Scheduler.EXTRA_KIND, Scheduler.KIND_PRAYER)

        async(ctx) { s ->
            when (kind) {
                Scheduler.KIND_PRAYER -> if (prayer != null) {
                    when (s.prayers.getValue(prayer).mode) {
                        AlertMode.ADHAN -> ContextCompat.startForegroundService(
                            ctx, Intent(ctx, AdhanService::class.java).putExtra(Scheduler.EXTRA_PRAYER, prayer.name)
                        )
                        AlertMode.VIBRATE -> Notifier.prayer(ctx, prayer, vibrate = true)
                        AlertMode.SILENT -> Notifier.prayer(ctx, prayer, vibrate = false)
                    }
                }
                Scheduler.KIND_REMINDER -> if (prayer != null)
                    Notifier.reminder(ctx, prayer, s.prayers.getValue(prayer).reminder)
                Scheduler.KIND_FRIDAY -> Notifier.friday(ctx, s.fridayMinutes)
                Scheduler.KIND_KAHF -> Notifier.kahf(ctx)
                Scheduler.KIND_SUHOOR -> Notifier.suhoor(ctx, s.suhoorMinutes)
            }
            Scheduler.scheduleAll(ctx, s)
        }
    }

    companion object {
        const val ACTION_KAHF_DONE = "com.muezzin.app.KAHF_DONE"
        const val ACTION_KAHF_SNOOZE = "com.muezzin.app.KAHF_SNOOZE"
        const val ACTION_BAR_DISMISSED = "com.muezzin.app.BAR_DISMISSED"
    }
}

/** إعادة الجدولة بعد إعادة التشغيل أو تغيير الوقت/المنطقة الزمنية أو تحديث التطبيق. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        async(ctx) { Scheduler.scheduleAll(ctx, it) }
    }
}
