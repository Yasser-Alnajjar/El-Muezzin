package com.muezzin.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Switches the home-screen icon and the launch splash to match the chosen color theme and appearance, via launcher aliases.
 * The system splash is drawn from the launched activity's manifest theme before any app code runs, so each color theme has three entries:
 * system (follows the device's light/dark setting through values-night colors), and fixed light and dark ones for when the user picked
 * Light or Dark (or the time-based automatic mode, which is pinned to whatever it resolved to when the app last ran).
 */
object LauncherIcon {
    private class Entry(val alias: String, val activity: Class<out MainActivity>, val enabledByDefault: Boolean = false)

    private fun entry(t: ColorTheme, dark: Boolean?): Entry = when (t) {
        ColorTheme.NIGHT -> when (dark) {
            null -> Entry(".LauncherNight", MainActivity::class.java, true)
            false -> Entry(".LauncherNightLight", MainActivityNightLight::class.java)
            true -> Entry(".LauncherNightDark", MainActivityNightDark::class.java)
        }
        ColorTheme.SAND -> when (dark) {
            null -> Entry(".LauncherSand", MainActivitySand::class.java)
            false -> Entry(".LauncherSandLight", MainActivitySandLight::class.java)
            true -> Entry(".LauncherSandDark", MainActivitySandDark::class.java)
        }
        ColorTheme.EMERALD -> when (dark) {
            null -> Entry(".LauncherEmerald", MainActivityEmerald::class.java)
            false -> Entry(".LauncherEmeraldLight", MainActivityEmeraldLight::class.java)
            true -> Entry(".LauncherEmeraldDark", MainActivityEmeraldDark::class.java)
        }
    }

    private val all: List<Entry> = ColorTheme.values().flatMap { t -> listOf(null, false, true).map { entry(t, it) } }

    private fun cn(ctx: Context, e: Entry) = ComponentName(ctx.packageName, "com.muezzin.app" + e.alias)

    private fun isEnabled(ctx: Context, e: Entry): Boolean {
        val s = ctx.packageManager.getComponentEnabledSetting(cn(ctx, e))
        return s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            (s == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && e.enabledByDefault)
    }

    /** [dark] is null to follow the device appearance, or the resolved light (false) / dark (true) appearance to pin the splash to. */
    fun apply(ctx: Context, theme: ColorTheme, dark: Boolean?) {
        val pm = ctx.packageManager
        val target = entry(theme, dark)
        val others = all.filter { it.alias != target.alias }
        if (isEnabled(ctx, target) && others.none { isEnabled(ctx, it) }) return
        // Enable the new entry first so the app never has zero launcher entries
        if (!isEnabled(ctx, target)) {
            pm.setComponentEnabledSetting(cn(ctx, target), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        }
        others.filter { isEnabled(ctx, it) }.forEach {
            pm.setComponentEnabledSetting(cn(ctx, it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }

    /** The activity class behind the currently enabled launcher entry, so in-app launches (widgets, notifications) get the same themed splash. */
    fun activityClass(ctx: Context): Class<out MainActivity> =
        all.firstOrNull { isEnabled(ctx, it) }?.activity ?: MainActivity::class.java
}
