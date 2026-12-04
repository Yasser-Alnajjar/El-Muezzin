package com.muezzin.app

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager

/**
 * Silences the phone for a limited time (for the mosque) using the ringer mode only. The app never calls a
 * Do Not Disturb API. With Do Not Disturb access it uses SILENT; without it, VIBRATE (which needs no access).
 * We save the previous ringer mode and restore it after the duration, when "Cancel silence"
 * is pressed, or after a reboot.
 *
 * What Android does by itself (AOSP ZenModeHelper.RingerModeDelegate, AudioService.setRingerModeExternal):
 * - Since Android 7, an app may only move the ringer into or out of SILENT with Notification Policy Access,
 *   otherwise setRingerMode throws a SecurityException. Without the access we fall back to VIBRATE.
 * - Since Android 9, setting the ringer to SILENT while Do Not Disturb is off makes Android turn on Do Not Disturb
 *   (priority only) itself, and setting it back to NORMAL or VIBRATE makes Android turn it off. Apps can't opt out.
 * - While the user's own Do Not Disturb is on, Android already reports the ringer as SILENT, so the saved mode is
 *   SILENT and restoring changes nothing: the user's Do Not Disturb is left as it was.
 */
object Quiet {
    /** Default silence duration in minutes. */
    const val DEFAULT_MINUTES = 30
    /** The ready-made durations offered in settings (the rest is a custom duration). */
    val PRESETS = listOf(10, 20, 30, 60)
    /** Limits of a custom duration. */
    const val MIN_MINUTES = 5
    const val MAX_MINUTES = 12 * 60
    const val ID_QUIET = 310
    private const val RC_END = 410

    /** The active silence session; cleared when the sound is restored. */
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("quiet", Context.MODE_PRIVATE)
    /** The chosen duration. A separate file so ending a silence session never resets it. Read synchronously by notifications and receivers. */
    private fun settings(ctx: Context) = ctx.getSharedPreferences("quiet_settings", Context.MODE_PRIVATE)

    fun clamp(minutes: Int) = minutes.coerceIn(MIN_MINUTES, MAX_MINUTES)

    /** How long the "Silent" button keeps the phone silent, in minutes. */
    fun minutes(ctx: Context) = clamp(settings(ctx).getInt("minutes", DEFAULT_MINUTES))

    fun setMinutes(ctx: Context, minutes: Int) { settings(ctx).edit().putInt("minutes", clamp(minutes)).apply() }

    /** e.g. "30 minutes", "an hour", "2 hours and 15 minutes" in Arabic. */
    fun label(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        val hours = when (h) { 0 -> null; 1 -> "ساعة"; 2 -> "ساعتين"; in 3..10 -> Fmt.ar("$h ساعات"); else -> Fmt.ar("$h ساعة") }
        val mins = when (m) { 0 -> null; 1 -> "دقيقة"; 2 -> "دقيقتين"; in 3..10 -> Fmt.ar("$m دقائق"); else -> Fmt.ar("$m دقيقة") }
        return listOfNotNull(hours, mins).joinToString(" و")
    }

    fun granted(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    /** True while the app itself is keeping the phone silent (the "Silent" notification button). */
    fun active(ctx: Context) = prefs(ctx).getLong("until", 0) > System.currentTimeMillis()

    private fun endIntent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, RC_END, Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_QUIET_END),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /**
     * The mode a session switches to: SILENT with Do Not Disturb access, otherwise VIBRATE. Android lets any app move
     * the ringer between NORMAL and VIBRATE; only moving into or out of SILENT needs the access, and only SILENT makes
     * Android turn on Do Not Disturb by itself.
     */
    fun target(granted: Boolean) = if (granted) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_VIBRATE

    /** Change the ringer only to make it quieter (NORMAL > VIBRATE > SILENT); never make it louder or leave SILENT. */
    fun shouldSilence(current: Int, target: Int) = target < current

    /**
     * Put the saved mode back only if the ringer is still the mode the session set (the user didn't change it) and that
     * is not already the saved mode. While the user's Do Not Disturb is on the ringer reads SILENT, so a VIBRATE session
     * never touches it.
     */
    fun shouldRestore(current: Int, used: Int, prev: Int) = current == used && prev != used

    /**
     * Silences the phone for the chosen duration, counted from now: SILENT with Do Not Disturb access, otherwise VIBRATE.
     * The ringer mode from before the session is saved once and never overwritten while a session exists (pressing again
     * restarts the countdown, and a session whose restore is still pending keeps its saved mode). The end alarm always
     * uses the same PendingIntent, so it replaces any earlier one.
     */
    fun start(ctx: Context) {
        val audio = ctx.getSystemService(AudioManager::class.java)
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val e = p.edit()
        if (!p.contains("prev")) e.putInt("prev", audio.ringerMode)
        val mode = target(granted(ctx))
        val until = now + minutes(ctx) * 60_000L
        e.putInt("mode", mode).putLong("until", until).commit()
        if (shouldSilence(audio.ringerMode, mode)) runCatching { audio.ringerMode = mode }
        Scheduler.exact(ctx, until, endIntent(ctx))
        Notifier.quiet(ctx, until)
    }

    /**
     * Restores the saved ringer mode (normal, vibrate or silent) and cancels the notification and alarm. Safe to call
     * any number of times: after the first successful call there is no session and it does nothing.
     * Only the ringer is set back; if Android turned on Do Not Disturb because of SILENT, Android turns it off.
     */
    fun restore(ctx: Context) {
        val p = prefs(ctx)
        if (p.getLong("until", 0) == 0L) return
        val audio = ctx.getSystemService(AudioManager::class.java)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val prev = p.getInt("prev", AudioManager.RINGER_MODE_NORMAL)
        // Sessions from before the vibrate fallback have no "mode" and were always SILENT
        val used = p.getInt("mode", AudioManager.RINGER_MODE_SILENT)
        // Leaving SILENT needs Do Not Disturb access; without it Android refuses, so there is nothing to retry
        val canLeave = used != AudioManager.RINGER_MODE_SILENT || granted(ctx)
        if (canLeave && shouldRestore(audio.ringerMode, used, prev)) {
            for (i in 0 until 3) {
                runCatching { audio.ringerMode = prev }
                if (audio.ringerMode == prev) break
                if (i < 2) Thread.sleep(300)
            }
            // Android ignored the change (e.g. the app was in the background): keep the session so the next chance
            // (opening the app, the next alarm, a reboot) restores the sound instead of leaving the phone silent for good
            if (audio.ringerMode == used) return
        }
        p.edit().clear().commit()
        ctx.getSystemService(AlarmManager::class.java).cancel(endIntent(ctx))
        nm.cancel(ID_QUIET)
    }

    /** Safety net: if the duration ended and the alarm never fired for any reason, restore the sound. */
    fun restoreIfExpired(ctx: Context) {
        val until = prefs(ctx).getLong("until", 0)
        if (until != 0L && until <= System.currentTimeMillis()) QuietService.end(ctx)
    }

    /** After a reboot: continue the remaining duration, or restore the sound if it has ended. */
    fun onBoot(ctx: Context) {
        val until = prefs(ctx).getLong("until", 0)
        if (until == 0L) return
        if (until > System.currentTimeMillis()) {
            Scheduler.exact(ctx, until, endIntent(ctx)); Notifier.quiet(ctx, until)
        } else QuietService.end(ctx)
    }
}
