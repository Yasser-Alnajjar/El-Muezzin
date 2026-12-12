package com.muezzin.app

import java.time.LocalDate
import java.time.ZoneId

/*
 * Daily Wird (ورد يومي): pure model and logic, no Android, so it is unit-tested on the JVM.
 *  - [QuranUnit] / [QuranUnitMap]: pages, quarters (أرباع) and juz measured on the app's own Quran structure.
 *  - [WirdDraft] / [WirdValidation]: what the user enters, and its validation.
 *  - [WirdReminders]: reminder times (once a day, or evenly spread between a start and an end of the day).
 *  - [WirdProgress]: today's percentage and the labels.
 */

enum class WirdKind { QURAN, ADHKAR }

/** The unit of a Quran wird. Juz is counted in halves (see [WirdUnits]) so "half a juz a day" is possible. */
enum class QuranUnit(val ar: String) { PAGE("صفحات"), RUB("أرباع"), JUZ("أجزاء") }

enum class ReminderMode(val ar: String) { NONE("بدون تذكير"), ONCE("مرة يوميًا"), MULTI("عدة مرات") }

/**
 * Where the Quran's units start, in Quran order. [pageStarts] are the reader's own pages (the swipe pages of every
 * surah, see quranPages), [rubStarts] the 240 quarters (a juz is 8 of them, a half juz 4). No second Quran source.
 */
class QuranUnitMap(val pageStarts: List<AyahRef>, val rubStarts: List<AyahRef>) {
    val pageCount get() = pageStarts.size
    val rubCount get() = rubStarts.size

    private fun starts(unit: QuranUnit) = if (unit == QuranUnit.PAGE) pageStarts else rubStarts

    /** One counted step of [unit]: a page, a quarter, or half a juz (4 quarters). */
    private fun stride(unit: QuranUnit) = if (unit == QuranUnit.JUZ) RUB_PER_HALF_JUZ else 1

    /** The largest daily target in steps of [unit]: all the pages, all the quarters, or all the juz (in halves). */
    fun maxTarget(unit: QuranUnit): Int = when (unit) {
        QuranUnit.PAGE -> pageCount
        QuranUnit.RUB -> rubCount
        QuranUnit.JUZ -> rubCount / RUB_PER_HALF_JUZ
    }

    /**
     * The place [steps] units after [from] (the next thing to read after reading that much), wrapping to the beginning
     * after the end of the Quran. From the middle of a unit the first step ends at the next unit boundary, so the
     * result is always a unit start.
     */
    fun advance(from: AyahRef, unit: QuranUnit, steps: Int): AyahRef {
        val s = starts(unit)
        if (s.isEmpty() || steps <= 0) return from
        val firstAfter = s.indexOfFirst { it > from }.let { if (it < 0) s.size else it }
        return s[Math.floorMod(firstAfter + steps * stride(unit) - 1, s.size)]
    }

    /** The unit start at or before [r]: where the unit holding [r] begins. */
    fun startOf(r: AyahRef, unit: QuranUnit): AyahRef {
        val s = starts(unit)
        return s.lastOrNull { it <= r } ?: s.first()
    }

    /** 1-based number of the page holding [r]. */
    fun pageNumberOf(r: AyahRef): Int = pageStarts.indexOfLast { it <= r }.coerceAtLeast(0) + 1

    companion object {
        const val RUB_PER_HALF_JUZ = 4

        /**
         * Builds the map from the surah texts in order. [pagesOf] gives a surah's reader pages as ayah index ranges.
         * The quarters come from [QuranMarks], so they are exactly the ones the audio playlists use.
         */
        fun from(surahs: List<SurahText>, pagesOf: (SurahText) -> List<IntRange>): QuranUnitMap {
            val pages = ArrayList<AyahRef>()
            for (st in surahs) for (r in pagesOf(st)) pages += AyahRef(st.surah.n, st.ayahs[r.first].num)
            return QuranUnitMap(pages, QuranMarks.from(surahs.asSequence()).rubStarts)
        }

        @Volatile private var cached: QuranUnitMap? = null

        /** Built once per process from the bundled text (call off the main thread). */
        fun load(ctx: android.content.Context, pagesOf: (SurahText) -> List<IntRange>): QuranUnitMap = cached ?: synchronized(this) {
            cached ?: from(SURAHS.map { Quran.load(ctx, it) }, pagesOf).also { cached = it }
        }
    }
}

/** Arabic wording for amounts, with the right forms for one, two, 3–10 and 11+. */
object WirdUnits {
    private fun count(n: Int, one: String, two: String, few: String, many: String) = when {
        n == 1 -> one
        n == 2 -> two
        n in 3..10 -> "${Fmt.ar(n)} $few"
        else -> "${Fmt.ar(n)} $many"
    }

    fun pages(n: Int) = count(n, "صفحة", "صفحتان", "صفحات", "صفحة")
    fun rubs(n: Int) = count(n, "ربع", "ربعان", "أرباع", "ربعًا")
    fun juz(whole: Int) = count(whole, "جزء", "جزءان", "أجزاء", "جزءًا")

    /** [steps] of [unit]; juz are stored in halves ("نصف جزء", "جزء ونصف"). */
    fun label(unit: QuranUnit, steps: Int): String = when (unit) {
        QuranUnit.PAGE -> pages(steps)
        QuranUnit.RUB -> rubs(steps)
        QuranUnit.JUZ -> {
            val whole = steps / 2
            val half = steps % 2 == 1
            when {
                whole == 0 -> "نصف جزء"
                half -> juz(whole) + " ونصف"
                else -> juz(whole)
            }
        }
    }

    /** The number only, for fields and compact progress: juz in halves show as 0.5 steps ("١٫٥"). */
    fun number(unit: QuranUnit, steps: Int): String =
        if (unit == QuranUnit.JUZ && steps % 2 == 1) Fmt.ar("${steps / 2}٫٥") else Fmt.ar(if (unit == QuranUnit.JUZ) steps / 2 else steps)
}

/** What the user enters when creating or editing a wird. */
data class WirdDraft(
    val kind: WirdKind,
    val title: String = "",
    val unit: QuranUnit = QuranUnit.PAGE,
    /** Quran: the target in steps of [unit] (juz in halves). Adhkar: repetitions per day. */
    val target: Int = 0,
    /** Adhkar: a custom text, or null when [dhikrRef] ("category:index" in [Azkar]) is used instead. */
    val dhikrText: String? = null,
    val dhikrRef: String? = null,
    val reminderMode: ReminderMode = ReminderMode.NONE,
    val onceMinute: Int = WirdReminders.DEFAULT_ONCE_MINUTE,
    val multiCount: Int = WirdReminders.DEFAULT_MULTI,
    val startSurah: Int = 1
)

enum class WirdError(val ar: String) {
    TARGET_EMPTY("اكتب الكمية اليومية"),
    TARGET_RANGE("الكمية خارج الحد المسموح"),
    DHIKR_EMPTY("اكتب نص الذكر أو اختر ذكرًا"),
    DHIKR_TOO_LONG("نص الذكر طويل جدًا"),
    DHIKR_UNKNOWN("الذكر المختار غير موجود"),
    TITLE_TOO_LONG("الاسم طويل جدًا"),
    MULTI_RANGE("عدد التذكيرات من ٢ إلى ١٢"),
    TIME_RANGE("وقت التذكير غير صحيح"),
    SURAH_RANGE("السورة غير صحيحة")
}

object WirdValidation {
    const val MAX_ADHKAR_TARGET = 100_000
    const val MAX_TEXT = 300
    const val MAX_TITLE = 40

    /** The largest Quran target for [unit]; [map] null (not loaded yet) uses the standard sizes of the mushaf. */
    fun maxQuran(unit: QuranUnit, map: QuranUnitMap?): Int = map?.maxTarget(unit) ?: when (unit) {
        QuranUnit.PAGE -> 604
        QuranUnit.RUB -> 240
        QuranUnit.JUZ -> 60
    }

    fun dhikrOf(ref: String?): Dhikr? {
        val (cat, idx) = ref?.split(":")?.takeIf { it.size == 2 } ?: return null
        val i = idx.toIntOrNull() ?: return null
        return Azkar.all.firstOrNull { it.id == cat }?.items?.getOrNull(i)
    }

    /** Every problem with the draft (empty = valid), so the form can show each one next to its field. */
    fun validate(d: WirdDraft, map: QuranUnitMap? = null): Set<WirdError> {
        val e = linkedSetOf<WirdError>()
        if (d.title.trim().length > MAX_TITLE) e += WirdError.TITLE_TOO_LONG
        when (d.kind) {
            WirdKind.QURAN -> {
                if (d.target <= 0) e += if (d.target == 0) WirdError.TARGET_EMPTY else WirdError.TARGET_RANGE
                else if (d.target > maxQuran(d.unit, map)) e += WirdError.TARGET_RANGE
                if (d.startSurah !in 1..SURAHS.size) e += WirdError.SURAH_RANGE
            }
            WirdKind.ADHKAR -> {
                if (d.target <= 0) e += if (d.target == 0) WirdError.TARGET_EMPTY else WirdError.TARGET_RANGE
                else if (d.target > MAX_ADHKAR_TARGET) e += WirdError.TARGET_RANGE
                val custom = d.dhikrText?.trim()
                when {
                    !custom.isNullOrEmpty() -> if (custom.length > MAX_TEXT) e += WirdError.DHIKR_TOO_LONG
                    d.dhikrRef == null -> e += WirdError.DHIKR_EMPTY
                    dhikrOf(d.dhikrRef) == null -> e += WirdError.DHIKR_UNKNOWN
                }
            }
        }
        when (d.reminderMode) {
            ReminderMode.NONE -> {}
            ReminderMode.ONCE -> if (d.onceMinute !in 0 until 24 * 60) e += WirdError.TIME_RANGE
            ReminderMode.MULTI -> if (d.multiCount !in WirdReminders.MIN_MULTI..WirdReminders.MAX_MULTI) e += WirdError.MULTI_RANGE
        }
        return e
    }
}

/** The part of the day reminders are spread over. Independent of prayer times; change the defaults here (or pass another window). */
data class ReminderWindow(val startMinute: Int = 8 * 60, val endMinute: Int = 20 * 60) {
    init { require(startMinute in 0 until 24 * 60 && endMinute in 0 until 24 * 60 && startMinute < endMinute) { "bad window" } }
}

/** One planned reminder: which of the wird's reminders it is (0-based) and when it next fires (epoch ms). */
data class WirdSlot(val slot: Int, val at: Long)

object WirdReminders {
    const val MIN_MULTI = 2
    const val MAX_MULTI = 12
    const val DEFAULT_MULTI = 3
    const val DEFAULT_ONCE_MINUTE = 20 * 60
    /** Every wird has at most this many reminders, so all of a wird's alarms can be cancelled without remembering any. */
    const val MAX_SLOTS = MAX_MULTI

    /**
     * Minutes of the day for each reminder. Once: the chosen time. Multiple: [count] times spread evenly from the start
     * of [window] to its end, both included (8:00-20:00 with 3 gives 8:00, 14:00, 20:00).
     */
    fun minutes(mode: ReminderMode, onceMinute: Int, count: Int, window: ReminderWindow = ReminderWindow()): List<Int> = when (mode) {
        ReminderMode.NONE -> emptyList()
        ReminderMode.ONCE -> listOf(onceMinute.coerceIn(0, 24 * 60 - 1))
        ReminderMode.MULTI -> {
            val n = count.coerceIn(MIN_MULTI, MAX_MULTI)
            val span = window.endMinute - window.startMinute
            (0 until n).map { i -> window.startMinute + Math.round(span.toDouble() * i / (n - 1)).toInt() }
        }
    }

    /** The next time each reminder fires after [now]: today if it is still ahead, otherwise tomorrow. Empty if paused or none. */
    fun upcoming(w: WirdEntity, now: Long, zone: ZoneId, window: ReminderWindow = ReminderWindow()): List<WirdSlot> {
        if (w.paused) return emptyList()
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return minutes(w.reminderMode, w.onceMinute, w.multiCount, window).mapIndexed { i, m ->
            fun at(d: LocalDate) = d.atTime(m / 60, m % 60).atZone(zone).toInstant().toEpochMilli()
            WirdSlot(i, at(today).takeIf { it > now } ?: at(today.plusDays(1)))
        }
    }
}

/** Alarms for a wird, behind an interface so the planning (what is set, what is cancelled) is tested without Android. */
interface WirdAlarmBackend {
    /** Sets the alarm for ([wirdId], [slot]); setting the same pair again replaces it, never adds a second one. */
    fun set(wirdId: Long, slot: Int, at: Long)
    fun cancel(wirdId: Long, slot: Int)
}

object WirdScheduler {
    /**
     * Makes the alarms of one wird match its settings: its planned reminders are set and every other slot is cancelled.
     * Calling it again with the same wird changes nothing. A paused wird, or one without reminders, ends up with none.
     */
    fun sync(w: WirdEntity, now: Long, zone: ZoneId, backend: WirdAlarmBackend, window: ReminderWindow = ReminderWindow()) {
        val plan = WirdReminders.upcoming(w, now, zone, window).associateBy { it.slot }
        for (slot in 0 until WirdReminders.MAX_SLOTS) {
            val p = plan[slot]
            if (p != null) backend.set(w.id, slot, p.at) else backend.cancel(w.id, slot)
        }
    }

    /** Removes every alarm of a wird (deleted). */
    fun cancelAll(wirdId: Long, backend: WirdAlarmBackend) {
        for (slot in 0 until WirdReminders.MAX_SLOTS) backend.cancel(wirdId, slot)
    }
}

/** Progress arithmetic and the day rollover; the day is always the device's local calendar day. */
object WirdProgress {
    fun percent(done: Int, target: Int): Int = if (target <= 0) 0 else (done.toLong().coerceAtLeast(0) * 100 / target).coerceAtMost(100).toInt()
    fun fraction(done: Int, target: Int): Float = percent(done, target) / 100f
    fun isComplete(done: Int, target: Int) = target > 0 && done >= target
    fun remaining(done: Int, target: Int) = (target - done).coerceAtLeast(0)
    fun dayOf(date: LocalDate): Long = date.toEpochDay()
    fun dateOf(epochDay: Long): LocalDate = LocalDate.ofEpochDay(epochDay)
}
