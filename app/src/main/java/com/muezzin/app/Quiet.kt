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

    /** يرجّع وضع الرنين السابق ويلغي الإشعار والمنبّه. */
    fun restore(ctx: Context) {
        val p = prefs(ctx)
        if (p.getLong("until", 0) == 0L) return
        val audio = ctx.getSystemService(AudioManager::class.java)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (granted(ctx)) {
            val prev = p.getInt("prev", AudioManager.RINGER_MODE_NORMAL)
            val prevFilter = p.getInt("prevFilter", NotificationManager.INTERRUPTION_FILTER_ALL)
            // بعض الأجهزة تشغّل "عدم الإزعاج" مع الصامت، فلازم نرجّعه هو كمان وإلا يفضل الصوت مقفول
            val filterChanged = nm.currentInterruptionFilter != prevFilter
            // لا نغيّر شيئاً لو المستخدم غيّر الوضع بنفسه أثناء الكتم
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

    /** شبكة أمان: لو انتهت المدة ولم يصل المنبّه لأي سبب نرجّع الصوت. */
    fun restoreIfExpired(ctx: Context) {
        val until = prefs(ctx).getLong("until", 0)
        if (until != 0L && until <= System.currentTimeMillis()) restore(ctx)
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
