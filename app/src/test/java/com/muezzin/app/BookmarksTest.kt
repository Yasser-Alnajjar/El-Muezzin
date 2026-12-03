package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarksTest {
    private val a = QuranBookmark(2, 1)
    private val b = QuranBookmark(18, 10)

    @Test fun savingTwiceIsIdempotent() {
        val once = QuranBookmarks.add(emptyList(), a)
        assertEquals(once, QuranBookmarks.add(once, a))
        assertEquals(1, QuranBookmarks.add(once, a).size)
    }

    @Test fun removeOnlyTouchesThatPage() {
        val l = QuranBookmarks.add(QuranBookmarks.add(emptyList(), a), b)
        assertEquals(listOf(b), QuranBookmarks.remove(l, a))
        assertEquals(l, QuranBookmarks.remove(l, QuranBookmark(3, 1)))
    }

    @Test fun roundTripKeepsOrder() {
        val l = listOf(b, a)
        assertEquals(l, QuranBookmarks.decode(QuranBookmarks.encode(l)))
    }

    @Test fun decodeDropsDuplicatesAndGarbage() {
        assertEquals(listOf(a, b), QuranBookmarks.decode("2:1,2:1,x,18:10,0:1,115:1,2:9999,1:"))
        assertTrue(QuranBookmarks.decode(null).isEmpty())
        assertTrue(QuranBookmarks.decode("").isEmpty())
    }

    private val r = AyahRangeBookmark(2, 10, 30)

    @Test fun validRangeIsAccepted() {
        assertEquals(r, AyahRanges.validate(2, " 10", "30 ").first)
        assertEquals(AyahRangeBookmark(108, 1, 3), AyahRanges.validate(108, "1", "3").first) // short surah
        assertEquals(AyahRangeBookmark(2, 1, 286), AyahRanges.validate(2, "1", "286").first) // long surah, last ayah
    }

    @Test fun invalidRangesAreRejected() {
        assertEquals(AyahRanges.Problem.REVERSED, AyahRanges.validate(2, "30", "10").second)
        assertEquals(AyahRanges.Problem.OUT_OF_SURAH, AyahRanges.validate(108, "1", "4").second)
        assertEquals(AyahRanges.Problem.OUT_OF_SURAH, AyahRanges.validate(2, "0", "5").second)
        assertEquals(AyahRanges.Problem.OUT_OF_SURAH, AyahRanges.validate(2, "1", "287").second)
        assertEquals(AyahRanges.Problem.EMPTY, AyahRanges.validate(2, "", "5").second)
        assertEquals(AyahRanges.Problem.NOT_A_NUMBER, AyahRanges.validate(2, "a", "5").second)
        assertEquals(AyahRanges.Problem.OUT_OF_SURAH, AyahRanges.validate(2, "-1", "5").second)
    }

    @Test fun rangesAreNotDuplicatedButSeveralPerSurahAreKept() {
        val other = AyahRangeBookmark(2, 40, 50)
        val l = AyahRanges.add(AyahRanges.add(AyahRanges.add(emptyList(), r), r), other)
        assertEquals(listOf(r, other), l)
        assertEquals(listOf(other), AyahRanges.remove(l, r))
    }

    @Test fun rangesRoundTripAndDropGarbage() {
        val l = listOf(r, AyahRangeBookmark(18, 1, 5))
        assertEquals(l, AyahRanges.decode(AyahRanges.encode(l)))
        assertEquals(listOf(r), AyahRanges.decode("2:10-30,2:10-30,2:30-10,2:1-999,x,2:5,0:1-2,2:a-b"))
        assertTrue(AyahRanges.decode(null).isEmpty())
    }

    @Test fun markedAyahsFollowSavedRangesOnly() {
        val l = listOf(r)
        assertTrue(AyahRanges.isMarked(l, 2, 10)); assertTrue(AyahRanges.isMarked(l, 2, 30))
        assertTrue(!AyahRanges.isMarked(l, 2, 9)); assertTrue(!AyahRanges.isMarked(l, 3, 15))
    }

    @Test fun oldPageBookmarkDataStillReads() {
        // the format written by the previous version is unchanged
        assertEquals(listOf(a, b), QuranBookmarks.decode("2:1,18:10"))
    }
}
