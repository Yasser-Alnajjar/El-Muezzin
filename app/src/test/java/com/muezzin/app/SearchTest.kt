package com.muezzin.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class SearchTest {
    companion object {
        lateinit var quran: List<SearchItem>
        val azkar: List<SearchItem> get() = AzkarSearch.index

        @BeforeClass @JvmStatic fun load() {
            val surahs = SURAHS.map { Quran.parse(it, File("src/main/assets/quran/%03d.txt".format(it.n)).readText()) }
            quran = QuranSearch.build(surahs)
        }
    }

    @Test fun normalizeRemovesDiacriticsAndUnifiesLetters() {
        assertEquals(Search.normalize("ٱللَّهُ"), Search.normalize("الله"))
        assertEquals("الرحمن الرحيم", Search.normalize("ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ"))
        assertEquals("اهل", Search.normalize("أَهْل"))
        assertEquals("مدرسه", Search.normalize("مدرسة"))
        assertEquals("255", Search.normalize("٢٥٥"))
        assertEquals("a b", Search.normalize("  A   b "))
        assertEquals("", Search.normalize("   "))
    }

    @Test fun alefInsideAWordIsIgnored() {
        // the stored Uthmani text has a dagger alef (removed); people type a full alef
        assertEquals(Search.normalize("ٱلۡكِتَٰبُ"), Search.normalize("الكتاب"))
        assertEquals(Search.normalize("ٱلسَّمَٰوَٰتِ"), Search.normalize("السماوات"))
        assertEquals(Search.normalize("ءَامَنُواْ"), Search.normalize("آمنوا"))
        assertEquals(Search.normalize("ءَامَنُواْ"), Search.normalize("امنوا"))
        assertEquals("اله", Search.normalize("إله"))
        assertTrue(Search.normalize("اله") != Search.normalize("له"))
        for ((word, ayah) in listOf("الكتاب" to "a:2:2", "السماوات" to "a:2:284", "العالمين" to "a:1:2", "الصراط" to "a:1:6", "سألتموه" to "a:14:34")) {
            assertTrue(word, QuranSearch.query(quran, word, Int.MAX_VALUE).items.any { it.id == ayah })
        }
    }

    private fun marks(body: String, q: String) = Search.highlights(body, q).map { body.substring(it.start, it.end) }

    @Test fun highlightsMarkTheMatchOnTheOriginalDiacriticText() {
        val body = "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ"
        // a word typed without tashkeel marks the word as written, with its tashkeel
        assertEquals(listOf("ٱللَّهِ"), marks(body, "الله"))
        // a partial word marks only that part (plus the tashkeel that belongs to its last letter)
        assertEquals(listOf("ٱلرَّ", "ٱلرَّ"), marks(body, "الر"))
        assertEquals(listOf("ٱلرَّحۡمَٰنِ"), marks(body, "الرحمان"))
        assertEquals(listOf("ٱلرَّحۡمَٰنِ", "ٱلرَّحِيمِ"), marks(body, "الرحمن الرحيم").let { listOf(it[0], it[1]) })
        assertTrue(marks(body, "زززز").isEmpty())
        assertTrue(Search.highlights(body, "  ").isEmpty())
    }

    @Test fun highlightsCoverEveryMatchInEveryAyah() {
        // whatever the search finds, the highlight finds in the same text
        for (word in listOf("الر", "الكتاب", "السماوات", "امنوا", "الله", "سألتموه")) {
            QuranSearch.query(quran, word).items.filter { it.kind == HitKind.AYAH }.forEach {
                assertTrue("$word in ${it.id}", Search.highlights(it.body, word).isNotEmpty())
            }
        }
    }

    @Test fun surahsAndAyahsAreCountedApart() {
        val r = QuranSearch.query(quran, "الر")
        assertEquals(setOf("s:13", "s:30", "s:55"), r.items.filter { it.kind == HitKind.SURAH }.map { it.id }.toSet())
        assertEquals(3, r.surahTotal)
        // an ayah is found by its own words, not because its surah's name contains them (Ar-Ra'd, Ar-Rum, Ar-Rahman)
        assertTrue(r.items.filter { it.kind == HitKind.AYAH }.all { it.norm.contains("الر") })
        assertTrue(r.occurrences >= r.total - r.surahTotal)
        assertEquals(0, QuranSearch.query(quran, "الذين امنوا").occurrences) // only a one-word query is counted
        // a query matching every surah name still leaves room for ayahs
        val broad = QuranSearch.query(quran, "ا")
        assertTrue(broad.surahTotal > Search.MAX_RESULTS)
        assertTrue(broad.items.any { it.kind == HitKind.AYAH })
    }

    @Test fun filterNarrowsToASurahAndOrAJuz() {
        val all = QuranSearch.query(quran, "الله", Int.MAX_VALUE)
        val inBaqara = QuranSearch.query(quran, "الله", Int.MAX_VALUE, QuranSearch.Filter(surah = 2))
        assertTrue(inBaqara.total in 1 until all.total)
        assertTrue(inBaqara.items.all { it.kind == HitKind.AYAH && it.surah == 2 })
        assertEquals(inBaqara.total, all.items.count { it.kind == HitKind.AYAH && it.surah == 2 })
        // a juz: every ayah is in it
        val inJuz30 = QuranSearch.query(quran, "الله", Int.MAX_VALUE, QuranSearch.Filter(juz = 30))
        assertTrue(inJuz30.total > 0 && inJuz30.items.all { it.juz == 30 })
        // both together: the intersection (Al-Baqarah has no ayah in juz 30)
        assertEquals(0, QuranSearch.query(quran, "الله", Int.MAX_VALUE, QuranSearch.Filter(surah = 2, juz = 30)).total)
        // a filter hides the surah results, and no filter changes nothing
        assertEquals(0, QuranSearch.query(quran, "البقرة", filter = QuranSearch.Filter(juz = 1)).surahTotal)
        assertEquals(all.total, QuranSearch.query(quran, "الله", Int.MAX_VALUE, QuranSearch.Filter()).total)
        // a reference outside the filter finds nothing
        assertEquals(0, QuranSearch.query(quran, "2:255", filter = QuranSearch.Filter(surah = 3)).total)
        assertEquals("a:2:255", QuranSearch.query(quran, "2:255", filter = QuranSearch.Filter(surah = 2)).items.single().id)
    }

    @Test fun filterLabelNamesTheLimit() {
        assertEquals(null, QuranSearch.Filter().label)
        assertEquals("سورة البقرة", QuranSearch.Filter(surah = 2).label)
        assertEquals("سورة البقرة · الجزء ${JUZ_NAMES[0]}", QuranSearch.Filter(surah = 2, juz = 1).label)
        assertTrue(quran.filter { it.kind == HitKind.AYAH }.all { it.juz in 1..30 })
    }

    @Test fun yaWithDaggerAlefInsideAWordReadsAsAlef() {
        assertEquals(Search.normalize("وَءَاتَىٰكُم"), Search.normalize("وءاتاكم"))
        assertEquals(Search.normalize("وَءَاتَىٰكُم"), Search.normalize("وآتاكم"))
        assertEquals(Search.normalize("ٱلتَّوۡرَىٰةَ"), Search.normalize("التوراة"))
        // at the end of a word it stays a ya, as people type it
        assertEquals(Search.normalize("مُوسَىٰ"), Search.normalize("موسى"))
        assertEquals(Search.normalize("عَلَىٰ"), Search.normalize("على"))
        for ((q, id) in listOf("وءاتاكم من كل ما" to "a:14:34", "هدانا" to "a:14:21", "موسى" to "a:14:5", "وآتاكم من كل ما سألتموه" to "a:14:34")) {
            assertTrue(q, QuranSearch.query(quran, q, Int.MAX_VALUE).items.any { it.id == id })
        }
        assertTrue(QuranSearch.query(quran, "التوراة", Int.MAX_VALUE).items.any { it.kind == HitKind.AYAH })
    }

    @Test fun indexCoversAllContent() {
        assertEquals(6236, quran.count { it.kind == HitKind.AYAH })
        assertEquals(114, quran.count { it.kind == HitKind.SURAH })
        assertEquals(0, quran.count { it.kind == HitKind.DHIKR })
        assertEquals(Azkar.all.sumOf { it.items.size }, azkar.size)
        assertTrue(azkar.all { it.kind == HitKind.DHIKR })
        assertEquals(quran.size, quran.map { it.id }.toSet().size)
    }

    @Test fun emptyAndBlankQueriesReturnNothing() {
        assertEquals(0, QuranSearch.query(quran, "").total)
        assertEquals(0, QuranSearch.query(quran, "   ").total)
    }

    @Test fun noResultsState() {
        val r = QuranSearch.query(quran, "zzzzqqqq")
        assertTrue(r.items.isEmpty()); assertEquals(0, r.total)
    }

    @Test fun findsAyahWithoutTashkeel() {
        val r = QuranSearch.query(quran, "الله لا اله الا هو الحي القيوم")
        assertTrue(r.items.any { it.id == "a:2:255" })
    }

    @Test fun surahNameRanksFirst() {
        assertEquals("s:2", QuranSearch.query(quran, "البقرة").items.first().id)
    }

    @Test fun surahAndAyahReference() {
        assertEquals("a:2:255", QuranSearch.query(quran, "2:255").items.single().id)
        assertEquals("a:2:255", QuranSearch.query(quran, "٢:٢٥٥").items.single().id)
        assertEquals("a:2:255", QuranSearch.query(quran, "البقرة 255").items.first().id)
        assertEquals(0, QuranSearch.query(quran, "2:999").total)
    }

    @Test fun azkarSearchNeverReturnsQuranAndViceVersa() {
        val a = AzkarSearch.query(azkar, "الكرسي")
        assertTrue(a.items.isNotEmpty()); assertTrue(a.items.all { it.kind == HitKind.DHIKR })
        assertTrue(AzkarSearch.query(azkar, "الوضوء").items.any { it.catId == "wudu" })
        assertTrue(AzkarSearch.query(azkar, "2:255").items.isEmpty())
        assertTrue(QuranSearch.query(quran, "الوضوء").items.none { it.kind == HitKind.DHIKR })
        assertEquals(0, AzkarSearch.query(azkar, "").total)
        assertEquals(0, AzkarSearch.query(azkar, "zzzzqqqq").total)
    }

    @Test fun quranTextIsKeptExactlyAsStored() {
        val raw = File("src/main/assets/quran/001.txt").readText()
        val st = Quran.parse(SURAHS[0], raw)
        val item = QuranSearch.ayahItem(st, 5)!!
        assertEquals(st.ayahs[4].text, item.body)
        // the sajda sign is part of the stored text and must stay
        assertTrue(quran.first { it.id == "a:7:206" }.body.contains('۩'))
    }

    @Test fun surahResultsShowTheirPage() {
        assertTrue(quran.first { it.id == "s:2" }.source.contains("الصفحة"))
    }

    @Test fun broadQueriesAreCapped() {
        val r = QuranSearch.query(quran, "الله")
        assertEquals(Search.MAX_RESULTS, r.items.size)
        assertTrue(r.total > Search.MAX_RESULTS)
    }

    @Test fun searchIsFastOnTheFullDataset() {
        QuranSearch.query(quran, "الله") // warm up
        val t = System.nanoTime()
        repeat(10) { QuranSearch.query(quran, "الذين امنوا وعملوا الصالحات") }
        val ms = (System.nanoTime() - t) / 10 / 1_000_000
        assertTrue("took $ms ms", ms < 100)
    }

    @Test fun shareTextHasContentAndSource() {
        val ayah = quran.first { it.id == "a:2:255" }
        val t = ShareText.of(ayah)
        assertTrue(t.contains(ayah.body)); assertTrue(t.contains("سورة البقرة")); assertTrue(t.contains("٢٥٥"))
        val z = azkar.first { it.count == 3 }
        val zt = ShareText.of(z)
        assertTrue(zt.contains(z.title)); assertTrue(zt.contains(z.body)); assertTrue(zt.contains("العدد: ٣"))
        assertFalse(ShareText.of(quran.first { it.kind == HitKind.SURAH }).isBlank())
    }
}
