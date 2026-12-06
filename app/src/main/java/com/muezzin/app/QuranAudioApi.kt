package com.muezzin.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * AlQuran Cloud (https://alquran.cloud/api, https://alquran.cloud/cdn): the reciter list and the audio URLs.
 * Free, no account or key. Terms (https://alquran.cloud/terms-and-conditions): recitations remain the reciters' copyright,
 * may be downloaded for personal use, and audio should be cached on the device — which is exactly what the downloads do.
 *
 *  - Ayah-by-ayah editions: the API returns each ayah's CDN URL at the edition's default bitrate.
 *  - Surah-by-surah editions: the CDN serves one file per surah (not part of the API), at 128 kbps for every Arabic edition
 *    listed in the CDN's by-surah info.json.
 *
 * Network only; called from the download worker and the reciter picker's background load, never from composition.
 */
object QuranAudioApi {
    const val API = "https://api.alquran.cloud/v1"
    const val CDN = "https://cdn.islamic.network/quran"
    const val SURAH_BITRATE = 128

    /** Arabic recitations, the excluded reciter removed. */
    fun recitations(): List<Reciter> = parseEditions(get("$API/edition/format/audio"))

    /** Ayah number -> audio URL for every ayah of [surah]; for a whole-surah reciter, [WHOLE_SURAH] -> the surah file. */
    fun surahUrls(rec: Reciter, surah: Int): Map<Int, String> = when {
        ReciterExclusion.excludes(rec) || rec.legacy -> emptyMap()
        rec.surahOnly -> mapOf(WHOLE_SURAH to surahFileUrl(rec.id, surah))
        else -> parseSurahAudio(get("$API/surah/$surah/${rec.id}"), surah)
    }

    /** The audio URL of one ayah, or null when the reciter has no recording of it. */
    fun ayahUrl(rec: Reciter, surah: Int, ayah: Int): String? = when {
        ReciterExclusion.excludes(rec) || rec.legacy || rec.surahOnly -> null
        else -> parseAyahAudio(get("$API/ayah/$surah:$ayah/${rec.id}"), surah, ayah)
    }

    fun surahFileUrl(edition: String, surah: Int) = "$CDN/audio-surah/$SURAH_BITRATE/$edition/$surah.mp3"

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000; c.readTimeout = 20_000
            c.setRequestProperty("Accept", "application/json")
            val code = try { c.responseCode } catch (e: java.io.IOException) { throw AyahDownloader.Retryable(e.message ?: "connect") }
            if (code == 404) throw AyahDownloader.Invalid("not found")
            if (code !in 200..299) throw AyahDownloader.Retryable("api $code")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun JSONObject.str(k: String): String? = optString(k).takeIf { it.isNotBlank() && it != "null" }

    /** /v1/edition/format/audio: Arabic audio editions with a safe identifier. "surahbysurah" editions are whole-surah only. */
    fun parseEditions(body: String): List<Reciter> {
        val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
        val list = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.str("identifier")?.takeIf { Reciter.validId(it) } ?: return@mapNotNull null
            if (o.str("format") != "audio" || o.str("language") != "ar") return@mapNotNull null
            val name = o.str("name") ?: return@mapNotNull null
            val kind = if (o.str("type") == "surahbysurah") Reciter.Kind.SURAH else Reciter.Kind.AYAH
            val low = id.lowercase(Locale.ROOT)
            val style = when { "mujawwad" in low -> "Mujawwad"; "murattal" in low -> "Murattal"; else -> null }
            Reciter(id, name, o.str("englishName"), style, kind)
        }.filterNot { ReciterExclusion.excludes(it) }
        // Several editions share a name (e.g. ar.husary and ar.husary-2): number the later ones so the list can be told apart
        val seen = HashMap<String, Int>()
        return list.map { r ->
            val key = r.label + r.kind
            val n = (seen[key] ?: 0) + 1
            seen[key] = n
            if (n == 1) r else r.copy(name = "${r.name} - ${Fmt.ar(n)}")
        }
    }

    private fun safeUrl(url: String?) = url != null && url.startsWith("https://") && !ReciterExclusion.excludesUrl(url)

    /** /v1/surah/{n}/{edition}: only https URLs of ayahs of [surah], numbered within the surah. */
    fun parseSurahAudio(body: String, surah: Int): Map<Int, String> {
        val data = JSONObject(body).optJSONObject("data") ?: return emptyMap()
        if (data.optInt("number", -1) != surah) return emptyMap()
        val arr = data.optJSONArray("ayahs") ?: return emptyMap()
        val out = HashMap<Int, String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val a = o.optInt("numberInSurah", -1)
            val url = o.str("audio")
            if (a in 1..SURAHS[surah - 1].ayahs && safeUrl(url)) out[a] = url!!
        }
        return out
    }

    /** /v1/ayah/{s}:{a}/{edition}: the ayah's URL, only if the answer is for that very ayah. */
    fun parseAyahAudio(body: String, surah: Int, ayah: Int): String? {
        val data = JSONObject(body).optJSONObject("data") ?: return null
        if (data.optInt("numberInSurah", -1) != ayah || data.optJSONObject("surah")?.optInt("number", -1) != surah) return null
        return data.str("audio")?.takeIf { safeUrl(it) }
    }
}
