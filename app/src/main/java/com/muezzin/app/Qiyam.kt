package com.muezzin.app

import java.time.LocalDate
import java.time.ZoneId

/**
 * Qiyam al-Layl (night prayer) reminder. The automatic time is the start of the last third of the night,
 * computed from the app's own Maghrib and the following Fajr (after the user's minute adjustments);
 * the manual time is a fixed minute of day chosen by the user.
 */
object Qiyam {
    /** Default manual time: 3:00 AM. */
    const val DEFAULT_MINUTE = 3 * 60

    /** Start of the last third of the night between [maghrib] and the following [fajr]. */
    fun lastThird(maghrib: Long, fajr: Long): Long = maghrib + (fajr - maghrib) * 2 / 3

    /** The start of the last third of the night that begins at the Maghrib of [date] (it usually falls after midnight, on the next date). */
    fun lastThirdOf(s: AppSettings, date: LocalDate, day: (LocalDate) -> PrayerCalc.Day = { PrayerCalc.day(s, it) }): Long =
        lastThird(day(date).timeOf(Prayer.MAGHRIB), day(date.plusDays(1)).timeOf(Prayer.FAJR))

    private fun atMinute(date: LocalDate, minute: Int, zone: ZoneId): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli() + minute * 60_000L

    /**
     * The next reminder time after [now] for the current settings. Nights are taken from yesterday's Maghrib onward,
     * so a reminder after midnight (still part of the previous evening's night) is found too.
     */
    fun next(
        s: AppSettings,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        day: (LocalDate) -> PrayerCalc.Day = { PrayerCalc.day(s, it) }
    ): Long {
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val dates = (-1L..2L).map { today.plusDays(it) }
        val times = if (s.qiyamAuto) dates.map { lastThirdOf(s, it, day) } else dates.map { atMinute(it, s.qiyamMinute, zone) }
        return times.sorted().first { it > now }
    }
}
