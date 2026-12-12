package com.muezzin.app

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** In-memory storage that behaves like the Room one: one progress row per (wird, day); deleting a wird deletes its rows. */
private class FakeStorage : WirdStorage {
    val wirds = linkedMapOf<Long, WirdEntity>()
    val rows = linkedMapOf<Pair<Long, Long>, WirdProgressEntity>()
    private var next = 1L
    override fun observeAll(): Flow<List<WirdEntity>> = emptyFlow()
    override fun observeProgressSince(fromDay: Long): Flow<List<WirdProgressEntity>> = emptyFlow()
    override suspend fun all() = wirds.values.toList()
    override suspend fun get(id: Long) = wirds[id]
    override suspend fun insert(w: WirdEntity): Long { val id = next++; wirds[id] = w.copy(id = id); return id }
    override suspend fun update(w: WirdEntity) { wirds[w.id] = w }
    override suspend fun delete(id: Long) { wirds.remove(id); rows.keys.removeAll { it.first == id } }
    override suspend fun progress(id: Long, day: Long) = rows[id to day]
    override suspend fun putProgress(p: WirdProgressEntity) { rows[p.wirdId to p.epochDay] = p }
    override suspend fun <T> atomically(block: suspend () -> T): T = block()
}

/** Alarms as the system holds them: one per (wird, reminder number), setting again replaces. */
private class FakeAlarms : WirdAlarmBackend {
    val active = linkedMapOf<Pair<Long, Int>, Long>()
    var sets = 0
    override fun set(wirdId: Long, slot: Int, at: Long) { sets++; active[wirdId to slot] = at }
    override fun cancel(wirdId: Long, slot: Int) { active.remove(wirdId to slot) }
    fun of(id: Long) = active.filterKeys { it.first == id }.toSortedMap(compareBy { it.second }).values.toList()
}

class WirdRepositoryTest {
    private val utc = ZoneId.of("UTC")
    private var day = LocalDate.parse("2026-03-10")
    private var hour = 9
    private val storage = FakeStorage()
    private val alarms = FakeAlarms()
    private var deleted = mutableListOf<Long>()
    private val repo = WirdRepository(
        storage, alarms, onDeleted = { deleted += it }, today = { day },
        now = { day.atTime(hour, 0).atZone(utc).toInstant().toEpochMilli() }, zone = { utc }
    )
    private val map get() = WirdModelTest.map
    private fun ms(d: String, h: Int) = LocalDate.parse(d).atTime(h, 0).atZone(utc).toInstant().toEpochMilli()

    private fun quran(target: Int = 10, unit: QuranUnit = QuranUnit.PAGE, mode: ReminderMode = ReminderMode.NONE, startSurah: Int = 1) =
        WirdDraft(WirdKind.QURAN, unit = unit, target = target, reminderMode = mode, startSurah = startSurah)
    private fun adhkar(target: Int = 100, text: String? = "أستغفر الله", mode: ReminderMode = ReminderMode.NONE, ref: String? = null) =
        WirdDraft(WirdKind.ADHKAR, title = "استغفار", target = target, dhikrText = text, dhikrRef = ref, reminderMode = mode)

    // ---- Creating ----

    @Test fun createsAQuranWirdAtTheChosenSurah() = runBlocking {
        val r = repo.create(quran(4, QuranUnit.RUB, startSurah = 18), map)
        assertTrue(r.ok)
        val w = storage.wirds.getValue(r.id!!)
        assertEquals(WirdKind.QURAN, w.kind); assertEquals(QuranUnit.RUB, w.unit); assertEquals(4, w.target)
        assertEquals(AyahRef(18, 1), w.cursor)
        assertEquals("ورد القرآن", w.title)
        assertNull("opening or creating records no reading", repo.progressToday(w.id))
    }

    @Test fun createsAnAdhkarWirdWithACustomOrAnExistingDhikr() = runBlocking {
        val custom = storage.wirds.getValue(repo.create(adhkar(33)).id!!)
        assertEquals("أستغفر الله", custom.dhikrText); assertNull(custom.dhikrRef)
        val cat = Azkar.all.first()
        val existing = storage.wirds.getValue(repo.create(adhkar(3, text = null, ref = "${cat.id}:0").copy(title = "")).id!!)
        assertEquals("${cat.id}:0", existing.dhikrRef); assertNull(existing.dhikrText)
        assertEquals(cat.items[0].title ?: cat.items[0].text.lineSequence().first().take(WirdValidation.MAX_TITLE), existing.title)
    }

    @Test fun anInvalidDraftIsRejectedAndNothingIsStoredOrScheduled() = runBlocking {
        val r = repo.create(quran(0, mode = ReminderMode.ONCE), map)
        assertFalse(r.ok); assertEquals(setOf(WirdError.TARGET_EMPTY), r.errors)
        assertTrue(repo.create(adhkar(5, text = " "), map).errors.contains(WirdError.DHIKR_EMPTY))
        assertTrue(storage.wirds.isEmpty()); assertTrue(alarms.active.isEmpty())
    }

    // ---- Reminders: once, multiple, edit, pause, resume, delete ----

    @Test fun onceDailySchedulesExactlyOneAlarm() = runBlocking {
        val id = repo.create(quran(mode = ReminderMode.ONCE).copy(onceMinute = 18 * 60), map).id!!
        assertEquals(listOf(ms("2026-03-10", 18)), alarms.of(id))
    }

    @Test fun multipleRemindersScheduleOneAlarmEach() = runBlocking {
        hour = 7
        val id = repo.create(quran(mode = ReminderMode.MULTI).copy(multiCount = 4), map).id!!
        assertEquals(listOf(ms("2026-03-10", 8), ms("2026-03-10", 12), ms("2026-03-10", 16), ms("2026-03-10", 20)), alarms.of(id))
    }

    @Test fun savingTheSameSettingsAgainNeverAddsAlarms() = runBlocking {
        val id = repo.create(quran(mode = ReminderMode.MULTI).copy(multiCount = 3), map).id!!
        val before = alarms.active.toMap()
        repeat(3) { repo.syncAll() }
        repo.setPaused(id, false)
        assertEquals(before, alarms.active)
        assertEquals(3, alarms.active.size)
    }

    @Test fun editingTheReminderReplacesTheOldAlarms() = runBlocking {
        val id = repo.create(quran(mode = ReminderMode.MULTI).copy(multiCount = 4), map).id!!
        assertEquals(4, alarms.of(id).size)
        repo.update(id, quran(mode = ReminderMode.MULTI).copy(multiCount = 2), map)
        assertEquals(2, alarms.of(id).size) // the extra two are cancelled, not left behind
        repo.update(id, quran(mode = ReminderMode.ONCE).copy(onceMinute = 21 * 60), map)
        assertEquals(listOf(ms("2026-03-10", 21)), alarms.of(id))
        repo.update(id, quran(mode = ReminderMode.NONE), map)
        assertTrue(alarms.of(id).isEmpty())
    }

    @Test fun pausingCancelsAndResumingRestoresTheAlarms() = runBlocking {
        val id = repo.create(quran(mode = ReminderMode.MULTI).copy(multiCount = 3), map).id!!
        val planned = alarms.of(id)
        repo.setPaused(id, true)
        assertTrue(alarms.of(id).isEmpty())
        assertTrue(storage.wirds.getValue(id).paused)
        repo.syncAll() // e.g. after a reboot: a paused wird stays silent
        assertTrue(alarms.of(id).isEmpty())
        repo.setPaused(id, false)
        assertEquals(planned, alarms.of(id))
    }

    @Test fun deletingCancelsEveryAlarmAndRemovesTheWirdAndItsHistory() = runBlocking {
        val a = repo.create(quran(mode = ReminderMode.MULTI).copy(multiCount = 5), map).id!!
        val b = repo.create(adhkar(mode = ReminderMode.ONCE)).id!!
        repo.recordQuran(a, 2, map)
        repo.delete(a)
        assertTrue(alarms.of(a).isEmpty())
        assertEquals(1, alarms.of(b).size) // the other wird is untouched
        assertNull(storage.wirds[a]); assertTrue(storage.rows.keys.none { it.first == a })
        assertEquals(listOf(a), deleted) // its notification is cancelled too
    }

    @Test fun aFiredReminderPlansTheNextOneAfterItNeverTheSameAgain() = runBlocking {
        val id = repo.create(quran(mode = ReminderMode.ONCE).copy(onceMinute = 18 * 60), map).id!!
        val firedAt = ms("2026-03-10", 18)
        hour = 17 // the alarm arrived a little early: "now" is still before the reminder
        repo.syncAfterFire(id, firedAt)
        assertEquals(listOf(ms("2026-03-11", 18)), alarms.of(id))
    }

    // ---- Quran progress ----

    @Test fun recordingMovesThePositionAcrossTheRealQuran() = runBlocking {
        val id = repo.create(quran(10, QuranUnit.PAGE), map).id!!
        assertEquals(3, repo.recordQuran(id, 3, map))
        assertEquals(map.pageStarts[3], storage.wirds.getValue(id).cursor)
        assertEquals(4, repo.recordQuran(id, 1, map))
        assertEquals(map.pageStarts[4], storage.wirds.getValue(id).cursor)
        // Undo returns to exactly the place before
        assertEquals(3, repo.recordQuran(id, -1, map))
        assertEquals(map.pageStarts[3], storage.wirds.getValue(id).cursor)
        assertEquals(0, repo.recordQuran(id, -50, map)) // never below zero
        assertEquals(AyahRef(1, 1), storage.wirds.getValue(id).cursor)
    }

    @Test fun juzProgressIsCountedInHalves() = runBlocking {
        val id = repo.create(quran(2, QuranUnit.JUZ), map).id!! // one juz a day
        repo.recordQuran(id, 1, map)
        assertEquals(map.rubStarts[4], storage.wirds.getValue(id).cursor)
        repo.recordQuran(id, 1, map)
        assertEquals(AyahRef(2, 142), storage.wirds.getValue(id).cursor) // the start of juz 2
        assertTrue(storage.rows.values.single().complete)
    }

    @Test fun completionNeedsTheTargetAndOnlyOneRecordExistsPerDay() = runBlocking {
        val id = repo.create(quran(3, QuranUnit.RUB), map).id!!
        repo.recordQuran(id, 1, map); repo.recordQuran(id, 1, map)
        assertFalse(repo.progressToday(id)!!.complete)
        repo.recordQuran(id, 1, map); repo.recordQuran(id, 1, map) // reading past the target is fine
        assertTrue(repo.progressToday(id)!!.complete)
        assertEquals(1, storage.rows.size)
        assertEquals(100, WirdProgress.percent(repo.progressToday(id)!!.done, 3))
    }

    @Test fun aNewDayStartsAtZeroAndKeepsTheHistoryAndThePosition() = runBlocking {
        val id = repo.create(quran(10, QuranUnit.PAGE), map).id!!
        repo.recordQuran(id, 10, map)
        val after = storage.wirds.getValue(id).cursor
        day = day.plusDays(1)
        assertNull(repo.progressToday(id)) // today's progress is empty again
        assertEquals(1, storage.rows.size)  // yesterday's record is untouched
        assertEquals(10, storage.rows.getValue(id to day.minusDays(1).toEpochDay()).done)
        repo.recordQuran(id, 2, map)
        assertEquals(after, repo.progressToday(id)!!.start) // the new day began where yesterday ended
        assertEquals(map.advance(after, QuranUnit.PAGE, 2), storage.wirds.getValue(id).cursor)
        assertEquals(2, storage.rows.size)
    }

    @Test fun aPausedWirdDoesNotCount() = runBlocking {
        val id = repo.create(quran(), map).id!!
        repo.setPaused(id, true)
        assertNull(repo.recordQuran(id, 1, map)); assertNull(repo.progressToday(id))
    }

    // ---- Adhkar progress ----

    @Test fun theCounterCountsUpAndUndoesAndNeverGoesBelowZero() = runBlocking {
        val id = repo.create(adhkar(3), map).id!!
        assertEquals(1, repo.recordAdhkar(id, 1)); assertEquals(2, repo.recordAdhkar(id, 1))
        assertEquals(1, repo.recordAdhkar(id, -1)); assertEquals(0, repo.recordAdhkar(id, -5))
        repeat(3) { repo.recordAdhkar(id, 1) }
        assertTrue(repo.progressToday(id)!!.complete)
        assertEquals(1, storage.rows.size)
        assertNull("a Quran call does not count an adhkar wird", repo.recordQuran(id, 1, map))
    }

    @Test fun theAdhkarCounterResetsEachDayButTheHistoryStays() = runBlocking {
        val id = repo.create(adhkar(100), map).id!!
        repeat(5) { repo.recordAdhkar(id, 1) }
        day = day.plusDays(1)
        assertNull(repo.progressToday(id))
        repo.recordAdhkar(id, 1)
        assertEquals(1, repo.progressToday(id)!!.done)
        assertEquals(5, storage.rows.getValue(id to day.minusDays(1).toEpochDay()).done)
    }

    // ---- Editing keeps or resets today's count correctly ----

    @Test fun changingTheTargetKeepsTodayAndHistoryKeepsItsOwnTarget() = runBlocking {
        val id = repo.create(adhkar(100), map).id!!
        repeat(10) { repo.recordAdhkar(id, 1) }
        repo.update(id, adhkar(50), map)
        assertEquals(10, repo.progressToday(id)!!.done); assertEquals(50, repo.progressToday(id)!!.target)
        day = day.plusDays(1)
        repo.recordAdhkar(id, 1)
        repo.update(id, adhkar(20), map)
        assertEquals(50, storage.rows.getValue(id to day.minusDays(1).toEpochDay()).target) // yesterday still says 50
    }

    @Test fun changingTheQuranUnitRestartsTodaysCountAtTheSamePlace() = runBlocking {
        val id = repo.create(quran(10, QuranUnit.PAGE), map).id!!
        repo.recordQuran(id, 4, map)
        val place = storage.wirds.getValue(id).cursor
        repo.update(id, quran(2, QuranUnit.RUB), map)
        assertEquals(0, repo.progressToday(id)!!.done)
        assertEquals(place, storage.wirds.getValue(id).cursor)
        repo.recordQuran(id, 1, map)
        assertEquals(map.advance(place, QuranUnit.RUB, 1), storage.wirds.getValue(id).cursor)
    }

    @Test fun changingTheDhikrRestartsTodaysCount() = runBlocking {
        val id = repo.create(adhkar(100, text = "أ"), map).id!!
        repeat(4) { repo.recordAdhkar(id, 1) }
        repo.update(id, adhkar(100, text = "ب"), map)
        assertEquals(0, repo.progressToday(id)!!.done)
    }

    @Test fun anInvalidEditChangesNothing() = runBlocking {
        val id = repo.create(quran(10, mode = ReminderMode.ONCE), map).id!!
        val before = storage.wirds.getValue(id); val alarmsBefore = alarms.active.toMap()
        val r = repo.update(id, quran(map.pageCount + 1, mode = ReminderMode.NONE), map)
        assertFalse(r.ok)
        assertEquals(before, storage.wirds.getValue(id)); assertEquals(alarmsBefore, alarms.active)
    }

    @Test fun theKindOfAWirdCannotBeChangedByAnEdit() = runBlocking {
        val id = repo.create(quran(10), map).id!!
        repo.update(id, adhkar(10), map)
        assertEquals(WirdKind.QURAN, storage.wirds.getValue(id).kind)
        assertNotNull(storage.wirds[id])
    }
}
