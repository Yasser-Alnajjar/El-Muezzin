package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class QiyamTest {
    private val zone = ZoneId.of("Africa/Cairo")
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun local(t: Long) = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(t), zone)

    /** Fake days: Maghrib at 6:00 PM and Fajr at 5:00 AM every day. */
    private val fixedDay: (LocalDate) -> PrayerCalc.Day = { d ->
        PrayerCalc.Day(d, at(d, 6, 30), mapOf(
            Prayer.FAJR to at(d, 5), Prayer.SHURUQ to at(d, 6, 30), Prayer.DHUHR to at(d, 12),
            Prayer.ASR to at(d, 15), Prayer.MAGHRIB to at(d, 18), Prayer.ISHA to at(d, 19, 30)
        ))
    }
    private val d = LocalDate.of(2026, 12, 4)

    @Test fun lastThirdFromExample() {
        // 6:00 PM to 5:00 AM is 11 hours; the last third starts at 1:20 AM
        assertEquals(at(d.plusDays(1), 1, 20), Qiyam.lastThird(at(d, 18), at(d.plusDays(1), 5)))
        assertEquals(at(d.plusDays(1), 1, 20), Qiyam.lastThirdOf(AppSettings(), d, fixedDay))
    }

    @Test fun autoBeforeMidnightPicksTonight() {
        val s = AppSettings(qiyamOn = true)
        assertEquals(LocalDateTime.of(2026, 12, 5, 1, 20), local(Qiyam.next(s, at(d, 22), zone, fixedDay)))
    }

    @Test fun autoAfterMidnightStillPicksTheCurrentNight() {
        val s = AppSettings(qiyamOn = true)
        // At 12:30 AM the current night (from yesterday's Maghrib) has not reached its last third yet
        assertEquals(LocalDateTime.of(2026, 12, 4, 1, 20), local(Qiyam.next(s, at(d, 0, 30), zone, fixedDay)))
        // Once it passed, the next one is the following night
        assertEquals(LocalDateTime.of(2026, 12, 5, 1, 20), local(Qiyam.next(s, at(d, 1, 21), zone, fixedDay)))
    }

    @Test fun manualUsesChosenTime() {
        val s = AppSettings(qiyamOn = true, qiyamAuto = false, qiyamMinute = 3 * 60 + 15)
        assertEquals(LocalDateTime.of(2026, 12, 5, 3, 15), local(Qiyam.next(s, at(d, 22), zone, fixedDay)))
        assertEquals(LocalDateTime.of(2026, 12, 4, 3, 15), local(Qiyam.next(s, at(d, 2), zone, fixedDay)))
        assertEquals(LocalDateTime.of(2026, 12, 5, 3, 15), local(Qiyam.next(s, at(d, 3, 15), zone, fixedDay)))
    }

    @Test fun switchingModeChangesTheTime() {
        val manual = AppSettings(qiyamOn = true, qiyamAuto = false, qiyamMinute = 4 * 60)
        val now = at(d, 21)
        assertEquals(LocalDateTime.of(2026, 12, 5, 4, 0), local(Qiyam.next(manual, now, zone, fixedDay)))
        assertEquals(LocalDateTime.of(2026, 12, 5, 1, 20), local(Qiyam.next(manual.copy(qiyamAuto = true), now, zone, fixedDay)))
    }

    @Test fun realTimesFollowEachNight() {
        // With the app's own calculation (Cairo), the time lies between Maghrib and the next Fajr, and moves with the season
        val s = AppSettings(qiyamOn = true)
        for (date in listOf(LocalDate.of(2026, 6, 21), LocalDate.of(2026, 12, 21))) {
            val t = Qiyam.lastThirdOf(s, date)
            val maghrib = PrayerCalc.day(s, date).timeOf(Prayer.MAGHRIB)
            val fajr = PrayerCalc.day(s, date.plusDays(1)).timeOf(Prayer.FAJR)
            assertTrue(t in maghrib..fajr)
            assertEquals(((fajr - maghrib) / 3).toDouble(), (fajr - t).toDouble(), 1000.0)
        }
        assertTrue(Qiyam.lastThirdOf(s, LocalDate.of(2026, 6, 21)) - PrayerCalc.day(s, LocalDate.of(2026, 6, 21)).timeOf(Prayer.MAGHRIB) <
            Qiyam.lastThirdOf(s, LocalDate.of(2026, 12, 21)) - PrayerCalc.day(s, LocalDate.of(2026, 12, 21)).timeOf(Prayer.MAGHRIB))
    }
}
