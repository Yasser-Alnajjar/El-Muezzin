package com.muezzin.app

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * One continuous timeline over the files of a range (the ayahs, or whole-surah files), independent of Android so it can be
 * unit-tested. [durations] are the real lengths of the files in ms, in playback order; null = not known yet (the file is
 * still downloading, or not measured). The timeline is known only when every length is: until then [totalMs] is null and
 * no position is given, so nothing shows a wrong length. The boundaries between files stay: a global position maps back
 * to the file and the offset inside it.
 */
class RangeTimeline(durations: List<Long?>) {
    val count = durations.size
    /** Where each file starts on the timeline (and, at [count], the total); null while any length is unknown. */
    private val starts: LongArray? = if (durations.isEmpty() || durations.any { it == null || it <= 0 }) null
        else LongArray(durations.size + 1).also { s -> durations.forEachIndexed { i, d -> s[i + 1] = s[i] + d!! } }

    val known: Boolean get() = starts != null
    val totalMs: Long? get() = starts?.get(count)

    fun startOf(index: Int): Long? = starts?.takeIf { index in 0 until count }?.get(index)
    fun durationOf(index: Int): Long? = starts?.takeIf { index in 0 until count }?.let { it[index + 1] - it[index] }

    /** Elapsed time of the finished files before [index] plus [localMs] inside it (kept inside that file). */
    fun positionOf(index: Int, localMs: Long): Long? {
        val start = startOf(index) ?: return null
        return start + localMs.coerceIn(0L, durationOf(index)!!)
    }

    fun remainingMs(index: Int, localMs: Long): Long? = positionOf(index, localMs)?.let { totalMs!! - it }

    /** A place on the timeline: the file [index] and the offset [offsetMs] inside it. */
    data class Place(val index: Int, val offsetMs: Long)

    /**
     * The file holding [globalMs] and the offset inside it (clamped to the range). A position exactly on a boundary is the
     * start of the next file; the very end is the end of the last one.
     */
    fun locate(globalMs: Long): Place? {
        val s = starts ?: return null
        val g = globalMs.coerceIn(0L, s[count])
        if (g == s[count]) return Place(count - 1, s[count] - s[count - 1])
        var lo = 0; var hi = count - 1 // the last start <= g
        while (lo < hi) { val mid = (lo + hi + 1) ushr 1; if (s[mid] <= g) lo = mid else hi = mid - 1 }
        return Place(lo, g - s[lo])
    }
}

/**
 * A seek that landed in [item] at [offsetMs] before that file could start (it is paused, or still downloading). The offset
 * belongs to that file only: if the playback has to skip it (it cannot arrive), the next file starts from its beginning.
 */
data class PendingSeek(val item: AyahRef, val offsetMs: Long) {
    fun offsetFor(started: AyahRef): Long = if (started == item) offsetMs.coerceAtLeast(0) else 0L
}

/**
 * Measured lengths of one reciter's files, kept between runs: one line per file, "SSSAAA<TAB>size<TAB>ms" (ayah 000 = a
 * whole-surah file). An entry is used only while it still describes the file: when the file on the device has another
 * size (downloaded again from a changed source) the entry is outdated and the file is measured again. An entry for a
 * file not on the device (not downloaded yet, or deleted) is the length measured from this reciter's recording before,
 * so it is kept. Unreadable lines and lengths that are not positive are dropped; a missing or broken file is an empty cache.
 */
class DurationCache(private val file: File?) {
    private data class Entry(val size: Long, val ms: Long)
    private val entries = HashMap<String, Entry>()
    var dirty = false
        private set

    init {
        runCatching {
            file?.takeIf { it.exists() }?.readLines(Charsets.UTF_8)?.forEach { line ->
                val v = line.split('\t')
                val key = v.getOrNull(0)?.takeIf { KEY.matches(it) } ?: return@forEach
                val size = v.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0 } ?: return@forEach
                val ms = v.getOrNull(2)?.toLongOrNull()?.takeIf { it > 0 } ?: return@forEach
                entries[key] = Entry(size, ms)
            }
        }
    }

    /** The length of [ref]'s file, whose size on the device is [fileSize] (null = not on the device). Null when unknown or outdated. */
    fun get(ref: AyahRef, fileSize: Long?): Long? {
        val e = entries[key(ref)] ?: return null
        return if (fileSize == null || fileSize == e.size) e.ms else null
    }

    /** Records a measured length; ignored when it is not a usable measurement. */
    fun put(ref: AyahRef, fileSize: Long, ms: Long) {
        if (fileSize <= 0 || ms <= 0) return
        val e = Entry(fileSize, ms)
        if (entries.put(key(ref), e) != e) dirty = true
    }

    /** Writes the cache (to a temporary file first, so a crash never leaves half a cache). */
    fun save() {
        val f = file ?: return
        if (!dirty) return
        runCatching {
            f.parentFile?.mkdirs()
            val tmp = File(f.path + ".tmp")
            tmp.writeText(entries.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}\t${it.value.size}\t${it.value.ms}" }, Charsets.UTF_8)
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            dirty = false
        }
    }

    companion object {
        private val KEY = Regex("^\\d{6}$")
        fun key(r: AyahRef) = String.format(Locale.ROOT, "%03d%03d", r.surah, r.ayah)
    }
}

/**
 * The real lengths of the downloaded recitation files, for the continuous timeline. Lengths are measured once from the
 * file itself (its header, without decoding it), cached per reciter (see [DurationCache]), and replaced by the player's own
 * length when a file is opened. All file work runs on one background thread; results come back on the main thread.
 * The cache lives apart from the downloads (it is not a download and is not backed up), so deleting or listing the
 * downloads never sees it.
 */
object QuranDurations {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val caches = HashMap<String, DurationCache>() // used only on [io]

    private fun cache(ctx: Context, rec: String): DurationCache = caches.getOrPut(rec) {
        DurationCache(File(File(ctx.noBackupFilesDir, "quran_durations"), "r$rec.tsv"))
    }

    /**
     * The lengths of [items] (null where unknown): taken from the cache, and measured from the files on the device that
     * are not in it ([measure] = false: from the cache only). Calls [done] on the main thread.
     */
    fun lengths(ctx: Context, rec: String, items: List<AyahRef>, measure: Boolean, done: (List<Long?>) -> Unit) {
        val app = ctx.applicationContext
        io.execute {
            val lib = QuranAudioDownloads.library(app)
            val c = cache(app, rec)
            val out = items.map { ref ->
                val f = lib.file(rec, ref.surah, ref.ayah)
                val size = if (f.exists()) f.length() else null
                // Only a cache miss opens the file (a range can hold thousands of files)
                c.get(ref, size)
                    ?: if (measure && size != null && lib.isDone(rec, ref.surah, ref.ayah)) measureFile(f)?.also { c.put(ref, size, it) } else null
            }
            c.save()
            main.post { done(out) }
        }
    }

    /** The player opened [ref] and knows its real length: keep it (it replaces a measurement that differs). */
    fun record(ctx: Context, rec: String, ref: AyahRef, ms: Long) {
        if (ms <= 0) return
        val app = ctx.applicationContext
        io.execute {
            val f = QuranAudioDownloads.library(app).file(rec, ref.surah, ref.ayah)
            if (!f.exists()) return@execute
            cache(app, rec).apply { put(ref, f.length(), ms); save() }
        }
    }

    private fun measureFile(f: File): Long? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 }
        } finally { r.release() }
    }.getOrNull()
}
