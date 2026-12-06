package com.muezzin.app

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * One recitation (an AlQuran Cloud audio edition). [id] is the edition identifier (e.g. "ar.husary"); [name] the Arabic
 * name. [kind] says how the CDN serves it: ayah by ayah, or only whole surahs.
 *
 * Downloads made before the switch to AlQuran Cloud are stored under a numeric id (see [legacy]); they stay on the device,
 * listed and playable, until the user deletes them, but nothing new is downloaded for them.
 */
data class Reciter(val id: String, val name: String, val nameEn: String?, val style: String?, val kind: Kind = Kind.AYAH) {
    enum class Kind { AYAH, SURAH }

    val styleAr: String? get() = when (style?.lowercase(Locale.ROOT)) {
        null, "" -> null
        "murattal" -> "مرتل"
        "mujawwad" -> "مجود"
        "muallim" -> "معلم"
        else -> style
    }
    /** The name with its style, unless the name already says it (e.g. "محمود خليل الحصري (المجود)"). */
    val label: String get() = styleAr?.takeUnless { st -> name.contains(st) || name.contains("ال$st") || name.contains("مجوَّد") }?.let { "$name ($it)" } ?: name

    /** Only whole surahs can be downloaded (the CDN has no per-ayah files for this edition). */
    val surahOnly: Boolean get() = kind == Kind.SURAH

    /** A download from the earlier provider (numeric id): kept and playable, never downloaded again. */
    val legacy: Boolean get() = id.all { it.isDigit() }

    /** Stored as tab-separated fields (no JSON library needed, and unit-testable on the JVM). */
    fun encode(): String = listOf(id, clean(name), clean(nameEn ?: ""), clean(style ?: ""), kind.name).joinToString("\t")

    companion object {
        /** Edition identifiers become folder names, so only these characters are accepted. */
        private val idRe = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$")
        fun validId(id: String) = idRe.matches(id) && id != "." && !id.contains("..")

        private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').trim()

        fun decode(raw: String?): Reciter? {
            if (raw.isNullOrBlank()) return null
            val v = raw.trim('\n').split('\t')
            val id = v.getOrNull(0)?.trim()?.takeIf { validId(it) } ?: return null
            val name = v.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
            val kind = Kind.entries.firstOrNull { it.name == v.getOrNull(4) } ?: Kind.AYAH
            return Reciter(id, name, v.getOrNull(2)?.takeIf { it.isNotBlank() }, v.getOrNull(3)?.takeIf { it.isNotBlank() }, kind)
        }
    }
}

/**
 * Product decision: Mishary Rashid Alafasy is permanently excluded from every reciter list, the preferred-reciter
 * setting and every download. Applied where data enters the app (API responses, the stored preference, the download
 * queue), not just hidden in the UI. Recordings already on the device are left untouched.
 *
 * Known ids: AlQuran Cloud editions ar.alafasy, ar.alafasy-2, ar.alafasy-surah, ar.misharyrashidalafasy (verified in
 * /v1/edition/format/audio on 2026-12-06) and the earlier provider's recitation 7. Any other edition of his is caught by
 * the identifier, the English name or the Arabic name, and his audio files by a CDN path segment naming him.
 */
object ReciterExclusion {
    val ids: Set<String> = setOf("7", "ar.alafasy", "ar.alafasy-2", "ar.alafasy-surah", "ar.misharyrashidalafasy")
    private val nameRe = Regex("afasy|عفاسي", RegexOption.IGNORE_CASE)
    private val pathRe = Regex("(^|/)[^/]*afasy[^/]*/", RegexOption.IGNORE_CASE)

    fun excludesId(id: String) = id in ids || nameRe.containsMatchIn(id)
    fun excludes(r: Reciter): Boolean =
        excludesId(r.id) || listOfNotNull(r.name, r.nameEn).any { nameRe.containsMatchIn(it.replace(Regex("[`'’]"), "")) }
    fun excludesUrl(url: String): Boolean = pathRe.containsMatchIn(url.replace(Regex("^https?://[^/]+", RegexOption.IGNORE_CASE), "").trimStart('/'))
}

/** Ayah number that stands for a whole-surah recording (one file for the surah) in [AudioLibrary] and the player. */
const val WHOLE_SURAH = 0

/**
 * What is downloaded for one reciter: surah number -> the ayah numbers on disk, the surahs held as one whole-surah file,
 * and the bytes they take.
 */
data class ReciterDownloads(
    val reciter: Reciter, val ayahs: Map<Int, Set<Int>>, val bytes: Long,
    /** Downloaded files that are no longer playable (ayah [WHOLE_SURAH] = a whole-surah file). Kept on disk; re-downloaded only after the user agrees. */
    val damaged: List<AyahRef> = emptyList(),
    val surahFiles: Set<Int> = emptySet()
) {
    fun complete(surah: Int) = surah in surahFiles || (ayahs[surah]?.size ?: 0) >= SURAHS[surah - 1].ayahs
    /** Surahs fully downloaded: every ayah, or the whole-surah file. */
    val fullSurahs: List<Int> get() = (ayahs.keys + surahFiles).filter { complete(it) }.distinct().sorted()
    /** What to play for a full surah: the single surah file, or every ayah in order. */
    fun playQueue(surah: Int): List<Int> = if (surah in surahFiles) listOf(WHOLE_SURAH) else (1..SURAHS[surah - 1].ayahs).toList()
    /** Ayahs downloaded in surahs that are not complete, in Quran order. */
    val singleAyahs: List<AyahRef> get() = ayahs.filterKeys { !complete(it) }.flatMap { (s, set) -> set.map { AyahRef(s, it) } }.sorted()
}

/**
 * The downloaded recitations on disk. The file system is the record: a final `.mp3` exists only after it was fully
 * downloaded and validated (it is written as `.part` first and renamed), so the library survives restarts, needs no
 * database, can never list a half-written file, and holds exactly one copy of each ayah per reciter.
 *
 *   root/r{id}/reciter.txt     the reciter's name and style as they were when first downloaded (kept when the preference changes)
 *   root/r{id}/SSSAAA.mp3      one ayah (e.g. 002255.mp3)
 *   root/r{id}/SSS.mp3         a whole surah, for reciters the CDN serves only by surah (e.g. 018.mp3)
 *   root/r{id}/SSS.urls        "ayah<TAB>source url" lines, so a changed audio URL can be detected later
 */
class AudioLibrary(val root: File) {
    fun dir(rec: String): File {
        require(Reciter.validId(rec)) { "bad reciter id" }
        return File(root, "r$rec")
    }
    /** One ayah, or the whole surah when [ayah] is [WHOLE_SURAH]. */
    fun file(rec: String, surah: Int, ayah: Int) = File(dir(rec),
        if (ayah == WHOLE_SURAH) String.format(Locale.ROOT, "%03d.mp3", surah) else String.format(Locale.ROOT, "%03d%03d.mp3", surah, ayah))
    private fun urlsFile(rec: String, surah: Int) = File(dir(rec), String.format(Locale.ROOT, "%03d.urls", surah))
    private fun metaFile(rec: String) = File(dir(rec), "reciter.txt")

    /** Marker written when a file that looked valid failed to play. */
    fun damagedMarker(rec: String, surah: Int, ayah: Int) = File(file(rec, surah, ayah).path + ".damaged")

    fun isDone(rec: String, surah: Int, ayah: Int) =
        AyahDownloader.isValidMp3(file(rec, surah, ayah)) && !damagedMarker(rec, surah, ayah).exists()

    /** The user downloaded this ayah but the file is no longer usable. It is never replaced without the user's consent. */
    fun isDamaged(rec: String, surah: Int, ayah: Int) = file(rec, surah, ayah).exists() && !isDone(rec, surah, ayah)

    /** Not on the device at all (never downloaded, or deleted by the user). */
    fun isMissing(rec: String, surah: Int, ayah: Int) = !file(rec, surah, ayah).exists()

    /** Records that a file failed to play, so the downloads screen can ask the user before downloading it again. */
    fun markDamaged(rec: String, surah: Int, ayah: Int) {
        if (file(rec, surah, ayah).exists()) runCatching { damagedMarker(rec, surah, ayah).createNewFile() }
    }

    /** Records the reciter's metadata the first time something of theirs is downloaded; never overwritten afterwards. */
    fun rememberReciter(r: Reciter) {
        val f = metaFile(r.id)
        if (f.exists()) return
        f.parentFile?.mkdirs()
        f.writeText(r.encode(), Charsets.UTF_8)
    }

    fun reciterOf(rec: String): Reciter? = metaFile(rec).takeIf { it.exists() }?.let { Reciter.decode(it.readText(Charsets.UTF_8)) }

    fun saveUrls(rec: String, surah: Int, urls: Map<Int, String>) {
        if (urls.isEmpty()) return
        val merged = loadUrls(rec, surah) + urls
        val f = urlsFile(rec, surah)
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.writeText(merged.toSortedMap().entries.joinToString("\n") { "${it.key}\t${it.value}" }, Charsets.UTF_8)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    fun loadUrls(rec: String, surah: Int): Map<Int, String> {
        val f = urlsFile(rec, surah)
        if (!f.exists()) return emptyMap()
        return f.readLines(Charsets.UTF_8).mapNotNull { l ->
            val v = l.split('\t'); val a = v.getOrNull(0)?.toIntOrNull(); val u = v.getOrNull(1)
            if (a != null && !u.isNullOrBlank()) a to u else null
        }.toMap()
    }

    private val nameRe = Regex("^(\\d{3})(\\d{3})\\.mp3$")
    private val surahRe = Regex("^(\\d{3})\\.mp3$")

    /** Everything on disk, grouped by reciter. A reciter folder without its metadata file is still listed (by number). */
    fun scan(): List<ReciterDownloads> {
        val dirs = root.listFiles { f -> f.isDirectory && f.name.startsWith("r") } ?: return emptyList()
        return dirs.mapNotNull { d ->
            val id = d.name.removePrefix("r").takeIf { Reciter.validId(it) } ?: return@mapNotNull null
            val map = HashMap<Int, MutableSet<Int>>()
            val damaged = ArrayList<AyahRef>()
            val whole = sortedSetOf<Int>()
            var bytes = 0L
            d.listFiles()?.forEach { f ->
                bytes += f.length()
                surahRe.matchEntire(f.name)?.let { m ->
                    val s = m.groupValues[1].toInt()
                    if (s in 1..SURAHS.size) { if (isDone(id, s, WHOLE_SURAH)) whole += s else damaged += AyahRef(s, WHOLE_SURAH) }
                    return@forEach
                }
                val m = nameRe.matchEntire(f.name) ?: return@forEach
                val s = m.groupValues[1].toInt(); val a = m.groupValues[2].toInt()
                if (s !in 1..SURAHS.size || a !in 1..SURAHS[s - 1].ayahs) return@forEach
                if (isDone(id, s, a)) map.getOrPut(s) { sortedSetOf() } += a else damaged += AyahRef(s, a)
            }
            if (map.isEmpty() && damaged.isEmpty() && whole.isEmpty()) null
            else ReciterDownloads(reciterOf(id) ?: Reciter(id, "قارئ ($id)", null, null), map, bytes, damaged.sorted(), whole)
        }.sortedBy { it.reciter.name }
    }

    /** Total bytes on disk under the library, unfinished `.part` files included. */
    fun totalBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // The two delete functions below are the ONLY way a downloaded recording leaves the device, and they are called
    // only from an explicit, confirmed user action. Sync, preference changes, updates and migrations never delete.

    fun deleteAyah(rec: String, surah: Int, ayah: Int) {
        file(rec, surah, ayah).delete()
        File(file(rec, surah, ayah).path + ".part").delete()
        damagedMarker(rec, surah, ayah).delete()
        prune(rec)
    }

    fun deleteSurah(rec: String, surah: Int) {
        for (a in 0..SURAHS[surah - 1].ayahs) {
            file(rec, surah, a).delete(); File(file(rec, surah, a).path + ".part").delete(); damagedMarker(rec, surah, a).delete()
        }
        urlsFile(rec, surah).delete()
        prune(rec)
    }

    /** Removes the reciter's folder once no recording of theirs is left. */
    private fun prune(rec: String) {
        val d = dir(rec)
        val left = d.listFiles()?.any { nameRe.matches(it.name) || surahRe.matches(it.name) || it.name.endsWith(".part") } ?: false
        if (!left) d.deleteRecursively()
    }
}

/** Downloads one audio file with resume (HTTP Range), a free-space check and validation before it is marked complete. */
object AyahDownloader {
    /** The URL no longer serves this file (expired or moved): fetch fresh metadata and try again. */
    class ExpiredUrl(code: Int) : IOException("http $code")
    class InsufficientStorage : IOException("storage")
    /** Retrying later may work (network, server error, truncated transfer). */
    class Retryable(msg: String) : IOException(msg)
    /** The server answered with something that is not an mp3. */
    class Invalid(msg: String) : IOException(msg)
    /** The destination holds a damaged earlier download: replacing it needs the user's permission. */
    class NeedsConsent : IOException("damaged file needs consent")

    /** Keep this much free on top of the file itself. */
    const val SPACE_MARGIN = 8L * 1024 * 1024

    private val locks = ConcurrentHashMap<String, Any>()

    /** An mp3 starts with an ID3 tag or an MPEG audio frame sync. */
    fun looksLikeMp3(head: ByteArray, n: Int): Boolean {
        if (n >= 3 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) return true
        return n >= 2 && (head[0].toInt() and 0xFF) == 0xFF && (head[1].toInt() and 0xE0) == 0xE0
    }

    fun isValidMp3(f: File): Boolean {
        if (!f.isFile || f.length() < 128) return false
        val b = ByteArray(3)
        val n = runCatching { f.inputStream().use { it.read(b) } }.getOrDefault(-1)
        return looksLikeMp3(b, n)
    }

    /**
     * Brings [dest] to a complete, valid file. Returns false when it was already there (nothing downloaded).
     * A partial download is left as `dest.part` so the next attempt continues where this one stopped.
     * An existing file is never replaced automatically: a valid one is kept as it is, and a damaged one (unreadable, or
     * marked by the player) is replaced only when [replaceDamaged] says the user agreed; otherwise [NeedsConsent].
     */
    fun download(
        url: String, dest: File,
        open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
        freeSpace: (File) -> Long = { it.usableSpace },
        onBytes: (Long) -> Unit = {},
        replaceDamaged: Boolean = false
    ): Boolean = synchronized(locks.getOrPut(dest.absolutePath) { Any() }) {
        val marker = File(dest.path + ".damaged")
        if (isValidMp3(dest) && !marker.exists()) return false
        if (dest.exists() && !replaceDamaged) throw NeedsConsent()
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        val have = if (part.exists()) part.length() else 0L
        val c = try { open(URL(url)) } catch (e: IOException) { throw Retryable(e.message ?: "open") }
        try {
            c.connectTimeout = 20_000; c.readTimeout = 30_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("Accept", "audio/mpeg, */*")
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            val code = try { c.responseCode } catch (e: IOException) { throw Retryable(e.message ?: "connect") }
            when {
                code == 416 -> { part.delete(); throw Retryable("range") } // the partial file no longer matches: start over next time
                code == 401 || code == 403 || code == 404 || code == 410 -> throw ExpiredUrl(code)
                code == 429 || code >= 500 -> throw Retryable("http $code")
                code != 200 && code != 206 -> throw Invalid("http $code")
            }
            val type = c.contentType?.lowercase(Locale.ROOT) ?: ""
            if (type.startsWith("text/") || type.contains("html") || type.contains("json")) throw Invalid("type $type")
            val append = code == 206 && have > 0
            val total: Long = if (code == 206) {
                c.getHeaderField("Content-Range")?.substringAfter('/')?.trim()?.toLongOrNull() ?: -1L
            } else c.contentLengthLong
            val remaining = if (total > 0) total - (if (append) have else 0L) else -1L
            val free = freeSpace(dest.parentFile ?: dest)
            val needed = (if (remaining > 0) remaining else 0L) + SPACE_MARGIN
            if (free < needed) throw InsufficientStorage()
            try {
                c.inputStream.use { input ->
                    FileOutputStream(part, append).use { out ->
                        val buf = ByteArray(32 * 1024)
                        var written = 0L
                        while (true) {
                            if (Thread.currentThread().isInterrupted) throw Retryable("interrupted")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n); written += n; onBytes(written)
                        }
                        out.fd.sync()
                    }
                }
            } catch (e: IOException) {
                if (e is Retryable || e is Invalid) throw e
                // Writing failed: ENOSPC shows up as an IOException mentioning the space
                if ((e.message ?: "").contains("ENOSPC") || (e.message ?: "").contains("No space", true)) throw InsufficientStorage()
                throw Retryable(e.message ?: "read")
            }
            if (total > 0 && part.length() != total) {
                if (part.length() > total) part.delete()
                throw Retryable("short ${part.length()}/$total")
            }
            if (!isValidMp3(part)) { part.delete(); throw Invalid("not mp3") }
            // Only reached when dest is absent, or damaged and the user agreed to replace it
            if (!part.renameTo(dest)) { dest.delete(); if (!part.renameTo(dest)) throw Retryable("rename") }
            marker.delete()
            true
        } finally { c.disconnect() }
    }
}
