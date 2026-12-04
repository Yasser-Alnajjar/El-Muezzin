package com.muezzin.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Suhoor reminder on Ramadan nights (with the user's Ramadan start correction).
 * Automatic (default): a chosen number of minutes before that night's Fajr, so it follows Fajr as it moves.
 * Manual: a fixed time chosen by the user, kept until they switch back to automatic.
 */
object Suhoor {
    /** Default automatic interval: one hour before Fajr. */
    const val DEFAULT_BEFORE_FAJR = 60
    const val MIN_BEFORE_FAJR = 10
    const val MAX_BEFORE_FAJR = 180
    const val STEP = 5
    /** Default manual time: 3:00 AM. */
    const val DEFAULT_MINUTE = 3 * 60

    fun clampBefore(v: Int) = v.coerceIn(MIN_BEFORE_FAJR, MAX_BEFORE_FAJR)

    private fun atMinute(date: LocalDate, minute: Int, zone: ZoneId): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli() + minute * 60_000L

    /**
     * Reminder time for the fast of [date] (the Ramadan day whose Fajr it precedes). A manual time later in the day
     * than Fajr (e.g. 11:30 PM) is taken from the evening before.
     */
    fun timeFor(s: AppSettings, date: LocalDate, zone: ZoneId = ZoneId.systemDefault(),
                day: (LocalDate) -> PrayerCalc.Day = { PrayerCalc.day(s, it) }): Long {
        val fajr = day(date).timeOf(Prayer.FAJR)
        if (s.suhoorAuto) return fajr - clampBefore(s.suhoorBeforeFajr) * 60_000L
        val same = atMinute(date, s.suhoorMinute, zone)
        return if (same < fajr) same else atMinute(date.minusDays(1), s.suhoorMinute, zone)
    }

    /** The next reminder after [now] on a Ramadan night, or null if it is off. */
    fun next(
        s: AppSettings,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        day: (LocalDate) -> PrayerCalc.Day = { PrayerCalc.day(s, it) },
        isRamadan: (LocalDate) -> Boolean = { Ramadan.isRamadan(it, s) }
    ): Long? {
        if (!s.suhoorOn) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (0L..400L).asSequence().map { today.plusDays(it) }
            .filter(isRamadan)
            .map { timeFor(s, it, zone, day) }
            .firstOrNull { it > now }
    }
}
