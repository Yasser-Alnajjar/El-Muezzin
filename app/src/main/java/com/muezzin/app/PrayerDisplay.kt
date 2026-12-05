package com.muezzin.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The one source of truth for what the prayer times screen, the three widgets and the pinned bar show:
 * the current prayer (the latest one whose time has started), the next one, and whether we are still inside the
 * first [ELAPSED_WINDOW_MS] after the current prayer began. Everything is computed from timestamps, so the result is
 * the same after process death, reopening the app, a reboot or a date change; there is no timer state to lose.
 */
object PrayerDisplay {
    /** For 20 minutes after a prayer time begins every surface shows the time since it began instead of the countdown. */
    const val ELAPSED_WINDOW_MS = 20 * 60_000L

    data class State(
        val now: Long,
        /** The latest prayer whose time is at or before [now] (yesterday's Isha just after midnight). */
        val current: Prayer,
        /** Its scheduled start, with the user's minute adjustment, as the alarms use it. */
        val currentStart: Long,
        val next: PrayerCalc.Next
    ) {
        val elapsedMs: Long get() = now - currentStart
        /** Inside [0, 20 min): exactly 20 minutes after the start is already back to the countdown. */
        val showElapsed: Boolean get() = elapsedMs in 0 until ELAPSED_WINDOW_MS
        /** The prayer every surface highlights: the current one during the window, otherwise the next. */
        val focus: Prayer get() = if (showElapsed) current else next.prayer
        val focusTime: Long get() = if (showElapsed) currentStart else next.time
        /** When the elapsed display ends, so the widgets and the bar can be refreshed then; null outside the window. */
        val elapsedEndsAt: Long? get() = if (showElapsed) currentStart + ELAPSED_WINDOW_MS else null
        /** e.g. "مرّ على أذان الظهر" */
        val elapsedTitle: String get() = elapsedTitle(current)
    }

    /** Shuruq has no adhan, so it reads "the time of" instead. */
    fun elapsedLabel(p: Prayer) = if (p.fard) "مرّ على أذان" else "مرّ على وقت"

    fun elapsedTitle(p: Prayer) = "${elapsedLabel(p)} ${p.ar}"

    /** [dayOf] and [zone] are only replaced in tests. */
    fun of(
        s: AppSettings,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        dayOf: (LocalDate) -> PrayerCalc.Day = { PrayerCalc.day(s, it) }
    ): State {
        val d = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val list = (-1L..1L).flatMap { o -> dayOf(d.plusDays(o)).times.map { it.key to it.value } }
            .sortedBy { it.second }
        val i = list.indexOfFirst { it.second > now }.coerceAtLeast(1)
        return State(now, list[i - 1].first, list[i - 1].second, PrayerCalc.Next(list[i].first, list[i].second, list[i - 1].second))
    }
}
