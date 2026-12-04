package com.muezzin.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class RamadanTest {
    // Ramadan 1448, Umm al-Qura, no Hijri adjustment
    private val y = 1448
    private val calc = PrayerCalc.gregOf(y, 9, 1, 0)
    private fun s(shift: Int) = AppSettings(ramadanShifts = if (shift == 0) emptyMap() else mapOf(y to shift))

    @Test fun calculatedStartWithoutShift() {
        val p = Ramadan.period(y, s(0))
        assertEquals(calc, p.start)
        assertEquals(calc, p.calculatedStart)
        assertEquals(1, p.dayOf(calc))
        assertEquals(0, p.dayOf(calc.minusDays(1)))
        assertEquals(p.length, p.dayOf(p.end))
        assertEquals(0, p.dayOf(p.end.plusDays(1)))
    }

    @Test fun oneDayEarlier() {
        // 1448: a 29-day calculated Ramadan, so starting a day earlier keeps the calculated Eid and makes it 30 days
        val p = Ramadan.period(y, s(1))
        assertEquals(calc, p.calculatedStart) // the calculated date itself never changes
        assertEquals(calc.minusDays(1), p.start)
        assertEquals(1, p.dayOf(calc.minusDays(1)))
        assertEquals(2, p.dayOf(calc))
        assertEquals(30, p.length)
        assertEquals(Ramadan.period(y, s(0)).eid, p.eid)
        assertTrue(Ramadan.isRamadan(calc.minusDays(1), s(1)))
        assertFalse(Ramadan.isRamadan(calc.minusDays(1), s(0)))
    }

    @Test fun oneDayLater() {
        // 1448 has 29 calculated days: starting a day later cannot shorten it to 28, so Eid moves a day
        val p = Ramadan.period(y, s(-1))
        assertEquals(calc.plusDays(1), p.start)
        assertEquals(0, p.dayOf(calc))
        assertEquals(1, p.dayOf(calc.plusDays(1)))
        assertEquals(29, p.length)
        assertEquals(Ramadan.period(y, s(0)).eid.plusDays(1), p.eid)
        assertFalse(Ramadan.isRamadan(calc, s(-1)))
    }

    /** Ramadan 1447 in Egypt: Umm al-Qura starts 18 Feb (30 days, Eid 20 Mar); Egypt started 19 Feb, Eid 20 Mar. */
    @Test fun egypt1447LaterStartKeepsEid() {
        val y = 1447
        val st = AppSettings(ramadanShifts = mapOf(y to -1))
        val p = Ramadan.period(y, st)
        assertEquals(LocalDate.of(2026, 2, 18), p.calculatedStart)
        assertEquals(LocalDate.of(2026, 2, 19), p.start)
        assertEquals(29, p.length)
        assertEquals(LocalDate.of(2026, 3, 19), p.end)
        assertEquals(LocalDate.of(2026, 3, 20), p.eid)
        assertEquals(0, p.dayOf(LocalDate.of(2026, 3, 20)))
        assertFalse(Ramadan.isRamadan(LocalDate.of(2026, 3, 20), st))
        // Crosses February into March with consistent day numbers
        assertEquals(10, p.dayOf(LocalDate.of(2026, 2, 28)))
        assertEquals(11, p.dayOf(LocalDate.of(2026, 3, 1)))
        // The calendar's Hijri dates agree with the Ramadan screen
        assertEquals(PrayerCalc.H(y, 8, 30), Ramadan.hijri(LocalDate.of(2026, 2, 18), st))
        assertEquals(PrayerCalc.H(y, 9, 1), Ramadan.hijri(LocalDate.of(2026, 2, 19), st))
        assertEquals(PrayerCalc.H(y, 9, 29), Ramadan.hijri(LocalDate.of(2026, 3, 19), st))
        assertEquals(PrayerCalc.H(y, 10, 1), Ramadan.hijri(LocalDate.of(2026, 3, 20), st))
        // Occasions follow the corrected dates
        val ev = PrayerCalc.upcomingEvents(LocalDate.of(2026, 2, 1), st, 10).associate { it.name to it.date }
        assertEquals(LocalDate.of(2026, 2, 19), ev["بداية شهر رمضان"])
        assertEquals(LocalDate.of(2026, 3, 17), ev["ليلة القدر (تقريباً)"])
        assertEquals(LocalDate.of(2026, 3, 20), ev["عيد الفطر"])
    }

    @Test fun earlierStartOf30DayMonthStaysAt30() {
        val p = Ramadan.period(1447, AppSettings(ramadanShifts = mapOf(1447 to 1)))
        assertEquals(LocalDate.of(2026, 2, 17), p.start)
        assertEquals(30, p.length)
        assertEquals(LocalDate.of(2026, 3, 19), p.eid)
    }

    @Test fun lengthIsAlways29Or30AndEidNeverInside() {
        for (yy in 1440..1460) for (sh in -1..1) {
            val p = Ramadan.period(yy, 0, sh)
            assertTrue("$yy/$sh", p.length in 29..30)
            assertFalse("$yy/$sh", p.eid in p)
            assertEquals(p.end.plusDays(1), p.eid)
            if (sh == 0) assertEquals(PrayerCalc.monthLength(yy, 9), p.length) // as calculated: unchanged
            assertEquals(PrayerCalc.H(yy, 10, 1), Ramadan.hijri(p.eid, AppSettings(ramadanShifts = mapOf(yy to sh))))
            assertEquals(PrayerCalc.H(yy, 9, p.length), Ramadan.hijri(p.end, AppSettings(ramadanShifts = mapOf(yy to sh))))
        }
    }

    @Test fun everyMonthIs29Or30DaysWithNoGaps() {
        for (yy in 1400..1500) for (sh in -1..1) for (adj in -2..2) {
            val st = AppSettings(hijriAdjust = adj, ramadanShifts = mapOf(yy to sh))
            val starts = Ramadan.monthStarts(yy, st)
            // Consecutive years join with no gap or overlap, and only the year after can move (never this one's start)
            assertEquals(PrayerCalc.gregOf(yy, 1, 1, adj), starts.first())
            assertEquals(Ramadan.monthStarts(yy + 1, st).first(), starts.last())
            for (m in 1..12) {
                val (first, len) = Ramadan.month(yy, m, st)
                assertTrue("$yy/$m shift $sh adj $adj: $len", len in 29..30)
                assertEquals(starts[m], first.plusDays(len.toLong()))
                assertEquals(PrayerCalc.H(yy, m, 1), Ramadan.hijri(first, st))
                assertEquals(PrayerCalc.H(yy, m, len), Ramadan.hijri(first.plusDays(len - 1L), st))
            }
        }
    }

    /** 1457, "one day earlier": Ramadan and the three months after it all have 30 days, so Eid's extra day reaches Muharram. */
    @Test fun earlierEidCarriesIntoTheNextYear() {
        val st = AppSettings(ramadanShifts = mapOf(1457 to 1))
        (10..12).forEach { assertEquals(30, PrayerCalc.monthLength(1457, it)) }
        assertEquals(30, Ramadan.month(1457, 12, st).second)
        val muharram = PrayerCalc.gregOf(1458, 1, 1, 0)
        assertEquals(muharram.minusDays(1), Ramadan.month(1458, 1, st).first)
        assertEquals(PrayerCalc.H(1458, 1, 1), Ramadan.hijri(muharram.minusDays(1), st))
        // Months stay valid across the year boundary, seen from either year
        for (d in 0L..90L) {
            val date = muharram.minusDays(45).plusDays(d)
            assertTrue(Ramadan.hijri(date, st).d in 1..30)
        }
    }

    @Test fun noCorrectionIsExactlyTheCalculatedCalendar() {
        val st = AppSettings(hijriAdjust = 1)
        var d = LocalDate.of(2026, 6, 1)
        while (d.isBefore(LocalDate.of(2028, 6, 1))) {
            assertEquals(PrayerCalc.h(d, 1), Ramadan.hijri(d, st))
            d = d.plusDays(1)
        }
    }

    /** 1448, "one day later": Umm al-Qura's Sha'ban has 30 days, so the day before the new start is 30 Sha'ban, never 31. */
    @Test fun laterStartAfter30DayShabanNeverShows31() {
        val st = AppSettings(ramadanShifts = mapOf(y to -1))
        fun h(m: Int, d: Int) = PrayerCalc.H(y, m, d)
        assertEquals(h(9, 1), Ramadan.hijri(LocalDate.of(2027, 2, 9), st))
        assertEquals(h(8, 30), Ramadan.hijri(LocalDate.of(2027, 2, 8), st)) // the extra day
        assertEquals(h(8, 1), Ramadan.hijri(LocalDate.of(2027, 1, 10), st))
        assertEquals(h(7, 30), Ramadan.hijri(LocalDate.of(2027, 1, 9), st)) // Rajab passes the day back too
        assertEquals(h(7, 1), Ramadan.hijri(LocalDate.of(2026, 12, 11), st))
        assertEquals(h(6, 30), Ramadan.hijri(LocalDate.of(2026, 12, 10), st)) // 29-day Jumada al-Akhira takes it
        assertEquals(h(6, 1), Ramadan.hijri(LocalDate.of(2026, 11, 11), st)) // and starts as calculated
        assertEquals(LocalDate.of(2027, 1, 10) to 30, Ramadan.month(y, 8, st))
        // Eid side: 29 days of Shawwal, then Dhu al-Qa'dah as calculated
        assertEquals(LocalDate.of(2027, 3, 10) to 29, Ramadan.month(y, 10, st))
        assertEquals(PrayerCalc.gregOf(y, 11, 1, 0), Ramadan.month(y, 11, st).first)
        // Occasions follow the same calendar
        val ev = PrayerCalc.upcomingEvents(LocalDate.of(2027, 1, 1), st, 10).associate { it.name to it.date }
        assertEquals(LocalDate.of(2027, 1, 24), ev["ليلة النصف من شعبان"])
        assertEquals(LocalDate.of(2027, 2, 9), ev["بداية شهر رمضان"])
        assertEquals(LocalDate.of(2027, 3, 10), ev["عيد الفطر"])
        // Records recorded on 7 and 8 Feb stay on those dates
        val log = FastLog(LocalDate.of(2027, 2, 7), "21")
        val p = Ramadan.period(y, st)
        assertEquals(FastStatus.MISSED, Ramadan.calendarStatus(LocalDate.of(2027, 2, 7), LocalDate.of(2027, 2, 8), log, p))
        assertEquals(FastStatus.FASTED, Ramadan.calendarStatus(LocalDate.of(2027, 2, 8), LocalDate.of(2027, 2, 8), log, p))
    }

    /** 1447, "one day earlier": Umm al-Qura's Sha'ban has 29 days, so the shorter Sha'ban passes a day back instead of having 28. */
    @Test fun earlierStartAfter29DayShabanNeverHas28() {
        val st = AppSettings(ramadanShifts = mapOf(1447 to 1))
        val (first, len) = Ramadan.month(1447, 8, st)
        assertEquals(29, len)
        assertEquals(LocalDate.of(2026, 1, 19), first)
        assertEquals(PrayerCalc.H(1447, 8, 29), Ramadan.hijri(LocalDate.of(2026, 2, 16), st))
        assertEquals(PrayerCalc.H(1447, 9, 1), Ramadan.hijri(LocalDate.of(2026, 2, 17), st))
    }

    @Test fun shiftDoesNotAccumulateAndRestores() {
        // The setting is absolute and clamped: picking "earlier" again, or a larger value, still means one day
        assertEquals(calc.minusDays(1), Ramadan.period(y, 0, 1).start)
        assertEquals(calc.minusDays(1), Ramadan.period(y, 0, 5).start)
        assertEquals(calc.plusDays(1), Ramadan.period(y, 0, -3).start)
        // Back to 0 restores the calculated date
        assertEquals(calc, Ramadan.period(y, 0, 0).start)
    }

    @Test fun shiftIsPerYear() {
        val st = AppSettings(ramadanShifts = mapOf(y to 1))
        assertEquals(PrayerCalc.gregOf(y + 1, 9, 1, 0), Ramadan.period(y + 1, st).start)
    }

    @Test fun currentPicksOngoingOrNext() {
        assertEquals(y, Ramadan.current(LocalDate.of(2026, 12, 4), s(0)).year)
        assertEquals(y, Ramadan.current(calc.plusDays(3), s(0)).year)
        val end = Ramadan.period(y, s(0)).end
        assertEquals(y + 1, Ramadan.current(end.plusDays(1), s(0)).year)
        // With "one day later" the last day moves past the calculated end, so it is still this Ramadan
        assertEquals(y, Ramadan.current(end.plusDays(1), s(-1)).year)
    }

    @Test fun legacyLogReadsUnchanged() {
        // A log from an older version: day i counted from the start in use, kept byte for byte
        val old = "1120" + "0".repeat(26)
        val log = FastLog(calc, old)
        assertEquals(FastStatus.FASTED, log.statusOn(calc))
        assertEquals(FastStatus.MISSED, log.statusOn(calc.plusDays(2)))
        assertEquals(FastStatus.UNSPECIFIED, log.statusOn(calc.plusDays(3)))
        assertNull(log.statusOn(calc.minusDays(1)))
        assertNull(log.statusOn(calc.plusDays(30)))
        // Short or damaged logs never fail
        assertEquals(FastStatus.MISSED, FastLog(calc, "02").statusOn(calc.plusDays(1)))
        assertEquals(FastStatus.UNSPECIFIED, FastLog(calc, "x1").statusOn(calc))
        assertNull(FastLog(calc, "12").statusOn(calc.plusDays(5)))
    }

    @Test fun setChangesOnlyOneDate() {
        var log = FastLog(calc, "12")
        log = log.with(calc.plusDays(4), FastStatus.FASTED)
        assertEquals("1200100000" + "0".repeat(20), log.raw)
        assertEquals(calc, log.anchor)
        log = log.with(calc.plusDays(4), FastStatus.MISSED)
        assertEquals(FastStatus.MISSED, log.statusOn(calc.plusDays(4)))
        log = log.with(calc.plusDays(4), FastStatus.UNSPECIFIED)
        assertEquals(FastStatus.UNSPECIFIED, log.statusOn(calc.plusDays(4)))
        // New records start a 30-day log
        assertEquals(30, FastLog(calc, "").with(calc, FastStatus.FASTED).raw.length)
    }

    @Test fun changingTheCorrectionNeverMovesRecords() {
        // Recorded with the calculated start: day 1 fasted, day 2 missed
        var log = FastLog(calc, "12")
        // The user then says Ramadan started a day earlier: day 1 is now calc - 1, which has no record
        val earlier = Ramadan.period(y, s(1))
        assertNull(log.statusOn(earlier.dateOf(1)))
        assertEquals(FastStatus.FASTED, log.statusOn(earlier.dateOf(2))) // still on calc, its own date
        // Recording that new first day extends the log backwards without touching the others
        log = log.with(earlier.dateOf(1), FastStatus.FASTED)
        assertEquals(earlier.start, log.anchor)
        assertEquals(FastStatus.FASTED, log.statusOn(calc))
        assertEquals(FastStatus.MISSED, log.statusOn(calc.plusDays(1)))
        assertEquals(FastStatus.FASTED, log.statusOn(earlier.start))
        // And back to the calculated start: calc's record is still there
        assertEquals(FastStatus.FASTED, log.statusOn(Ramadan.period(y, s(0)).dateOf(1)))
    }

    @Test fun calendarStatusIsReadOnlyView() {
        val p = Ramadan.period(y, s(0))
        val today = p.dateOf(10)
        val log = FastLog(p.start, "12")
        assertEquals(FastStatus.FASTED, Ramadan.calendarStatus(p.dateOf(1), today, log, p))
        assertEquals(FastStatus.MISSED, Ramadan.calendarStatus(p.dateOf(2), today, log, p))
        assertEquals(FastStatus.UNSPECIFIED, Ramadan.calendarStatus(p.dateOf(3), today, log, p)) // started, unmarked
        assertNull(Ramadan.calendarStatus(p.dateOf(11), today, log, p)) // not started yet
        assertNull(Ramadan.calendarStatus(p.eid, p.eid.plusDays(5), FastLog(p.start, "0".repeat(30)), p)) // Eid
        assertNull(Ramadan.calendarStatus(p.start.minusDays(1), today, log, p))
        // No log at all: nothing is shown, never "missed"
        assertNull(Ramadan.calendarStatus(p.dateOf(1), today, null, p))
        // Years later the history is still shown on its dates
        assertEquals(FastStatus.FASTED, Ramadan.calendarStatus(p.dateOf(1), today.plusYears(3), log, p))
        // A record kept from an earlier correction stays visible on its own date even outside the current range
        val later = Ramadan.period(y, s(-1))
        assertEquals(FastStatus.FASTED, Ramadan.calendarStatus(calc, today, log, later))
    }

    @Test fun onlyPastAndCurrentDaysAreEditable() {
        // Today is Ramadan day 5
        (1..5).forEach { assertTrue(FastStatus.editable(it, 5, 30)) }
        (6..30).forEach { assertFalse(FastStatus.editable(it, 5, 30)) }
        // Outside Ramadan nothing is editable; day 30 of a 29-day month never is
        assertFalse(FastStatus.editable(1, 0, 30))
        assertFalse(FastStatus.editable(30, 29, 29))
        assertTrue(FastStatus.editable(29, 29, 29))
    }
}
