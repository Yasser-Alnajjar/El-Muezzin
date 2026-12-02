package com.muezzin.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app updates from GitHub Releases. The network is touched only when the user opens "About"
 * (version check) or taps "Update now" (APK download); the rest of the app stays fully offline.
 */
object Updater {
    private const val LATEST_URL = "https://api.github.com/repos/Yasser-Alnajjar/El-Muezzin/releases/latest"
    const val ACTION_INSTALL_RESULT = "com.muezzin.app.INSTALL_RESULT"

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val version: String, val code: Int, val apkUrl: String, val size: Long) : State
        data class Downloading(val progress: Float) : State
        data object Installing : State
        data class Error(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    // A separate scope so a download isn't cancelled when the screen is left
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun currentCode(ctx: Context): Int =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt() }.getOrDefault(0)

    fun check(ctx: Context) {
        val s = _state.value
        if (s is State.Checking || s is State.Downloading || s is State.Installing) return
        _state.value = State.Checking
        val app = ctx.applicationContext
        scope.launch {
            _state.value = try {
                val json = JSONObject(httpGet(LATEST_URL))
                val tag = json.getString("tag_name")                      // e.g. v1.0.57
                val code = tag.substringAfterLast('.').toIntOrNull() ?: 0 // the run number = versionCode
                val assets = json.getJSONArray("assets")
                var apk: JSONObject? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.getString("name").endsWith(".apk")) { apk = a; break }
                }
                if (code > currentCode(app) && apk != null)
                    State.Available(tag.removePrefix("v"), code, apk.getString("browser_download_url"), apk.optLong("size"))
                else State.UpToDate
            } catch (e: Exception) {
                State.Error("تعذّر التحقق من التحديث. تأكد من الاتصال بالإنترنت.")
            }
        }
    }

    fun install(ctx: Context, a: State.Available) {
        if (_state.value is State.Downloading || _state.value is State.Installing) return
        _state.value = State.Downloading(0f)
        val app = ctx.applicationContext
        scope.launch {
            var session: PackageInstaller.Session? = null
            val installer = app.packageManager.packageInstaller
            var id = -1
            try {
                val conn = open(a.apkUrl)
                val total = if (a.size > 0) a.size else conn.contentLengthLong
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                if (total > 0) params.setSize(total)
                id = installer.createSession(params)
                session = installer.openSession(id)
                // Stream the download straight into the install session (no temp file)
                session.openWrite("update.apk", 0, total.coerceAtLeast(-1)).use { out ->
                    conn.inputStream.use { inp ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPct) { lastPct = pct; _state.value = State.Downloading(pct / 100f) }
                            }
                        }
                        session.fsync(out)
                    }
                }
                _state.value = State.Installing
                val intent = Intent(app, InstallResultReceiver::class.java).setAction(ACTION_INSTALL_RESULT)
                val pending = PendingIntent.getBroadcast(app, id, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                session.commit(pending.intentSender)
            } catch (e: Exception) {
                runCatching { session?.abandon() }
                _state.value = State.Error("فشل تحميل التحديث. جرّب مرة تانية.")
            } finally {
                runCatching { session?.close() }
            }
        }
    }

    internal fun fail(msg: String) { _state.value = State.Error(msg) }
    internal fun reset() { _state.value = State.Idle }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "El-Muezzin")
        c.instanceFollowRedirects = true
        if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
        return c
    }

    private fun httpGet(url: String): String {
        val c = open(url)
        return try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
    }
}

/** Receives the installer's result: shows the system confirmation dialog or reports a failure. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.reset()
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.reset() // the user cancelled
            else -> Updater.fail("تعذّر تثبيت التحديث.")
        }
    }
}
