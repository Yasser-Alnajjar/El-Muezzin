package com.muezzin.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Anonymous installation count: sends a random installation id, the app version and "android" to
 * the analytics server (POST /api/register). No account, location or device identifier is sent.
 * It runs at most once per version: on first launch and again only after an update. A failed
 * attempt is simply retried the next time the app opens. Disabled when REGISTER_URL is empty.
 */
object Registration {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("registration", Context.MODE_PRIVATE)

    /** True when the stored report no longer matches this version (never reported, or the app was updated). */
    internal fun needsReport(reportedVersion: String?, current: String) = reportedVersion != current

    // Built by hand (all values are plain tokens) so it can be unit-tested without Android's JSON classes
    internal fun payload(installationId: String, appVersion: String): String {
        fun q(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        return "{\"installationId\":${q(installationId)},\"appVersion\":${q(appVersion)},\"platform\":\"android\"}"
    }

    /** A 2xx means recorded (201 new, 200 known). Anything else is retried on the next launch. */
    internal fun succeeded(status: Int) = status in 200..299

    /** The id is a random UUID created once and kept on the device; it is not derived from the hardware. */
    private fun installationId(ctx: Context): String {
        val p = prefs(ctx)
        p.getString("id", null)?.let { return it }
        return UUID.randomUUID().toString().also { p.edit().putString("id", it).apply() }
    }

    fun registerIfNeeded(ctx: Context) {
        val url = BuildConfig.REGISTER_URL
        if (url.isBlank()) return
        val app = ctx.applicationContext
        val version = BuildConfig.VERSION_NAME
        if (!needsReport(prefs(app).getString("reported_version", null), version)) return
        val body = payload(installationId(app), version)
        scope.launch {
            val ok = runCatching { post(url, body) }.getOrDefault(false)
            if (ok) prefs(app).edit().putString("reported_version", version).apply()
        }
    }

    private fun post(url: String, body: String): Boolean {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", "El-Muezzin")
            c.outputStream.use { it.write(body.toByteArray()) }
            succeeded(c.responseCode)
        } finally { c.disconnect() }
    }
}
