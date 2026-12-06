package com.muezzin.app

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream

class TafsirTest {

    // ---- Ayah-to-Tafsir mapping ----

    @Test fun anAyahWithItsOwnEntryMapsToItself() {
        assertEquals(255, TafsirMapping.source(255) { it in setOf(254, 255) })
    }

    @Test fun anAyahExplainedWithEarlierOnesMapsToTheClosestEarlierEntry() {
        // Ibn Kathir explains 2:122-123 together under 2:122 (the dump has no 2:123 entry)
        val has = setOf(121, 122, 124)
        assertEquals(122, TafsirMapping.source(123) { it in has })
        assertEquals(124, TafsirMapping.source(124) { it in has })
    }

    @Test fun nothingAtOrBeforeTheAyahMeansNoCommentary() {
        assertNull(TafsirMapping.source(3) { it >= 5 })
    }

    // ---- HTML in the dumps ----

    @Test fun commentaryHtmlBecomesPlainText() {
        val html = "<span class=\"book-ayah text-primary\">﴿الْحَمْد لِلَّهِ﴾</span> جُمْلَة خَبَرِيَّة<br />\r\nقَالَ &amp; قِيلَ<p>فقرة</p><table><tr><td>أ</td><td>ب</td></tr></table>&#1575;&nbsp;x"
        assertEquals("﴿الْحَمْد لِلَّهِ﴾ جُمْلَة خَبَرِيَّة\nقَالَ & قِيلَ\nفقرة\nأ ب\nا x", TafsirText.plain(html))
    }

    // ---- Manifest and delta sync ----

    private val sha = "54357a3c6c3650d1bdecdf99587c91c41f19370dc61be73255e38da632a494df"

    @Test fun manifestGivesTafsirFilesWithChecksumsAndWithdrawnBooks() {
        val m = DumpManifest.parse("""{"version":"2026-12-01","removed_books":[{"books":[206,284],"removed_at":"2026-11-30","reason":"copyright","notice_ar":"حُذفت"}],
            "files":[
              {"name":"tafsir-book-272.json.gz","dataset":"tafsir-book-272","section":"tafsir_books","title":"تفسير الجلالين","bytes":880000,"built_at":"2026-08-10T20:30:00+00:00","sha256":"$sha"},
              {"name":"tafsir-book-2.json.gz","dataset":"tafsir-book-2","section":"tafsir_books","title":"x","bytes":1,"built_at":"x","sha256":"not-a-sha"},
              {"name":"../tafsir-book-3.json.gz","dataset":"tafsir-book-3","section":"tafsir_books","title":"x","bytes":1,"built_at":"x","sha256":"$sha"},
              {"name":"asbab.json.gz","dataset":"asbab","section":"services","title":"x","bytes":1,"built_at":"x","sha256":"$sha"}]}""")
        assertEquals("2026-12-01", m.version)
        assertEquals(setOf(272), m.tafsir.keys)
        assertEquals(sha, m.tafsir[272]!!.sha256)
        assertEquals(setOf(206, 284), m.removed)
        assertEquals("حُذفت", m.removalNotice)
    }

    @Test fun changesListCorrectedAyahsPerBookAndWithdrawals() {
        val c = TafsirChanges.parse("""{"since":"2026-08-10","until":"2026-12-06T11:03:38+00:00","changes":{
            "ayah_book_contents":{"count":3,"truncated":false,"rows":[
              {"book":272,"surah":"2","ayah":255,"changed_at":"x","refetch":"/v1/ayah/2/255/book/272"},
              {"refetch":"/v1/ayah/1/1/book/136"},
              {"refetch":"/v1/ayah/1/99/book/136"}]},
            "books":{"count":0,"truncated":false,"rows":[]}},
            "removed":[{"books":[206],"removed_at":"2026-11-30","notice":"removed"}]}""")
        assertEquals("2026-12-06", c.until)
        assertEquals(setOf(AyahRef(2, 255)), c.corrected[272])
        assertEquals("an ayah outside the surah is ignored", setOf(AyahRef(1, 1)), c.corrected[136])
        assertEquals(setOf(206), c.removed)
        assertFalse(c.truncated)
    }

    @Test fun aSingleAyahRefetchIsAcceptedOnlyForItsBook() {
        val body = """{"book":{"id":272,"name":"تفسير الجلالين"},"content":[{"text":"<span>نص</span> مصحَّح"},{"text":"  "}]}"""
        assertEquals(listOf("نص مصحَّح"), TafsirChanges.parseAyahBook(body, 272))
        assertNull(TafsirChanges.parseAyahBook(body, 136))
    }

    // ---- Streaming import ----

    /** A dump in Quranpedia's format: [n] entries (surah 2 from ayah 1, a few with two parts) plus two invalid ones. */
    private fun dump(n: Int = 150, bookId: Int = 272, lang: String = "ar", bookLast: Boolean = false): ByteArray {
        // Ayahs in Quran order from 2:1 on (crossing into the following surahs)
        val refs = (2..SURAHS.size).asSequence().flatMap { s -> (1..SURAHS[s - 1].ayahs).asSequence().map { s to it } }.take(n).toList()
        val ayahs = refs.joinToString(",") { (s, a) ->
            val parts = if (a % 10 == 0) """[{"text":"أول $a","part":"1","page":1,"ayahs":"$a"},{"text":"ثان $a<br />سطر","part":"1","page":2,"ayahs":"$a"}]"""
                        else """[{"text":"تفسير الآية $a","part":"1","page":1,"ayahs":"$a"}]"""
            """{"surah":$s,"ayah":$a,"content":$parts}"""
        } + """,{"surah":115,"ayah":1,"content":[{"text":"x"}]},{"surah":1,"ayah":8,"content":[{"text":"x"}]},{"surah":3,"ayah":1,"content":[]}"""
        val book = """"book":{"id":$bookId,"name":"تفسير الجلالين","author":{"id":1,"ar_name":"المحلي","full_name":"جلال الدين المحلي"},"nasher":"دار","language":{"code":"$lang"}}"""
        val lic = """"license":{"source":"https://quranpedia.net","version":"2026-08-10","en":"English licence","ar":"الرخصة"}"""
        val body = if (bookLast) """{$lic,"schema":"x","ayahs":[$ayahs],$book}"""
                   else """{$lic,$book,"schema":"/v1/ayah/{surah}/{ayah}/book/$bookId","ayahs":[$ayahs]}"""
        return gzip(body.toByteArray(Charsets.UTF_8))
    }

    private fun gzip(b: ByteArray) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()

    /** In-memory import target; can be told to fail after some batches (the process dying mid-import). */
    private class MemStore(var failAfterBatches: Int = -1) : TafsirImportStore {
        val rows = LinkedHashMap<List<Int>, String>() // (gen, surah, ayah, part) -> text
        var processed = 0
        var batches = 0
        override fun writeBatch(bookId: Int, generation: Int, rows: List<TafsirRow>, processed: Int) {
            if (failAfterBatches >= 0 && batches >= failAfterBatches) throw IOException("killed")
            rows.forEach { this.rows[listOf(generation, it.surah, it.ayah, it.part)] = it.text }
            this.processed = processed
            batches++
        }
    }

    private fun importBytes(bytes: ByteArray, store: TafsirImportStore, bookId: Int = 272, skip: Int = 0) =
        TafsirImporter.import(java.util.zip.GZIPInputStream(ByteArrayInputStream(bytes)), bookId, 1, skip, store)

    @Test fun importsEveryAyahUnderItsSurahAndAyahWithMetadataAndLicence() {
        val store = MemStore()
        val (meta, processed) = importBytes(dump(), store)
        assertEquals(153, processed) // 150 valid entries + 3 invalid ones, all read
        assertEquals("تفسير الآية 1", store.rows[listOf(1, 2, 1, 0)])
        assertEquals("أول 10", store.rows[listOf(1, 2, 10, 0)])
        assertEquals("ثان 10\nسطر", store.rows[listOf(1, 2, 10, 1)])
        assertTrue("nothing outside the Quran is stored", store.rows.keys.none { it[1] == 115 || (it[1] == 1 && it[2] == 8) || it[1] == 3 })
        assertEquals(150 + 15, store.rows.size)
        assertEquals(272, meta.bookId)
        assertEquals("المحلي", meta.author)
        assertEquals("جلال الدين المحلي", meta.authorFull)
        assertEquals("2026-08-10", meta.licenseVersion)
        assertEquals("الرخصة", meta.license)
        assertEquals("دار", meta.publisher)
    }

    @Test fun metadataAfterTheAyahsIsStillChecked() {
        val store = MemStore()
        assertEquals(272, importBytes(dump(bookLast = true), store).first.bookId)
        try { importBytes(dump(bookId = 999, bookLast = true), MemStore()); fail("a dump for another book must be refused") } catch (e: TafsirImporter.Invalid) { }
    }

    @Test fun aDumpForAnotherBookOrLanguageOrTooSmallIsRefused() {
        try { importBytes(dump(bookId = 136), MemStore()); fail() } catch (e: TafsirImporter.Invalid) { }
        try { importBytes(dump(lang = "en"), MemStore()); fail() } catch (e: TafsirImporter.Invalid) { }
        try { importBytes(dump(n = 20), MemStore()); fail() } catch (e: TafsirImporter.Invalid) { }
    }

    @Test fun aTruncatedOrCorruptDumpIsRefused() {
        val whole = dump()
        val raw = java.util.zip.GZIPInputStream(ByteArrayInputStream(whole)).readBytes()
        val cut = gzip(raw.copyOf(raw.size / 2))
        try { importBytes(cut, MemStore()); fail() } catch (e: IOException) { }
        try { importBytes(gzip("{\"ayahs\":[{\"surah\":".toByteArray()), MemStore()); fail() } catch (e: IOException) { }
    }

    @Test fun anInterruptedImportResumesFromItsLastCommittedBatchWithoutLossOrDuplicates() {
        val bytes = dump(n = 700)
        val clean = MemStore().also { importBytes(bytes, it) }

        // The process dies after two committed batches
        val store = MemStore(failAfterBatches = 2)
        try { importBytes(bytes, store); fail("expected the simulated crash") } catch (e: IOException) { }
        assertEquals(2 * TafsirImporter.BATCH, store.processed)
        val committed = store.rows.size

        // Restart: continue after the checkpoint
        store.failAfterBatches = -1
        val (_, processed) = importBytes(bytes, store, skip = store.processed)
        assertEquals(703, processed)
        assertTrue(store.rows.size > committed)
        assertEquals("resumed import equals an uninterrupted one", clean.rows, store.rows)
    }

    @Test fun cancellingStopsTheImportWithoutCommittingAPartialBatch() {
        val store = MemStore()
        var calls = 0
        try {
            TafsirImporter.import(java.util.zip.GZIPInputStream(ByteArrayInputStream(dump(n = 700))), 272, 1, 0, store, cancelled = { ++calls > 300 })
            fail()
        } catch (e: TafsirImporter.Cancelled) { }
        assertEquals(TafsirImporter.BATCH, store.processed)
        assertEquals(store.rows.keys.map { it[1] to it[2] }.toSet().size, TafsirImporter.BATCH)
    }

    // ---- Offline lookup (database only: no network anywhere in the path) ----

    /** TafsirDao over plain maps: exercises the real @Transaction bodies and the repository's lookup logic on the JVM. */
    private class FakeDao : TafsirDao() {
        val booksMap = LinkedHashMap<Int, TafsirBookEntity>()
        val entries = ArrayList<TafsirEntryEntity>()
        private val flow = MutableStateFlow<List<TafsirBookEntity>>(emptyList())
        override fun books(): Flow<List<TafsirBookEntity>> = flow
        override fun booksNow() = booksMap.values.toList()
        override fun book(id: Int) = booksMap[id]
        override fun upsert(b: TafsirBookEntity) { booksMap[b.id] = b; flow.value = booksNow() }
        override fun insertEntries(rows: List<TafsirEntryEntity>) {
            rows.forEach { r -> entries.removeAll { it.bookId == r.bookId && it.generation == r.generation && it.surah == r.surah && it.ayah == r.ayah && it.part == r.part }; entries += r }
        }
        override fun texts(book: Int, gen: Int, surah: Int, ayah: Int) = entries.filter { it.bookId == book && it.generation == gen && it.surah == surah && it.ayah == ayah }.sortedBy { it.part }.map { it.text }
        override fun sourceAyah(book: Int, gen: Int, surah: Int, ayah: Int) = entries.filter { it.bookId == book && it.generation == gen && it.surah == surah && it.ayah <= ayah }.maxOfOrNull { it.ayah }
        override fun countRows(book: Int, gen: Int) = entries.count { it.bookId == book && it.generation == gen }
        override fun deleteGeneration(book: Int, gen: Int) { entries.removeAll { it.bookId == book && it.generation == gen } }
        override fun deleteOtherGenerations(book: Int, keep: Int) { entries.removeAll { it.bookId == book && it.generation != keep } }
        override fun deleteAllEntries(book: Int) { entries.removeAll { it.bookId == book } }
        override fun deleteAyah(book: Int, gen: Int, surah: Int, ayah: Int) { entries.removeAll { it.bookId == book && it.generation == gen && it.surah == surah && it.ayah == ayah } }
        override fun setImported(book: Int, gen: Int, processed: Int, progress: Int, now: Long) {
            booksMap[book]?.takeIf { it.importGeneration == gen }?.let { upsert(it.copy(importedEntries = processed, progress = progress)) }
        }
    }

    private fun installed(dao: FakeDao, rowsFor: List<Pair<Int, Int>>) {
        dao.upsert(TafsirBookEntity(272, "تفسير الجلالين", "المحلي", importGeneration = 1))
        dao.writeBatch(272, 1, rowsFor.map { (s, a) -> TafsirRow(s, a, 0, "تفسير $s:$a") }, rowsFor.size, 1000)
        dao.activate(dao.book(272)!!.copy(activeGeneration = 1, importGeneration = 0, licenseVersion = "2026-08-10", sha256 = sha))
    }

    @Test fun lookupReadsTheStoredCommentaryOfTheAyah() {
        val dao = FakeDao(); installed(dao, listOf(2 to 254, 2 to 255, 2 to 257))
        val r = TafsirRepository.lookupNow(dao, 272, AyahRef(2, 255))!!
        assertEquals(listOf("تفسير 2:255"), r.parts)
        assertFalse(r.sharedWithEarlier)
        assertEquals("2026-08-10", r.book.licenseVersion)
    }

    @Test fun lookupOfAnAyahExplainedWithTheOneBeforeShowsThatCommentary() {
        val dao = FakeDao(); installed(dao, listOf(2 to 254, 2 to 255, 2 to 257))
        val r = TafsirRepository.lookupNow(dao, 272, AyahRef(2, 256))!!
        assertEquals(255, r.sourceAyah)
        assertTrue(r.sharedWithEarlier)
        assertEquals(listOf("تفسير 2:255"), r.parts)
        assertTrue("never borrows from another surah", TafsirRepository.lookupNow(dao, 272, AyahRef(3, 1))!!.parts.isEmpty())
    }

    @Test fun aBookNotOnTheDeviceGivesNoResult() {
        val dao = FakeDao()
        assertNull(TafsirRepository.lookupNow(dao, 272, AyahRef(1, 1)))
        dao.upsert(TafsirBookEntity(136, "ابن كثير", "ابن كثير", state = TafsirBookEntity.STATE_DOWNLOADING))
        assertNull("a book still downloading is not readable yet", TafsirRepository.lookupNow(dao, 136, AyahRef(1, 1)))
    }

    @Test fun anUpdateReplacesTheTextOnlyWhenComplete() {
        val dao = FakeDao(); installed(dao, listOf(1 to 1))
        // An update imports into generation 2 while generation 1 stays readable
        dao.upsert(dao.book(272)!!.copy(importGeneration = 2))
        dao.writeBatch(272, 2, listOf(TafsirRow(1, 1, 0, "مصحَّح")), 1, 500)
        assertEquals(listOf("تفسير 1:1"), TafsirRepository.lookupNow(dao, 272, AyahRef(1, 1))!!.parts)
        dao.activate(dao.book(272)!!.copy(activeGeneration = 2, importGeneration = 0))
        assertEquals(listOf("مصحَّح"), TafsirRepository.lookupNow(dao, 272, AyahRef(1, 1))!!.parts)
        assertEquals(0, dao.countRows(272, 1))
    }

    @Test fun choosingAnotherBookKeepsEveryDownloadedBook() {
        val dao = FakeDao(); installed(dao, listOf(1 to 1))
        dao.upsert(TafsirBookEntity(136, "ابن كثير", "ابن كثير", importGeneration = 1))
        dao.writeBatch(136, 1, listOf(TafsirRow(1, 1, 0, "ابن كثير 1:1")), 1, 1000)
        dao.activate(dao.book(136)!!.copy(activeGeneration = 1, importGeneration = 0))
        // The preference only picks which one is shown first; both stay readable
        assertEquals(listOf("تفسير 1:1"), TafsirRepository.lookupNow(dao, 272, AyahRef(1, 1))!!.parts)
        assertEquals(listOf("ابن كثير 1:1"), TafsirRepository.lookupNow(dao, 136, AyahRef(1, 1))!!.parts)
    }

    @Test fun aCorrectionReplacesOnlyThatAyah() {
        val dao = FakeDao(); installed(dao, listOf(1 to 1, 1 to 2))
        dao.replaceAyah(272, 1, 1, 2, listOf("مصحَّح أ", "مصحَّح ب"))
        assertEquals(listOf("مصحَّح أ", "مصحَّح ب"), TafsirRepository.lookupNow(dao, 272, AyahRef(1, 2))!!.parts)
        assertEquals(listOf("تفسير 1:1"), TafsirRepository.lookupNow(dao, 272, AyahRef(1, 1))!!.parts)
    }

    @Test fun aWithdrawnBookIsNoLongerReadable() {
        val dao = FakeDao(); installed(dao, listOf(1 to 1))
        dao.removeText(dao.book(272)!!.copy(withdrawn = true, activeGeneration = 0))
        assertNull(TafsirRepository.lookupNow(dao, 272, AyahRef(1, 1)))
        assertTrue(dao.entries.isEmpty())
    }

    @Test fun onlyCuratedBooksCanBeDownloaded() {
        assertTrue(TafsirCatalog.allowed(272))
        assertTrue("التفسير الميسر, by the owner's decision", TafsirCatalog.allowed(2012))
        assertTrue("تفسير ابن كثير", TafsirCatalog.allowed(136))
        assertFalse("other contemporary works are not offered", TafsirCatalog.allowed(18))
        assertFalse("other editions of the same book are not offered", TafsirCatalog.allowed(32))
        assertFalse("a withdrawn book is not offered", TafsirCatalog.allowed(206))
        assertEquals(TafsirCatalog.books.size, TafsirCatalog.books.map { it.id }.toSet().size)
    }

    // ---- Dump download: checksum before import, resume after interruption ----

    private lateinit var dir: File
    private lateinit var socket: ServerSocket
    private val hits = AtomicInteger()
    private val ranges = mutableListOf<String?>()
    @Volatile private var cutAfter = 0
    private val payload = dump(n = 300)
    private val payloadSha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }

    @Before fun setUp() {
        dir = Files.createTempDirectory("tafsir").toFile()
        socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        Thread {
            while (!socket.isClosed) { val c = try { socket.accept() } catch (e: Exception) { break }; c.use { serve(it) } }
        }.apply { isDaemon = true; start() }
    }

    @After fun tearDown() { socket.close(); dir.deleteRecursively() }

    private fun serve(c: Socket) {
        val input = c.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val path = input.readLine()?.split(' ')?.getOrNull(1) ?: return
        var range: String? = null
        while (true) { val l = input.readLine() ?: break; if (l.isEmpty()) break; if (l.startsWith("Range:", true)) range = l.substringAfter(':').trim() }
        val out = c.getOutputStream()
        fun head(status: String, len: Int, extra: String = "") = out.write("HTTP/1.1 $status\r\nContent-Type: application/gzip\r\nContent-Length: $len\r\n${extra}Connection: close\r\n\r\n".toByteArray())
        if (path != "/dump.gz") { head("404 Not Found", 0); out.flush(); return }
        hits.incrementAndGet(); synchronized(ranges) { ranges += range }
        if (range != null) {
            val from = range.removePrefix("bytes=").removeSuffix("-").toInt()
            head("206 Partial Content", payload.size - from, "Content-Range: bytes $from-${payload.size - 1}/${payload.size}\r\n")
            out.write(payload, from, payload.size - from)
        } else {
            head("200 OK", payload.size)
            val cut = cutAfter
            if (cut > 0) { cutAfter = 0; out.write(payload, 0, cut) } else out.write(payload)
        }
        out.flush()
    }

    private fun url() = "http://127.0.0.1:${socket.localPort}/dump.gz"

    @Test fun aDumpIsKeptOnlyWhenItsChecksumMatches() {
        val dest = File(dir, "tafsir-book-272.json.gz")
        DumpDownloader.download(url(), dest, payloadSha)
        assertTrue(DumpDownloader.verified(dest, payloadSha))
        // A verified dump is not downloaded again
        hits.set(0)
        DumpDownloader.download(url(), dest, payloadSha)
        assertEquals(0, hits.get())
        // And it imports
        assertEquals(303, TafsirImporter.import(dest, 272, 1, 0, MemStore()).second)
    }

    @Test fun aChecksumMismatchNeverReachesTheImporter() {
        val dest = File(dir, "tafsir-book-272.json.gz")
        try { DumpDownloader.download(url(), dest, "0".repeat(64)); fail("expected ChecksumMismatch") } catch (e: DumpDownloader.ChecksumMismatch) { }
        assertFalse(dest.exists())
        assertFalse("the bad download is discarded", File(dest.path + ".part").exists())
    }

    @Test fun anInterruptedDumpDownloadResumesAndIsVerified() {
        val dest = File(dir, "tafsir-book-272.json.gz")
        cutAfter = payload.size / 3
        try { DumpDownloader.download(url(), dest, payloadSha); fail("expected an interruption") } catch (e: DumpDownloader.Retryable) { }
        val part = File(dest.path + ".part")
        assertTrue(part.exists() && part.length() in 1 until payload.size)
        assertFalse(dest.exists())
        val had = part.length()
        DumpDownloader.download(url(), dest, payloadSha)
        assertEquals("bytes=$had-", ranges.last())
        assertTrue(DumpDownloader.verified(dest, payloadSha))
    }

    // ---- Optional: a real Quranpedia dump (set TAFSIR_DUMP=/path/tafsir-book-272.json.gz and TAFSIR_SHA) ----

    @Test fun aRealQuranpediaDumpImportsAndMapsAyahs() {
        val path = System.getenv("TAFSIR_DUMP")
        assumeTrue(path != null && File(path).isFile)
        val f = File(path!!)
        System.getenv("TAFSIR_SHA")?.let { assertTrue("manifest checksum", DumpDownloader.verified(f, it)) }
        val id = f.name.removePrefix("tafsir-book-").removeSuffix(".json.gz").toInt()
        val dao = FakeDao()
        dao.upsert(TafsirBookEntity(id, "x", "x", importGeneration = 1))
        val (meta, processed) = TafsirImporter.import(f, id, 1, 0, RoomTafsirImportStore(dao))
        dao.activate(dao.book(id)!!.copy(activeGeneration = 1, importGeneration = 0))
        assertEquals(id, meta.bookId)
        assertTrue(processed > 5000)
        val kursi = TafsirRepository.lookupNow(dao, id, AyahRef(2, 255))!!
        assertTrue(kursi.parts.isNotEmpty())
        // Some books start at 1:2 (no commentary on the basmala), so the check uses the last ayah of al-Fatihah
        val fatiha = TafsirRepository.lookupNow(dao, id, AyahRef(1, 7))!!
        assertTrue(fatiha.parts.isNotEmpty())
        // Every ayah of the Quran resolves to its own entry or an earlier one of its surah, never to another surah
        var own = 0; var shared = 0; var none = 0
        for (s in 1..SURAHS.size) for (a in 1..SURAHS[s - 1].ayahs) {
            val r = TafsirRepository.lookupNow(dao, id, AyahRef(s, a))!!
            assertTrue(r.sourceAyah in 1..a)
            when { r.parts.isEmpty() -> none++; r.sharedWithEarlier -> shared++; else -> own++ }
        }
        println("mapping: $own own, $shared under an earlier ayah, $none without commentary")
        assertTrue("no HTML left", (kursi.parts + fatiha.parts).none { it.contains('<') && it.contains('>') })
        println("book $id '${meta.title}' by ${meta.author}, licence ${meta.licenseVersion}: $processed entries, ${dao.entries.size} rows; 2:255 → ${kursi.parts.first().take(80)}")
    }
}
