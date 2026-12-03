package com.muezzin.app

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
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

    /** The newer version we know about (persisted); drives the badges without opening the Updates page. */
    private val _pending = MutableStateFlow<State.Available?>(null)
    val pending: StateFlow<State.Available?> = _pending

    /** Set when a notification is tapped, so the app opens the Updates page. */
    val openRequest = MutableStateFlow(false)

    // A separate scope so a download isn't cancelled when the screen is left
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private const val JOB_ID = 7001
    private const val RECHECK_MS = 3 * 60 * 60_000L

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("updater", Context.MODE_PRIVATE)

    fun currentCode(ctx: Context): Int =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt() }.getOrDefault(0)

    /** Called when the app opens: restores the known update (for the badge), refreshes it if stale, and schedules background checks. */
    fun start(ctx: Context) {
        val p = prefs(ctx)
        val code = p.getInt("code", 0)
        if (code > currentCode(ctx)) {
            val a = State.Available(p.getString("version", "") ?: "", code, p.getString("url", "") ?: "", p.getLong("size", 0))
            _pending.value = a
            if (_state.value is State.Idle) _state.value = a
        } else {
            p.edit().remove("code").apply()
            _pending.value = null
        }
        if (System.currentTimeMillis() - p.getLong("last_check", 0) > RECHECK_MS) check(ctx, silent = true)
        runCatching { scheduleBackground(ctx) }
    }

    private fun scheduleBackground(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java)
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(ctx, UpdateJobService::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(12 * 60 * 60_000L)
                .setPersisted(true)
                .build()
        )
    }

    /** Fetches the latest release; returns it if it's newer than this build, otherwise null. Throws on network errors. */
    private fun fetchNewer(ctx: Context): State.Available? {
        val json = JSONObject(httpGet(LATEST_URL))
        val tag = json.getString("tag_name")                      // e.g. v1.0.57
        val code = codeFromTag(tag)
        val assets = json.getJSONArray("assets")
        var apk: JSONObject? = null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.getString("name").endsWith(".apk")) { apk = a; break }
        }
        return if (code > currentCode(ctx) && apk != null)
            State.Available(tag.removePrefix("v"), code, apk.getString("browser_download_url"), apk.optLong("size"))
        else null
    }

    /** v1.0.57 -> 57, v1.1.0 -> 10100: the same rule the build workflow uses for versionCode. */
    internal fun codeFromTag(tag: String): Int {
        val parts = tag.removePrefix("v").split('.').map { it.toIntOrNull() ?: return 0 }
        if (parts.size != 3) return 0
        return Changelog.codeFor(parts[0], parts[1], parts[2])
    }

    private fun remember(ctx: Context, a: State.Available?) {
        val e = prefs(ctx).edit().putLong("last_check", System.currentTimeMillis())
        if (a != null) e.putInt("code", a.code).putString("version", a.version).putString("url", a.apkUrl).putLong("size", a.size)
        else e.remove("code")
        e.apply()
        _pending.value = a
    }

    /** [silent]: a background refresh from app launch, which doesn't flip the Updates page into "checking". */
    fun check(ctx: Context, silent: Boolean = false) {
        val s = _state.value
        if (s is State.Checking || s is State.Downloading || s is State.Installing) return
        if (!silent) _state.value = State.Checking
        val app = ctx.applicationContext
        scope.launch {
            try {
                val a = fetchNewer(app)
                remember(app, a)
                // The user can already see this one in the app, so no notification for it
                if (a != null) prefs(app).edit().putInt("notified", a.code).apply()
                _state.value = a ?: State.UpToDate
            } catch (e: Exception) {
                if (!silent) _state.value = State.Error("تعذّر التحقق من التحديث. تأكد من الاتصال بالإنترنت.")
            }
        }
    }

    /** Background job: checks and, once per new version, notifies the user. */
    internal fun backgroundCheck(ctx: Context) {
        try {
            val a = fetchNewer(ctx)
            remember(ctx, a)
            if (a != null && a.code > prefs(ctx).getInt("notified", 0)) {
                prefs(ctx).edit().putInt("notified", a.code).apply()
                Notifier.update(ctx, a.version)
            }
        } catch (_: Exception) {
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

/** Periodic background check for a new version. */
class UpdateJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            Updater.backgroundCheck(applicationContext)
            jobFinished(params, false)
        }.start()
        return true
    }
    override fun onStopJob(params: JobParameters) = true
}
