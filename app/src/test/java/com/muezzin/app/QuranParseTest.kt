package com.muezzin.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranParseTest {
    private fun parse(s: Surah) = Quran.parse(s, File("src/main/assets/quran/%03d.txt".format(s.n)).readText())

    @Test fun everySurahHasAllItsAyahsAndNoLeftoverMarkers() {
        var total = 0
        var sajdas = 0
        for (s in SURAHS) {
            val t = parse(s)
            assertEquals("surah ${s.n}", s.ayahs, t.ayahs.size)
            total += t.ayahs.size
            sajdas += t.ayahs.count { it.sajda }
            for (a in t.ayahs) {
                assertFalse("${s.n}:${a.num} ${a.text}", a.text.contains("الحزب") || a.text.contains("الجزء") || a.text.contains("سجدة") || a.text.contains("۞") || a.text.contains("تنبيه"))
                assertTrue(a.text.isNotEmpty())
            }
        }
        assertEquals(6236, total)
        assertEquals(15, sajdas)
    }

    @Test fun juzFollowsTheMarkers() {
        val baqarah = parse(SURAHS[1])
        assertEquals(1, baqarah.ayahs.first().juz)
        assertEquals(1, baqarah.ayahs[140].juz)
        assertEquals(2, baqarah.ayahs[141].juz)   // ayah 142 starts juz 2
        assertTrue(baqarah.ayahs[141].hizbMark)
        assertEquals(30, parse(SURAHS[113]).ayahs.last().juz)
        assertTrue(parse(SURAHS[0]).ayahs.none { it.text.isEmpty() })
        assertTrue(parse(SURAHS[1]).basmala)
        assertFalse(parse(SURAHS[8]).basmala)
        assertTrue(parse(SURAHS[6]).ayahs[205].sajda)
    }

    @Test fun pageCountsFollowTheMushafStartPages() {
        assertEquals(114, SURAH_START_PAGE.size)
        assertEquals(1, surahPageCount(1))
        assertEquals(48, surahPageCount(2))
        assertEquals(1, surahPageCount(114))
        assertEquals(21, surahPageCount(9))
    }
}
