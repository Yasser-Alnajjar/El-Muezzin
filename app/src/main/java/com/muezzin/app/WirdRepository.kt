package com.muezzin.app

import android.content.Context
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.ZoneId

/** The outcome of saving: the wird's id, or what is wrong with the draft (nothing is written then). */
data class WirdSave(val id: Long?, val errors: Set<WirdError>) {
    val ok get() = id != null
}

/**
 * Every change to wirds goes through here, so the database and the alarms never disagree: each change that can affect
 * reminders (create, edit, pause, resume, delete) re-syncs that wird's alarms right after it is stored.
 * [today], [now] and [zone] are injected so the day rollover is tested without waiting for midnight.
 */
class WirdRepository(
    private val storage: WirdStorage,
    private val alarms: WirdAlarmBackend,
    private val onDeleted: (Long) -> Unit = {},
    private val today: () -> LocalDate = { LocalDate.now() },
    private val now: () -> Long = { System.currentTimeMillis() },
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val window: ReminderWindow = ReminderWindow()
) {
    val wirds: Flow<List<WirdEntity>> get() = storage.observeAll()

    /** Progress rows from [fromDay] on (for today and the last week), all wirds. */
    fun progressSince(fromDay: LocalDate): Flow<List<WirdProgressEntity>> = storage.observeProgressSince(WirdProgress.dayOf(fromDay))

    private fun sync(w: WirdEntity) = WirdScheduler.sync(w, now(), zone(), alarms, window)

    /** The name shown when the user leaves it empty. */
    fun titleOf(d: WirdDraft): String = d.title.trim().ifEmpty {
        when (d.kind) {
            WirdKind.QURAN -> "ورد القرآن"
            WirdKind.ADHKAR -> (d.dhikrText?.trim()?.takeIf { it.isNotEmpty() } ?: WirdValidation.dhikrOf(d.dhikrRef)?.let { it.title ?: it.text } ?: "ورد أذكار")
                .lineSequence().first().take(WirdValidation.MAX_TITLE)
        }
    }

    private fun entityOf(d: WirdDraft, base: WirdEntity?): WirdEntity {
        val quran = d.kind == WirdKind.QURAN
        val custom = d.dhikrText?.trim()?.takeIf { it.isNotEmpty() }
        return (base ?: WirdEntity(kind = d.kind, title = "", target = d.target, createdAt = now())).copy(
            title = titleOf(d),
            unit = if (quran) d.unit else QuranUnit.PAGE,
            target = d.target,
            dhikrText = if (quran) null else custom,
            dhikrRef = if (quran || custom != null) null else d.dhikrRef,
            reminderMode = d.reminderMode,
            onceMinute = d.onceMinute,
            multiCount = d.multiCount
        )
    }

    suspend fun create(d: WirdDraft, map: QuranUnitMap? = null): WirdSave {
        val errors = WirdValidation.validate(d, map)
        if (errors.isNotEmpty()) return WirdSave(null, errors)
        val start = if (d.kind == WirdKind.QURAN) AyahRef(d.startSurah, 1) else AyahRef(1, 1)
        val e = entityOf(d, null).copy(cursorSurah = start.surah, cursorAyah = start.ayah)
        val id = storage.insert(e)
        sync(e.copy(id = id))
        return WirdSave(id, emptySet())
    }

    /**
     * Saves an edit. The kind cannot change. Today's count is kept, except when it would be wrong: a different Quran unit
     * or a different dhikr starts today's count again (the position and the history stay).
     */
    suspend fun update(id: Long, d: WirdDraft, map: QuranUnitMap? = null): WirdSave {
        val old = storage.get(id) ?: return WirdSave(null, emptySet())
        val errors = WirdValidation.validate(d.copy(kind = old.kind), map)
        if (errors.isNotEmpty()) return WirdSave(null, errors)
        val e = entityOf(d.copy(kind = old.kind), old)
        storage.atomically {
            storage.update(e)
            val day = WirdProgress.dayOf(today())
            storage.progress(id, day)?.let { p ->
                val sameSubject = if (e.kind == WirdKind.QURAN) p.unit == e.unit else old.dhikrText == e.dhikrText && old.dhikrRef == e.dhikrRef
                storage.putProgress(
                    if (sameSubject) p.copy(target = e.target, unit = e.unit)
                    else p.copy(done = 0, target = e.target, unit = e.unit, startSurah = e.cursorSurah, startAyah = e.cursorAyah)
                )
            }
        }
        sync(e)
        return WirdSave(id, emptySet())
    }

    /** Pausing cancels the wird's alarms (and stops counting); resuming sets them again. */
    suspend fun setPaused(id: Long, paused: Boolean) {
        val w = storage.get(id) ?: return
        val e = w.copy(paused = paused)
        storage.update(e)
        sync(e)
    }

    /** Deletes the wird and all its history, and cancels everything it had scheduled. */
    suspend fun delete(id: Long) {
        WirdScheduler.cancelAll(id, alarms)
        storage.delete(id)
        onDeleted(id)
    }

    /** One adhkar repetition (or [delta] of them; negative undoes). Returns today's count, or null if there is nothing to count. */
    suspend fun recordAdhkar(id: Long, delta: Int): Int? = storage.atomically {
        val w = storage.get(id)?.takeIf { it.kind == WirdKind.ADHKAR && !it.paused } ?: return@atomically null
        val day = WirdProgress.dayOf(today())
        val p = storage.progress(id, day) ?: WirdProgressEntity(id, day, 0, w.target, w.unit)
        val done = (p.done + delta).coerceIn(0, MAX_DONE)
        storage.putProgress(p.copy(done = done, target = w.target))
        done
    }

    /**
     * Records [delta] steps of Quran reading (negative undoes) and moves the position in the real Quran: today's
     * position is always [QuranUnitMap.advance] from where the day began, so undoing returns to exactly the same place.
     * Opening the reader never calls this. Returns today's count, or null if there is nothing to count.
     */
    suspend fun recordQuran(id: Long, delta: Int, map: QuranUnitMap): Int? = storage.atomically {
        val w = storage.get(id)?.takeIf { it.kind == WirdKind.QURAN && !it.paused } ?: return@atomically null
        val day = WirdProgress.dayOf(today())
        val p = storage.progress(id, day) ?: WirdProgressEntity(id, day, 0, w.target, w.unit, w.cursorSurah, w.cursorAyah)
        val done = (p.done + delta).coerceIn(0, MAX_DONE)
        val cursor = if (done == 0) p.start else map.advance(p.start, w.unit, done)
        storage.putProgress(p.copy(done = done, target = w.target))
        storage.update(w.copy(cursorSurah = cursor.surah, cursorAyah = cursor.ayah))
        done
    }

    /** Re-syncs every wird's alarms (app start, boot, app update, time change) without touching anything else. */
    suspend fun syncAll() = storage.all().forEach(::sync)

    /** The next reminder of a wird has fired: plan the following one, after [firedAt] so the same one is never picked twice. */
    suspend fun syncAfterFire(id: Long, firedAt: Long) {
        val w = storage.get(id) ?: return
        WirdScheduler.sync(w, maxOf(now(), firedAt) + 1000, zone(), alarms, window)
    }

    suspend fun get(id: Long) = storage.get(id)
    suspend fun progressToday(id: Long) = storage.progress(id, WirdProgress.dayOf(today()))

    companion object {
        private const val MAX_DONE = 1_000_000

        fun of(ctx: Context): WirdRepository {
            val app = ctx.applicationContext
            return WirdRepository(RoomWirdStorage(WirdDatabase.get(app)), AndroidWirdAlarms(app), onDeleted = { Notifier.cancelWird(app, it) })
        }
    }
}
