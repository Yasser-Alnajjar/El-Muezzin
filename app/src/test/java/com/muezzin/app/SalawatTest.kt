package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class SalawatTest {
    private val utc = ZoneId.of("UTC")
    private fun ms(s: String, zone: ZoneId = utc) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    @Test fun theNextReminderIsTheNextFullHour() {
        assertEquals(ms("2026-03-10T15:00:00"), Salawat.next(ms("2026-03-10T14:20:30"), utc))
        assertEquals(ms("2026-03-10T15:00:00"), Salawat.next(ms("2026-03-10T14:00:00"), utc)) // exactly on the hour: the following one
        assertEquals(ms("2026-03-11T00:00:00"), Salawat.next(ms("2026-03-10T23:59:59"), utc))
    }

    @Test fun halfHourTimeZonesStillFireOnTheirLocalHour() {
        val india = ZoneId.of("Asia/Kolkata")
        assertEquals(ms("2026-03-10T10:00:00", india), Salawat.next(ms("2026-03-10T09:10:00", india), india))
    }

    @Test fun itIsOffByDefaultAndTheDhikrIsTheFirstInTheAzkarList() {
        assertEquals(false, AppSettings().salawatOn)
        val first = Azkar.all.first()
        assertEquals("salawat", first.id)
        assertEquals(Salawat.TEXT, first.items.single().text)
        assertTrue(WirdValidation.validate(WirdDraft(WirdKind.ADHKAR, target = 100, dhikrRef = "salawat:0")).isEmpty())
        assertEquals(first.items[0], WirdValidation.dhikrOf("salawat:0"))
    }
}
