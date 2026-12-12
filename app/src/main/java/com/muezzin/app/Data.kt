package com.muezzin.app

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The prayers. Shuruq is a sunnah prayer (fard = false), not an obligation; the rest are obligatory. */
enum class Prayer(val ar: String, val fard: Boolean = true) {
    FAJR("الفجر"), SHURUQ("الشروق", false), DHUHR("الظهر"), ASR("العصر"), MAGHRIB("المغرب"), ISHA("العشاء");

}

/** How to alert when a prayer time starts. */
enum class AlertMode(val ar: String) { ADHAN("أذان"), VIBRATE("اهتزاز"), SILENT("صامت") }

/** Color theme. Appearance (light/dark) is separate, and each theme has a light and a dark variant. */
const val AZKAR_SIZE_MIN = 18
const val AZKAR_SIZE_MAX = 44
const val AZKAR_SIZE_DEFAULT = 26
const val QURAN_SIZE_MIN = 18
const val QURAN_SIZE_MAX = 40
const val QURAN_SIZE_DEFAULT = 24

enum class ColorTheme(val ar: String, val sub: String) {
    NIGHT("ليل نيلي", "أزرق ليلي وذهبي"), SAND("رمل وطوب", "رمل دافي وطوبي"), EMERALD("زمرد وذهب", "أخضر زمردي وذهبي")
}

enum class ThemeMode(val ar: String) { LIGHT("فاتح"), DARK("داكن"), SYSTEM("حسب النظام") }

/** Default reminder before the adhan in minutes; the user can turn it off. */
const val DEFAULT_REMINDER = 15

/** Default times for automatic appearance: dark from 6 PM to 6 AM. */
const val DEFAULT_DARK_FROM = 18 * 60
const val DEFAULT_DARK_TO = 6 * 60

/** Is the current time (minute of day) inside the dark period? Supports a period that crosses midnight. */
fun isNight(minute: Int, from: Int, to: Int): Boolean =
    if (from == to) false else if (from < to) minute in from until to else minute >= from || minute < to

data class PrayerSettings(
    val mode: AlertMode = AlertMode.ADHAN,
    val offset: Int = 0,           // Time adjustment in minutes
    val sound: String = Sounds.DEFAULT, // builtin:<file> | custom:<file> | system (the effective sound: own choice or the default Muezzin)
    /** This prayer has its own Muezzin instead of following the default one. */
    val soundOwn: Boolean = false,
    val reminder: Int = DEFAULT_REMINDER, // Minutes before the adhan (0 = no reminder)
    /** The effective choice: the prayer's own exception if it has one, otherwise the general choice (takbir only = just the opening "Allahu akbar" as a reminder). */
    val takbirOnly: Boolean = false,
    /** This prayer differs from the general choice (an exception the user set for it). */
    val takbirException: Boolean = false,
    /** Individual stop time (ms), used only by a takbir-only exception to a full-adhan general choice (0 = automatic: the known end of the sound). */
    val takbirMs: Int = 0
)

/** Default per-prayer settings. Only Shuruq is silent by default, with no reminder. */
fun defaultPrayer(p: Prayer) =
    if (p.fard) PrayerSettings() else PrayerSettings(mode = AlertMode.SILENT, reminder = 0)

data class AppSettings(
    val useGps: Boolean = false,
    val lat: Double = 30.0444,
    val lon: Double = 31.2357,
    val place: String = "القاهرة",
    val method: String = "EGYPTIAN",
    val madhab: String = "SHAFI",
    val hijriAdjust: Int = 0,
    val prayers: Map<Prayer, PrayerSettings> = Prayer.values().associateWith { defaultPrayer(it) },
    /** The default Muezzin for all prayers; a prayer with its own choice ([PrayerSettings.soundOwn]) keeps it. */
    val sound: String = Sounds.DEFAULT,
    // Appearance and the pinned bar
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val colorTheme: ColorTheme = ColorTheme.NIGHT,
    /** Switch appearance automatically by time: dark from darkFrom to darkTo (minute of day). */
    val autoTheme: Boolean = false,
    /** In-app font size scale (1 = normal). */
    val fontScale: Float = 1f,
    val darkFrom: Int = DEFAULT_DARK_FROM,
    val darkTo: Int = DEFAULT_DARK_TO,
    val bar: Boolean = true,
    val barCountdown: Boolean = true,
    // Adhan
    val volumeStop: Boolean = true,
    val fadeIn: Boolean = false,
    // Reminders
    val fridayOn: Boolean = true,
    val fridayMinutes: Int = 45,
    val kahfOn: Boolean = true,
    val kahfMinute: Int = 10 * 60, // Minute of day (10:00 AM)
    /** Suhoor reminder on Ramadan nights: automatic (minutes before Fajr, one hour by default) unless the user picks a time. */
    val suhoorOn: Boolean = true,
    val suhoorAuto: Boolean = true,
    val suhoorBeforeFajr: Int = Suhoor.DEFAULT_BEFORE_FAJR,
    val suhoorMinute: Int = Suhoor.DEFAULT_MINUTE, // Minute of day, used only in manual mode
    /** The user's correction of the calculated Ramadan start, per Hijri year (see [Ramadan]); absent = as calculated. */
    val ramadanShifts: Map<Int, Int> = emptyMap(),
    /** Qiyam al-Layl reminder: off by default; automatic (start of the last third of the night) unless the user picks a time. */
    val qiyamOn: Boolean = false,
    val qiyamAuto: Boolean = true,
    val qiyamMinute: Int = Qiyam.DEFAULT_MINUTE, // Minute of day, used only in manual mode
    /** Morning / evening azkar reminders: automatic (minutes after Fajr / Asr) unless the user picks a time. */
    val morningOn: Boolean = true,
    val morningAuto: Boolean = true,
    val morningAfter: Int = AzkarReminder.Kind.MORNING.defaultAfter,
    val morningMinute: Int = AzkarReminder.Kind.MORNING.defaultMinute, // Minute of day, used only in manual mode
    val eveningOn: Boolean = true,
    val eveningAuto: Boolean = true,
    val eveningAfter: Int = AzkarReminder.Kind.EVENING.defaultAfter,
    val eveningMinute: Int = AzkarReminder.Kind.EVENING.defaultMinute,
    /** Hourly reminder to send blessings on the Prophet ﷺ (a quiet notification on the hour). Off by default. */
    val salawatOn: Boolean = false,
    /** General choice for all prayers: only the opening takbir instead of the full adhan. Each prayer can be an exception. */
    val takbirAll: Boolean = false,
    /** Stop time (ms) of the takbir-only reminder for the prayers that follow a takbir-only general choice (0 = automatic: the known end of each sound). */
    val takbirMs: Int = 0
)

private val Context.dataStore by preferencesDataStore("settings")

class Store(context: Context) {
    private val ds = context.applicationContext.dataStore

    object K {
        val gps = booleanPreferencesKey("gps")
        val lat = doublePreferencesKey("lat")
        val lon = doublePreferencesKey("lon")
        val place = stringPreferencesKey("place")
        val method = stringPreferencesKey("method")
        val madhab = stringPreferencesKey("madhab")
        val hijri = intPreferencesKey("hijri")
        val theme = stringPreferencesKey("theme")
        val colorTheme = stringPreferencesKey("color_theme")
        val autoTheme = booleanPreferencesKey("auto_theme")
        val fontScale = floatPreferencesKey("font_scale")
        val azkarSize = intPreferencesKey("azkar_text_size")
        val darkFrom = intPreferencesKey("dark_from")
        val darkTo = intPreferencesKey("dark_to")
        val bar = booleanPreferencesKey("bar")
        val barCountdown = booleanPreferencesKey("bar_countdown")
        val volumeStop = booleanPreferencesKey("volume_stop")
        val fadeIn = booleanPreferencesKey("fade_in")
        val fridayOn = booleanPreferencesKey("friday_on")
        val fridayMinutes = intPreferencesKey("friday_min")
        val kahfOn = booleanPreferencesKey("kahf_on")
        val kahfMinute = intPreferencesKey("kahf_minute")
        val suhoorOn = booleanPreferencesKey("suhoor_on")
        // "suhoor_min" (minutes before imsak) is no longer read: the reminder is now timed from Fajr.
        val suhoorAuto = booleanPreferencesKey("suhoor_auto")
        val suhoorBeforeFajr = intPreferencesKey("suhoor_before_fajr")
        val suhoorMinute = intPreferencesKey("suhoor_minute")
        fun ramadanShift(hijriYear: Int) = intPreferencesKey("$RAMADAN_SHIFT$hijriYear")
        const val RAMADAN_SHIFT = "ramadan_shift_"
        val qiyamOn = booleanPreferencesKey("qiyam_on")
        val qiyamAuto = booleanPreferencesKey("qiyam_auto")
        val qiyamMinute = intPreferencesKey("qiyam_minute")
        val morningOn = booleanPreferencesKey("azkar_morning_on")
        val morningAuto = booleanPreferencesKey("azkar_morning_auto")
        val morningAfter = intPreferencesKey("azkar_morning_after")
        val morningMinute = intPreferencesKey("azkar_morning_minute")
        val eveningOn = booleanPreferencesKey("azkar_evening_on")
        val eveningAuto = booleanPreferencesKey("azkar_evening_auto")
        val eveningAfter = intPreferencesKey("azkar_evening_after")
        val eveningMinute = intPreferencesKey("azkar_evening_minute")
        val salawatOn = booleanPreferencesKey("salawat_on")
        fun on(p: Prayer) = booleanPreferencesKey("${p.name}_on") // Legacy: before the alert mode was added
        fun mode(p: Prayer) = stringPreferencesKey("${p.name}_mode")
        fun off(p: Prayer) = intPreferencesKey("${p.name}_off")
        /** The prayer's own Muezzin (absent = follows [sndAll]). */
        fun snd(p: Prayer) = stringPreferencesKey("${p.name}_snd")
        /** The default Muezzin for all prayers (absent = the layout before it existed, see [MuezzinChoice]). */
        val sndAll = stringPreferencesKey("snd_all")
        fun rem(p: Prayer) = intPreferencesKey("${p.name}_rem")
        val takbirAll = booleanPreferencesKey("takbir_all")
        /** The prayer's own choice when it differs from the general one (absent = follows the general choice). */
        fun takbir(p: Prayer) = booleanPreferencesKey("${p.name}_takbir")
        val takbirMs = intPreferencesKey("takbir_ms")
        fun takbirMsOf(p: Prayer) = intPreferencesKey("${p.name}_takbir_ms")
        fun fast(hijriYear: Int) = stringPreferencesKey("$FAST$hijriYear")
        const val FAST = "fast_"
        /** Gregorian day (epoch day) of the first character of that year's fasting log; absent in logs from older versions. */
        fun fastStart(hijriYear: Int) = longPreferencesKey("fast_start_$hijriYear")
        val azkar = stringPreferencesKey("azkar_counts")
        val quranSize = intPreferencesKey("quran_text_size")
        val quranLast = stringPreferencesKey("quran_last")
        val quranScroll = booleanPreferencesKey("quran_scroll")
        val quranMarks = stringPreferencesKey("quran_bookmarks")
        val quranRanges = stringPreferencesKey("quran_ranges")
        /** The reciter new Quran audio downloads use (see [Reciter.encode]); changing it never touches downloaded files. */
        val quranReciter = stringPreferencesKey("quran_audio_reciter")
        /** The Tafsir book shown first (a Quranpedia book id); changing it never deletes another downloaded book. */
        val tafsirBook = intPreferencesKey("tafsir_book")
    }

    val flow: Flow<AppSettings> = ds.data.map { p ->
        val d = AppSettings()
        val snd = MuezzinChoice.read(p)
        AppSettings(
            useGps = p[K.gps] ?: d.useGps,
            lat = p[K.lat] ?: d.lat,
            lon = p[K.lon] ?: d.lon,
            place = p[K.place] ?: d.place,
            method = p[K.method] ?: d.method,
            madhab = p[K.madhab] ?: d.madhab,
            hijriAdjust = p[K.hijri] ?: 0,
            prayers = Prayer.values().associateWith {
                val mode = p[K.mode(it)]?.let { m -> runCatching { AlertMode.valueOf(m) }.getOrNull() }
                    ?: if (p[K.on(it)] == false) AlertMode.SILENT else defaultPrayer(it).mode
                PrayerSettings(mode, p[K.off(it)] ?: 0, snd.soundOf(it), snd.isOwn(it), p[K.rem(it)] ?: defaultPrayer(it).reminder, (p[K.takbir(it)] ?: (p[K.takbirAll] ?: false)), p[K.takbir(it)].let { ov -> ov != null && ov != (p[K.takbirAll] ?: false) }, p[K.takbirMsOf(it)] ?: 0)
            },
            sound = snd.default,
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            colorTheme = p[K.colorTheme]?.let { runCatching { ColorTheme.valueOf(it) }.getOrNull() } ?: d.colorTheme,
            autoTheme = p[K.autoTheme] ?: d.autoTheme,
            fontScale = (p[K.fontScale] ?: d.fontScale).coerceIn(0.8f, 1.15f),
            darkFrom = p[K.darkFrom] ?: d.darkFrom,
            darkTo = p[K.darkTo] ?: d.darkTo,
            bar = p[K.bar] ?: d.bar,
            barCountdown = p[K.barCountdown] ?: d.barCountdown,
            volumeStop = p[K.volumeStop] ?: d.volumeStop,
            fadeIn = p[K.fadeIn] ?: d.fadeIn,
            fridayOn = p[K.fridayOn] ?: d.fridayOn,
            fridayMinutes = p[K.fridayMinutes] ?: d.fridayMinutes,
            kahfOn = p[K.kahfOn] ?: d.kahfOn,
            kahfMinute = p[K.kahfMinute] ?: d.kahfMinute,
            suhoorOn = p[K.suhoorOn] ?: d.suhoorOn,
            suhoorAuto = p[K.suhoorAuto] ?: d.suhoorAuto,
            suhoorBeforeFajr = Suhoor.clampBefore(p[K.suhoorBeforeFajr] ?: d.suhoorBeforeFajr),
            suhoorMinute = (p[K.suhoorMinute] ?: d.suhoorMinute).coerceIn(0, 24 * 60 - 1),
            ramadanShifts = p.asMap().mapNotNull { (k, v) ->
                val y = k.name.removePrefix(K.RAMADAN_SHIFT).takeIf { k.name.startsWith(K.RAMADAN_SHIFT) }?.toIntOrNull()
                if (y == null || v !is Int || v == 0) null else y to Ramadan.clampShift(v)
            }.toMap(),
            qiyamOn = p[K.qiyamOn] ?: d.qiyamOn,
            qiyamAuto = p[K.qiyamAuto] ?: d.qiyamAuto,
            qiyamMinute = (p[K.qiyamMinute] ?: d.qiyamMinute).coerceIn(0, 24 * 60 - 1),
            morningOn = p[K.morningOn] ?: d.morningOn,
            morningAuto = p[K.morningAuto] ?: d.morningAuto,
            morningAfter = AzkarReminder.clampAfter(p[K.morningAfter] ?: d.morningAfter),
            morningMinute = (p[K.morningMinute] ?: d.morningMinute).coerceIn(0, 24 * 60 - 1),
            eveningOn = p[K.eveningOn] ?: d.eveningOn,
            eveningAuto = p[K.eveningAuto] ?: d.eveningAuto,
            eveningAfter = AzkarReminder.clampAfter(p[K.eveningAfter] ?: d.eveningAfter),
            eveningMinute = (p[K.eveningMinute] ?: d.eveningMinute).coerceIn(0, 24 * 60 - 1),
            salawatOn = p[K.salawatOn] ?: d.salawatOn,
            takbirAll = p[K.takbirAll] ?: d.takbirAll,
            takbirMs = p[K.takbirMs] ?: d.takbirMs
        )
    }

    suspend fun get(): AppSettings = flow.first()

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        ds.edit { it[key] = value }
    }

    suspend fun setLocation(useGps: Boolean, lat: Double, lon: Double, place: String) = ds.edit {
        it[K.gps] = useGps; it[K.lat] = lat; it[K.lon] = lon; it[K.place] = place
    }
    /** Changes every calculated Ramadan start, so fasting logs are pinned to their dates first. */
    suspend fun setHijri(v: Int) = ds.edit { pinFastLogs(it); it[K.hijri] = v.coerceIn(-2, 2) }
    suspend fun setMode(p: Prayer, m: AlertMode) = set(K.mode(p), m.name)
    suspend fun setOffset(p: Prayer, v: Int) = set(K.off(p), v.coerceIn(-60, 60))
    /** The default Muezzin. Prayers with their own choice keep it; the rest follow the new default. */
    suspend fun setDefaultSound(v: String) { ds.edit { MuezzinChoice.setDefault(it, v) } }
    /** A prayer's own Muezzin; it stays even when the default changes. */
    suspend fun setSound(p: Prayer, v: String) { ds.edit { MuezzinChoice.setOwn(it, p, v) } }
    /** Remove the prayer's own Muezzin so it follows the default again. */
    suspend fun clearSound(p: Prayer) { ds.edit { MuezzinChoice.clearOwn(it, p) } }
    /** A sound was deleted: prayers that chose it follow the default again, and a deleted default goes back to [Sounds.DEFAULT]. */
    suspend fun forgetSound(id: String) { ds.edit { MuezzinChoice.forget(it, id) } }
    /**
     * The general choice for all prayers. Prayers that were exceptions stay exceptions (only those that now match
     * the general choice go back to simply following it).
     */
    suspend fun setTakbirAll(v: Boolean) {
        ds.edit { pr ->
            pr[K.takbirAll] = v
            Prayer.values().forEach { if (pr[K.takbir(it)] == v) { pr.remove(K.takbir(it)); pr.remove(K.takbirMsOf(it)) } }
        }
    }
    /** One prayer's choice: the same as the general choice means no exception, a different one is an exception. */
    suspend fun setTakbirOnly(p: Prayer, v: Boolean) {
        ds.edit { pr ->
            if (v == (pr[K.takbirAll] ?: false)) { pr.remove(K.takbir(p)); pr.remove(K.takbirMsOf(p)) } else pr[K.takbir(p)] = v
        }
    }
    /** Remove the prayer's exception so it follows the general choice again. */
    suspend fun clearTakbirException(p: Prayer) { ds.edit { it.remove(K.takbir(p)); it.remove(K.takbirMsOf(p)) } }
    /** General stop time, for the prayers that follow a takbir-only general choice. */
    suspend fun setTakbirMs(v: Int) = set(K.takbirMs, if (v <= 0) 0 else v.coerceIn(Sounds.TAKBIR_MIN_MS, Sounds.TAKBIR_MAX_MS))
    /** Individual stop time of one prayer that is a takbir-only exception. */
    suspend fun setTakbirMsFor(p: Prayer, v: Int) = set(K.takbirMsOf(p), if (v <= 0) 0 else v.coerceIn(Sounds.TAKBIR_MIN_MS, Sounds.TAKBIR_MAX_MS))
    suspend fun setReminder(p: Prayer, v: Int) = set(K.rem(p), v.coerceIn(0, 120))
    suspend fun setTheme(t: ThemeMode) = set(K.theme, t.name)

    /**
     * Ramadan fasting log for a Hijri year, tied to Gregorian dates (see [FastLog]), or null if nothing was recorded.
     * The Ramadan screen is the only place that writes it; the calendar only reads it.
     */
    fun fastLog(hijriYear: Int): Flow<FastLog?> = ds.data.map { readFastLog(it, hijriYear) }

    /** Every year's fasting log, for the calendar. */
    val fastLogs: Flow<Map<Int, FastLog>> = ds.data.map { p ->
        p.asMap().keys.mapNotNull { k -> k.name.removePrefix(K.FAST).takeIf { k.name.startsWith(K.FAST) }?.toIntOrNull() }
            .mapNotNull { y -> readFastLog(p, y)?.let { y to it } }.toMap()
    }

    /** Sets one date only, inside a single edit, so other days are never overwritten by a stale copy of the log. */
    suspend fun setFastStatus(hijriYear: Int, date: java.time.LocalDate, status: FastStatus) = ds.edit {
        val log = readFastLog(it, hijriYear) ?: FastLog(legacyFastStart(it, hijriYear) ?: date, "")
        val next = log.with(date, status)
        it[K.fast(hijriYear)] = next.raw
        it[K.fastStart(hijriYear)] = next.anchor.toEpochDay()
    }

    /** The Ramadan start in use under the stored settings: where a log without a saved start begins. */
    private fun legacyFastStart(p: Preferences, y: Int): java.time.LocalDate? =
        runCatching { Ramadan.period(y, p[K.hijri] ?: 0, p[K.ramadanShift(y)] ?: 0).start }.getOrNull()

    private fun readFastLog(p: Preferences, y: Int): FastLog? {
        val raw = p[K.fast(y)] ?: return null
        val start = p[K.fastStart(y)]?.let(java.time.LocalDate::ofEpochDay) ?: legacyFastStart(p, y) ?: return null
        return FastLog(start, raw)
    }

    /**
     * One-time, in-place migration of logs from older versions: saves the start they were counted from, before a
     * setting that moves the Ramadan start is changed, so recorded days stay on the dates they were recorded for.
     * The log text itself is not touched.
     */
    private fun pinFastLogs(p: MutablePreferences) {
        p.asMap().keys.mapNotNull { k -> k.name.removePrefix(K.FAST).takeIf { k.name.startsWith(K.FAST) }?.toIntOrNull() }
            .filter { p[K.fastStart(it)] == null }
            .forEach { y -> legacyFastStart(p, y)?.let { p[K.fastStart(y)] = it.toEpochDay() } }
    }

    suspend fun setSuhoorBeforeFajr(v: Int) = set(K.suhoorBeforeFajr, Suhoor.clampBefore(v))
    suspend fun setSuhoorMinute(v: Int) = set(K.suhoorMinute, v.coerceIn(0, 24 * 60 - 1))
    /** The Ramadan start correction for one Hijri year: an absolute value (-1, 0, +1), so repeated changes never add up. 0 restores the calculated date. */
    suspend fun setRamadanShift(hijriYear: Int, shift: Int) = ds.edit {
        pinFastLogs(it)
        val v = Ramadan.clampShift(shift)
        if (v == 0) it.remove(K.ramadanShift(hijriYear)) else it[K.ramadanShift(hijriYear)] = v
    }

    /**
     * Azkar counts for the current day, keyed "section:zikr index". Resets to zero every day.
     * Stored as text: the first line is the date, then one line per count as key=value.
     */
    val azkarCounts: Flow<Map<String, Int>> = ds.data.map { decodeAzkar(it[K.azkar]) }

    /** Font size of the zikr text on the azkar reading screen (sp), independent of the app font size. */
    val azkarTextSize: Flow<Int> = ds.data.map { (it[K.azkarSize] ?: AZKAR_SIZE_DEFAULT).coerceIn(AZKAR_SIZE_MIN, AZKAR_SIZE_MAX) }
    /** Font size of the Quran text (sp), independent of the app font size. */
    val quranTextSize: Flow<Int> = ds.data.map { (it[K.quranSize] ?: QURAN_SIZE_DEFAULT).coerceIn(QURAN_SIZE_MIN, QURAN_SIZE_MAX) }
    suspend fun setQuranTextSize(v: Int) = set(K.quranSize, v.coerceIn(QURAN_SIZE_MIN, QURAN_SIZE_MAX))

    /** Last place read in the Quran: (surah number, ayah number), or null if nothing was read yet. */
    val quranLast: Flow<Pair<Int, Int>?> = ds.data.map { p ->
        p[K.quranLast]?.split(":")?.let { v -> if (v.size == 2) (v[0].toIntOrNull() to v[1].toIntOrNull()).let { (a, b) -> if (a != null && b != null && a in 1..114 && b >= 1) a to b else null } else null }
    }
    /** Reading mode: false = swipe between pages, true = continuous scrolling. */
    val quranScroll: Flow<Boolean> = ds.data.map { it[K.quranScroll] ?: true }
    suspend fun setQuranScroll(v: Boolean) = set(K.quranScroll, v)

    /** Saved Quran pages (oldest first). Kept apart from the reading position, and works offline like everything else here. */
    val quranBookmarks: Flow<List<QuranBookmark>> = ds.data.map { QuranBookmarks.decode(it[K.quranMarks]) }
    suspend fun addQuranBookmark(b: QuranBookmark) = ds.edit { it[K.quranMarks] = QuranBookmarks.encode(QuranBookmarks.add(QuranBookmarks.decode(it[K.quranMarks]), b)) }
    suspend fun removeQuranBookmark(b: QuranBookmark) = ds.edit { it[K.quranMarks] = QuranBookmarks.encode(QuranBookmarks.remove(QuranBookmarks.decode(it[K.quranMarks]), b)) }

    /** Saved ayah ranges (Scroll view, oldest first); separate key from the saved pages. */
    val quranRanges: Flow<List<AyahRangeBookmark>> = ds.data.map { AyahRanges.decode(it[K.quranRanges]) }
    suspend fun addQuranRange(b: AyahRangeBookmark) = ds.edit { it[K.quranRanges] = AyahRanges.encode(AyahRanges.add(AyahRanges.decode(it[K.quranRanges]), b)) }
    suspend fun removeQuranRange(b: AyahRangeBookmark) = ds.edit { it[K.quranRanges] = AyahRanges.encode(AyahRanges.remove(AyahRanges.decode(it[K.quranRanges]), b)) }

    suspend fun setQuranLast(surah: Int, ayah: Int) = set(K.quranLast, "$surah:$ayah")

    /**
     * The preferred reciter for Quran audio downloads, or null until the user picks one. An excluded reciter, or one from the
     * earlier provider (numeric id), saved earlier reads as no choice; their downloaded files are untouched.
     */
    val quranReciter: Flow<Reciter?> = ds.data.map { p -> Reciter.decode(p[K.quranReciter])?.takeUnless { ReciterExclusion.excludes(it) || it.legacy } }
    suspend fun setQuranReciter(r: Reciter) { if (!ReciterExclusion.excludes(r) && !r.legacy) set(K.quranReciter, r.encode()) }

    /** The Tafsir book the reader opens first, or null until the user picks one. */
    val tafsirBook: Flow<Int?> = ds.data.map { p -> p[K.tafsirBook] }
    suspend fun setTafsirBook(id: Int) = set(K.tafsirBook, id)

    suspend fun setAzkarTextSize(v: Int) = set(K.azkarSize, v.coerceIn(AZKAR_SIZE_MIN, AZKAR_SIZE_MAX))

    suspend fun setAzkarCount(key: String, count: Int) = ds.edit {
        val m = decodeAzkar(it[K.azkar]).toMutableMap()
        m[key] = count
        it[K.azkar] = encodeAzkar(m)
        val cat = key.substringBefore(':')
        Azkar.all.firstOrNull { c -> c.id == cat }?.let { c ->
            val done = c.items.indices.count { i -> (m["$cat:$i"] ?: 0) >= c.items[i].count }
            writeAzkarLog(it, cat, done)
        }
    }

    suspend fun resetAzkar(category: String) = ds.edit {
        val m = decodeAzkar(it[K.azkar]).filterKeys { k -> !k.startsWith("$category:") }
        it[K.azkar] = encodeAzkar(m)
        writeAzkarLog(it, category, 0)
    }

    // ---- Log: prayers performed and azkar completed, per day ----

    private fun pKey(d: java.time.LocalDate) = stringSetPreferencesKey("plog_$d")
    private fun aKey(d: java.time.LocalDate) = stringPreferencesKey("alog_$d")

    /** Records (or un-records) a prayer as performed on a given day. */
    suspend fun togglePrayer(d: java.time.LocalDate, p: Prayer) = ds.edit {
        if (d.isAfter(java.time.LocalDate.now())) return@edit // No logging for future days
        val cur = it[pKey(d)] ?: emptySet()
        it[pKey(d)] = if (p.name in cur) cur - p.name else cur + p.name
    }

    /** Records a prayer as performed (without un-recording if already recorded), e.g. from the notification button. */
    suspend fun markPrayer(d: java.time.LocalDate, p: Prayer) = ds.edit {
        if (d.isAfter(java.time.LocalDate.now())) return@edit
        it[pKey(d)] = (it[pKey(d)] ?: emptySet()) + p.name
    }

    /** Recorded prayers for each day. */
    val prayerLog: Flow<Map<java.time.LocalDate, Set<Prayer>>> = ds.data.map { p ->
        p.asMap().mapNotNull { (k, v) ->
            if (!k.name.startsWith("plog_") || v !is Set<*>) return@mapNotNull null
            val d = runCatching { java.time.LocalDate.parse(k.name.removePrefix("plog_")) }.getOrNull() ?: return@mapNotNull null
            d to v.mapNotNull { n -> runCatching { Prayer.valueOf(n as String) }.getOrNull() }.toSet()
        }.toMap()
    }

    /** Number of completed azkar in each section, per day: section -> count. */
    val azkarLog: Flow<Map<java.time.LocalDate, Map<String, Int>>> = ds.data.map { p ->
        p.asMap().mapNotNull { (k, v) ->
            if (!k.name.startsWith("alog_") || v !is String) return@mapNotNull null
            val d = runCatching { java.time.LocalDate.parse(k.name.removePrefix("alog_")) }.getOrNull() ?: return@mapNotNull null
            d to v.split(',').mapNotNull { e ->
                val i = e.indexOf('=')
                if (i < 0) null else e.substring(0, i) to (e.substring(i + 1).toIntOrNull() ?: return@mapNotNull null)
            }.toMap()
        }.toMap()
    }

    private fun writeAzkarLog(p: MutablePreferences, category: String, done: Int) {
        val d = java.time.LocalDate.now()
        val cur = (p[aKey(d)] ?: "").split(',').mapNotNull { e ->
            val i = e.indexOf('=')
            if (i < 0) null else e.substring(0, i) to (e.substring(i + 1).toIntOrNull() ?: return@mapNotNull null)
        }.toMap().toMutableMap()
        if (done > 0) cur[category] = done else cur.remove(category)
        if (cur.isEmpty()) p.remove(aKey(d)) else p[aKey(d)] = cur.entries.joinToString(",") { "${it.key}=${it.value}" }
    }

    private fun decodeAzkar(raw: String?): Map<String, Int> {
        val lines = raw?.lines() ?: return emptyMap()
        if (lines.firstOrNull() != java.time.LocalDate.now().toString()) return emptyMap()
        return lines.drop(1).mapNotNull {
            val i = it.lastIndexOf('=')
            if (i < 0) null else it.substring(0, i) to (it.substring(i + 1).toIntOrNull() ?: return@mapNotNull null)
        }.toMap()
    }

    private fun encodeAzkar(m: Map<String, Int>) =
        (listOf(java.time.LocalDate.now().toString()) + m.map { "${it.key}=${it.value}" }).joinToString("\n")
}
