package com.muezzin.app

import com.batoulapps.adhan.*
import com.batoulapps.adhan.data.DateComponents
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.chrono.HijrahChronology
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.util.Date
import kotlin.math.*

object PrayerCalc {
    val methods = listOf(
        "EGYPTIAN" to "الهيئة المصرية العامة للمساحة",
        "MUSLIM_WORLD_LEAGUE" to "رابطة العالم الإسلامي",
        "UMM_AL_QURA" to "أم القرى",
        "KARACHI" to "جامعة العلوم الإسلامية - كراتشي",
        "NORTH_AMERICA" to "أمريكا الشمالية (ISNA)",
        "DUBAI" to "دبي",
        "KUWAIT" to "الكويت",
        "QATAR" to "قطر",
        "SINGAPORE" to "سنغافورة",
        "MOON_SIGHTING_COMMITTEE" to "لجنة رؤية الهلال"
    )

    /** Imsak is ten minutes before Fajr (the practice in Egypt). */
    const val IMSAK_MINUTES = 10

    class Day(val date: LocalDate, val sunrise: Long, val times: Map<Prayer, Long>) {
        /** Prayer time; Shuruq time is separate from the obligatory prayers. */
        fun timeOf(p: Prayer) = times.getValue(p)
        val imsak get() = times.getValue(Prayer.FAJR) - IMSAK_MINUTES * 60_000L
    }

    /** Times for a given day after applying each prayer's minute adjustment. */
    fun day(s: AppSettings, date: LocalDate): Day {
        val params = CalculationMethod.valueOf(s.method).parameters
        params.madhab = Madhab.valueOf(s.madhab)
        val pt = PrayerTimes(
            Coordinates(s.lat, s.lon),
            DateComponents(date.year, date.monthValue, date.dayOfMonth),
            params
        )
        fun t(p: Prayer, d: Date) = d.time + s.prayers.getValue(p).offset * 60_000L
        return Day(
            date,
            t(Prayer.SHURUQ, pt.sunrise),
            mapOf(
                Prayer.FAJR to t(Prayer.FAJR, pt.fajr),
                Prayer.SHURUQ to t(Prayer.SHURUQ, pt.sunrise),
                Prayer.DHUHR to t(Prayer.DHUHR, pt.dhuhr),
                Prayer.ASR to t(Prayer.ASR, pt.asr),
                Prayer.MAGHRIB to t(Prayer.MAGHRIB, pt.maghrib),
                Prayer.ISHA to t(Prayer.ISHA, pt.isha)
            )
        )
    }

    fun today(): LocalDate = LocalDate.now()
    fun dateOf(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()

    /** Times for a given prayer from yesterday to the day after tomorrow, sorted. */
    fun occurrences(s: AppSettings, p: Prayer, from: LocalDate = today()): List<Long> =
        (-1L..2L).map { day(s, from.plusDays(it)).timeOf(p) }.sorted()

    data class Next(val prayer: Prayer, val time: Long, val prev: Long) {
        /** Fraction of time elapsed between the previous and next prayer. */
        fun progress(now: Long) = ((now - prev).toFloat() / (time - prev)).coerceIn(0f, 1f)
    }

    fun next(s: AppSettings, now: Long = System.currentTimeMillis()): Next {
        val d = dateOf(now)
        val list = (-1L..1L).flatMap { o -> day(s, d.plusDays(o)).times.map { it.key to it.value } }
            .sortedBy { it.second }
        val i = list.indexOfFirst { it.second > now }.coerceAtLeast(1)
        return Next(list[i].first, list[i].second, list[i - 1].second)
    }

    /** Number of today's prayers whose time has started. */
    fun passedToday(s: AppSettings, now: Long = System.currentTimeMillis()): Int =
        day(s, dateOf(now)).times.values.count { it <= now }

    // ---------- Qibla ----------
    fun qibla(lat: Double, lon: Double): Double = Qibla(Coordinates(lat, lon)).direction

    /** Distance to the Kaaba in kilometers. */
    fun distanceToMakkah(lat: Double, lon: Double): Int {
        val r = 6371.0
        val (la1, lo1, la2, lo2) = listOf(lat, lon, 21.4225, 39.8262).map { Math.toRadians(it) }
        val a = sin((la2 - la1) / 2).pow(2) + cos(la1) * cos(la2) * sin((lo2 - lo1) / 2).pow(2)
        return (2 * r * asin(sqrt(a))).roundToInt()
    }

    // ---------- Hijri date (Umm al-Qura) ----------
    data class H(val y: Int, val m: Int, val d: Int)

    val hijriMonths = listOf(
        "محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخر",
        "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
    )

    fun h(date: LocalDate, adjust: Int): H {
        val x = HijrahDate.from(date.plusDays(adjust.toLong()))
        return H(x.get(ChronoField.YEAR), x.get(ChronoField.MONTH_OF_YEAR), x.get(ChronoField.DAY_OF_MONTH))
    }

    fun hijriShort(date: LocalDate, adjust: Int): String {
        val x = h(date, adjust)
        return Fmt.ar("${x.d} ${hijriMonths[x.m - 1]} ${x.y}")
    }

    /** e.g. "Tuesday 21 Jumada al-Akhira 1448 AH" in Arabic */
    fun hijri(date: LocalDate, adjust: Int): String =
        "${Fmt.weekday(date)} ${hijriShort(date, adjust)} هـ"

    /** The Gregorian date matching a Hijri day (taking the adjustment into account). */
    fun gregOf(y: Int, m: Int, d: Int, adjust: Int): LocalDate =
        LocalDate.from(HijrahChronology.INSTANCE.date(y, m, d)).minusDays(adjust.toLong())

    fun monthLength(y: Int, m: Int): Int = HijrahChronology.INSTANCE.date(y, m, 1).lengthOfMonth()

    // ---------- Occasions ----------
    data class Event(val name: String, val h: H, val date: LocalDate)

    private val eventDefs = listOf(
        Triple(1, 1, "رأس السنة الهجرية"),
        Triple(10, 1, "يوم عاشوراء"),
        Triple(12, 3, "المولد النبوي الشريف"),
        Triple(1, 7, "بداية شهر رجب"),
        Triple(27, 7, "الإسراء والمعراج"),
        Triple(15, 8, "ليلة النصف من شعبان"),
        Triple(1, 9, "بداية شهر رمضان"),
        Triple(27, 9, "ليلة القدر (تقريباً)"),
        Triple(1, 10, "عيد الفطر"),
        Triple(9, 12, "يوم عرفة"),
        Triple(10, 12, "عيد الأضحى")
    )

    fun eventDays(y: Int, m: Int): Set<Int> = eventDefs.filter { it.second == m }.map { it.first }.toSet()

    fun upcomingEvents(today: LocalDate, adjust: Int, count: Int = 3): List<Event> {
        val y = h(today, adjust).y
        return (y..y + 1).flatMap { yy ->
            eventDefs.mapNotNull { (d, m, name) ->
                runCatching { Event(name, H(yy, m, d), gregOf(yy, m, d, adjust)) }.getOrNull()
            }
        }.filter { !it.date.isBefore(today) }.sortedBy { it.date }.take(count)
    }

    // ---------- Ramadan ----------
    fun isRamadan(date: LocalDate, adjust: Int) = h(date, adjust).m == 9

    /** First day of the current Ramadan, or the next one. */
    fun ramadanStart(today: LocalDate, adjust: Int): LocalDate {
        val x = h(today, adjust)
        val y = if (x.m <= 9) x.y else x.y + 1
        return gregOf(y, 9, 1, adjust)
    }
}
