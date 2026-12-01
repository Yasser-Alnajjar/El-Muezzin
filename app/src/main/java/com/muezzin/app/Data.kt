package com.muezzin.app

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** الصلوات. الشروق صلاة سنة (fard = false) وليست فرضًا، والباقي فرض. */
enum class Prayer(val ar: String, val fard: Boolean = true) {
    FAJR("الفجر"), SHURUQ("الشروق", false), DHUHR("الظهر"), ASR("العصر"), MAGHRIB("المغرب"), ISHA("العشاء");

}

/** طريقة التنبيه عند دخول وقت الصلاة. */
enum class AlertMode(val ar: String) { ADHAN("أذان"), VIBRATE("اهتزاز"), SILENT("صامت") }

/** نمط الألوان. المظهر (فاتح/داكن) منفصل عنه، وكل نمط له نسخة فاتحة وداكنة. */
const val AZKAR_SIZE_MIN = 18
const val AZKAR_SIZE_MAX = 44
const val AZKAR_SIZE_DEFAULT = 26

enum class ColorTheme(val ar: String, val sub: String) {
    NIGHT("ليل نيلي", "أزرق ليلي وذهبي"), SAND("رمل وطوب", "رمل دافي وطوبي"), EMERALD("زمرد وذهب", "أخضر زمردي وذهبي")
}

enum class ThemeMode(val ar: String) { LIGHT("فاتح"), DARK("داكن"), SYSTEM("حسب النظام") }

/** التذكير الافتراضي قبل الأذان بالدقائق، والمستخدم يقدر يقفله. */
const val DEFAULT_REMINDER = 15

/** الوقت الافتراضي للمظهر التلقائي: داكن من ٦ م إلى ٦ ص. */
const val DEFAULT_DARK_FROM = 18 * 60
const val DEFAULT_DARK_TO = 6 * 60

/** هل الوقت الحالي (دقيقة من اليوم) داخل فترة الوضع الداكن؟ تدعم الفترة التي تعدّي منتصف الليل. */
fun isNight(minute: Int, from: Int, to: Int): Boolean =
    if (from == to) false else if (from < to) minute in from until to else minute >= from || minute < to

data class PrayerSettings(
    val mode: AlertMode = AlertMode.ADHAN,
    val offset: Int = 0,           // تعديل الوقت بالدقائق
    val sound: String = Sounds.DEFAULT, // builtin:<file> | custom:<file> | system
    val reminder: Int = DEFAULT_REMINDER // دقائق قبل الأذان (0 = بدون تذكير)
)

/** الإعدادات الافتراضية للصلاة. الشروق وحده صامت افتراضيًا وبدون تذكير. */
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
    // المظهر والشريط الثابت
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val colorTheme: ColorTheme = ColorTheme.NIGHT,
    /** تغيير المظهر تلقائياً حسب الوقت: داكن من darkFrom إلى darkTo (دقيقة من اليوم). */
    val autoTheme: Boolean = false,
    /** مقياس حجم الخط في التطبيق (١ = عادي). */
    val fontScale: Float = 1f,
    val darkFrom: Int = DEFAULT_DARK_FROM,
    val darkTo: Int = DEFAULT_DARK_TO,
    val bar: Boolean = true,
    val barCountdown: Boolean = true,
    // الأذان
    val volumeStop: Boolean = true,
    val fadeIn: Boolean = false,
    // التذكيرات
    val fridayOn: Boolean = true,
    val fridayMinutes: Int = 45,
    val kahfOn: Boolean = true,
    val kahfMinute: Int = 10 * 60, // دقيقة من اليوم (١٠:٠٠ ص)
    val suhoorOn: Boolean = true,
    val suhoorMinutes: Int = 30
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
        val suhoorMinutes = intPreferencesKey("suhoor_min")
        fun on(p: Prayer) = booleanPreferencesKey("${p.name}_on") // قديم: قبل إضافة طريقة التنبيه
        fun mode(p: Prayer) = stringPreferencesKey("${p.name}_mode")
        fun off(p: Prayer) = intPreferencesKey("${p.name}_off")
        fun snd(p: Prayer) = stringPreferencesKey("${p.name}_snd")
        fun rem(p: Prayer) = intPreferencesKey("${p.name}_rem")
        fun fast(hijriYear: Int) = stringPreferencesKey("fast_$hijriYear")
        val azkar = stringPreferencesKey("azkar_counts")
    }

    val flow: Flow<AppSettings> = ds.data.map { p ->
        val d = AppSettings()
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
                PrayerSettings(mode, p[K.off(it)] ?: 0, Sounds.normalize(p[K.snd(it)]), p[K.rem(it)] ?: defaultPrayer(it).reminder)
            },
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            colorTheme = p[K.colorTheme]?.let { runCatching { ColorTheme.valueOf(it) }.getOrNull() } ?: d.colorTheme,
            autoTheme = p[K.autoTheme] ?: d.autoTheme,
            fontScale = (p[K.fontScale] ?: d.fontScale).coerceIn(0.8f, 1.6f),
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
            suhoorMinutes = p[K.suhoorMinutes] ?: d.suhoorMinutes
        )
    }

    suspend fun get(): AppSettings = flow.first()

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        ds.edit { it[key] = value }
    }

    suspend fun setLocation(useGps: Boolean, lat: Double, lon: Double, place: String) = ds.edit {
        it[K.gps] = useGps; it[K.lat] = lat; it[K.lon] = lon; it[K.place] = place
    }
    suspend fun setHijri(v: Int) = set(K.hijri, v.coerceIn(-2, 2))
    suspend fun setMode(p: Prayer, m: AlertMode) = set(K.mode(p), m.name)
    suspend fun setOffset(p: Prayer, v: Int) = set(K.off(p), v.coerceIn(-60, 60))
    suspend fun setSound(p: Prayer, v: String) = set(K.snd(p), v)
    suspend fun setReminder(p: Prayer, v: Int) = set(K.rem(p), v.coerceIn(0, 120))
    suspend fun setTheme(t: ThemeMode) = set(K.theme, t.name)

    /** سجل صيام رمضان لسنة هجرية: ٣٠ حرفاً، 0 = لم يُسجَّل، 1 = صُمت، 2 = فاتني. */
    fun fastLog(hijriYear: Int): Flow<String> = ds.data.map { it[K.fast(hijriYear)] ?: "0".repeat(30) }
    suspend fun setFastLog(hijriYear: Int, log: String) = set(K.fast(hijriYear), log)

    /**
     * عدّ الأذكار لليوم الحالي، المفتاح "القسم:رقم الذكر". يبدأ من الصفر كل يوم.
     * التخزين نص: السطر الأول التاريخ، ثم سطر لكل عدّ بصيغة مفتاح=قيمة.
     */
    val azkarCounts: Flow<Map<String, Int>> = ds.data.map { decodeAzkar(it[K.azkar]) }

    /** حجم خط نص الذكر في شاشة قراءة الأذكار (sp)، مستقل عن حجم خط التطبيق. */
    val azkarTextSize: Flow<Int> = ds.data.map { (it[K.azkarSize] ?: AZKAR_SIZE_DEFAULT).coerceIn(AZKAR_SIZE_MIN, AZKAR_SIZE_MAX) }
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

    // ---- السجل: الصلوات التي صُلّيت، والأذكار المكتملة، لكل يوم ----

    private fun pKey(d: java.time.LocalDate) = stringSetPreferencesKey("plog_$d")
    private fun aKey(d: java.time.LocalDate) = stringPreferencesKey("alog_$d")

    /** يسجّل (أو يلغي تسجيل) أداء صلاة في يوم معيّن. */
    suspend fun togglePrayer(d: java.time.LocalDate, p: Prayer) = ds.edit {
        if (d.isAfter(java.time.LocalDate.now())) return@edit // لا تسجيل لأيام قادمة
        val cur = it[pKey(d)] ?: emptySet()
        it[pKey(d)] = if (p.name in cur) cur - p.name else cur + p.name
    }

    /** يسجّل أداء صلاة (بدون إلغاء لو كانت مسجّلة)، مثلاً من زر الإشعار. */
    suspend fun markPrayer(d: java.time.LocalDate, p: Prayer) = ds.edit {
        if (d.isAfter(java.time.LocalDate.now())) return@edit
        it[pKey(d)] = (it[pKey(d)] ?: emptySet()) + p.name
    }

    /** الصلوات المسجّلة لكل يوم. */
    val prayerLog: Flow<Map<java.time.LocalDate, Set<Prayer>>> = ds.data.map { p ->
        p.asMap().mapNotNull { (k, v) ->
            if (!k.name.startsWith("plog_") || v !is Set<*>) return@mapNotNull null
            val d = runCatching { java.time.LocalDate.parse(k.name.removePrefix("plog_")) }.getOrNull() ?: return@mapNotNull null
            d to v.mapNotNull { n -> runCatching { Prayer.valueOf(n as String) }.getOrNull() }.toSet()
        }.toMap()
    }

    /** عدد الأذكار المكتملة في كل قسم، لكل يوم: قسم ← عدد. */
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
