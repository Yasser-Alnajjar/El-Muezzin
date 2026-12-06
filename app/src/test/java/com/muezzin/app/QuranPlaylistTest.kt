package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class QuranPlaylistTest {
    private fun r(s: Int, a: Int) = AyahRef(s, a)
    private fun items(range: PlayRange, surahFile: (Int) -> Boolean = { false }) = Playlist(range, surahFile).items().toList()

    // ---- Quran order ----

    @Test fun nextAndPrevCrossSurahs() {
        assertEquals(r(1, 2), QuranOrder.next(r(1, 1)))
        assertEquals(r(2, 1), QuranOrder.next(r(1, 7)))
        assertEquals(r(1, 7), QuranOrder.prev(r(2, 1)))
        assertEquals(r(113, 5), QuranOrder.prev(r(114, 1)))
    }

    @Test fun firstAndLastAyahOfTheQuran() {
        assertEquals(r(1, 1), QuranOrder.FIRST)
        assertEquals(r(114, 6), QuranOrder.LAST)
        assertNull(QuranOrder.next(QuranOrder.LAST))
        assertNull(QuranOrder.prev(QuranOrder.FIRST))
        // The whole Quran, stepped one ayah at a time, is every ayah once
        val all = PlayRange(QuranOrder.FIRST, QuranOrder.LAST)
        assertEquals(6236, all.count)
        assertEquals(6236, Playlist(all) { false }.items().count())
        assertEquals(listOf(r(114, 6)), items(PlayRange(QuranOrder.LAST, QuranOrder.LAST)))
    }

    // ---- Playlists ----

    @Test fun withinOneSurah() {
        assertEquals((5..8).map { r(2, it) }, items(PlayRange.ayahs(2, 5..8)))
        assertEquals(listOf(r(2, 255)), items(PlayRange.ayahs(2, 255..255)))
    }

    @Test fun crossingIntoTheNextSurah() {
        assertEquals(listOf(r(1, 6), r(1, 7), r(2, 1), r(2, 2)), items(PlayRange(r(1, 6), r(2, 2))))
    }

    @Test fun acrossSeveralSurahs() {
        val list = items(PlayRange(r(112, 3), r(114, 2)))
        assertEquals(listOf(r(112, 3), r(112, 4)) + (1..5).map { r(113, it) } + listOf(r(114, 1), r(114, 2)), list)
        assertEquals(list.size, PlayRange(r(112, 3), r(114, 2)).count)
    }

    @Test fun wholeSurahFilesOnlyForSurahsHeldCompletely() {
        // Every surah held completely plays its one file; a partial first surah still plays ayah by ayah
        assertEquals(listOf(r(112, WHOLE_SURAH), r(113, WHOLE_SURAH), r(114, WHOLE_SURAH)), items(PlayRange(r(112, 1), r(114, 6))) { true })
        assertEquals(listOf(r(112, 2), r(112, 3), r(112, 4), r(113, WHOLE_SURAH), r(114, 1)), items(PlayRange(r(112, 2), r(114, 1))) { it == 113 })
    }

    @Test fun segmentsOfARange() {
        val p = PlayRange(r(2, 280), r(4, 3))
        assertEquals(280..286, p.segment(2))
        assertNull(p.segment(3)) // all of Al Imran
        assertEquals(1..3, p.segment(4))
        assertEquals(7 + 200 + 3, p.count)
    }

    // ---- Custom ranges ----

    @Test fun customRangesMayCrossSurahs() {
        assertEquals(PlayRange(r(2, 250), r(3, 10)), PlayRange.parse("2", "250", "3", "10").first)
        assertEquals(PlayRange(r(114, 6), r(114, 6)), PlayRange.parse("114", "6", "114", "6").first)
        assertEquals(PlayRange.Companion.Problem.REVERSED, PlayRange.parse("3", "1", "2", "286").second)
        assertEquals(PlayRange.Companion.Problem.OUT_OF_SURAH, PlayRange.parse("1", "8", "2", "1").second)
        assertEquals(PlayRange.Companion.Problem.NO_SURAH, PlayRange.parse("0", "1", "115", "1").second)
        assertEquals(PlayRange.Companion.Problem.EMPTY, PlayRange.parse("2", "", "3", "1").second)
        assertEquals(PlayRange.Companion.Problem.NOT_A_NUMBER, PlayRange.parse("2", "x", "3", "1").second)
    }

    // ---- Missing and failing files ----

    private val pl = Playlist(PlayRange(r(1, 6), r(2, 3))) { false }

    @Test fun missingFilesAreSkippedWhenTheyCannotArrive() {
        val have = setOf(r(2, 2))
        assertEquals(Playlist.Step.Play(r(2, 2)), pl.resolve(r(1, 6), { it in have }, { false }, { false }))
    }

    @Test fun missingFilesAreAwaitedWhileTheyDownload() {
        assertEquals(Playlist.Step.Wait(r(1, 6)), pl.resolve(r(1, 6), { false }, { false }, { true }))
        // Only the next surah can still arrive (the rest of this one could not be queued): wait there
        assertEquals(Playlist.Step.Wait(r(2, 1)), pl.resolve(r(1, 6), { false }, { false }, { it.surah == 2 }))
    }

    @Test fun damagedFilesAreReportedAndSkipped() {
        // A file that failed to play is marked damaged; playback carries on with the next one
        val damaged = mutableListOf<AyahRef>()
        val step = pl.resolve(r(1, 7), { it == r(2, 1) }, { it == r(1, 7) }, { false }) { damaged += it }
        assertEquals(Playlist.Step.Play(r(2, 1)), step)
        assertEquals(listOf(r(1, 7)), damaged)
    }

    @Test fun nothingPlayableEndsThePlayback() {
        assertEquals(Playlist.Step.End, pl.resolve(r(1, 6), { false }, { false }, { false }))
        assertEquals(Playlist.Step.End, pl.resolve(null, { true }, { false }, { true }))
        assertEquals(Playlist.Step.End, pl.resolve(pl.next(r(2, 3)), { true }, { false }, { true }))
    }

    // ---- Juz and quarters ----

    private fun ayah(n: Int, juz: Int, mark: Boolean = false) = Ayah(n, "", juz, mark, false)

    @Test fun juzAndQuarterSpanSurahs() {
        // Surah 1: juz 1; surah 2: juz 1 for ayahs 1-3, juz 2 from ayah 4; quarter marks before 1:5 and 2:2
        val s1 = SurahText(SURAHS[0], true, null, (1..7).map { ayah(it, 1, it == 5) })
        val s2 = SurahText(SURAHS[1], true, null, (1..6).map { ayah(it, if (it < 4) 1 else 2, it == 2) })
        val m = QuranMarks.from(sequenceOf(s1, s2))
        assertEquals(listOf(r(1, 1), r(2, 4)), m.juzStarts)
        assertEquals(listOf(r(1, 1), r(1, 5), r(2, 2), r(2, 4)), m.rubStarts)
        assertEquals(1 to PlayRange(r(1, 1), r(2, 3)), m.juzOf(r(1, 3)))
        assertEquals(2 to PlayRange(r(1, 5), r(2, 1)), m.rubOf(r(1, 7)))
        // The last juz and quarter run to the end of the Quran
        assertEquals(QuranOrder.LAST, m.juzOf(r(2, 5))!!.second.to)
    }

    @Test fun realTextHas30JuzAnd240Quarters() {
        val dir = listOf(File("src/main/assets/quran"), File("app/src/main/assets/quran")).firstOrNull { it.isDirectory }
        assumeTrue("bundled Quran text not found", dir != null)
        val m = QuranMarks.from(SURAHS.asSequence().map { s -> Quran.parse(s, File(dir, String.format(java.util.Locale.ROOT, "%03d.txt", s.n)).readText()) })
        assertEquals(30, m.juzStarts.size)
        assertEquals(240, m.rubStarts.size)
        assertEquals(r(1, 1), m.juzStarts[0])
        assertEquals(r(2, 142), m.juzStarts[1])
        assertEquals(r(78, 1), m.juzStarts[29])
        assertEquals(listOf(r(1, 1), r(2, 26), r(2, 44), r(2, 60), r(2, 75)), m.rubStarts.take(5))
        // Juz 1 crosses from Al-Fatiha into Al-Baqarah; the first quarter does too
        assertEquals(PlayRange(r(1, 1), r(2, 141)), m.juzOf(r(2, 10))!!.second)
        assertEquals(PlayRange(r(1, 1), r(2, 25)), m.rubOf(r(1, 1))!!.second)
        assertEquals(PlayRange(r(78, 1), QuranOrder.LAST), m.juzOf(QuranOrder.LAST)!!.second)
        assertTrue(m.rubStarts.zipWithNext().all { (a, b) -> a < b })
        // Al-Hijr: the quarter starts at 49 ("نبئ عبادي") although the text repeats its label after that ayah
        assertTrue(r(15, 49) in m.rubStarts && r(15, 50) !in m.rubStarts)
    }
}
