package com.muezzin.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Morning and evening azkar reminders. Automatic (default): a chosen number of minutes after Fajr (morning) or
 * Asr (evening), so it follows the prayer as it moves through the year. Manual: a fixed time chosen by the user.
 */
object AzkarReminder {
    enum class Kind(val prayer: Prayer, val ar: String, val defaultAfter: Int, val defaultMinute: Int) {
        MORNING(Prayer.FAJR, "أذكار الصباح", 30, 6 * 60),
        EVENING(Prayer.ASR, "أذكار المساء", 20, 17 * 60)
    }

    const val MIN_AFTER = 0
    const val MAX_AFTER = 120
    val AFTER_PRESETS = listOf(0, 15, 30, 45, 60)

    fun clampAfter(v: Int) = v.coerceIn(MIN_AFTER, MAX_AFTER)

    data class Cfg(val on: Boolean, val auto: Boolean, val after: Int, val minute: Int)

    fun cfg(s: AppSettings, k: Kind) = when (k) {
        Kind.MORNING -> Cfg(s.morningOn, s.morningAuto, s.morningAfter, s.morningMinute)
        Kind.EVENING -> Cfg(s.eveningOn, s.eveningAuto, s.eveningAfter, s.eveningMinute)
    }

    private fun atMinute(date: LocalDate, minute: Int, zone: ZoneId): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli() + minute * 60_000L

    fun timeFor(s: AppSettings, k: Kind, date: LocalDate, zone: ZoneId = ZoneId.systemDefault(),
                day: (LocalDate) -> PrayerCalc.Day = { PrayerCalc.day(s, it) }): Long {
        val c = cfg(s, k)
        return if (c.auto) day(date).timeOf(k.prayer) + clampAfter(c.after) * 60_000L else atMinute(date, c.minute, zone)
    }

    /** The next reminder after [now], or null if it is off. */
    fun next(
        s: AppSettings, k: Kind,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        day: (LocalDate) -> PrayerCalc.Day = { PrayerCalc.day(s, it) }
    ): Long? {
        if (!cfg(s, k).on) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (-1L..2L).map { timeFor(s, k, today.plusDays(it), zone, day) }.sorted().first { it > now }
    }
}
