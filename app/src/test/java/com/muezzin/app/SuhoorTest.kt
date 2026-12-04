package com.muezzin.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class SuhoorTest {
    private val zone = ZoneId.of("Africa/Cairo")
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun local(t: Long?) = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(t!!), zone)

    private var fajrMinute = 5 * 60
    /** Fake days: Fajr at [fajrMinute] every day. */
    private val fixedDay: (LocalDate) -> PrayerCalc.Day = { d ->
        PrayerCalc.Day(d, at(d, 6, 30), mapOf(
            Prayer.FAJR to at(d, fajrMinute / 60, fajrMinute % 60), Prayer.SHURUQ to at(d, 6, 30), Prayer.DHUHR to at(d, 12),
            Prayer.ASR to at(d, 15), Prayer.MAGHRIB to at(d, 18), Prayer.ISHA to at(d, 19, 30)
        ))
    }
    private val d = LocalDate.of(2027, 2, 10)
    private val always: (LocalDate) -> Boolean = { true }
    private fun next(s: AppSettings, now: Long, ramadan: (LocalDate) -> Boolean = always) = Suhoor.next(s, now, zone, fixedDay, ramadan)

    @Test fun defaultIsOneHourBeforeFajr() {
        val s = AppSettings()
        assertTrue(s.suhoorOn && s.suhoorAuto)
        assertEquals(60, s.suhoorBeforeFajr)
        assertEquals(LocalDateTime.of(2027, 2, 11, 4, 0), local(next(s, at(d, 22))))
        assertEquals(LocalDateTime.of(2027, 2, 10, 4, 0), local(next(s, at(d, 1))))
    }

    @Test fun customIntervalAndFajrChanges() {
        val s = AppSettings(suhoorBeforeFajr = 90)
        assertEquals(LocalDateTime.of(2027, 2, 11, 3, 30), local(next(s, at(d, 22))))
        fajrMinute = 4 * 60 + 40 // Fajr moves: the automatic time follows it
        assertEquals(LocalDateTime.of(2027, 2, 11, 3, 10), local(next(s, at(d, 22))))
        assertEquals(Suhoor.MAX_BEFORE_FAJR, Suhoor.clampBefore(1000))
        assertEquals(Suhoor.MIN_BEFORE_FAJR, Suhoor.clampBefore(0))
    }

    @Test fun manualTimeAndSwitchingBack() {
        val manual = AppSettings(suhoorAuto = false, suhoorMinute = 3 * 60 + 15)
        assertEquals(LocalDateTime.of(2027, 2, 11, 3, 15), local(next(manual, at(d, 22))))
        // A manual time before midnight belongs to the next morning's fast
        val late = manual.copy(suhoorMinute = 23 * 60 + 30)
        assertEquals(LocalDateTime.of(2027, 2, 10, 23, 30), local(next(late, at(d, 22))))
        // Back to automatic: the chosen time is kept but no longer used
        val auto = manual.copy(suhoorAuto = true)
        assertEquals(3 * 60 + 15, auto.suhoorMinute)
        assertEquals(LocalDateTime.of(2027, 2, 11, 4, 0), local(next(auto, at(d, 22))))
    }

    @Test fun offOrOutsideRamadanSchedulesNothing() {
        assertNull(next(AppSettings(suhoorOn = false), at(d, 22)))
        assertNull(next(AppSettings(), at(d, 22)) { false })
        // Only Ramadan fast days: the first is two days ahead
        val first = d.plusDays(2)
        assertEquals(LocalDateTime.of(2027, 2, 12, 4, 0), local(next(AppSettings(), at(d, 22)) { !it.isBefore(first) }))
    }

    @Test fun followsTheRamadanStartCorrection() {
        val y = 1448
        val calc = PrayerCalc.gregOf(y, 9, 1, 0)
        val now = at(calc.minusDays(3), 12)
        val plain = AppSettings()
        val earlier = AppSettings(ramadanShifts = mapOf(y to 1))
        val later = AppSettings(ramadanShifts = mapOf(y to -1))
        fun first(s: AppSettings) = Suhoor.next(s, now, zone, fixedDay).let { local(it).toLocalDate() }
        assertEquals(calc, first(plain))
        assertEquals(calc.minusDays(1), first(earlier))
        assertEquals(calc.plusDays(1), first(later))
    }

    @Test fun noReminderBeforeEid() {
        // Egypt 1447: Ramadan 19 Feb .. 19 Mar, Eid 20 Mar. The last reminder is for 19 Mar; none for Eid
        val st = AppSettings(ramadanShifts = mapOf(1447 to -1))
        val eid = LocalDate.of(2026, 3, 20)
        assertEquals(LocalDate.of(2026, 3, 19), local(Suhoor.next(st, at(eid.minusDays(2), 12), zone, fixedDay)).toLocalDate())
        val after = Suhoor.next(st, at(eid.minusDays(1), 12), zone, fixedDay)
        assertTrue(local(after).toLocalDate().isAfter(LocalDate.of(2027, 1, 1))) // next Ramadan
        // Manual time before midnight: the evening before Eid gets nothing either
        val late = st.copy(suhoorAuto = false, suhoorMinute = 23 * 60 + 30)
        assertTrue(local(Suhoor.next(late, at(eid.minusDays(1), 12), zone, fixedDay)).toLocalDate().isAfter(LocalDate.of(2027, 1, 1)))
    }
}
