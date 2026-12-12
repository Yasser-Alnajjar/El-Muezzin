package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class AzkarReminderTest {
    private val zone = ZoneId.of("Africa/Cairo")
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun local(t: Long?) = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(t!!), zone)

    /** Fake days: Fajr at 5:00 AM and Asr at 3:00 PM every day. */
    private val fixedDay: (LocalDate) -> PrayerCalc.Day = { d ->
        PrayerCalc.Day(d, at(d, 6, 30), mapOf(
            Prayer.FAJR to at(d, 5), Prayer.SHURUQ to at(d, 6, 30), Prayer.DHUHR to at(d, 12),
            Prayer.ASR to at(d, 15), Prayer.MAGHRIB to at(d, 18), Prayer.ISHA to at(d, 19, 30)
        ))
    }
    private val d = LocalDate.of(2026, 12, 4)
    private val M = AzkarReminder.Kind.MORNING
    private val E = AzkarReminder.Kind.EVENING

    @Test fun autoFollowsFajrAndAsr() {
        val s = AppSettings()
        assertEquals(LocalDateTime.of(2026, 12, 4, 5, 30), local(AzkarReminder.next(s, M, at(d, 4), zone, fixedDay)))
        assertEquals(LocalDateTime.of(2026, 12, 4, 15, 20), local(AzkarReminder.next(s, E, at(d, 4), zone, fixedDay)))
    }

    @Test fun passedTimeMovesToTomorrow() {
        val s = AppSettings()
        assertEquals(LocalDateTime.of(2026, 12, 5, 5, 30), local(AzkarReminder.next(s, M, at(d, 5, 30), zone, fixedDay)))
    }

    @Test fun customDelayAndZeroDelay() {
        assertEquals(LocalDateTime.of(2026, 12, 4, 6, 0),
            local(AzkarReminder.next(AppSettings(morningAfter = 60), M, at(d, 4), zone, fixedDay)))
        assertEquals(LocalDateTime.of(2026, 12, 4, 5, 0),
            local(AzkarReminder.next(AppSettings(morningAfter = 0), M, at(d, 4), zone, fixedDay)))
    }

    @Test fun manualTimeIgnoresPrayer() {
        val s = AppSettings(eveningAuto = false, eveningMinute = 16 * 60 + 45)
        assertEquals(LocalDateTime.of(2026, 12, 4, 16, 45), local(AzkarReminder.next(s, E, at(d, 4), zone, fixedDay)))
        assertEquals(LocalDateTime.of(2026, 12, 5, 16, 45), local(AzkarReminder.next(s, E, at(d, 17), zone, fixedDay)))
    }

    @Test fun offMeansNoReminderAndEachKindIsIndependent() {
        val s = AppSettings(morningOn = false)
        assertNull(AzkarReminder.next(s, M, at(d, 4), zone, fixedDay))
        assertEquals(LocalDateTime.of(2026, 12, 4, 15, 20), local(AzkarReminder.next(s, E, at(d, 4), zone, fixedDay)))
    }
}
