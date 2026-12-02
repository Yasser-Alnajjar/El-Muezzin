package com.muezzin.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** تنسيق الأرقام والأوقات بالعربية (أرقام عربية مشرقية). */
object Fmt {
    private const val DIGITS = "٠١٢٣٤٥٦٧٨٩"

    fun ar(s: Any): String = buildString {
        s.toString().forEach { append(if (it in '0'..'9') DIGITS[it - '0'] else it) }
    }

    /** "٥:٠٠ م" */
    fun time(t: Long, suffix: Boolean = true): String {
        val lt = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalTime()
        var h = lt.hour % 12
        if (h == 0) h = 12
        val base = ar(String.format(Locale.US, "%d:%02d", h, lt.minute))
        return if (suffix) base + if (lt.hour < 12) " ص" else " م" else base
    }

    /** "٠١:٢٨:١٤" */
    fun countdown(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return ar(String.format(Locale.US, "%02d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60))
    }

    /** "١:٢٨" ساعات:دقائق */
    fun short(ms: Long): String {
        val m = (ms / 60_000).coerceAtLeast(0)
        return ar(String.format(Locale.US, "%d:%02d", m / 60, m % 60))
    }

    /** دقيقة من اليوم ← "١٠:٠٠ ص" */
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

    /** "١ ديسمبر ٢٠٢٦" */
    fun greg(d: LocalDate) = ar("${d.dayOfMonth} ${gregMonths[d.monthValue - 1]} ${d.year}")

    /** "١ ديسمبر": اليوم والشهر كاملين من غير سنة، ومن غير اختصار لاسم الشهر لأنه مش سليم في العربي. */
    fun gregShort(d: LocalDate) = ar("${d.dayOfMonth} ${gregMonths[d.monthValue - 1]}")
}
