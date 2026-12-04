package com.muezzin.app

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/**
 * App health check: the app verifies by itself everything that affects the adhan arriving on time,
 * without the user confirming anything. The strongest signal is the "missed alarm": we save the time of the nearest alarm we scheduled,
 * and if its time passed and no alarm actually fired, then the system (or the manufacturer) is blocking the app in the background.
 */
object Health {
    private fun p(ctx: Context) = ctx.getSharedPreferences("health", Context.MODE_PRIVATE)
    private const val GRACE_MS = 3 * 60_000L
    /** A missed-alarm warning expires after 12 hours so an old incident does not stay on screen forever. */
    private const val MISSED_TTL_MS = 12 * 3600_000L

    // ---------- Actual alarm monitoring ----------

    /** Called before rescheduling: if the scheduled alarm's time passed and nobody received it, we record it as missed. */
    fun checkMissed(ctx: Context) {
        val sp = p(ctx)
        val next = sp.getLong("next_at", 0L)
        val fired = sp.getLong("last_fired", 0L)
        if (next > 0 && System.currentTimeMillis() - next > GRACE_MS && fired < next - 60_000L) {
            sp.edit().putLong("missed_at", next).apply()
        }
    }

    fun recordNext(ctx: Context, at: Long) { p(ctx).edit().putLong("next_at", at).apply() }

    /** A prayer or reminder alarm actually arrived: the app wakes in the background, so we clear any old warning. */
    fun recordFired(ctx: Context) {
        val now = System.currentTimeMillis()
        val e = p(ctx).edit().putLong("last_fired", now)
        if (p(ctx).getLong("missed_at", 0L) in 1 until now) e.remove("missed_at")
        e.apply()
    }

    /** After boot, a time change, or an app update: the system itself clears alarms, so this is not evidence of a problem. */
    fun onReset(ctx: Context) { p(ctx).edit().remove("next_at").apply() }

    fun missedAt(ctx: Context) = p(ctx).getLong("missed_at", 0L)

    // ---------- System state ----------

    class Status(
        val notifOn: Boolean,
        val exactOk: Boolean,
        val batteryExempt: Boolean,
        val bgRestricted: Boolean,
        val standbyRestricted: Boolean,
        val missed: Boolean,
        val autostartOff: Boolean,
        val channelOk: Boolean,
        val volumePct: Int,
        val ringerNormal: Boolean,
        val quietActive: Boolean,
        val quiet: Boolean
    ) {
        /** The system restricts the app in the background (battery settings or an alarm that was really missed). Autostart is only a hint: reading it is unreliable. */
        val restricted get() = bgRestricted || standbyRestricted || missed
        val volumeOk get() = volumePct > 0
    }

    fun status(ctx: Context): Status {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val am = ctx.getSystemService(AlarmManager::class.java)
        val audio = ctx.getSystemService(AudioManager::class.java)
        val ch = nm.getNotificationChannel(Notifier.CH_PRAYER_REMINDER)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return Status(
            notifOn = NotificationManagerCompat.from(ctx).areNotificationsEnabled(),
            exactOk = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms(),
            batteryExempt = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName),
            bgRestricted = Build.VERSION.SDK_INT >= 28 && ctx.getSystemService(ActivityManager::class.java).isBackgroundRestricted,
            standbyRestricted = Build.VERSION.SDK_INT >= 28 && runCatching {
                ctx.getSystemService(UsageStatsManager::class.java).appStandbyBucket >= UsageStatsManager.STANDBY_BUCKET_RESTRICTED
            }.getOrDefault(false),
            missed = missedAt(ctx).let { it > 0 && System.currentTimeMillis() - it < MISSED_TTL_MS },
            autostartOff = Oem.autostartAllowed(ctx) == false,
            channelOk = ch == null || (ch.importance >= NotificationManager.IMPORTANCE_DEFAULT && ch.sound != null &&
                Notifier.isStableSoundUri(ch.sound.toString())),
            volumePct = audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max,
            // Silence that this app started itself (the "Silent" notification button) is not a problem: it ends by itself
            ringerNormal = Quiet.active(ctx) || (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
                nm.currentInterruptionFilter <= NotificationManager.INTERRUPTION_FILTER_ALL),
            quietActive = Quiet.active(ctx),
            quiet = Quiet.granted(ctx)
        )
    }

    /** Things that actually prevent the adhan or reminder from working (not just improvements). Shown in the global banner. */
    fun blocking(ctx: Context): List<String> {
        val s = status(ctx)
        return buildList {
            if (!s.notifOn) add("الإشعارات مقفولة")
            if (!s.exactOk) add("المنبّهات الدقيقة غير مسموحة")
            if (s.restricted) add("النظام بيقيّد التطبيق في الخلفية")
            if (!s.ringerNormal) add("الموبايل على الصامت أو عدم الإزعاج")
            if (!s.volumeOk) add("صوت الميديا صفر")
            if (!s.channelOk) add("تنبيه \"اقترب موعد الأذان\" مكتوم")
        }
    }
}

/** Manufacturers that kill background apps more aggressively than stock Android, and where their settings live. */
object Oem {
    private val m = Build.MANUFACTURER.lowercase()

    /** The manufacturer's name in Arabic if it is known to kill apps, otherwise null. */
    val label: String? = when {
        m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> "شاومي"
        m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> "أوبو أو ريلمي"
        m.contains("vivo") || m.contains("iqoo") -> "فيفو"
        m.contains("samsung") -> "سامسونج"
        m.contains("huawei") || m.contains("honor") -> "هواوي أو هونر"
        m.contains("tecno") || m.contains("infinix") || m.contains("itel") || m.contains("transsion") -> "تكنو أو إنفينكس"
        else -> null
    }

    /**
     * Only Xiaomi allows reading the "autostart" state programmatically (AppOps code 10008).
     * true = allowed, false = blocked, null = unknown (another device or a different version).
     */
    fun autostartAllowed(ctx: Context): Boolean? {
        if (!(m.contains("xiaomi") || m.contains("redmi") || m.contains("poco"))) return null
        return runCatching {
            val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = AppOpsManager::class.java
                .getMethod("checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java)
                .invoke(ops, 10008, Process.myUid(), ctx.packageName) as Int
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrNull()
    }

    private val screens = listOf(
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
        "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.samsung.android.lool" to "com.samsung.android.sm.ui.battery.BatteryActivity",
        "com.transsion.phonemaster" to "com.cyin.himgr.autostart.AutoStartActivity"
    )

    /** Opens the manufacturer's screen if it exists on the device, otherwise the app settings page. */
    fun openSettings(ctx: Context) {
        val pm = ctx.packageManager
        val hit = screens.map { Intent().setComponent(ComponentName(it.first, it.second)) }
            .firstOrNull { pm.resolveActivity(it, 0) != null }
        val intent = hit ?: Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
