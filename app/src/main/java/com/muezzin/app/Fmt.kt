package com.muezzin.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Formats numbers and times in Arabic (Eastern Arabic digits). */
object Fmt {
    private const val DIGITS = "٠١٢٣٤٥٦٧٨٩"

    fun ar(s: Any): String = buildString {
        s.toString().forEach { append(if (it in '0'..'9') DIGITS[it - '0'] else it) }
    }

    /** e.g. "5:00 PM" in Arabic digits */
    fun time(t: Long, suffix: Boolean = true): String {
        val lt = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalTime()
        var h = lt.hour % 12
        if (h == 0) h = 12
        val base = ar(String.format(Locale.US, "%d:%02d", h, lt.minute))
        return if (suffix) base + if (lt.hour < 12) " ص" else " م" else base
    }

    /** e.g. "01:28:14" in Arabic digits */
    fun countdown(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return ar(String.format(Locale.US, "%02d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60))
    }

    /**
     * A whole number typed by the user, in Arabic-Indic or Western digits, with an optional leading + or −/-.
     * Returns null for empty or non-numeric text; the result is limited to [min]..[max].
     */
    fun parseInt(text: String, min: Int, max: Int): Int? {
        val t = text.trim().map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")
        val neg = t.startsWith("-") || t.startsWith("−")
        val digits = t.removePrefix("+").removePrefix("-").removePrefix("−")
        if (digits.isEmpty() || !digits.all { it in '0'..'9' } || digits.length > 6) return null
        val v = digits.toInt()
        return (if (neg) -v else v).coerceIn(min, max)
    }

    /** Time since a prayer began as minutes:seconds, e.g. "04:00" in Arabic digits (the window is 20 minutes, so no hours). */
    fun elapsed(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return ar(String.format(Locale.US, "%02d:%02d", s / 60, s % 60))
    }

    /** e.g. "منذ ٤ دقائق", with the Arabic forms for one, two, 3–10 and 11+ minutes. */
    fun sinceMinutes(ms: Long): String = when (val m = (ms / 60_000).coerceAtLeast(0)) {
        0L -> "منذ أقل من دقيقة"
        1L -> "منذ دقيقة"
        2L -> "منذ دقيقتين"
        in 3L..10L -> "منذ ${ar(m)} دقائق"
        else -> "منذ ${ar(m)} دقيقة"
    }

    /** e.g. "1:28" as hours:minutes in Arabic digits */
    fun short(ms: Long): String {
        val m = (ms / 60_000).coerceAtLeast(0)
        return ar(String.format(Locale.US, "%d:%02d", m / 60, m % 60))
    }

    /** Minute of day -> e.g. "10:00 AM" in Arabic digits */
    fun minuteOfDay(m: Int): String {
        var h = (m / 60) % 12
        if (h == 0) h = 12
        return ar(String.format(Locale.US, "%d:%02d", h, m % 60)) + if (m < 12 * 60) " ص" else " م"
    }

    val gregMonths = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )
    private val weekDays = listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")

    fun weekday(d: LocalDate) = weekDays[d.dayOfWeek.ordinal]

    /** e.g. "1 December 2026" in Arabic digits */
    fun greg(d: LocalDate) = ar("${d.dayOfMonth} ${gregMonths[d.monthValue - 1]} ${d.year}")

    /** e.g. "1 December": full day and month without the year, and no abbreviated month name because abbreviations are not valid Arabic. */
    fun gregShort(d: LocalDate) = ar("${d.dayOfMonth} ${gregMonths[d.monthValue - 1]}")
}
