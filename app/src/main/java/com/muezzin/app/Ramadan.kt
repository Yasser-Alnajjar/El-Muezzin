package com.muezzin.app

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Ramadan dates with the user's moon-sighting correction.
 *
 * The calculated start (Umm al-Qura plus the general Hijri adjustment) is never changed. The user's correction is a
 * separate, absolute shift per Hijri year, limited to one day each way: +1 = Ramadan starts one day earlier than
 * calculated, -1 = one day later, 0 = as calculated. Setting it again replaces it, so it never accumulates.
 *
 * The start and the end of Ramadan are separate sightings, so moving the start does not move Eid: Ramadan ends the
 * day before the calculated 1 Shawwal, unless that would make it shorter than 29 or longer than 30 days, in which
 * case it is clamped and Eid moves by the one day needed. This single [Period] is the only source of Ramadan dates:
 * the Ramadan screen, the calendar, the fasting log, Suhoor reminders and the Ramadan/Eid occasions all use it.
 */
object Ramadan {
    const val MAX_SHIFT = 1
    const val MIN_DAYS = 29
    const val MAX_DAYS = 30

    data class Period(val year: Int, val calculatedStart: LocalDate, val shift: Int, val calculatedEid: LocalDate) {
        /** The start the app uses: the calculated start moved by the user's shift. */
        val start: LocalDate get() = calculatedStart.minusDays(shift.toLong())
        /** 29 or 30 days: up to the calculated Eid, clamped. */
        val length: Int get() = ChronoUnit.DAYS.between(start, calculatedEid).toInt().coerceIn(MIN_DAYS, MAX_DAYS)
        val end: LocalDate get() = start.plusDays(length - 1L)
        /** 1 Shawwal: the first day after Ramadan, never a fasting day. */
        val eid: LocalDate get() = end.plusDays(1)
        operator fun contains(date: LocalDate) = !date.isBefore(start) && !date.isAfter(end)
        /** Ramadan day number (1-based) of [date], or 0 if [date] is outside this Ramadan. */
        fun dayOf(date: LocalDate): Int = if (date in this) ChronoUnit.DAYS.between(start, date).toInt() + 1 else 0
        /** Gregorian date of Ramadan day [day] (1-based). */
        fun dateOf(day: Int): LocalDate = start.plusDays(day - 1L)
    }

    fun clampShift(v: Int) = v.coerceIn(-MAX_SHIFT, MAX_SHIFT)

    fun period(year: Int, hijriAdjust: Int, shift: Int): Period = Period(
        year, PrayerCalc.gregOf(year, 9, 1, hijriAdjust), clampShift(shift), PrayerCalc.gregOf(year, 10, 1, hijriAdjust)
    )

    fun period(year: Int, s: AppSettings) = period(year, s.hijriAdjust, s.ramadanShifts[year] ?: 0)

    /** The Ramadan that contains [today], or the next one. */
    fun current(today: LocalDate, s: AppSettings): Period {
        val y = PrayerCalc.h(today, s.hijriAdjust).y
        return (y - 1..y + 1).map { period(it, s) }.first { !it.end.isBefore(today) }
    }

    fun isRamadan(date: LocalDate, s: AppSettings) = date in current(date, s)

    /**
     * First Gregorian day of each month of Hijri year [y] (index 0 = Muharram) plus 1 Muharram of y + 1, with the
     * Ramadan correction fitted in. Ramadan runs from the corrected start to its Eid ([Period]). A month next to it
     * that would get 31 or 28 days instead gets 30 or 29, and the day left over moves the start of the month before it
     * (or, after Eid, the month after it), until a month can take it within 29–30 days, crossing into the next year if
     * every month until then has 30 days. With no correction this is exactly the calculated calendar. The general
     * Hijri adjustment is never changed.
     */
    fun monthStarts(y: Int, s: AppSettings): List<LocalDate> = window(y, s).subList(12, 25)

    /** Month starts for Muharram of y - 1 through Muharram of y + 2, each year's Ramadan correction fitted in. */
    private fun window(y: Int, s: AppSettings): List<LocalDate> {
        val adj = s.hijriAdjust
        val years = (y - 1..y + 1)
        val st = (years.flatMap { yy -> (1..12).map { PrayerCalc.gregOf(yy, it, 1, adj) } } +
            PrayerCalc.gregOf(y + 2, 1, 1, adj)).toMutableList()
        fun days(i: Int) = ChronoUnit.DAYS.between(st[i], st[i + 1]).toInt()
        fun fit(len: Int) = (if (len > MAX_DAYS) MAX_DAYS else MIN_DAYS).toLong()
        val ramadan = years.mapIndexed { k, yy -> 12 * k + 8 } // index of each Ramadan
        years.forEachIndexed { k, yy ->
            val p = period(yy, s)
            st[ramadan[k]] = p.start
            st[ramadan[k] + 1] = p.eid
        }
        ramadan.forEachIndexed { k, r ->
            // Back from Sha'ban, never past the previous Shawwal; forward from Shawwal, never past the next Sha'ban
            for (i in r - 1 downTo maxOf(1, (ramadan.getOrNull(k - 1) ?: -10) + 2)) {
                val len = days(i)
                if (len in MIN_DAYS..MAX_DAYS) break
                st[i] = st[i + 1].minusDays(fit(len))
            }
            for (i in r + 1 until minOf(st.size - 2, (ramadan.getOrNull(k + 1) ?: 100) - 1)) {
                val len = days(i)
                if (len in MIN_DAYS..MAX_DAYS) break
                st[i + 1] = st[i].plusDays(fit(len))
            }
        }
        return st
    }

    /** Hijri date of [date] with the Ramadan correction, matching [monthStarts]; always a valid day (1–30). */
    fun hijri(date: LocalDate, s: AppSettings): PrayerCalc.H {
        val y = PrayerCalc.h(date, s.hijriAdjust).y
        val st = window(y, s)
        val i = st.indexOfLast { !it.isAfter(date) }.coerceIn(0, st.size - 2)
        return PrayerCalc.H(y - 1 + i / 12, i % 12 + 1, ChronoUnit.DAYS.between(st[i], date).toInt() + 1)
    }

    /** First Gregorian day and length of Hijri month [m] of [y], matching [hijri] (no gaps or overlaps). */
    fun month(y: Int, m: Int, s: AppSettings): Pair<LocalDate, Int> {
        val st = monthStarts(y, s)
        return st[m - 1] to ChronoUnit.DAYS.between(st[m - 1], st[m]).toInt()
    }

    /** Gregorian date of Hijri day [d] of month [m] of [y], matching [hijri]. */
    fun date(y: Int, m: Int, d: Int, s: AppSettings): LocalDate = month(y, m, s).first.plusDays(d - 1L)

    /**
     * What the regular calendar shows on [date] (read only), or null for nothing. A recorded fasted / not fasted day
     * always shows on its own date, so history stays visible whatever the correction is later. A Ramadan day that has
     * started but was left unmarked shows as unspecified only if the year has a log; no log means no marks at all,
     * never "missed".
     */
    fun calendarStatus(date: LocalDate, today: LocalDate, log: FastLog?, period: Period): FastStatus? {
        log ?: return null
        val st = log.statusOn(date)
        if (st == FastStatus.FASTED || st == FastStatus.MISSED) return st
        return if (date in period && !date.isAfter(today)) FastStatus.UNSPECIFIED else null
    }
}

/** One Ramadan day in the fasting log. The stored character is the same one the app has always used. */
enum class FastStatus(val code: Char) {
    UNSPECIFIED('0'), FASTED('1'), MISSED('2');

    companion object {
        const val DAYS = 30
        fun of(c: Char): FastStatus = values().firstOrNull { it.code == c } ?: UNSPECIFIED

        /**
         * A day can be recorded only once it has started: past and current Ramadan days, never future ones.
         * [today] is today's Ramadan day number (0 outside Ramadan).
         */
        fun editable(day: Int, today: Int, length: Int): Boolean = today > 0 && day in 1..minOf(today, length)
    }
}

/**
 * A year's fasting log tied to Gregorian dates: character i of [raw] is the status of [anchor] + i.
 *
 * It is stored in the same key and characters as before (0 = unspecified, 1 = fasted, 2 = missed). Older versions
 * stored no anchor: their character i was Ramadan day i + 1 counted from the start in use at the time, so a missing
 * anchor means that start, and it is saved before the start can change (see Store), so recorded days never move.
 */
data class FastLog(val anchor: LocalDate, val raw: String) {
    /** Recorded status on [date], or null if the log has no entry there. */
    fun statusOn(date: LocalDate): FastStatus? {
        val i = ChronoUnit.DAYS.between(anchor, date)
        return if (i < 0 || i >= raw.length) null else FastStatus.of(raw[i.toInt()])
    }

    /** This log with [date] set to [status]; every other date keeps its status. */
    fun with(date: LocalDate, status: FastStatus): FastLog {
        val i = ChronoUnit.DAYS.between(anchor, date)
        require(i in -MAX_REACH..MAX_REACH)
        if (i < 0) return FastLog(date, status.code + "0".repeat((-i - 1).toInt()) + raw)
        val chars = raw.padEnd(maxOf(FastStatus.DAYS, i.toInt() + 1), '0').toCharArray()
        chars[i.toInt()] = status.code
        return FastLog(anchor, String(chars))
    }

    private companion object {
        /** A log never spans more than one Ramadan and its corrections. */
        const val MAX_REACH = 60L
    }
}
