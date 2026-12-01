package com.muezzin.app

import android.content.Context
import org.json.JSONArray

data class City(val name: String, val en: String, val lat: Double, val lon: Double)

data class Center(val name: String, val en: String)

/** محافظة مصرية ومراكزها/أحياؤها. كل المراكز تأخذ إحداثيات عاصمة المحافظة. */
data class Governorate(val name: String, val en: String, val lat: Double, val lon: Double, val centers: List<Center>)

object Cities {
    /** مدن خارج مصر. */
    val abroad = listOf(
        City("مكة المكرمة", "Makkah|Mecca", 21.3891, 39.8579), City("المدينة المنورة", "Madinah|Medina", 24.4686, 39.6142),
        City("الرياض", "Riyadh", 24.7136, 46.6753), City("جدة", "Jeddah", 21.5433, 39.1728),
        City("دبي", "Dubai", 25.2048, 55.2708), City("الكويت", "Kuwait", 29.3759, 47.9774),
        City("الدوحة", "Doha", 25.2854, 51.5310), City("عمّان", "Amman", 31.9454, 35.9284),
        City("القدس", "Jerusalem|Al-Quds", 31.7683, 35.2137), City("بغداد", "Baghdad", 33.3152, 44.3661),
        City("الخرطوم", "Khartoum", 15.5007, 32.5599), City("طرابلس", "Tripoli", 32.8872, 13.1913),
        City("تونس", "Tunis", 36.8065, 10.1815), City("الجزائر", "Algiers", 36.7538, 3.0588),
        City("الدار البيضاء", "Casablanca", 33.5731, -7.5898), City("إسطنبول", "Istanbul", 41.0082, 28.9784)
    )

    /** توحيد الحروف للبحث: الهمزات، التاء المربوطة، الألف المقصورة، التشكيل، وحالة الأحرف الإنجليزية. */
    fun norm(s: String): String = buildString {
        s.lowercase().forEach { ch ->
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> append('ا')
                'ة' -> append('ه')
                'ى' -> append('ي')
                'ؤ' -> append('و')
                'ئ' -> append('ي')
                '-', '_', '\'' -> append(' ')
                in 'ً'..'ْ', 'ـ' -> {}
                else -> append(ch)
            }
        }
    }.replace(Regex("\\s+"), " ").trim()

    /**
     * درجة المطابقة (0 = لا تطابق). يكفي جزء من الكلمة، وكل كلمة في البحث تُطابَق لوحدها:
     * "منص" أو "mans" أو "مركز منص" كلها تجد "مركز المنصورة".
     * بداية كلمة أعلى من منتصفها، والاسم الذي يبدأ بالبحث أعلى من الكل.
     */
    fun score(query: String, ar: String, en: String): Int {
        val tokens = norm(query).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return 0
        return (listOf(ar) + en.split('|')).maxOf { name ->
            val n = norm(name)
            val words = n.split(' ')
            if (tokens.all { t -> n.contains(t) }) {
                var s = 1
                if (tokens.all { t -> words.any { w -> w.startsWith(t) || w.removePrefix("ال").startsWith(t) } }) s = 2
                if (n.startsWith(tokens.first()) || n.removePrefix("ال").startsWith(tokens.first())) s = 3
                s
            } else 0
        }
    }

    @Volatile private var egyptCache: List<Governorate>? = null

    /** المحافظات والمراكز من assets/egypt.json (مولّد بـ tools/egypt_cities.py). */
    fun egypt(ctx: Context): List<Governorate> = egyptCache ?: runCatching {
        val arr = JSONArray(ctx.assets.open("egypt.json").bufferedReader().use { it.readText() })
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val c = o.getJSONArray("c")
            Governorate(
                o.getString("n"), o.optString("e"), o.getDouble("lat"), o.getDouble("lon"),
                List(c.length()) { j -> c.getJSONArray(j).let { Center(it.getString(0), it.optString(1)) } }
            )
        }
    }.getOrDefault(emptyList()).also { egyptCache = it }
}
