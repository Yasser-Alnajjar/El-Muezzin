package com.muezzin.app

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager

/**
 * Silences the phone for a limited time (for the mosque). Needs the "Do Not Disturb" permission once.
 * We save the previous ringer mode and restore it after the duration, when "Cancel silence" is pressed, or after a reboot.
 */
object Quiet {
    const val MINUTES = 30
    const val ID_QUIET = 310
    private const val RC_END = 410

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("quiet", Context.MODE_PRIVATE)

    fun granted(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    /** True while the app itself is keeping the phone silent (the "Silent for 30 minutes" button). */
    fun active(ctx: Context) = prefs(ctx).getLong("until", 0) > System.currentTimeMillis()

    private fun endIntent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, RC_END, Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_QUIET_END),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** Silences the phone for 30 minutes. Returns false if the permission is not granted. */
    fun start(ctx: Context): Boolean {
        if (!granted(ctx)) return false
        val audio = ctx.getSystemService(AudioManager::class.java)
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        // If silence is already active, keep the originally saved mode
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (p.getLong("until", 0) <= now) p.edit()
            .putInt("prev", audio.ringerMode)
            .putInt("prevFilter", nm.currentInterruptionFilter).apply()
        val until = now + MINUTES * 60_000L
        p.edit().putLong("until", until).commit()
        runCatching { audio.ringerMode = AudioManager.RINGER_MODE_SILENT }
        Scheduler.exact(ctx, until, endIntent(ctx))
        Notifier.quiet(ctx, until)
        return true
    }

    /** Restores the previous ringer mode and cancels the notification and alarm. */
    fun restore(ctx: Context) {
        val p = prefs(ctx)
        if (p.getLong("until", 0) == 0L) return
        val audio = ctx.getSystemService(AudioManager::class.java)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (granted(ctx)) {
            val prev = p.getInt("prev", AudioManager.RINGER_MODE_NORMAL)
            val prevFilter = p.getInt("prevFilter", NotificationManager.INTERRUPTION_FILTER_ALL)
            // Some devices turn on "Do Not Disturb" along with silent, so restore that too or the sound stays off
            val filterChanged = nm.currentInterruptionFilter != prevFilter
            // Change nothing if the user changed the mode themselves during silence
            if (audio.ringerMode == AudioManager.RINGER_MODE_SILENT || filterChanged) {
                repeat(3) { i ->
                    runCatching {
                        if (nm.currentInterruptionFilter != prevFilter) nm.setInterruptionFilter(prevFilter)
                        if (audio.ringerMode != prev) audio.ringerMode = prev
                    }
                    if (audio.ringerMode == prev && nm.currentInterruptionFilter == prevFilter) return@repeat
                    if (i < 2) Thread.sleep(300)
                }
            }
        }
        p.edit().clear().commit()
        ctx.getSystemService(AlarmManager::class.java).cancel(endIntent(ctx))
        nm.cancel(ID_QUIET)
    }

    /** Safety net: if the duration ended and the alarm never fired for any reason, restore the sound. */
    fun restoreIfExpired(ctx: Context) {
        val until = prefs(ctx).getLong("until", 0)
        if (until != 0L && until <= System.currentTimeMillis()) restore(ctx)
    }

    /** After a reboot: continue the remaining duration, or restore the sound if it has ended. */
    fun onBoot(ctx: Context) {
        val until = prefs(ctx).getLong("until", 0)
        if (until == 0L) return
        if (until > System.currentTimeMillis()) {
            Scheduler.exact(ctx, until, endIntent(ctx)); Notifier.quiet(ctx, until)
        } else restore(ctx)
    }
}
