package com.muezzin.app

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

class QuranAudioTest {
    private lateinit var dir: File
    private val hits = AtomicInteger()
    private val rangeHeaders = mutableListOf<String?>()

    /** A fake mp3: an ID3 header followed by bytes that make each position identifiable. */
    private val mp3 = ByteArray(5000) { i -> if (i < 3) "ID3"[i].code.toByte() else (i % 251).toByte() }

    /** When > 0, the next plain GET announces the full length but stops after this many bytes (an interrupted transfer). */
    @Volatile private var cutAfter = 0

    private lateinit var socket: ServerSocket
    private lateinit var thread: Thread

    /** A minimal HTTP/1.1 server (one connection at a time, closes after each answer): enough for the downloader. */
    @Before fun setUp() {
        dir = Files.createTempDirectory("qaudio").toFile()
        socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread = Thread {
            while (!socket.isClosed) {
                val c = try { socket.accept() } catch (e: Exception) { break }
                c.use { serve(it) }
            }
        }.apply { isDaemon = true; start() }
    }

    private fun serve(c: Socket) {
        val input = c.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val path = input.readLine()?.split(' ')?.getOrNull(1) ?: return
        var range: String? = null
        while (true) {
            val l = input.readLine() ?: break
            if (l.isEmpty()) break
            if (l.startsWith("Range:", ignoreCase = true)) range = l.substringAfter(':').trim()
        }
        val out = c.getOutputStream()
        fun head(status: String, type: String?, len: Int, extra: String = "") =
            out.write(("HTTP/1.1 $status\r\n" + (type?.let { "Content-Type: $it\r\n" } ?: "") + "Content-Length: $len\r\n$extra" + "Connection: close\r\n\r\n").toByteArray())
        when (path) {
            "/ok.mp3" -> {
                hits.incrementAndGet()
                synchronized(rangeHeaders) { rangeHeaders += range }
                if (range != null) {
                    val from = range.removePrefix("bytes=").removeSuffix("-").toInt()
                    head("206 Partial Content", "audio/mpeg", mp3.size - from, "Content-Range: bytes $from-${mp3.size - 1}/${mp3.size}\r\n")
                    out.write(mp3, from, mp3.size - from)
                } else {
                    head("200 OK", "audio/mpeg", mp3.size)
                    val cut = cutAfter
                    if (cut > 0) { cutAfter = 0; out.write(mp3, 0, cut) } else out.write(mp3)
                }
            }
            "/gone.mp3" -> head("404 Not Found", null, 0)
            "/page.mp3" -> { val b = "<html>login</html>".toByteArray(); head("200 OK", "text/html", b.size); out.write(b) }
            "/noise.mp3" -> { val b = ByteArray(4000) { 0x41 }; head("200 OK", "audio/mpeg", b.size); out.write(b) }
            else -> head("404 Not Found", null, 0)
        }
        out.flush()
    }

    @After fun tearDown() { socket.close(); dir.deleteRecursively() }

    private fun url(p: String) = "http://127.0.0.1:${socket.localPort}/$p"
    private val lib get() = AudioLibrary(File(dir, "quran_audio"))
    private val afasy = Reciter("ar.alafasy", "مشاري راشد العفاسي", "Alafasy", "Murattal")
    private val basit = Reciter("ar.abdulbasitmujawwad", "عبد الباسط عبد الصمد", "Abdul Basit", "Mujawwad")
    private val husary = Reciter("ar.husary", "محمود خليل الحصري", "Husary", null)
    private val surahOnly = Reciter("ar.yasseraldossari", "ياسر الدوسري", "Yasser Al-Dosari", null, Reciter.Kind.SURAH)
    private val A = afasy.id
    private val H = husary.id

    // ---- Preferred reciter (stored with Reciter.encode in DataStore) ----

    @Test fun reciterRoundTripsThroughItsStoredForm() {
        assertEquals(afasy, Reciter.decode(afasy.encode()))
        val noStyle = Reciter("ar.x", "قارئ", null, null)
        assertEquals(noStyle, Reciter.decode(noStyle.encode()))
        assertEquals(surahOnly, Reciter.decode(surahOnly.encode()))
        assertEquals("مشاري راشد العفاسي (مرتل)", afasy.label)
        assertEquals("مجود", basit.styleAr)
        assertEquals("the name already says its style", "محمود خليل الحصري (المجود)", Reciter("ar.husarymujawwad", "محمود خليل الحصري (المجود)", null, "Mujawwad").label)
    }

    @Test fun badStoredReciterReadsAsNoPreference() {
        assertNull(Reciter.decode(null))
        assertNull(Reciter.decode(""))
        assertNull(Reciter.decode("../x\tname"))
        assertNull(Reciter.decode("ar.x\t"))
        assertNull("an id that is not a safe folder name", Reciter.decode("a/b\tname"))
    }

    @Test fun tabsInNamesCannotBreakTheStoredForm() {
        val r = Reciter("ar.x", "a\tb", null, "Murattal")
        assertEquals(Reciter("ar.x", "a b", null, "Murattal"), Reciter.decode(r.encode()))
    }

    // ---- Downloading one file ----

    @Test fun downloadsAValidFileAndMarksItDone() {
        val f = lib.file(A, 1, 1)
        assertTrue(AyahDownloader.download(url("ok.mp3"), f))
        assertArrayEquals(mp3, f.readBytes())
        assertTrue(lib.isDone(A, 1, 1))
        assertFalse(File(f.path + ".part").exists())
    }

    @Test fun anExistingValidFileIsNeverDownloadedAgain() {
        val f = lib.file(A, 1, 1)
        AyahDownloader.download(url("ok.mp3"), f)
        hits.set(0)
        assertFalse(AyahDownloader.download(url("ok.mp3"), f))
        assertEquals(0, hits.get())
    }

    @Test fun anInterruptedDownloadResumesWhereItStopped() {
        val f = lib.file(A, 2, 255)
        cutAfter = 1800
        try { AyahDownloader.download(url("ok.mp3"), f); fail("expected an interruption") } catch (e: AyahDownloader.Retryable) { }
        val part = File(f.path + ".part")
        assertTrue("partial data is kept", part.exists() && part.length() in 1..1800)
        assertFalse("an unfinished file is never marked done", lib.isDone(A, 2, 255))
        val had = part.length()
        assertTrue(AyahDownloader.download(url("ok.mp3"), f))
        assertEquals("bytes=$had-", rangeHeaders.last())
        assertArrayEquals(mp3, f.readBytes())
    }

    @Test fun aMissingFileReportsAnExpiredUrl() {
        try { AyahDownloader.download(url("gone.mp3"), lib.file(A, 1, 2)); fail() } catch (e: AyahDownloader.ExpiredUrl) { }
        assertFalse(lib.isDone(A, 1, 2))
    }

    @Test fun aWebPageOrNonMp3IsRejected() {
        try { AyahDownloader.download(url("page.mp3"), lib.file(A, 1, 3)); fail() } catch (e: AyahDownloader.Invalid) { }
        try { AyahDownloader.download(url("noise.mp3"), lib.file(A, 1, 4)); fail() } catch (e: AyahDownloader.Invalid) { }
        assertFalse(lib.isDone(A, 1, 3)); assertFalse(lib.isDone(A, 1, 4))
        assertFalse(File(lib.file(A, 1, 4).path + ".part").exists())
    }

    @Test fun notEnoughSpaceStopsBeforeWriting() {
        val f = lib.file(A, 1, 5)
        try { AyahDownloader.download(url("ok.mp3"), f, freeSpace = { 1000L }); fail() } catch (e: AyahDownloader.InsufficientStorage) { }
        assertFalse(f.exists())
    }

    @Test fun nothingIsReachedWhenTheServerIsDown() {
        val dead = "http://127.0.0.1:1/x.mp3"
        try { AyahDownloader.download(dead, lib.file(A, 1, 6)); fail() } catch (e: AyahDownloader.Retryable) { }
    }

    @Test fun mp3Signatures() {
        assertTrue(AyahDownloader.looksLikeMp3(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte()), 3))
        assertTrue(AyahDownloader.looksLikeMp3(byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0), 3))
        assertFalse(AyahDownloader.looksLikeMp3("<ht".toByteArray(), 3))
        assertFalse(AyahDownloader.looksLikeMp3(ByteArray(3), -1))
    }

    // ---- The library: surahs, single ayahs, metadata, deletion ----

    private fun put(rec: String, s: Int, a: Int) { lib.file(rec, s, a).apply { parentFile.mkdirs(); writeBytes(mp3) } }

    @Test fun libraryGroupsFullSurahsAndSingleAyahs() {
        lib.rememberReciter(afasy)
        for (a in 1..7) put(A, 1, a)       // Al-Fatihah complete
        put(A, 2, 255)                     // Ayat al-Kursi only
        File(lib.file(A, 3, 1).path + ".part").apply { parentFile.mkdirs(); writeBytes(ByteArray(10)) } // unfinished: not listed
        val d = lib.scan().single()
        assertEquals(afasy, d.reciter)
        assertEquals(listOf(1), d.fullSurahs)
        assertEquals(listOf(AyahRef(2, 255)), d.singleAyahs)
        // Storage counts everything the reciter takes: recordings, unfinished parts and the small metadata file
        val expected = 8L * mp3.size + 10 + afasy.encode().toByteArray().size
        assertEquals(expected, d.bytes)
        assertEquals(expected, lib.totalBytes())
    }

    @Test fun changingThePreferredReciterKeepsEarlierDownloadsAndTheirReciter() {
        lib.rememberReciter(afasy); put(A, 1, 1)
        // The user switches to another reciter and downloads with them
        lib.rememberReciter(husary); put(H, 1, 1)
        // Re-recording metadata for a reciter never overwrites what was first saved
        lib.rememberReciter(afasy.copy(name = "changed"))
        val all = lib.scan().associateBy { it.reciter.id }
        assertEquals(afasy, all[A]!!.reciter)
        assertEquals(husary, all[H]!!.reciter)
        assertTrue(lib.isDone(A, 1, 1) && lib.isDone(H, 1, 1))
    }

    @Test fun deletingAnAyahOrSurahRemovesOnlyThose() {
        lib.rememberReciter(afasy)
        for (a in 1..7) put(A, 1, a)
        put(A, 2, 255)
        lib.deleteAyah(A, 2, 255)
        assertFalse(lib.isDone(A, 2, 255))
        assertEquals(listOf(1), lib.scan().single().fullSurahs)
        lib.deleteSurah(A, 1)
        assertTrue(lib.scan().isEmpty())
        assertFalse("an empty reciter folder is removed", lib.dir(A).exists())
    }

    // ---- Downloads stay until the user deletes them; damaged ones wait for consent ----

    @Test fun aDamagedDownloadIsNeverReplacedWithoutConsent() {
        val f = lib.file(A, 1, 1).apply { parentFile.mkdirs(); writeBytes(ByteArray(4000) { 0x41 }) }
        val before = f.readBytes()
        try { AyahDownloader.download(url("ok.mp3"), f); fail("expected NeedsConsent") } catch (e: AyahDownloader.NeedsConsent) { }
        assertEquals(0, hits.get())
        assertArrayEquals("the user's file is left exactly as it was", before, f.readBytes())
        assertTrue(lib.isDamaged(A, 1, 1))
        assertFalse(lib.isMissing(A, 1, 1))
    }

    @Test fun aDamagedDownloadIsReplacedOnlyAfterTheUserAgrees() {
        val f = lib.file(A, 1, 1).apply { parentFile.mkdirs(); writeBytes(ByteArray(4000) { 0x41 }) }
        assertTrue(AyahDownloader.download(url("ok.mp3"), f, replaceDamaged = true))
        assertArrayEquals(mp3, f.readBytes())
        assertTrue(lib.isDone(A, 1, 1))
    }

    @Test fun aFileThatFailedToPlayIsMarkedKeptAndNotReplacedAutomatically() {
        put(A, 1, 1)
        lib.markDamaged(A, 1, 1)
        assertTrue(lib.isDamaged(A, 1, 1))
        assertFalse(lib.isDone(A, 1, 1))
        try { AyahDownloader.download(url("ok.mp3"), lib.file(A, 1, 1)); fail("expected NeedsConsent") } catch (e: AyahDownloader.NeedsConsent) { }
        assertEquals(0, hits.get())
        assertTrue(lib.file(A, 1, 1).exists())
        // With consent the marker is cleared along with the replacement
        assertTrue(AyahDownloader.download(url("ok.mp3"), lib.file(A, 1, 1), replaceDamaged = true))
        assertTrue(lib.isDone(A, 1, 1))
        assertFalse(lib.damagedMarker(A, 1, 1).exists())
    }

    @Test fun theLibraryListsDamagedFilesSeparatelyAndKeepsThem() {
        lib.rememberReciter(afasy)
        for (a in 1..7) put(A, 1, a)
        lib.file(A, 2, 255).apply { parentFile.mkdirs(); writeBytes(ByteArray(10)) }
        lib.markDamaged(A, 1, 3)
        val d = lib.scan().single()
        assertEquals(listOf(AyahRef(1, 3), AyahRef(2, 255)), d.damaged)
        assertTrue("a surah with a damaged ayah is not shown as complete", d.fullSurahs.isEmpty())
        assertTrue(lib.file(A, 1, 3).exists() && lib.file(A, 2, 255).exists())
    }

    @Test fun onlyAnExplicitDeleteRemovesADamagedFile() {
        put(A, 1, 1); lib.markDamaged(A, 1, 1)
        lib.deleteAyah(A, 1, 1)
        assertTrue(lib.isMissing(A, 1, 1))
        assertFalse(lib.damagedMarker(A, 1, 1).exists())
    }

    @Test fun sourceUrlsAreKeptPerSurahAndMerged() {
        lib.saveUrls(A, 2, mapOf(1 to "https://a/1", 2 to "https://a/2"))
        lib.saveUrls(A, 2, mapOf(2 to "https://b/2"))
        assertEquals(mapOf(1 to "https://a/1", 2 to "https://b/2"), lib.loadUrls(A, 2))
        assertTrue(lib.loadUrls(A, 3).isEmpty())
    }

    // ---- Never downloaded twice; full surahs and single ayahs ----

    @Test fun aValidFileIsNeverDownloadedAgainEvenWhenItsUrlChanges() {
        val f = lib.file(H, 2, 255)
        assertTrue(AyahDownloader.download(url("ok.mp3"), f))
        val before = f.readBytes()
        hits.set(0)
        // The CDN address changed (new bitrate, new host): the file on the device is still the one kept
        assertFalse(AyahDownloader.download(url("ok.mp3?bitrate=64"), f))
        assertFalse(AyahDownloader.download("http://127.0.0.1:1/elsewhere.mp3", f))
        assertEquals(0, hits.get())
        assertArrayEquals(before, f.readBytes())
    }

    @Test fun aFullSurahIsEveryAyahOfItAndPlaysInOrder() {
        lib.rememberReciter(husary)
        for (a in 1..7) assertTrue(AyahDownloader.download(url("ok.mp3"), lib.file(H, 1, a)))
        val d = lib.scan().single()
        assertEquals(listOf(1), d.fullSurahs)
        assertTrue(d.singleAyahs.isEmpty())
        assertEquals((1..7).toList(), d.playQueue(1))
        assertEquals((1..7).toList(), QuranAudioDownloads.targets(husary, 1, null))
    }

    @Test fun singleAyahDownloadsAreKeptApartFromFullSurahs() {
        lib.rememberReciter(husary)
        assertTrue(AyahDownloader.download(url("ok.mp3"), lib.file(H, 2, 255)))
        assertTrue(AyahDownloader.download(url("ok.mp3"), lib.file(H, 2, 256)))
        val d = lib.scan().single()
        assertTrue(d.fullSurahs.isEmpty())
        assertEquals(listOf(AyahRef(2, 255), AyahRef(2, 256)), d.singleAyahs)
        assertEquals(listOf(255, 256), QuranAudioDownloads.targets(husary, 2, 255..256))
    }

    @Test fun aSurahOnlyReciterDownloadsOneWholeSurahFile() {
        lib.rememberReciter(surahOnly)
        assertEquals(listOf(WHOLE_SURAH), QuranAudioDownloads.targets(surahOnly, 18, null))
        val f = lib.file(surahOnly.id, 18, WHOLE_SURAH)
        assertEquals("018.mp3", f.name)
        assertTrue(AyahDownloader.download(url("ok.mp3"), f))
        val d = lib.scan().single()
        assertEquals(setOf(18), d.surahFiles)
        assertEquals(listOf(18), d.fullSurahs)
        assertTrue(d.complete(18))
        assertEquals(listOf(WHOLE_SURAH), d.playQueue(18))
        assertTrue("the whole-surah file is not an ayah", d.singleAyahs.isEmpty())
        hits.set(0)
        assertFalse(AyahDownloader.download(url("ok.mp3"), f))
        assertEquals(0, hits.get())
        lib.deleteSurah(surahOnly.id, 18)
        assertTrue(lib.scan().isEmpty())
    }

    @Test fun aDamagedWholeSurahFileIsListedAndNeverReplacedWithoutConsent() {
        lib.rememberReciter(surahOnly)
        val f = lib.file(surahOnly.id, 18, WHOLE_SURAH).apply { parentFile.mkdirs(); writeBytes(ByteArray(4000) { 0x41 }) }
        assertEquals(listOf(AyahRef(18, WHOLE_SURAH)), lib.scan().single().damaged)
        try { AyahDownloader.download(url("ok.mp3"), f); fail("expected NeedsConsent") } catch (e: AyahDownloader.NeedsConsent) { }
        assertEquals(0, hits.get())
        assertArrayEquals(ByteArray(4000) { 0x41 }, f.readBytes())
    }

    // ---- App updates and the provider switch keep every download ----

    @Test fun downloadsFromTheEarlierProviderStayListedPlayableAndUntouched() {
        // A folder written by the earlier build (numeric Quran Foundation id), with its metadata in the old 4-field form
        val old = File(dir, "quran_audio/r1").apply { mkdirs() }
        File(old, "reciter.txt").writeText("1\tعبد الباسط عبد الصمد\tAbdulBaset AbdulSamad\tMujawwad", Charsets.UTF_8)
        for (a in 1..7) File(old, String.format(java.util.Locale.ROOT, "001%03d.mp3", a)).writeBytes(mp3)
        val d = lib.scan().single()
        assertEquals("1", d.reciter.id)
        assertTrue(d.reciter.legacy)
        assertEquals(listOf(1), d.fullSurahs)
        assertTrue(lib.isDone("1", 1, 7))
        // Nothing new is downloaded for it, and nothing about it is deleted by scanning or by new downloads
        assertTrue(QuranAudioApi.surahUrls(d.reciter, 1).isEmpty())
        lib.rememberReciter(husary); put(H, 1, 1)
        assertEquals(7, File(dir, "quran_audio/r1").listFiles { f -> f.name.endsWith(".mp3") }!!.size)
    }

    @Test fun scanningAndBookkeepingNeverDeleteRecordings() {
        lib.rememberReciter(husary)
        for (a in 1..7) put(H, 1, a)
        lib.saveUrls(H, 1, (1..7).associateWith { "https://new/$it.mp3" })
        repeat(3) { lib.scan(); lib.totalBytes() }
        lib.rememberReciter(husary.copy(name = "x"))
        assertTrue((1..7).all { lib.isDone(H, 1, it) })
    }

    // ---- AlQuran Cloud responses ----

    @Test fun parsesArabicAudioEditionsAndTheirKind() {
        val list = QuranAudioApi.parseEditions("""{"code":200,"data":[
            {"identifier":"ar.husary","language":"ar","name":"محمود خليل الحصري","englishName":"Husary","format":"audio","type":"versebyverse"},
            {"identifier":"ar.minshawimujawwad","language":"ar","name":"محمد صديق المنشاوي (المجود)","englishName":"Minshawy (Mujawwad)","format":"audio","type":"translation"},
            {"identifier":"ar.yasseraldossari","language":"ar","name":"ياسر الدوسري","englishName":"Yasser Al-Dosari","format":"audio","type":"surahbysurah"},
            {"identifier":"en.walk","language":"en","name":"Ibrahim Walk","englishName":"Ibrahim Walk","format":"audio","type":"versebyverse"},
            {"identifier":"ar.muyassar","language":"ar","name":"تفسير","englishName":"x","format":"text","type":"tafsir"},
            {"identifier":"../evil","language":"ar","name":"x","englishName":"x","format":"audio","type":"versebyverse"},
            {"identifier":"ar.husary-2","language":"ar","name":"محمود خليل الحصري","englishName":"Husary","format":"audio","type":"versebyverse"}]}""")
        assertEquals(listOf("ar.husary", "ar.minshawimujawwad", "ar.yasseraldossari", "ar.husary-2"), list.map { it.id })
        assertEquals(Reciter.Kind.AYAH, list[0].kind)
        assertEquals("Mujawwad", list[1].style)
        assertEquals(Reciter.Kind.SURAH, list[2].kind)
        assertEquals("editions with the same name are told apart", "محمود خليل الحصري - ٢", list[3].name)
    }

    @Test fun parsesSurahAudioAndDropsAnythingUnsafe() {
        val m = QuranAudioApi.parseSurahAudio("""{"code":200,"data":{"number":1,"ayahs":[
            {"number":1,"numberInSurah":1,"audio":"https://cdn.islamic.network/quran/audio/128/ar.husary/1.mp3"},
            {"number":2,"numberInSurah":2,"audio":"http://insecure/2.mp3"},
            {"number":3,"numberInSurah":99,"audio":"https://out-of-range"},
            {"number":4,"numberInSurah":4,"audio":"https://cdn.islamic.network/quran/audio/128/ar.alafasy/4.mp3"}]}}""", 1)
        assertEquals(mapOf(1 to "https://cdn.islamic.network/quran/audio/128/ar.husary/1.mp3"), m)
        assertTrue("an answer for another surah is ignored", QuranAudioApi.parseSurahAudio("""{"data":{"number":2,"ayahs":[]}}""", 1).isEmpty())
    }

    @Test fun parsesOneAyahOnlyWhenItIsThatAyah() {
        val body = """{"code":200,"data":{"number":262,"audio":"https://cdn.islamic.network/quran/audio/128/ar.husary/262.mp3","numberInSurah":255,"surah":{"number":2}}}"""
        assertEquals("https://cdn.islamic.network/quran/audio/128/ar.husary/262.mp3", QuranAudioApi.parseAyahAudio(body, 2, 255))
        assertNull(QuranAudioApi.parseAyahAudio(body, 2, 254))
        assertNull(QuranAudioApi.parseAyahAudio(body, 3, 255))
    }

    @Test fun wholeSurahFilesComeFromTheDocumentedCdnPattern() {
        assertEquals("https://cdn.islamic.network/quran/audio-surah/128/ar.yasseraldossari/18.mp3", QuranAudioApi.surahFileUrl("ar.yasseraldossari", 18))
        assertEquals(mapOf(WHOLE_SURAH to QuranAudioApi.surahFileUrl(surahOnly.id, 18)), QuranAudioApi.surahUrls(surahOnly, 18))
        assertNull("no single-ayah file exists for a surah-only reciter", QuranAudioApi.ayahUrl(surahOnly, 18, 1))
    }

    // ---- Permanent exclusion of Mishary Rashid Alafasy ----

    @Test fun allAlafasyEditionsAreExcludedAndOthersKept() {
        val list = QuranAudioApi.parseEditions("""{"data":[
            {"identifier":"ar.alafasy","language":"ar","name":"مشاري العفاسي","englishName":"Alafasy","format":"audio","type":"versebyverse"},
            {"identifier":"ar.alafasy-2","language":"ar","name":"مشاري العفاسي","englishName":"Alafasy","format":"audio","type":"versebyverse"},
            {"identifier":"ar.misharyrashidalafasy","language":"ar","name":"مشاري راشد العفاسي","englishName":"Mishary Rashid Alafasy","format":"audio","type":"surahbysurah"},
            {"identifier":"ar.unknownedition","language":"ar","name":"العفاسي","englishName":null,"format":"audio","type":"versebyverse"},
            {"identifier":"ar.husary","language":"ar","name":"محمود خليل الحصري","englishName":"Husary","format":"audio","type":"versebyverse"}]}""")
        assertEquals(listOf("ar.husary"), list.map { it.id })
    }

    @Test fun alafasyIsExcludedByIdEvenWithAnUnexpectedName() {
        assertTrue(ReciterExclusion.excludes(Reciter("ar.alafasy", "Some other spelling", null, null)))
        assertTrue(ReciterExclusion.excludes(Reciter("7", "Some other spelling", null, null)))
        assertTrue(ReciterExclusion.excludes(afasy))
        assertFalse(ReciterExclusion.excludes(basit))
        assertFalse(ReciterExclusion.excludes(husary))
        assertTrue(QuranAudioApi.surahUrls(afasy, 1).isEmpty())
    }

    @Test fun alafasyAudioUrlsAreNeverAccepted() {
        assertTrue(ReciterExclusion.excludesUrl("https://cdn.islamic.network/quran/audio/128/ar.alafasy/1.mp3"))
        assertTrue(ReciterExclusion.excludesUrl("https://cdn.islamic.network/quran/audio-surah/128/ar.misharyrashidalafasy/1.mp3"))
        assertTrue(ReciterExclusion.excludesUrl("Alafasy/mp3/001001.mp3"))
        assertFalse(ReciterExclusion.excludesUrl("https://cdn.islamic.network/quran/audio/128/ar.husary/1.mp3"))
    }

    @Test fun existingAlafasyRecordingsOnDiskAreLeftUntouched() {
        lib.rememberReciter(afasy); put(A, 1, 1)
        QuranAudioApi.parseEditions("""{"data":[{"identifier":"ar.alafasy","language":"ar","name":"مشاري العفاسي","format":"audio","type":"versebyverse"}]}""")
        assertTrue(lib.isDone(A, 1, 1))
        assertEquals(afasy, lib.scan().single().reciter)
    }
}
