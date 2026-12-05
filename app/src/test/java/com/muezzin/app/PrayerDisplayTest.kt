package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PrayerDisplayTest {
    private val zone = ZoneId.of("Africa/Cairo")
    private fun at(d: LocalDate, h: Int, m: Int = 0, sec: Int = 0) =
        d.atTime(h, m, sec).atZone(zone).toInstant().toEpochMilli()

    /** Fake days: Dhuhr at 12:15 as in the example, and Isha at 23:50 so its window crosses midnight. */
    private val fixedDay: (LocalDate) -> PrayerCalc.Day = { d ->
        PrayerCalc.Day(d, at(d, 6, 30), mapOf(
            Prayer.FAJR to at(d, 5), Prayer.SHURUQ to at(d, 6, 30), Prayer.DHUHR to at(d, 12, 15),
            Prayer.ASR to at(d, 15), Prayer.MAGHRIB to at(d, 18), Prayer.ISHA to at(d, 23, 50)
        ))
    }
    private val d = LocalDate.of(2026, 12, 5)
    private val s = AppSettings()
    private fun state(now: Long) = PrayerDisplay.of(s, now, zone, fixedDay)

    @Test fun immediatelyWhenPrayerBegins() {
        val st = state(at(d, 12, 15))
        assertTrue(st.showElapsed)
        assertEquals(Prayer.DHUHR, st.current)
        assertEquals(Prayer.DHUHR, st.focus)
        assertEquals(at(d, 12, 15), st.focusTime)
        assertEquals(0L, st.elapsedMs)
        assertEquals("٠٠:٠٠", Fmt.elapsed(st.elapsedMs))
        assertEquals("مرّ على أذان الظهر", st.elapsedTitle)
        assertEquals("منذ أقل من دقيقة", Fmt.sinceMinutes(st.elapsedMs))
    }

    @Test fun fourMinutesAfter() {
        val st = state(at(d, 12, 19))
        assertTrue(st.showElapsed)
        assertEquals("٠٤:٠٠", Fmt.elapsed(st.elapsedMs))
        assertEquals("منذ ٤ دقائق", Fmt.sinceMinutes(st.elapsedMs))
    }

    @Test fun fifteenAndNineteenMinutesAfter() {
        assertEquals("١٥:٠٠", Fmt.elapsed(state(at(d, 12, 30)).elapsedMs))
        val st = state(at(d, 12, 34, 59))
        assertTrue(st.showElapsed)
        assertEquals(Prayer.DHUHR, st.focus)
        assertEquals("١٩:٥٩", Fmt.elapsed(st.elapsedMs))
        assertEquals("منذ ١٩ دقيقة", Fmt.sinceMinutes(st.elapsedMs))
    }

    @Test fun exactlyTwentyMinutesReturnsToCountdown() {
        val st = state(at(d, 12, 35))
        assertFalse(st.showElapsed)
        assertEquals(Prayer.ASR, st.focus)
        assertEquals(at(d, 15), st.focusTime)
        assertNull(st.elapsedEndsAt)
    }

    @Test fun afterTwentyMinutes() {
        val st = state(at(d, 13, 0))
        assertFalse(st.showElapsed)
        assertEquals(Prayer.ASR, st.next.prayer)
        assertEquals(Prayer.DHUHR, st.current)
    }

    @Test fun windowEndIsKnownForTheRefreshAlarm() {
        assertEquals(at(d, 12, 35), state(at(d, 12, 19)).elapsedEndsAt)
    }

    @Test fun transitionToNextPrayer() {
        val before = state(at(d, 14, 59, 59))
        assertFalse(before.showElapsed)
        assertEquals(Prayer.ASR, before.focus)
        val after = state(at(d, 15))
        assertTrue(after.showElapsed)
        assertEquals(Prayer.ASR, after.current)
        assertEquals(Prayer.MAGHRIB, after.next.prayer)
    }

    @Test fun everyPrayerGetsTheSameRule() {
        for (p in Prayer.values()) {
            val start = fixedDay(d).timeOf(p)
            val inside = state(start + 4 * 60_000L)
            assertTrue(p.name, inside.showElapsed)
            assertEquals(p, inside.focus)
            assertEquals(4 * 60_000L, inside.elapsedMs)
            assertFalse(p.name, state(start + PrayerDisplay.ELAPSED_WINDOW_MS).showElapsed)
        }
        assertEquals("مرّ على وقت الشروق", PrayerDisplay.elapsedTitle(Prayer.SHURUQ))
    }

    /** Nothing is kept in memory: a fresh computation after process death or a reboot gives the same answer at the same moment. */
    @Test fun restartOrRebootInsideTheWindowRecovers() {
        val now = at(d, 12, 27, 30)
        val first = state(now)
        val afterRestart = PrayerDisplay.of(AppSettings(), now, zone, fixedDay)
        assertEquals(first, afterRestart)
        assertEquals("١٢:٣٠", Fmt.elapsed(afterRestart.elapsedMs))
        // A later refresh continues from the prayer's start, never from 00:00
        assertEquals("١٣:٣٠", Fmt.elapsed(state(now + 60_000L).elapsedMs))
    }

    @Test fun ishaWindowCrossesMidnight() {
        val beforeMidnight = state(at(d, 23, 59, 59))
        assertTrue(beforeMidnight.showElapsed)
        assertEquals(Prayer.ISHA, beforeMidnight.current)
        val afterMidnight = state(at(d.plusDays(1), 0, 5))
        assertTrue(afterMidnight.showElapsed)
        assertEquals(Prayer.ISHA, afterMidnight.current)
        assertEquals(at(d, 23, 50), afterMidnight.currentStart)
        assertEquals("١٥:٠٠", Fmt.elapsed(afterMidnight.elapsedMs))
        val ended = state(at(d.plusDays(1), 0, 10))
        assertFalse(ended.showElapsed)
        assertEquals(Prayer.FAJR, ended.focus)
        assertEquals(at(d.plusDays(1), 5), ended.focusTime)
    }

    @Test fun fajrStartsItsOwnWindowThenShuruqCountdown() {
        val st = state(at(d, 5, 3))
        assertTrue(st.showElapsed)
        assertEquals(Prayer.FAJR, st.current)
        assertEquals("مرّ على أذان الفجر", st.elapsedTitle)
        val later = state(at(d, 5, 20))
        assertFalse(later.showElapsed)
        assertEquals(Prayer.SHURUQ, later.focus)
    }

    /** PrayerCalc.next now reads from the same state, so its existing behavior is unchanged. */
    @Test fun nextIsTheSharedState() {
        val real = AppSettings()
        val now = System.currentTimeMillis()
        val a = PrayerDisplay.of(real, now).next
        val b = PrayerCalc.next(real, now)
        // The library's computed times shift by a few ms between calls (see AlarmReceiver.DUPLICATE_WINDOW_MS)
        assertEquals(a.prayer, b.prayer)
        assertEquals(a.time.toDouble(), b.time.toDouble(), 1000.0)
        assertEquals(a.prev.toDouble(), b.prev.toDouble(), 1000.0)
    }

    @Test fun arabicMinuteForms() {
        assertEquals("منذ دقيقة", Fmt.sinceMinutes(60_000L))
        assertEquals("منذ دقيقتين", Fmt.sinceMinutes(2 * 60_000L))
        assertEquals("منذ ١٠ دقائق", Fmt.sinceMinutes(10 * 60_000L))
        assertEquals("منذ ١١ دقيقة", Fmt.sinceMinutes(11 * 60_000L))
    }
}
