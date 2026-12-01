package com.muezzin.app

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class Prayer(val ar: String) {
    FAJR("الفجر"), DHUHR("الظهر"), ASR("العصر"), MAGHRIB("المغرب"), ISHA("العشاء")
}

/** طريقة التنبيه عند دخول وقت الصلاة. */
enum class AlertMode(val ar: String) { ADHAN("أذان"), VIBRATE("اهتزاز"), SILENT("صامت") }

enum class ThemeMode(val ar: String) { LIGHT("فاتح"), DARK("داكن"), SYSTEM("حسب النظام") }

/** التذكير الافتراضي قبل الأذان بالدقائق، والمستخدم يقدر يقفله. */
const val DEFAULT_REMINDER = 15

data class PrayerSettings(
    val mode: AlertMode = AlertMode.ADHAN,
    val offset: Int = 0,           // تعديل الوقت بالدقائق
    val sound: String = Sounds.DEFAULT, // builtin:<file> | custom:<file> | system
    val reminder: Int = DEFAULT_REMINDER // دقائق قبل الأذان (0 = بدون تذكير)
)

data class AppSettings(
    val useGps: Boolean = false,
    val lat: Double = 30.0444,
    val lon: Double = 31.2357,
    val place: String = "القاهرة",
    val method: String = "EGYPTIAN",
    val madhab: String = "SHAFI",
    val hijriAdjust: Int = 0,
    val prayers: Map<Prayer, PrayerSettings> = Prayer.values().associateWith { PrayerSettings() },
    // المظهر والشريط الثابت
    val theme: ThemeMode = ThemeMode.SYSTEM,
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
                    ?: if (p[K.on(it)] == false) AlertMode.SILENT else AlertMode.ADHAN
                PrayerSettings(mode, p[K.off(it)] ?: 0, Sounds.normalize(p[K.snd(it)]), p[K.rem(it)] ?: DEFAULT_REMINDER)
            },
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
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
}
