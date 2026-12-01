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

data class PrayerSettings(
    val adhanOn: Boolean = true,
    val offset: Int = 0,          // تعديل الوقت بالدقائق
    val sound: String = "default", // default | builtin:<file> | custom:<file>
    val reminder: Int = 0          // دقائق قبل الأذان (0 = بدون تذكير)
)

data class AppSettings(
    val useGps: Boolean = false,
    val lat: Double = 30.0444,
    val lon: Double = 31.2357,
    val place: String = "القاهرة",
    val method: String = "EGYPTIAN",
    val madhab: String = "SHAFI",
    val hijriAdjust: Int = 0,
    val prayers: Map<Prayer, PrayerSettings> = Prayer.values().associateWith { PrayerSettings() }
)

private val Context.dataStore by preferencesDataStore("settings")

class Store(context: Context) {
    private val ds = context.applicationContext.dataStore

    private val kGps = booleanPreferencesKey("gps")
    private val kLat = doublePreferencesKey("lat")
    private val kLon = doublePreferencesKey("lon")
    private val kPlace = stringPreferencesKey("place")
    private val kMethod = stringPreferencesKey("method")
    private val kMadhab = stringPreferencesKey("madhab")
    private val kHijri = intPreferencesKey("hijri")
    private fun pOn(p: Prayer) = booleanPreferencesKey("${p.name}_on")
    private fun pOff(p: Prayer) = intPreferencesKey("${p.name}_off")
    private fun pSnd(p: Prayer) = stringPreferencesKey("${p.name}_snd")
    private fun pRem(p: Prayer) = intPreferencesKey("${p.name}_rem")

    val flow: Flow<AppSettings> = ds.data.map { p ->
        val d = AppSettings()
        AppSettings(
            useGps = p[kGps] ?: d.useGps,
            lat = p[kLat] ?: d.lat,
            lon = p[kLon] ?: d.lon,
            place = p[kPlace] ?: d.place,
            method = p[kMethod] ?: d.method,
            madhab = p[kMadhab] ?: d.madhab,
            hijriAdjust = p[kHijri] ?: 0,
            prayers = Prayer.values().associateWith {
                PrayerSettings(p[pOn(it)] ?: true, p[pOff(it)] ?: 0, p[pSnd(it)] ?: "default", p[pRem(it)] ?: 0)
            }
        )
    }

    suspend fun get(): AppSettings = flow.first()

    suspend fun setLocation(useGps: Boolean, lat: Double, lon: Double, place: String) = ds.edit {
        it[kGps] = useGps; it[kLat] = lat; it[kLon] = lon; it[kPlace] = place
    }
    suspend fun setMethod(m: String) = ds.edit { it[kMethod] = m }
    suspend fun setMadhab(m: String) = ds.edit { it[kMadhab] = m }
    suspend fun setHijri(v: Int) = ds.edit { it[kHijri] = v.coerceIn(-2, 2) }
    suspend fun setAdhanOn(p: Prayer, v: Boolean) = ds.edit { it[pOn(p)] = v }
    suspend fun setOffset(p: Prayer, v: Int) = ds.edit { it[pOff(p)] = v.coerceIn(-60, 60) }
    suspend fun setSound(p: Prayer, v: String) = ds.edit { it[pSnd(p)] = v }
    suspend fun setReminder(p: Prayer, v: Int) = ds.edit { it[pRem(p)] = v.coerceIn(0, 120) }
}
