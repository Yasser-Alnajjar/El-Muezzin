package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QuranTimelineTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun r(s: Int, a: Int) = AyahRef(s, a)
    // Al-Baqarah 5..20: 16 ayah files with lengths 5000, 5100, ..., 6500 ms
    private val range = PlayRange.ayahs(2, 5..20)
    private val items = Playlist(range) { false }.items().toList()
    private val lengths: List<Long?> = items.indices.map { 5000L + 100L * it }

    // ---- Total length ----

    @Test fun totalIsTheSumOfEveryFile() {
        val t = RangeTimeline(lengths)
        assertTrue(t.known)
        assertEquals(16, t.count)
        assertEquals(lengths.sumOf { it!! }, t.totalMs)
        assertEquals(92000L, t.totalMs)
    }

    @Test fun unknownUntilEveryLengthIsKnown() {
        // One file still downloading: no length and no position, never a wrong one
        val partial = lengths.toMutableList().also { it[9] = null }
        val t = RangeTimeline(partial)
        assertFalse(t.known)
        assertNull(t.totalMs)
        assertNull(t.positionOf(0, 1000))
        assertNull(t.locate(1000))
        // A length that is not a real measurement is the same as none
        assertNull(RangeTimeline(lengths.toMutableList().also { it[3] = 0L }).totalMs)
        assertNull(RangeTimeline(emptyList()).totalMs)
    }

    // ---- Position across ayah transitions ----

    @Test fun positionRunsOnAcrossAyahs() {
        val t = RangeTimeline(lengths)
        assertEquals(0L, t.positionOf(0, 0))
        // The end of one ayah is exactly the start of the next: the bar does not go back to zero
        for (i in 0 until t.count - 1) assertEquals(t.positionOf(i, lengths[i]!!), t.positionOf(i + 1, 0))
        assertEquals(5000L + 5100L + 2000L, t.positionOf(2, 2000))
        assertEquals(t.totalMs, t.positionOf(15, lengths[15]!!))
        // Sampled every 250 ms through the whole range, the position never goes back
        var last = -1L
        for (i in 0 until t.count) {
            var local = 0L
            while (local <= lengths[i]!!) { val p = t.positionOf(i, local)!!; assertTrue(p >= last); last = p; local += 250 }
        }
        // The player's position is kept inside its file
        assertEquals(t.positionOf(1, lengths[1]!!), t.positionOf(1, 99_999))
        assertEquals(t.positionOf(1, 0), t.positionOf(1, -5))
        assertEquals(92000L - 12100L, t.remainingMs(2, 2000))
    }

    // ---- Seeking ----

    @Test fun seekFindsTheAyahAndTheOffsetInIt() {
        val t = RangeTimeline(lengths)
        assertEquals(RangeTimeline.Place(0, 0), t.locate(0))
        assertEquals(RangeTimeline.Place(0, 4999), t.locate(4999))
        // On a boundary: the start of the next ayah
        assertEquals(RangeTimeline.Place(1, 0), t.locate(5000))
        assertEquals(RangeTimeline.Place(2, 1), t.locate(10101))
        // Outside the range: its two ends
        assertEquals(RangeTimeline.Place(0, 0), t.locate(-300))
        assertEquals(RangeTimeline.Place(15, 6500), t.locate(t.totalMs!!))
        assertEquals(RangeTimeline.Place(15, 6500), t.locate(10_000_000))
        // Every place maps back to the same position
        for (g in 0..t.totalMs!! step 137) { val p = t.locate(g)!!; assertEquals(g, t.positionOf(p.index, p.offsetMs)) }
        // The ayah found is the right one of the range
        val p = t.locate(t.startOf(7)!! + 1234)!!
        assertEquals(r(2, 12), items[p.index])
        assertEquals(1234L, p.offsetMs)
    }

    @Test fun seekToAnAyahNotDownloadedYetWaitsForItThenStartsAtTheOffset() {
        // Lengths known for all (cached from an earlier download), but ayah 12 is not on the device
        val t = RangeTimeline(lengths)
        val place = t.locate(t.startOf(7)!! + 3000)!!
        val target = items[place.index]
        assertEquals(r(2, 12), target)
        val pending = PendingSeek(target, place.offsetMs)
        val pl = Playlist(range) { false }
        val onDevice = items.toSet() - target
        // With a reciter to download from, the player waits for that ayah instead of skipping it...
        assertEquals(Playlist.Step.Wait(target), pl.resolve(target, isDone = { it in onDevice }, isDamaged = { false }, canWait = { true }))
        // ...and starts it at the offset once it has arrived
        assertEquals(Playlist.Step.Play(target), pl.resolve(target, isDone = { true }, isDamaged = { false }, canWait = { true }))
        assertEquals(3000L, pending.offsetFor(target))
        // If it cannot arrive, the next ayah plays from its beginning, and the position follows it
        val next = pl.resolve(target, isDone = { it in onDevice }, isDamaged = { false }, canWait = { false })
        assertEquals(Playlist.Step.Play(r(2, 13)), next)
        assertEquals(0L, pending.offsetFor(r(2, 13)))
        assertEquals(t.startOf(8), t.positionOf(items.indexOf(r(2, 13)), pending.offsetFor(r(2, 13))))
    }

    // ---- Playback while the ayahs ahead are still downloading ----

    @Test fun playbackGoesOnWhileTheRestDownloadsAndTheBarAppearsWhenAllLengthsAreKnown() {
        val pl = Playlist(range) { false }
        val downloaded = mutableSetOf(r(2, 5)) // only the first ayah is here
        val known = MutableList<Long?>(items.size) { null }
        known[0] = lengths[0]
        // The first ayah plays at once, before the rest of the range is downloaded
        assertEquals(Playlist.Step.Play(r(2, 5)), pl.resolve(pl.first(), { it in downloaded }, { false }, { true }))
        // The next one is still downloading: the player waits for it rather than ending or skipping
        assertEquals(Playlist.Step.Wait(r(2, 6)), pl.resolve(pl.next(r(2, 5)), { it in downloaded }, { false }, { true }))
        // Meanwhile the range's length is not known, so no bar is given
        assertNull(RangeTimeline(known).totalMs)
        // The downloads arrive one after another; once every length is known the full bar appears
        items.forEachIndexed { i, it -> downloaded += it; known[i] = lengths[i] }
        assertEquals(Playlist.Step.Play(r(2, 6)), pl.resolve(r(2, 6), { it in downloaded }, { false }, { true }))
        assertEquals(92000L, RangeTimeline(known).totalMs)
    }

    // ---- Length cache ----

    private fun cacheFile() = File(tmp.root, "r7.tsv")

    @Test fun cacheKeepsLengthsBetweenRuns() {
        val c = DurationCache(cacheFile())
        c.put(r(2, 5), fileSize = 40_000, ms = 5000)
        c.put(AyahRef(18, WHOLE_SURAH), fileSize = 9_000_000, ms = 1_200_000)
        c.save()
        val again = DurationCache(cacheFile())
        assertEquals(5000L, again.get(r(2, 5), 40_000))
        assertEquals(1_200_000L, again.get(AyahRef(18, WHOLE_SURAH), 9_000_000))
        assertNull(again.get(r(2, 6), 40_000))
    }

    @Test fun anOutdatedEntryIsNotUsedAndIsReplaced() {
        val c = DurationCache(cacheFile())
        c.put(r(2, 5), fileSize = 40_000, ms = 5000)
        // The file was downloaded again from a changed source: another size, so the old length no longer describes it
        assertNull(c.get(r(2, 5), 41_234))
        c.put(r(2, 5), fileSize = 41_234, ms = 5150)
        assertEquals(5150L, c.get(r(2, 5), 41_234))
        // A file not on the device (yet) keeps the length measured from this reciter's recording before
        assertEquals(5150L, c.get(r(2, 5), null))
    }

    @Test fun missingOrBrokenCacheIsEmptyAndBadMeasurementsAreIgnored() {
        assertNull(DurationCache(File(tmp.root, "none.tsv")).get(r(2, 5), null))
        assertNull(DurationCache(null).get(r(2, 5), null))
        cacheFile().writeText("002005\t40000\t5000\nnot a line\n002006\tx\t5100\n002007\t40000\t-3\n2008\t1\t1\n002009\t0\t5000\n002010\t39000\t4900", Charsets.UTF_8)
        val c = DurationCache(cacheFile())
        assertEquals(5000L, c.get(r(2, 5), 40_000))
        assertEquals(4900L, c.get(r(2, 10), 39_000))
        for (a in 6..9) assertNull(c.get(r(2, a), null))
        assertFalse(c.dirty)
        c.put(r(2, 11), fileSize = 40_000, ms = 0)
        c.put(r(2, 11), fileSize = 0, ms = 5000)
        assertNull(c.get(r(2, 11), null))
        assertFalse(c.dirty)
        // The same measurement again changes nothing
        c.put(r(2, 5), fileSize = 40_000, ms = 5000)
        assertFalse(c.dirty)
    }
}
