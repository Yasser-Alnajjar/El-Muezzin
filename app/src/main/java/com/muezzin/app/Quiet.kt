package com.muezzin.app

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager

/**
 * كتم الموبايل لمدة محدودة (للمسجد). يحتاج صلاحية "عدم الإزعاج" مرة واحدة.
 * نحفظ وضع الرنين السابق ونرجعه بعد المدة، أو عند الضغط على "إلغاء الصمت"، أو عند إعادة التشغيل.
 */
object Quiet {
    const val MINUTES = 30
    const val ID_QUIET = 310
    private const val RC_END = 410

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("quiet", Context.MODE_PRIVATE)

    fun granted(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    private fun endIntent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, RC_END, Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_QUIET_END),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** يكتم الموبايل ٣٠ دقيقة. يرجع false لو الصلاحية غير ممنوحة. */
    fun start(ctx: Context): Boolean {
        if (!granted(ctx)) return false
        val audio = ctx.getSystemService(AudioManager::class.java)
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        // لو كان الكتم شغّالاً بالفعل نبقي على الوضع الأصلي المحفوظ
        if (p.getLong("until", 0) <= now) p.edit().putInt("prev", audio.ringerMode).apply()
        val until = now + MINUTES * 60_000L
        p.edit().putLong("until", until).apply()
        runCatching { audio.ringerMode = AudioManager.RINGER_MODE_SILENT }
        Scheduler.exact(ctx, until, endIntent(ctx))
        Notifier.quiet(ctx, until)
        return true
    }

    /** يرجّع وضع الرنين السابق ويلغي الإشعار والمنبّه. */
    fun restore(ctx: Context) {
        val p = prefs(ctx)
        if (p.getLong("until", 0) == 0L) return
        val audio = ctx.getSystemService(AudioManager::class.java)
        // لا نغيّر شيئاً لو المستخدم غيّر الوضع بنفسه أثناء الكتم
        if (granted(ctx) && audio.ringerMode == AudioManager.RINGER_MODE_SILENT)
            runCatching { audio.ringerMode = p.getInt("prev", AudioManager.RINGER_MODE_NORMAL) }
        p.edit().clear().apply()
        ctx.getSystemService(AlarmManager::class.java).cancel(endIntent(ctx))
        ctx.getSystemService(NotificationManager::class.java).cancel(ID_QUIET)
    }

    /** بعد إعادة التشغيل: نكمل المدة المتبقية أو نرجّع الصوت لو انتهت. */
    fun onBoot(ctx: Context) {
        val until = prefs(ctx).getLong("until", 0)
        if (until == 0L) return
        if (until > System.currentTimeMillis()) {
            Scheduler.exact(ctx, until, endIntent(ctx)); Notifier.quiet(ctx, until)
        } else restore(ctx)
    }
}
