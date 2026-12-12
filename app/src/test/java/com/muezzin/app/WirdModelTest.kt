package com.muezzin.app

import com.muezzin.app.ui.quranPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

class WirdModelTest {
    // ---- The real Quran structure of the app (bundled text), as the Wird uses it ----

    companion object {
        val map: QuranUnitMap by lazy {
            val dir = listOf(File("src/main/assets/quran"), File("app/src/main/assets/quran")).first { it.isDirectory }
            val texts = SURAHS.map { s -> Quran.parse(s, File(dir, String.format(java.util.Locale.ROOT, "%03d.txt", s.n)).readText()) }
            QuranUnitMap.from(texts) { quranPages(it) }
        }
        val juzStarts: List<AyahRef> by lazy {
            val dir = listOf(File("src/main/assets/quran"), File("app/src/main/assets/quran")).first { it.isDirectory }
            QuranMarks.from(SURAHS.asSequence().map { s -> Quran.parse(s, File(dir, String.format(java.util.Locale.ROOT, "%03d.txt", s.n)).readText()) }).juzStarts
        }
    }

    @Test fun theQuranHas240QuartersAnd30JuzOf8QuartersEach() {
        assertEquals(240, map.rubCount)
        assertEquals(30, juzStarts.size)
        // Every juz starts a quarter, and exactly 8 quarters lie between two juz: so half a juz is 4 quarters
        val idx = juzStarts.map { map.rubStarts.indexOf(it) }
        assertTrue("a juz does not start at a quarter: $idx", idx.all { it >= 0 })
        assertEquals((0 until 30).map { it * 8 }, idx)
    }

    @Test fun pagesAreTheReadersPagesInQuranOrder() {
        assertEquals(AyahRef(1, 1), map.pageStarts.first())
        assertTrue(map.pageCount >= 604)
        assertEquals(map.pageStarts.sorted(), map.pageStarts)
        assertEquals(map.pageStarts.size, map.pageStarts.toSet().size)
        // Every surah begins a page
        assertTrue(SURAHS.all { AyahRef(it.n, 1) in map.pageStarts })
        assertTrue(map.pageStarts.all { QuranOrder.isValid(it) })
    }

    @Test fun maxTargetsFollowTheStructure() {
        assertEquals(map.pageCount, map.maxTarget(QuranUnit.PAGE))
        assertEquals(240, map.maxTarget(QuranUnit.RUB))
        assertEquals(60, map.maxTarget(QuranUnit.JUZ)) // 30 juz in halves
    }

    @Test fun advancingByPagesQuartersAndJuz() {
        val start = AyahRef(1, 1)
        assertEquals(map.pageStarts[10], map.advance(start, QuranUnit.PAGE, 10))
        assertEquals(map.rubStarts[4], map.advance(start, QuranUnit.RUB, 4))
        assertEquals(map.rubStarts[4], map.advance(start, QuranUnit.JUZ, 1)) // half a juz = 4 quarters
        assertEquals(juzStarts[1], map.advance(start, QuranUnit.JUZ, 2))     // one juz
        assertEquals(AyahRef(2, 142), juzStarts[1])
        assertEquals(juzStarts[3], map.advance(start, QuranUnit.JUZ, 6))     // three juz
        assertEquals(start, map.advance(start, QuranUnit.RUB, 0))            // nothing read, same place
    }

    @Test fun readingThroughTheEndWrapsToTheBeginning() {
        assertEquals(map.rubStarts[0], map.advance(map.rubStarts.last(), QuranUnit.RUB, 1))
        assertEquals(map.rubStarts[0], map.advance(map.rubStarts[0], QuranUnit.RUB, 240))
        assertEquals(map.pageStarts[0], map.advance(map.pageStarts.last(), QuranUnit.PAGE, 1))
        assertEquals(map.rubStarts[0], map.advance(map.rubStarts[0], QuranUnit.JUZ, 60))
    }

    @Test fun fromTheMiddleOfAUnitTheFirstStepEndsAtTheNextBoundary() {
        val mid = AyahRef(18, 1) // not necessarily a quarter start
        val next = map.advance(mid, QuranUnit.RUB, 1)
        assertTrue(next > mid)
        assertTrue(next in map.rubStarts)
        assertEquals(map.rubStarts.first { it > mid }, next)
        // a start position given by a surah is a valid place to open the reader at
        assertTrue(QuranOrder.isValid(next))
    }

    @Test fun startOfFindsTheUnitHoldingAnAyah() {
        val q = map.startOf(AyahRef(2, 200), QuranUnit.RUB)
        assertTrue(q in map.rubStarts && q <= AyahRef(2, 200) && map.rubStarts.none { it > q && it <= AyahRef(2, 200) })
        assertEquals(map.pageStarts[0], map.startOf(AyahRef(1, 3), QuranUnit.PAGE))
        assertEquals(1, map.pageNumberOf(AyahRef(1, 7)))
        assertEquals(map.pageCount, map.pageNumberOf(AyahRef(114, 6)))
    }

    // ---- Labels ----

    @Test fun arabicAmounts() {
        assertEquals("صفحة", WirdUnits.pages(1)); assertEquals("صفحتان", WirdUnits.pages(2))
        assertEquals("٥ صفحات", WirdUnits.pages(5)); assertEquals("١٢ صفحة", WirdUnits.pages(12))
        assertEquals("٤ أرباع", WirdUnits.rubs(4)); assertEquals("١١ ربعًا", WirdUnits.rubs(11))
        assertEquals("نصف جزء", WirdUnits.label(QuranUnit.JUZ, 1))
        assertEquals("جزء", WirdUnits.label(QuranUnit.JUZ, 2))
        assertEquals("جزء ونصف", WirdUnits.label(QuranUnit.JUZ, 3))
        assertEquals("٣ أجزاء", WirdUnits.label(QuranUnit.JUZ, 6))
    }

    // ---- Validation ----

    private fun quran(target: Int, unit: QuranUnit = QuranUnit.PAGE, startSurah: Int = 1) = WirdDraft(WirdKind.QURAN, unit = unit, target = target, startSurah = startSurah)
    private fun dhikr(target: Int, text: String? = "سبحان الله", ref: String? = null) = WirdDraft(WirdKind.ADHKAR, target = target, dhikrText = text, dhikrRef = ref)

    @Test fun quranQuantityValidation() {
        assertTrue(WirdValidation.validate(quran(10), map).isEmpty())
        assertEquals(setOf(WirdError.TARGET_EMPTY), WirdValidation.validate(quran(0), map))
        assertEquals(setOf(WirdError.TARGET_RANGE), WirdValidation.validate(quran(-3), map))
        assertTrue(WirdValidation.validate(quran(map.pageCount), map).isEmpty())
        assertEquals(setOf(WirdError.TARGET_RANGE), WirdValidation.validate(quran(map.pageCount + 1), map))
        assertTrue(WirdValidation.validate(quran(240, QuranUnit.RUB), map).isEmpty())
        assertEquals(setOf(WirdError.TARGET_RANGE), WirdValidation.validate(quran(241, QuranUnit.RUB), map))
        assertTrue(WirdValidation.validate(quran(1, QuranUnit.JUZ), map).isEmpty())   // half a juz
        assertTrue(WirdValidation.validate(quran(60, QuranUnit.JUZ), map).isEmpty())  // all 30 juz
        assertEquals(setOf(WirdError.TARGET_RANGE), WirdValidation.validate(quran(61, QuranUnit.JUZ), map))
        // Without the map loaded yet the standard mushaf sizes apply
        assertEquals(setOf(WirdError.TARGET_RANGE), WirdValidation.validate(quran(605), null))
        assertEquals(setOf(WirdError.SURAH_RANGE), WirdValidation.validate(quran(5, startSurah = 115), map))
    }

    @Test fun adhkarValidation() {
        assertTrue(WirdValidation.validate(dhikr(100)).isEmpty())
        assertEquals(setOf(WirdError.TARGET_EMPTY), WirdValidation.validate(dhikr(0)))
        assertEquals(setOf(WirdError.TARGET_RANGE), WirdValidation.validate(dhikr(WirdValidation.MAX_ADHKAR_TARGET + 1)))
        assertEquals(setOf(WirdError.DHIKR_EMPTY), WirdValidation.validate(dhikr(10, text = "   ")))
        assertEquals(setOf(WirdError.DHIKR_TOO_LONG), WirdValidation.validate(dhikr(10, text = "ا".repeat(WirdValidation.MAX_TEXT + 1))))
        // An existing dhikr must exist in the app's azkar
        val cat = Azkar.all.first()
        assertTrue(WirdValidation.validate(dhikr(3, text = null, ref = "${cat.id}:0")).isEmpty())
        assertEquals(setOf(WirdError.DHIKR_UNKNOWN), WirdValidation.validate(dhikr(3, text = null, ref = "${cat.id}:9999")))
        assertEquals(setOf(WirdError.DHIKR_UNKNOWN), WirdValidation.validate(dhikr(3, text = null, ref = "nope:0")))
        assertEquals(setOf(WirdError.DHIKR_EMPTY), WirdValidation.validate(dhikr(3, text = null, ref = null)))
    }

    @Test fun reminderSettingsValidation() {
        assertTrue(WirdValidation.validate(quran(5).copy(reminderMode = ReminderMode.MULTI, multiCount = 2), map).isEmpty())
        assertEquals(setOf(WirdError.MULTI_RANGE), WirdValidation.validate(quran(5).copy(reminderMode = ReminderMode.MULTI, multiCount = 1), map))
        assertEquals(setOf(WirdError.MULTI_RANGE), WirdValidation.validate(quran(5).copy(reminderMode = ReminderMode.MULTI, multiCount = 13), map))
        assertEquals(setOf(WirdError.TIME_RANGE), WirdValidation.validate(quran(5).copy(reminderMode = ReminderMode.ONCE, onceMinute = 24 * 60), map))
        assertEquals(setOf(WirdError.TITLE_TOO_LONG), WirdValidation.validate(quran(5).copy(title = "x".repeat(WirdValidation.MAX_TITLE + 1)), map))
    }

    // ---- Reminder times ----

    @Test fun onceDailyIsTheChosenTime() {
        assertEquals(listOf(21 * 60 + 30), WirdReminders.minutes(ReminderMode.ONCE, 21 * 60 + 30, 5))
        assertEquals(emptyList<Int>(), WirdReminders.minutes(ReminderMode.NONE, 100, 5))
    }

    @Test fun multipleRemindersAreSpreadEvenlyBetweenMorningAndEvening() {
        // The default period is 8:00-20:00, never tied to prayer times
        assertEquals(listOf(8 * 60, 14 * 60, 20 * 60), WirdReminders.minutes(ReminderMode.MULTI, 0, 3))
        assertEquals(listOf(8 * 60, 20 * 60), WirdReminders.minutes(ReminderMode.MULTI, 0, 2))
        assertEquals(listOf(8 * 60, 12 * 60, 16 * 60, 20 * 60), WirdReminders.minutes(ReminderMode.MULTI, 0, 4))
        val twelve = WirdReminders.minutes(ReminderMode.MULTI, 0, 12)
        assertEquals(12, twelve.size)
        assertEquals(8 * 60, twelve.first()); assertEquals(20 * 60, twelve.last())
        assertEquals(twelve.sorted(), twelve)
        assertEquals(12, twelve.toSet().size)
        // The gaps differ by at most the rounding of one minute
        val gaps = twelve.zipWithNext { a, b -> b - a }
        assertTrue(gaps.max() - gaps.min() <= 1)
    }

    @Test fun theWindowIsConfigurable() {
        val w = ReminderWindow(startMinute = 6 * 60, endMinute = 22 * 60)
        assertEquals(listOf(6 * 60, 14 * 60, 22 * 60), WirdReminders.minutes(ReminderMode.MULTI, 0, 3, w))
        // A count outside the allowed range is limited, never a crash or a flood of alarms
        assertEquals(WirdReminders.MAX_MULTI, WirdReminders.minutes(ReminderMode.MULTI, 0, 500).size)
        assertEquals(WirdReminders.MIN_MULTI, WirdReminders.minutes(ReminderMode.MULTI, 0, 0).size)
    }

    private val utc = ZoneId.of("UTC")
    private fun at(day: String, h: Int, m: Int = 0) = LocalDate.parse(day).atTime(h, m).atZone(utc).toInstant().toEpochMilli()
    private fun wird(mode: ReminderMode, once: Int = 20 * 60, multi: Int = 3, paused: Boolean = false, id: Long = 1) = WirdEntity(
        id = id, kind = WirdKind.QURAN, title = "ورد", target = 5, reminderMode = mode, onceMinute = once, multiCount = multi, paused = paused
    )

    @Test fun nextOccurrenceIsTodayIfAheadOtherwiseTomorrow() {
        val w = wird(ReminderMode.ONCE, once = 18 * 60)
        assertEquals(listOf(WirdSlot(0, at("2026-03-10", 18))), WirdReminders.upcoming(w, at("2026-03-10", 9), utc))
        assertEquals(listOf(WirdSlot(0, at("2026-03-11", 18))), WirdReminders.upcoming(w, at("2026-03-10", 18, 0), utc)) // exactly now = already fired
        assertEquals(listOf(WirdSlot(0, at("2026-03-11", 18))), WirdReminders.upcoming(w, at("2026-03-10", 23), utc))
        // A reminder that is still ahead keeps today; the ones already passed move to tomorrow
        val m = WirdReminders.upcoming(wird(ReminderMode.MULTI, multi = 3), at("2026-03-10", 15), utc)
        assertEquals(listOf(at("2026-03-11", 8), at("2026-03-11", 14), at("2026-03-10", 20)), m.map { it.at })
    }

    @Test fun pausedOrReminderlessWirdsHaveNoReminders() {
        assertTrue(WirdReminders.upcoming(wird(ReminderMode.ONCE, paused = true), 0L, utc).isEmpty())
        assertTrue(WirdReminders.upcoming(wird(ReminderMode.NONE), 0L, utc).isEmpty())
    }

    // ---- Progress ----

    @Test fun percentAndCompletion() {
        assertEquals(0, WirdProgress.percent(0, 10)); assertEquals(40, WirdProgress.percent(4, 10))
        assertEquals(100, WirdProgress.percent(10, 10)); assertEquals(100, WirdProgress.percent(25, 10)) // more than the target stays 100
        assertEquals(0, WirdProgress.percent(5, 0)); assertEquals(0, WirdProgress.percent(-3, 10))
        assertEquals(33, WirdProgress.percent(1, 3))
        assertTrue(WirdProgress.isComplete(10, 10)); assertFalse(WirdProgress.isComplete(9, 10)); assertFalse(WirdProgress.isComplete(0, 0))
        assertEquals(6, WirdProgress.remaining(4, 10)); assertEquals(0, WirdProgress.remaining(12, 10))
    }

    @Test fun reminderTextShowsWhatIsLeft() {
        assertTrue(WirdTexts.reminder(wird(ReminderMode.ONCE), 2).contains(WirdUnits.pages(3)))
        val a = WirdEntity(kind = WirdKind.ADHKAR, title = "x", target = 100, dhikrText = "t")
        assertEquals("المتبقي ٧٠ من ١٠٠ مرة", WirdTexts.reminder(a, 30))
    }
}
