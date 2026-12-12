package com.muezzin.app

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** The hourly reminder to send blessings on the Prophet ﷺ: on the hour, every hour, while it is switched on. */
object Salawat {
    const val TEXT = "اللَّهُمَّ صَلِّ وَسَلِّمْ عَلَى نَبِيِّنَا مُحَمَّدٍ"

    /** The start of the next full hour after [now] (epoch ms), by the device's local clock. */
    fun next(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(now).atZone(zone).truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
}
