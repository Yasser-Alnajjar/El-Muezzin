package com.muezzin.app

import android.content.Context

enum class HitKind(val label: String) { AYAH("آية"), DHIKR("ذكر"), SURAH("سورة"), RANGE("آيات") }

/**
 * One searchable (and shareable) piece of content: an ayah, a zikr, or a surah.
 * [norm] is the normalized text the search runs on (diacritics and letter variants removed).
 */
data class SearchItem(
    val id: String,
    val kind: HitKind,
    val title: String,
    val body: String,
    val note: String?,
    /** Where it comes from, e.g. "القرآن الكريم - الجزء الثالث" or the azkar group name. */
    val source: String,
    val surah: Int = 0,
    val ayah: Int = 0,
    val catId: String = "",
    val index: Int = 0,
    val count: Int = 1,
    val norm: String = "",
    val normTitle: String = ""
)

data class SearchResult(val items: List<SearchItem>, val total: Int)

/** Text matching shared by the two searches. It holds no content: the Quran and the azkar each keep their own index and logic. */
object Search {
    /** The most results shown at once; a broad query (e.g. "الله") matches thousands of ayahs. */
    const val MAX_RESULTS = 80

    /**
     * Makes Arabic text comparable: removes tashkeel, tatweel, Quranic marks and the ayah-end signs, unifies the alef,
     * ya and ha forms, turns Arabic-Indic digits into plain digits, lowercases Latin letters and collapses spaces.
     */
    fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        var space = true
        for (c in s) {
            val o: Char = when {
                c in 'ؐ'..'ؚ' || c in 'ً'..'ٟ' || c == 'ٰ' || c == 'ـ' -> continue
                c in 'ۖ'..'ۭ' || c == '࣓' || c == '﴾' || c == '﴿' -> continue
                c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ' -> 'ا'
                c == 'ى' || c == 'ئ' || c == 'ی' -> 'ي'
                c == 'ؤ' -> 'و'
                c == 'ة' -> 'ه'
                c == 'ک' -> 'ك'
                c in '٠'..'٩' -> '0' + (c - '٠')
                c in '۰'..'۹' -> '0' + (c - '۰')
                c.isWhitespace() || c == '‏' || c == '‎' || c == '،' || c == '؛' || c == '؟' -> ' '
                else -> c.lowercaseChar()
            }
            if (o == ' ') { if (!space) sb.append(' '); space = true } else { sb.append(o); space = false }
        }
        if (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1)
        return sb.toString()
    }

    /** Every word of [raw] must appear; matches in the title rank first, then whole-phrase matches, then the original order. */
    fun rank(items: List<SearchItem>, raw: String, max: Int = MAX_RESULTS): SearchResult {
        val q = normalize(raw)
        if (q.isEmpty()) return SearchResult(emptyList(), 0)
        val words = q.split(' ')
        data class Hit(val item: SearchItem, val score: Int, val order: Int)
        val hits = ArrayList<Hit>()
        for ((order, it) in items.withIndex()) {
            val inTitle = words.all { w -> it.normTitle.contains(w) }
            if (!inTitle && !words.all { w -> it.norm.contains(w) || it.normTitle.contains(w) }) continue
            var score = 0
            if (inTitle) score += 100
            if (it.normTitle.startsWith(q)) score += 50
            if (words.size > 1 && it.norm.contains(q)) score += 20
            if (it.kind == HitKind.SURAH) score += 10
            hits += Hit(it, score, order)
        }
        val sorted = hits.sortedWith(compareByDescending<Hit> { it.score }.thenBy { it.order })
        return SearchResult(sorted.take(max).map { it.item }, sorted.size)
    }
}

/** Quran search: surahs and ayahs only. The ayah text is kept exactly as stored in the bundled files. */
object QuranSearch {
    private fun ayahItem(st: SurahText, a: Ayah): SearchItem {
        val s = st.surah
        return SearchItem(
            id = "a:${s.n}:${a.num}", kind = HitKind.AYAH, title = "سورة ${s.name} - الآية ${Fmt.ar(a.num)}",
            body = a.text, note = if (a.sajda) "آية سجدة" else null,
            source = "القرآن الكريم - الجزء ${JUZ_NAMES[a.juz - 1]}", surah = s.n, ayah = a.num,
            norm = Search.normalize(a.text), normTitle = Search.normalize("سورة ${s.name} ${a.num}")
        )
    }

    private fun surahItem(s: Surah) = SearchItem(
        id = "s:${s.n}", kind = HitKind.SURAH, title = "سورة ${s.name}", body = "${Fmt.ar(s.ayahs)} آية",
        note = null, source = "القرآن الكريم - الجزء ${JUZ_NAMES[s.startJuz - 1]} - الصفحة ${Fmt.ar(SURAH_START_PAGE[s.n - 1])}", surah = s.n,
        norm = Search.normalize("سورة ${s.name}"), normTitle = Search.normalize("سورة ${s.name} ${s.n}")
    )

    fun ayahItem(data: SurahText, ayahNo: Int): SearchItem? = data.ayahs.firstOrNull { it.num == ayahNo }?.let { ayahItem(data, it) }

    /** Searchable items from already-loaded surahs. Pure (no Android), so it is unit-tested. */
    fun build(surahs: List<SurahText>): List<SearchItem> {
        val out = ArrayList<SearchItem>(6400)
        surahs.forEach { out += surahItem(it.surah) }
        surahs.forEach { st -> st.ayahs.forEach { out += ayahItem(st, it) } }
        return out
    }

    private val refRe = Regex("^(\\d{1,3})\\s*[:/\\-]\\s*(\\d{1,3})$")

    /** A reference like "2:255" gives that ayah; anything else is a word search. */
    fun query(items: List<SearchItem>, raw: String, max: Int = Search.MAX_RESULTS): SearchResult {
        refRe.matchEntire(Search.normalize(raw))?.let { m ->
            val sn = m.groupValues[1].toInt(); val an = m.groupValues[2].toInt()
            val hit = items.firstOrNull { it.kind == HitKind.AYAH && it.surah == sn && it.ayah == an }
            return if (hit != null) SearchResult(listOf(hit), 1) else SearchResult(emptyList(), 0)
        }
        return Search.rank(items, raw, max)
    }

    @Volatile private var cached: List<SearchItem>? = null

    /** Builds the index from the bundled files once. Slow-ish: call it off the main thread. */
    fun index(ctx: Context): List<SearchItem> = cached ?: synchronized(this) {
        cached ?: build(SURAHS.map { Quran.load(ctx.applicationContext, it) }).also { cached = it }
    }
}

/** Azkar search: azkar only, never Quran. */
object AzkarSearch {
    fun dhikrItem(cat: AzkarCat, i: Int): SearchItem {
        val d = cat.items[i]
        return SearchItem(
            id = "z:${cat.id}:$i", kind = HitKind.DHIKR, title = d.title ?: cat.name, body = d.text, note = d.note,
            source = cat.name, catId = cat.id, index = i, count = d.count,
            norm = Search.normalize(d.text + " " + (d.note ?: "") + " " + cat.name), normTitle = Search.normalize((d.title ?: "") + " " + cat.name)
        )
    }

    fun build(azkar: List<AzkarCat>): List<SearchItem> = azkar.flatMap { c -> c.items.indices.map { dhikrItem(c, it) } }

    fun query(items: List<SearchItem>, raw: String, max: Int = Search.MAX_RESULTS): SearchResult = Search.rank(items, raw, max)

    val index: List<SearchItem> by lazy { build(Azkar.all) }
}
