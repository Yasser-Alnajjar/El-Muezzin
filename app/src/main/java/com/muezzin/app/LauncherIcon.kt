package com.muezzin.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Switches the home-screen icon (and the launch splash color) to match the chosen color theme via launcher aliases. */
object LauncherIcon {
    private fun alias(t: ColorTheme) = when (t) {
        ColorTheme.NIGHT -> ".LauncherNight"
        ColorTheme.SAND -> ".LauncherSand"
        ColorTheme.EMERALD -> ".LauncherEmerald"
    }

    fun apply(ctx: Context, theme: ColorTheme) {
        val pm = ctx.packageManager
        fun cn(t: ColorTheme) = ComponentName(ctx.packageName, "com.muezzin.app" + alias(t))
        val target = cn(theme)
        val state = pm.getComponentEnabledSetting(target)
        // DEFAULT means the manifest value: only the Night alias is enabled there
        if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && theme == ColorTheme.NIGHT)) return
        // Enable the new entry first so the app never has zero launcher entries
        pm.setComponentEnabledSetting(target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        ColorTheme.values().filter { it != theme }.forEach {
            pm.setComponentEnabledSetting(cn(it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}
