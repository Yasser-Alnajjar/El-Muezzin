package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTargetsTest {
    // Al-Baqarah's first ten ayahs, pages 1-3 / 4-7 / 8-10
    private fun ayah(n: Int) = Ayah(n, "نص $n", 1, false, false)
    private val data = SurahText(SURAHS[1], true, null, (1..10).map(::ayah))
    private val pages = listOf(0..2, 3..6, 7..9)
    private fun r(s: Int, a: Int) = AyahRef(s, a)
    // Juz 1 = 1:1..2:141, juz 2 from 2:142; quarters from 1:1, 2:5, 2:9
    private val marks = QuranMarks(listOf(r(1, 1), r(2, 142)), listOf(r(1, 1), r(2, 5), r(2, 9)))

    private fun byTitle(t: List<ListenTarget>) = t.associate { it.title to it.range }
    private val name = SURAHS[1].name

    @Test fun aroundAnAyahInTheMiddle() {
        val t = byTitle(ListenTargets.around(data, pages, 5, marks = marks))
        assertEquals(PlayRange.ayahs(2, 5..5), t["آية ${Fmt.ar(5)}"])
        assertEquals(PlayRange.ayahs(2, 4..7), t["صفحة ${Fmt.ar(2)}"])
        assertEquals(PlayRange.surah(2), t["سورة $name"])
        assertEquals(PlayRange(r(2, 5), r(2, 286)), t["سورة $name من الآية ${Fmt.ar(5)}"])
    }

    @Test fun juzAndQuarterAreComplete() {
        val t = byTitle(ListenTargets.around(data, pages, 5, marks = marks))
        // The whole juz, starting in Al-Fatiha, not just its part in this surah
        assertEquals(PlayRange(r(1, 1), r(2, 141)), t["الجزء ${JUZ_NAMES[0]}"])
        assertEquals(PlayRange(r(2, 5), r(2, 8)), t["الربع ${Fmt.ar(2)} من الحزب ${Fmt.ar(1)}"])
    }

    @Test fun entireQuranFromHere() {
        val t = byTitle(ListenTargets.around(data, pages, 5, marks = marks))
        assertEquals(PlayRange(r(2, 5), QuranOrder.LAST), t["القرآن كاملًا من هنا"])
        // From the last ayah of the Quran there is nothing further to offer
        val nas = SurahText(SURAHS[113], true, null, (1..6).map(::ayah))
        assertFalse(ListenTargets.around(nas, listOf(0..5), 6).any { it.title == "القرآن كاملًا من هنا" })
    }

    @Test fun juzAndQuarterWaitForTheMarks() {
        val t = ListenTargets.around(data, pages, 5)
        assertTrue(t.none { it.title.startsWith("الجزء") || it.title.startsWith("الربع") })
    }

    @Test fun sameAyahsAreListedOnce() {
        val t = ListenTargets.around(data, pages, 5, marks = marks)
        assertEquals(t.size, t.map { it.range }.distinct().size)
    }

    @Test fun firstAyahHasNoFromHereEntry() {
        val t = ListenTargets.around(data, pages, 1)
        assertFalse(t.any { it.title.contains("من الآية") })
        assertEquals(PlayRange.ayahs(2, 1..3), byTitle(t)["صفحة ${Fmt.ar(1)}"])
    }

    @Test fun selectionComesFirst() {
        val t = ListenTargets.around(data, pages, 2, 2..3)
        assertEquals("الآيات المحددة", t.first().title)
        assertEquals(PlayRange.ayahs(2, 2..3), t.first().range)
        assertNull(t.drop(1).firstOrNull { it.title == "الآيات المحددة" })
    }

    @Test fun describesRangesAcrossSurahs() {
        assertEquals("من ${SURAHS[0].name} ${Fmt.ar(1)} إلى $name ${Fmt.ar(141)}", ListenTargets.describe(PlayRange(r(1, 1), r(2, 141))))
    }
}
