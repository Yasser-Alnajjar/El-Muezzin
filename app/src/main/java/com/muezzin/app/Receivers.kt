package com.muezzin.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private fun BroadcastReceiver.async(ctx: Context, block: suspend (AppSettings) -> Unit) {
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
        val prayer = runCatching { Prayer.valueOf(intent.getStringExtra(Scheduler.EXTRA_PRAYER)!!) }.getOrNull() ?: return
        val kind = intent.getIntExtra(Scheduler.EXTRA_KIND, Scheduler.KIND_ADHAN)
        if (kind == Scheduler.KIND_ADHAN) {
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, AdhanService::class.java).putExtra(Scheduler.EXTRA_PRAYER, prayer.name)
            )
        }
        async(ctx) { s ->
            if (kind == Scheduler.KIND_REMINDER) Notifier.reminder(ctx, prayer, s.prayers.getValue(prayer).reminder)
            Scheduler.scheduleAll(ctx, s)
        }
    }
}

/** إعادة الجدولة بعد إعادة التشغيل أو تغيير الوقت/المنطقة الزمنية أو تحديث التطبيق. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        async(ctx) { Scheduler.scheduleAll(ctx, it) }
    }
}
