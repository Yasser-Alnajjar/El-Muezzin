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
