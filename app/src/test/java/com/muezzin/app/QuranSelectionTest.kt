package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranSelectionTest {
    private fun r(s: Int, a: Int) = AyahRef(s, a)
    // fake text: "<s>.<a>" per ayah, only counts matter here
    private val ayahsOf = { s: Int -> (1..SURAHS[s - 1].ayahs).map { Ayah(it, "$s.$it", 1, false, false) } }

    @Test fun oneAyah() {
        val s = QuranSelection(r(2, 5), r(2, 5))
        assertEquals(1, s.count)
        assertEquals("2.5 ﴿٥﴾", s.body(ayahsOf))
        assertEquals("سورة البقرة: الآية ٥", s.label())
    }

    @Test fun rangeWithinSurahIncludesEveryAyahOnceInOrder() {
        val s = QuranSelection(r(2, 1), r(2, 20))
        assertEquals(20, s.count)
        val nums = Regex("2\\.(\\d+) ").findAll(s.body(ayahsOf)).map { it.groupValues[1].toInt() }.toList()
        assertEquals((1..20).toList(), nums)
        assertTrue(r(2, 13) in s); assertFalse(r(2, 21) in s); assertFalse(r(3, 1) in s)
    }

    @Test fun laterTapKeepsAnchorEvenFarAway() {
        val s = QuranSelection(r(2, 1), r(2, 1)).extendTo(r(2, 20))
        assertEquals(r(2, 1), s.anchor); assertEquals(20, s.count)
    }

    @Test fun reverseOrderGivesTheSameRange() {
        val fwd = QuranSelection(r(2, 5), r(2, 30)); val back = QuranSelection(r(2, 30), r(2, 5))
        assertEquals(fwd.lo, back.lo); assertEquals(fwd.hi, back.hi)
        assertEquals(fwd.body(ayahsOf), back.body(ayahsOf)); assertEquals(26, back.count)
        assertEquals(10, QuranSelection(r(2, 10), r(2, 10)).extendTo(r(2, 1)).count)
    }

    @Test fun selectionSurvivesPagesOfTheSameSurah() {
        // pages are not part of the selection at all: only surah + ayah numbers, so the same surah always sees it
        val s = QuranSelection(r(1, 1), r(1, 1))
        assertEquals(s, s.forSurah(1))
        assertEquals(s.extendTo(r(1, 5)), s.extendTo(r(1, 5)).forSurah(1))
    }

    @Test fun selectionIsDroppedWhenAnotherSurahOpens() {
        val s = QuranSelection(r(1, 1), r(1, 7))
        assertEquals(null, s.forSurah(2)) // Fatiha -> Baqara, from Next, search, bookmarks or the list alike
        assertEquals(null, s.forSurah(114))
        assertEquals(null, QuranSelection(r(2, 3), r(2, 3)).forSurah(1)) // going back to an earlier surah
    }

    @Test fun shareTextCarriesTheWholeRange() {
        val item = QuranSelection(r(2, 1), r(2, 3)).item(ayahsOf)
        val t = ShareText.of(item)
        assertTrue(t.contains("2.1 ") && t.contains("2.2 ") && t.contains("2.3 "))
        assertTrue(t.endsWith("— سورة البقرة: الآيات ١ - ٣"))
    }
}
