package com.muezzin.app

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Starts or ends a silence session while the app is briefly a foreground service.
 *
 * Recent Android versions ("audio hardening": the CONTROL_AUDIO_PARTIAL app-op in foreground mode) silently ignore
 * AudioManager.setRingerMode from an app in the background, so the end alarm, a reboot or a notification button could
 * not restore the sound. A short service is enough to count as foreground. It is started from the notification
 * buttons, the end alarm (an alarm-clock alarm, allowed to start one) and boot; when Android refuses to start it, the
 * change runs directly and Quiet keeps the session to retry later.
 */
class QuietService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = Notifier.quietWorking(this)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                startForeground(ID_WORK, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            else startForeground(ID_WORK, n)
        }
        try {
            if (intent?.action == ACTION_START) Quiet.start(this) else Quiet.restore(this)
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    // A short service that runs out of time must stop, or the app is reported as not responding
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()
    @Deprecated("Android 14 calls this one")
    override fun onTimeout(startId: Int) = stopSelf()

    companion object {
        private const val ID_WORK = 311
        private const val ACTION_START = "start"
        private const val ACTION_END = "end"

        fun start(ctx: Context) = run(ctx, ACTION_START) { Quiet.start(ctx) }
        fun end(ctx: Context) = run(ctx, ACTION_END) { Quiet.restore(ctx) }

        private fun run(ctx: Context, action: String, direct: () -> Unit) {
            val ok = runCatching {
                ContextCompat.startForegroundService(ctx, Intent(ctx, QuietService::class.java).setAction(action))
            }.isSuccess
            if (!ok) direct()
        }
    }
}
