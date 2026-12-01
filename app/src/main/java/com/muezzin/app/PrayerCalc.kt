package com.muezzin.app

import com.batoulapps.adhan.*
import com.batoulapps.adhan.data.DateComponents
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.util.Date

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

    class Day(val sunrise: Long, val times: Map<Prayer, Long>)

    /** مواقيت يوم معيّن بعد تطبيق تعديل الدقائق لكل صلاة. */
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
            pt.sunrise.time,
            mapOf(
                Prayer.FAJR to t(Prayer.FAJR, pt.fajr),
                Prayer.DHUHR to t(Prayer.DHUHR, pt.dhuhr),
                Prayer.ASR to t(Prayer.ASR, pt.asr),
                Prayer.MAGHRIB to t(Prayer.MAGHRIB, pt.maghrib),
                Prayer.ISHA to t(Prayer.ISHA, pt.isha)
            )
        )
    }

    /** مواعيد صلاة معيّنة اليوم وغداً وبعد غد، مرتبة. */
    fun occurrences(s: AppSettings, p: Prayer, from: LocalDate = LocalDate.now()): List<Long> =
        (-1L..2L).map { day(s, from.plusDays(it)).times.getValue(p) }.sorted()

    fun qibla(lat: Double, lon: Double): Double = Qibla(Coordinates(lat, lon)).direction

    private val hijriMonths = listOf(
        "محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
        "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
    )
    private val weekDays = listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")

    /** التاريخ الهجري (أم القرى) مع التعديل بالأيام. */
    fun hijri(date: LocalDate, adjust: Int): String {
        val h = HijrahDate.from(date.plusDays(adjust.toLong()))
        val y = h.get(ChronoField.YEAR)
        val m = h.get(ChronoField.MONTH_OF_YEAR)
        val d = h.get(ChronoField.DAY_OF_MONTH)
        return "${weekDays[date.dayOfWeek.ordinal]} $d ${hijriMonths[m - 1]} $y هـ"
    }
}
