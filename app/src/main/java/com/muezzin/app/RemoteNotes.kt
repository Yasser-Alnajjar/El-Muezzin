package com.muezzin.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Release notes of the update on offer, fetched from the repo (`release-notes/note-X-Y-Zv.md` at the release's own tag)
 * so users see what's new BEFORE installing. Completely independent of the APK check/download/install flow:
 * nothing here throws into it, and an update can always be installed whatever happens to the notes.
 */
object RemoteNotes {
    sealed interface Status {
        data object Loading : Status
        data class Ready(val notes: ReleaseNotes) : Status
        /** The repo has no notes file for this release (a real 404): remembered, not asked again. */
        data object Missing : Status
        /** A temporary failure (network, 403, 429, 5xx, unreadable file): not remembered; retried later. */
        data object Failed : Status
    }

    data class Entry(val version: String, val status: Status)

    /** The state of the notes of the release currently on offer. */
    private val _entry = MutableStateFlow<Entry?>(null)
    val entry: StateFlow<Entry?> = _entry

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var inFlight: String? = null
    private var lastFailure = 0L
    private const val RETRY_MS = 60_000L

    /**
     * Makes sure the notes of [a] are loaded (or loading). Safe to call from several screens at once:
     * one request per version, results shared through [entry]. Does nothing without the release's real tag.
     */
    fun ensure(ctx: Context, a: Updater.State.Available) {
        if (a.tag.isBlank() || !VERSION.matches(a.version)) return
        val v = a.version
        synchronized(lock) {
            if (inFlight == v) return
            val cur = _entry.value
            if (cur?.version == v) {
                when (cur.status) {
                    is Status.Ready, Status.Missing, Status.Loading -> return
                    Status.Failed -> if (System.currentTimeMillis() - lastFailure < RETRY_MS) return
                }
            }
            inFlight = v
            _entry.value = Entry(v, Status.Loading)
        }
        val app = ctx.applicationContext
        scope.launch {
            val outcome = try {
                NotesRepo(PrefsStore(app), ::httpGet).load(v, a.tag)
            } catch (e: Exception) {
                NotesRepo.Outcome.Temporary
            }
            synchronized(lock) {
                if (inFlight == v) inFlight = null
                // Drop the result if a different release has been put on offer in the meantime
                if (_entry.value?.version != v) return@synchronized
                _entry.value = Entry(v, when (outcome) {
                    is NotesRepo.Outcome.Found -> Status.Ready(outcome.notes)
                    NotesRepo.Outcome.Missing -> Status.Missing
                    NotesRepo.Outcome.Temporary -> { lastFailure = System.currentTimeMillis(); Status.Failed }
                })
            }
        }
    }

    /** No update on offer any more: forgets the stored notes. */
    fun clear(ctx: Context) {
        synchronized(lock) { _entry.value = null }
        PrefsStore(ctx.applicationContext).removeAllExcept(emptySet())
    }

    private val VERSION = Regex("""\d+\.\d+\.\d+""")

    internal fun fileFor(version: String) = "note-${version.replace('.', '-')}v.md"

    /** The Contents API URL of the notes file at [tag] (the release's real tag, never rebuilt from the version). */
    internal fun urlFor(version: String, tag: String) =
        "${Updater.REPO_API}/contents/release-notes/${fileFor(version)}?ref=${URLEncoder.encode(tag, "UTF-8")}"

    private fun httpGet(url: String): NotesRepo.Reply {
        var c: HttpURLConnection? = null
        return try {
            c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("Accept", "application/vnd.github.raw+json")
            c.setRequestProperty("User-Agent", "El-Muezzin")
            val code = c.responseCode
            NotesRepo.Reply(code, if (code in 200..299) c.inputStream.bufferedReader().readText() else null)
        } catch (e: IOException) {
            NotesRepo.Reply(-1, null)
        } finally {
            c?.disconnect()
        }
    }

    internal class PrefsStore(ctx: Context) : NotesRepo.Store {
        private val p = ctx.getSharedPreferences("release_notes", Context.MODE_PRIVATE)
        override fun get(key: String): String? = p.getString(key, null)
        override fun put(key: String, value: String) { p.edit().putString(key, value).apply() }
        override fun removeAllExcept(keep: Set<String>) {
            val e = p.edit()
            p.all.keys.filter { it !in keep }.forEach { e.remove(it) }
            e.apply()
        }
    }
}

/** The fetch-and-cache rules, kept free of Android so they can be unit-tested. */
internal class NotesRepo(private val store: Store, private val get: (url: String) -> Reply) {
    interface Store {
        fun get(key: String): String?
        fun put(key: String, value: String)
        fun removeAllExcept(keep: Set<String>)
    }

    /** [code] is the HTTP status, or -1 when there was no response at all (network error). */
    data class Reply(val code: Int, val body: String?)

    sealed interface Outcome {
        data class Found(val notes: ReleaseNotes) : Outcome
        data object Missing : Outcome
        data object Temporary : Outcome
    }

    /**
     * Notes of [version], fetched at [tag]. Cached by version: the Markdown on success, "missing" on a genuine 404.
     * Network errors, 403, 429, 5xx and unparsable content are temporary and never cached, so they can be retried.
     */
    fun load(version: String, tag: String): Outcome {
        val file = RemoteNotes.fileFor(version)
        val mdKey = "md_$version"
        val missingKey = "missing_$version"
        store.get(mdKey)?.let { md -> Changelog.parse(file, md)?.let { return Outcome.Found(it) } }
        if (store.get(missingKey) != null) return Outcome.Missing

        val r = get(RemoteNotes.urlFor(version, tag))
        return when {
            r.code in 200..299 -> {
                val md = r.body.orEmpty()
                val notes = Changelog.parse(file, md) ?: return Outcome.Temporary
                store.removeAllExcept(setOf(mdKey))   // only the release on offer is kept
                store.put(mdKey, md)
                Outcome.Found(notes)
            }
            r.code == 404 -> {
                store.removeAllExcept(setOf(missingKey))
                store.put(missingKey, "1")
                Outcome.Missing
            }
            else -> Outcome.Temporary
        }
    }
}
