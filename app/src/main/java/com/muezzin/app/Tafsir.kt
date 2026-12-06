package com.muezzin.app

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * A Tafsir book the app may offer. Only books listed in [TafsirCatalog] can be downloaded.
 * [deathHijri] is the author's year of death (AH), shown with the name and the basis for the licensing decision.
 */
data class TafsirBookInfo(val id: Int, val title: String, val author: String, val deathHijri: Int, val approxMb: Double)

/**
 * The Arabic Tafsir books offered for offline reading, all from Quranpedia's official dumps.
 *
 * Licensing decision (Quranpedia LICENSE.md, dump version 2026-12-01, and each dump's own `license` block): classical
 * tafsirs are "the shared heritage of the Muslim ummah; no one claims ownership of them", and Quranpedia's digitization
 * may be used freely inside apps; but "translations and contemporary works remain the intellectual property of their
 * respective authors and publishers", which Quranpedia's licence does not grant. So only classical works whose authors
 * died centuries ago are listed; other contemporary tafsirs (المختصر، المنتخب، السعدي، ابن عاشور، الشعراوي…) are left out
 * until the publisher's permission is obtained. Books Quranpedia withdrew are refused regardless.
 *
 * Exception, by the app owner's decision (2026-12-06): التفسير الميسر (Quranpedia book 2012, by the King Fahd Glorious
 * Quran Printing Complex) is included although it is a contemporary work. Quranpedia's licence does not cover it, so its
 * use rests on that decision and on the Complex's own terms, not on the Quranpedia licence.
 */
object TafsirCatalog {
    const val SOURCE = "الموسوعة القرآنية (Quranpedia)"
    const val SOURCE_URL = "https://quranpedia.net"

    val books: List<TafsirBookInfo> = listOf(
        TafsirBookInfo(2012, "التفسير الميسر", "مجمع الملك فهد لطباعة المصحف الشريف", 0, 0.6),
        TafsirBookInfo(272, "تفسير الجلالين", "جلال الدين المحلي وجلال الدين السيوطي", 911, 0.9),
        TafsirBookInfo(72, "الوجيز في تفسير الكتاب العزيز", "الواحدي", 468, 0.7),
        TafsirBookInfo(363, "تنوير المقباس من تفسير ابن عباس", "الفيروزآبادي", 817, 0.9),
        TafsirBookInfo(136, "تفسير القرآن العظيم", "ابن كثير", 774, 8.3),
        TafsirBookInfo(2, "معالم التنزيل", "البغوي", 516, 4.6),
        TafsirBookInfo(26, "مدارك التنزيل وحقائق التأويل", "النسفي", 710, 1.9),
        TafsirBookInfo(134, "تفسير السمعاني", "أبو المظفر السمعاني", 489, 1.9),
        TafsirBookInfo(319, "أنوار التنزيل وأسرار التأويل", "البيضاوي", 685, 2.3),
        TafsirBookInfo(345, "التسهيل لعلوم التنزيل", "ابن جزي", 741, 1.7),
        TafsirBookInfo(340, "زاد المسير في علم التفسير", "ابن الجوزي", 597, 4.5),
        TafsirBookInfo(4, "جامع البيان في تأويل آي القرآن", "الطبري", 310, 10.0),
        TafsirBookInfo(366, "الجامع لأحكام القرآن", "القرطبي", 671, 12.9),
        TafsirBookInfo(343, "فتح القدير", "الشوكاني", 1250, 9.4),
    )
    private val byId = books.associateBy { it.id }
    fun info(id: Int) = byId[id]
    fun allowed(id: Int) = id in byId
    /** Contemporary works included by the owner's decision (see above), not under Quranpedia's licence. */
    val ownerApproved: Set<Int> = setOf(2012)

    fun dumpName(id: Int) = "tafsir-book-$id.json.gz"
}

/**
 * Which ayah's commentary answers a request for [ayah]. Dumps key commentary by the ayah it is written under; when an
 * author explains several ayahs together, the later ones of the group have no entry of their own. They resolve to the
 * closest earlier ayah of the same surah that has one; null when nothing at or before [ayah] has any.
 */
object TafsirMapping {
    fun source(ayah: Int, hasEntry: (Int) -> Boolean): Int? {
        var a = ayah
        while (a >= 1) { if (hasEntry(a)) return a; a-- }
        return null
    }
}

/** Quranpedia stores commentary as light HTML (spans, <br />). The app shows plain text. */
object TafsirText {
    // Line breaks and block tags (the dumps use p, div, h3, hr, tables) become line breaks; table cells a space
    private val br = Regex("(?i)<br\\s*/?>|<hr\\s*/?>|</?(p|div|h\\d?|tr|li|table)(\\s[^>]*)?>")
    private val cell = Regex("(?i)</t[dh]\\s*>")
    private val tag = Regex("<[^>]*>")
    private val numeric = Regex("&#(x[0-9a-fA-F]+|[0-9]+);")
    private val named = mapOf("&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'", "&nbsp;" to " ")

    fun plain(html: String): String {
        var s = html.replace("\r", "").replace(br, "\n").replace(cell, " ").replace(tag, "")
        s = numeric.replace(s) { m ->
            val v = m.groupValues[1]
            val cp = if (v.startsWith("x")) v.drop(1).toIntOrNull(16) else v.toIntOrNull()
            if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
        }
        for ((k, v) in named) s = s.replace(k, v)
        // One line break between paragraphs: blank lines left by markup are dropped
        return s.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }
}

/** One file of the dump manifest (https://quranpedia.net/dumps/manifest.json). */
data class DumpFile(val name: String, val bookId: Int, val title: String, val bytes: Long, val builtAt: String, val sha256: String)

/** The parts of the manifest the app uses: the Tafsir book files with their checksums, and the withdrawn books. */
data class DumpManifest(val version: String, val tafsir: Map<Int, DumpFile>, val removed: Set<Int>, val removalNotice: String?) {
    companion object {
        private val shaRe = Regex("^[0-9a-f]{64}$")

        fun parse(body: String): DumpManifest {
            val o = JSONObject(body)
            val files = o.optJSONArray("files")
            val out = HashMap<Int, DumpFile>()
            if (files != null) for (i in 0 until files.length()) {
                val f = files.optJSONObject(i) ?: continue
                if (f.optString("section") != "tafsir_books") continue
                val id = f.optString("dataset").removePrefix("tafsir-book-").toIntOrNull() ?: continue
                val name = f.optString("name")
                val sha = f.optString("sha256").lowercase(Locale.ROOT)
                // The file name must be exactly the book's own dump, and the checksum a real SHA-256
                if (name != TafsirCatalog.dumpName(id) || !shaRe.matches(sha)) continue
                out[id] = DumpFile(name, id, f.optString("title"), f.optLong("bytes", -1), f.optString("built_at"), sha)
            }
            val (removed, notice) = parseRemoved(o)
            return DumpManifest(o.optString("version"), out, removed, notice)
        }

        /** The `removed_books` (manifest) or `removed` (/v1/changes) lists: book ids withdrawn for copyright reasons. */
        fun parseRemoved(o: JSONObject): Pair<Set<Int>, String?> {
            val arr = o.optJSONArray("removed_books") ?: o.optJSONArray("removed") ?: return emptySet<Int>() to null
            val ids = HashSet<Int>()
            var notice: String? = null
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val b = r.optJSONArray("books") ?: continue
                for (j in 0 until b.length()) b.optInt(j, -1).takeIf { it > 0 }?.let { ids += it }
                notice = r.optString("notice_ar").takeIf { it.isNotBlank() } ?: r.optString("notice").takeIf { it.isNotBlank() } ?: notice
            }
            return ids to notice
        }
    }
}

/**
 * /v1/changes?since=… (delta sync). [corrected] lists the ayahs whose commentary changed, per book; [truncated] means a
 * list hit the 1000-row cap, so a fresh dump is needed instead of per-ayah refetches.
 */
data class TafsirChanges(val until: String, val removed: Set<Int>, val removalNotice: String?, val corrected: Map<Int, Set<AyahRef>>, val truncated: Boolean) {
    companion object {
        private val refetchRe = Regex("/ayah/(\\d+)/(\\d+)/book/(\\d+)")

        fun parse(body: String): TafsirChanges {
            val o = JSONObject(body)
            val (removed, notice) = DumpManifest.parseRemoved(o)
            val c = o.optJSONObject("changes")?.optJSONObject("ayah_book_contents")
            val out = HashMap<Int, MutableSet<AyahRef>>()
            val rows = c?.optJSONArray("rows")
            if (rows != null) for (i in 0 until rows.length()) {
                val r = rows.optJSONObject(i) ?: continue
                val m = refetchRe.find(r.optString("refetch"))
                val s = m?.groupValues?.get(1)?.toIntOrNull() ?: r.optString("surah").toIntOrNull() ?: continue
                val a = m?.groupValues?.get(2)?.toIntOrNull() ?: r.optString("ayah").toIntOrNull() ?: continue
                val b = m?.groupValues?.get(3)?.toIntOrNull() ?: r.optString("book").toIntOrNull() ?: continue
                if (s in 1..SURAHS.size && a in 1..SURAHS[s - 1].ayahs) out.getOrPut(b) { HashSet() } += AyahRef(s, a)
            }
            return TafsirChanges(o.optString("until").take(10), removed, notice, out, c?.optBoolean("truncated", false) == true)
        }

        /** /v1/ayah/{s}/{a}/book/{id}: the commentary parts, only if the answer is for [bookId]. */
        fun parseAyahBook(body: String, bookId: Int): List<String>? {
            val o = JSONObject(body)
            if (o.optJSONObject("book")?.optInt("id", -1) != bookId) return null
            val arr = o.optJSONArray("content") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.optString("text")?.let { TafsirText.plain(it) }?.takeIf { it.isNotBlank() } }
        }
    }
}

/** The book's own metadata and licence, as carried inside its dump file (preserved with the imported text). */
data class TafsirMeta(
    val bookId: Int, val title: String, val author: String?, val authorFull: String?, val language: String?,
    val licenseVersion: String?, val license: String?, val publisher: String?
)

/** One stored paragraph of commentary. */
data class TafsirRow(val surah: Int, val ayah: Int, val part: Int, val text: String)

/** Where an import writes. Every call is one transaction, so an interrupted import loses at most the batch in flight. */
interface TafsirImportStore {
    /** Adds [rows] to [generation] and records that the first [processed] dump entries are done, atomically. */
    fun writeBatch(bookId: Int, generation: Int, rows: List<TafsirRow>, processed: Int)
}

/**
 * Streams a Quranpedia book dump (gzipped JSON: {license, book, schema, ayahs:[{surah, ayah, content:[{text,…}]}]}) into a
 * [TafsirImportStore] in batches, never holding the file in memory. [skip] entries already imported are passed over, so an
 * interrupted import continues where its last committed batch ended.
 */
object TafsirImporter {
    class Invalid(msg: String) : IOException(msg)
    class Cancelled : IOException("cancelled")

    const val BATCH = 200
    /** A book that explains fewer ayahs than this is not a real Tafsir dump. */
    const val MIN_ENTRIES = 100

    fun import(
        dump: File, bookId: Int, generation: Int, skip: Int, store: TafsirImportStore,
        onProgress: (Int) -> Unit = {}, cancelled: () -> Boolean = { false }
    ): Pair<TafsirMeta, Int> = GZIPInputStream(BufferedInputStream(FileInputStream(dump), 64 * 1024)).use {
        import(it, bookId, generation, skip, store, onProgress, cancelled)
    }

    fun import(
        input: InputStream, bookId: Int, generation: Int, skip: Int, store: TafsirImportStore,
        onProgress: (Int) -> Unit = {}, cancelled: () -> Boolean = { false }
    ): Pair<TafsirMeta, Int> {
        val r = JsonReader(InputStreamReader(input, Charsets.UTF_8))
        var meta: TafsirMeta? = null
        var licVersion: String? = null
        var licText: String? = null
        var processed = 0
        var withText = 0
        val batch = ArrayList<TafsirRow>(BATCH * 2)
        var inBatch = 0
        fun flush() {
            if (inBatch == 0) return
            store.writeBatch(bookId, generation, ArrayList(batch), processed)
            batch.clear(); inBatch = 0
            onProgress(processed)
        }
        try {
            r.beginObject()
            while (r.hasNext()) when (r.nextName()) {
                "license" -> {
                    r.beginObject()
                    while (r.hasNext()) when (r.nextName()) {
                        "version" -> licVersion = r.str()
                        "ar" -> licText = r.str()
                        "en" -> if (licText == null) licText = r.str() else r.skipValue()
                        else -> r.skipValue()
                    }
                    r.endObject()
                }
                "book" -> meta = readBook(r)
                "ayahs" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        if (cancelled()) throw Cancelled()
                        if (processed < skip) { r.skipValue(); processed++; continue }
                        val rows = readAyah(r)
                        processed++
                        if (rows.isNotEmpty()) { batch += rows; withText++; inBatch++ }
                        if (inBatch >= BATCH) flush()
                    }
                    r.endArray()
                }
                else -> r.skipValue()
            }
            r.endObject()
        } catch (e: IllegalStateException) {
            throw Invalid("malformed: ${e.message}")
        } catch (e: com.google.gson.JsonParseException) {
            throw Invalid("malformed: ${e.message}")
        } catch (e: NumberFormatException) {
            throw Invalid("malformed number")
        }
        val m = meta ?: throw Invalid("no book metadata")
        if (m.bookId != bookId) throw Invalid("dump is for book ${m.bookId}, not $bookId")
        if (m.language != null && m.language != "ar") throw Invalid("not Arabic: ${m.language}")
        flush()
        if (processed < MIN_ENTRIES) throw Invalid("only $processed entries")
        return m.copy(licenseVersion = licVersion, license = licText) to processed
    }

    private fun JsonReader.str(): String? = if (peek() == JsonToken.NULL) { nextNull(); null } else if (peek() == JsonToken.STRING || peek() == JsonToken.NUMBER) nextString() else { skipValue(); null }
    private fun JsonReader.int(): Int? = str()?.trim()?.toIntOrNull()

    private fun readBook(r: JsonReader): TafsirMeta {
        var id = -1; var name = ""; var author: String? = null; var authorFull: String? = null; var lang: String? = null; var nasher: String? = null
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "id" -> id = r.int() ?: -1
            "name" -> name = r.str() ?: ""
            "nasher" -> nasher = r.str()?.takeIf { it.isNotBlank() }
            "author" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                r.beginObject()
                while (r.hasNext()) when (r.nextName()) { "ar_name" -> author = r.str(); "full_name" -> authorFull = r.str(); else -> r.skipValue() }
                r.endObject()
            } else r.skipValue()
            "language" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                r.beginObject()
                while (r.hasNext()) if (r.nextName() == "code") lang = r.str() else r.skipValue()
                r.endObject()
            } else r.skipValue()
            else -> r.skipValue()
        }
        r.endObject()
        return TafsirMeta(id, name, author, authorFull, lang, null, null, nasher)
    }

    /** One `ayahs` element. Entries outside the Quran (bad surah/ayah) are dropped, never stored under a wrong ayah. */
    private fun readAyah(r: JsonReader): List<TafsirRow> {
        var s = -1; var a = -1
        val texts = ArrayList<String>()
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "surah" -> s = r.int() ?: -1
            "ayah" -> a = r.int() ?: -1
            "content" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                r.beginArray()
                while (r.hasNext()) {
                    if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); continue }
                    r.beginObject()
                    while (r.hasNext()) if (r.nextName() == "text") r.str()?.let { t -> TafsirText.plain(t).takeIf { it.isNotBlank() }?.let { texts += it } } else r.skipValue()
                    r.endObject()
                }
                r.endArray()
            } else r.skipValue()
            else -> r.skipValue()
        }
        r.endObject()
        if (s !in 1..SURAHS.size || a !in 1..SURAHS[s - 1].ayahs) return emptyList()
        return texts.mapIndexed { i, t -> TafsirRow(s, a, i, t) }
    }
}

/**
 * Downloads one dump file with resume (HTTP Range) and verifies its SHA-256 against the manifest before it may be imported.
 * The verified file is kept only until its import finishes; it is a cache, not the user's data.
 */
object DumpDownloader {
    class ChecksumMismatch : IOException("sha256 mismatch")
    class Retryable(msg: String) : IOException(msg)
    class Gone(code: Int) : IOException("http $code")
    class InsufficientStorage : IOException("storage")

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(f).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** True when [f] exists and matches [sha]. */
    fun verified(f: File, sha: String) = f.isFile && sha256(f).equals(sha, ignoreCase = true)

    /**
     * Brings [dest] to a complete file whose SHA-256 is [sha]. A partial download is kept as `dest.part` and resumed.
     * A finished download that fails the checksum is deleted (it is a temporary file) and [ChecksumMismatch] thrown,
     * so nothing unverified ever reaches the importer.
     */
    fun download(
        url: String, dest: File, sha: String,
        open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
        freeSpace: (File) -> Long = { it.usableSpace },
        onBytes: (done: Long, total: Long) -> Unit = { _, _ -> },
        stopped: () -> Boolean = { false }
    ) {
        if (verified(dest, sha)) return
        dest.delete()
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        val have = if (part.exists()) part.length() else 0L
        val c = try { open(URL(url)) } catch (e: IOException) { throw Retryable(e.message ?: "open") }
        try {
            c.connectTimeout = 20_000; c.readTimeout = 30_000
            c.setRequestProperty("Accept", "application/gzip, application/octet-stream, */*")
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            val code = try { c.responseCode } catch (e: IOException) { throw Retryable(e.message ?: "connect") }
            when {
                code == 416 -> { part.delete(); throw Retryable("range") }
                code == 404 || code == 410 -> throw Gone(code)
                code == 429 || code >= 500 -> throw Retryable("http $code")
                code != 200 && code != 206 -> throw Retryable("http $code")
            }
            val type = c.contentType?.lowercase(Locale.ROOT) ?: ""
            if (type.startsWith("text/html")) throw Retryable("type $type")
            val append = code == 206 && have > 0
            val total = if (code == 206) c.getHeaderField("Content-Range")?.substringAfter('/')?.trim()?.toLongOrNull() ?: -1L else c.contentLengthLong
            val remaining = if (total > 0) total - (if (append) have else 0L) else 0L
            if (freeSpace(dest.parentFile ?: dest) < remaining + 16L * 1024 * 1024) throw InsufficientStorage()
            try {
                c.inputStream.use { input ->
                    FileOutputStream(part, append).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var written = if (append) have else 0L
                        while (true) {
                            if (stopped() || Thread.currentThread().isInterrupted) throw Retryable("interrupted")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n); written += n; onBytes(written, total)
                        }
                        out.fd.sync()
                    }
                }
            } catch (e: IOException) {
                if (e is Retryable) throw e
                if ((e.message ?: "").contains("ENOSPC") || (e.message ?: "").contains("No space", true)) throw InsufficientStorage()
                throw Retryable(e.message ?: "read")
            }
            if (total > 0 && part.length() != total) {
                if (part.length() > total) part.delete()
                throw Retryable("short ${part.length()}/$total")
            }
            if (!sha256(part).equals(sha, ignoreCase = true)) { part.delete(); throw ChecksumMismatch() }
            if (!part.renameTo(dest)) throw Retryable("rename")
        } finally { c.disconnect() }
    }
}
