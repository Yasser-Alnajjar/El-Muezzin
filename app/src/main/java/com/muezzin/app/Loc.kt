package com.muezzin.app

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

/** Gets the location through the system location manager (GPS), without Google services or internet. */
object Loc {
    @SuppressLint("MissingPermission")
    fun fetch(ctx: Context, onResult: (Location?) -> Unit) {
        val lm = ctx.getSystemService(LocationManager::class.java)
        val active = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val last = (active + LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null) return onResult(last)
        val provider = active.firstOrNull() ?: return onResult(null)
        LocationManagerCompat.getCurrentLocation(lm, provider, null as android.os.CancellationSignal?, ContextCompat.getMainExecutor(ctx),
            androidx.core.util.Consumer<Location?> { onResult(it) })
    }
}
