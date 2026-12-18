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
    val normTitle: String = "",
    /** The juz an ayah is in (a surah: the one it starts in); 0 for azkar. */
    val juz: Int = 0
)

/**
 * [total] counts every match, [items] only the first ones. [surahTotal] is how many of the matches are surahs, and [occurrences]
 * how often a single-word query appears in the matching texts (0 for a longer query).
 */
data class SearchResult(val items: List<SearchItem>, val total: Int, val surahTotal: Int = 0, val occurrences: Int = 0)

/** Normalized text; `origin[i]` is the index, in the source text, of the char that `text[i]` came from. */
class Normalized(val text: String, val origin: IntArray)

/** A stretch of a text (from [start] until [end]) to highlight. */
data class Span(val start: Int, val end: Int)

/** Text matching shared by the two searches. It holds no content: the Quran and the azkar each keep their own index and logic. */
object Search {
    /** The most results shown at once; a broad query (e.g. "الله") matches thousands of ayahs. */
    const val MAX_RESULTS = 80

    /**
     * Makes Arabic text comparable: removes tashkeel, tatweel, Quranic marks and the ayah-end signs, unifies the alef,
     * ya and ha forms, turns Arabic-Indic digits into plain digits, lowercases Latin letters and collapses spaces.
     * Alefs inside a word are dropped too (see [foldAlef]).
     */
    fun normalize(s: String): String = normalizeMapped(s).text

    /** [normalize], also remembering where each kept char came from, so a match can be shown on the original text. */
    fun normalizeMapped(s: String): Normalized {
        val sb = StringBuilder(s.length)
        val idx = IntArray(s.length)
        var space = true
        for ((i, c) in s.withIndex()) {
            val o: Char = when {
                c in 'ؐ'..'ؚ' || c in 'ً'..'ٟ' || c == 'ٰ' || c == 'ـ' -> continue
                c in 'ۖ'..'ۭ' || c == '࣓' || c == '﴾' || c == '﴿' -> continue
                c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ' -> 'ا'
                c == 'ى' && alefMaqsura(s, i) -> 'ا'
                c == 'ى' || c == 'ئ' || c == 'ی' -> 'ي'
                c == 'ؤ' -> 'و'
                c == 'ة' -> 'ه'
                c == 'ک' -> 'ك'
                c in '٠'..'٩' -> '0' + (c - '٠')
                c in '۰'..'۹' -> '0' + (c - '۰')
                c.isWhitespace() || c == '‏' || c == '‎' || c == '،' || c == '؛' || c == '؟' -> ' '
                else -> c.lowercaseChar()
            }
            if (o == ' ') { if (!space) { idx[sb.length] = i; sb.append(' ') }; space = true } else { idx[sb.length] = i; sb.append(o); space = false }
        }
        if (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1)
        return foldAlef(sb, idx)
    }

    /** A mark that [normalize] removes (tashkeel, the dagger alef, Quranic signs). */
    private fun isMark(c: Char) = c in 'ؐ'..'ؚ' || c in 'ً'..'ٟ' || c == 'ٰ' || c == 'ـ' || c in 'ۖ'..'ۭ' || c == '࣓'

    /**
     * In "ءَاتَىٰكُم" the ى carries a dagger alef and is read as an alef, but it is only written that way inside a word; at the end
     * ("مُوسَىٰ", "عَلَىٰ") people type a real ى. So a ى with a dagger alef that is not at the end of its word counts as an alef.
     */
    private fun alefMaqsura(s: String, i: Int): Boolean {
        var j = i + 1
        var dagger = false
        while (j < s.length && isMark(s[j])) { if (s[j] == 'ٰ') dagger = true; j++ }
        return dagger && j < s.length && !s[j].isWhitespace()
    }

    /**
     * The Uthmani text writes the long alef of words like "الكتاب" or "السماوات" as a small dagger alef, which [normalize] removes,
     * while people type a full alef. So the alef is ignored inside a word, on the stored text and on the query alike; only a word's
     * first alef is kept ("اله" stays apart from "له"). A hamza followed by an alef ("ءامنوا") counts as a leading alef.
     */
    private fun foldAlef(t: StringBuilder, idx: IntArray): Normalized {
        if (t.indexOf("ا") < 0) return Normalized(t.toString(), idx.copyOf(t.length))
        val out = StringBuilder(t.length)
        val origin = IntArray(t.length)
        var i = 0
        while (i < t.length) {
            var c = t[i]
            val src = idx[i]
            if (c == 'ء' && i + 1 < t.length && t[i + 1] == 'ا') { i++; c = 'ا' }
            if (c != 'ا' || out.isEmpty() || out.last() == ' ') { origin[out.length] = src; out.append(c) }
            i++
        }
        return Normalized(out.toString(), origin.copyOf(out.length))
    }

    /** The stretches of [body] that the words of [raw] match, for highlighting (overlapping ones are merged). */
    fun highlights(body: String, raw: String): List<Span> {
        val q = normalize(raw)
        if (q.isEmpty()) return emptyList()
        val n = normalizeMapped(body)
        val found = ArrayList<Span>()
        for (w in q.split(' ')) {
            if (w.isEmpty()) continue
            var from = n.text.indexOf(w)
            while (from >= 0) {
                val next = from + w.length
                // the match runs up to the next kept char, so the tashkeel after its last letter is covered too
                found += Span(n.origin[from], if (next < n.origin.size) n.origin[next] else body.length)
                from = n.text.indexOf(w, next)
            }
        }
        found.sortBy { it.start }
        val merged = ArrayList<Span>()
        for (sp in found) {
            val last = merged.lastOrNull()
            if (last != null && sp.start <= last.end) merged[merged.lastIndex] = Span(last.start, maxOf(last.end, sp.end)) else merged += sp
        }
        return merged
    }

    private fun countOf(hay: String, w: String): Int {
        var n = 0
        var i = hay.indexOf(w)
        while (i >= 0) { n++; i = hay.indexOf(w, i + w.length) }
        return n
    }

    /**
     * Every word of [raw] must appear; matches in the title rank first, then whole-phrase matches, then the original order.
     * With [matchTitle] off only the text counts, so a word that merely appears in a title (an ayah's surah name) finds nothing.
     */
    fun rank(items: List<SearchItem>, raw: String, max: Int = MAX_RESULTS, matchTitle: Boolean = true): SearchResult {
        val q = normalize(raw)
        if (q.isEmpty()) return SearchResult(emptyList(), 0)
        val words = q.split(' ')
        data class Hit(val item: SearchItem, val score: Int, val order: Int)
        val hits = ArrayList<Hit>()
        var occurrences = 0
        for ((order, it) in items.withIndex()) {
            val inTitle = matchTitle && words.all { w -> it.normTitle.contains(w) }
            if (!inTitle && !words.all { w -> it.norm.contains(w) || (matchTitle && it.normTitle.contains(w)) }) continue
            var score = 0
            if (inTitle) score += 100
            if (it.normTitle.startsWith(q)) score += 50
            if (words.size > 1 && it.norm.contains(q)) score += 20
            if (it.kind == HitKind.SURAH) score += 10
            if (words.size == 1) occurrences += countOf(it.norm, q)
            hits += Hit(it, score, order)
        }
        val sorted = hits.sortedWith(compareByDescending<Hit> { it.score }.thenBy { it.order })
        return SearchResult(sorted.take(max).map { it.item }, sorted.size, occurrences = if (words.size == 1) occurrences else 0)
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
            norm = Search.normalize(a.text), normTitle = Search.normalize("سورة ${s.name} ${a.num}"), juz = a.juz
        )
    }

    private fun surahItem(s: Surah) = SearchItem(
        id = "s:${s.n}", kind = HitKind.SURAH, title = "سورة ${s.name}", body = "${Fmt.ar(s.ayahs)} آية",
        note = null, source = "القرآن الكريم - الجزء ${JUZ_NAMES[s.startJuz - 1]} - الصفحة ${Fmt.ar(SURAH_START_PAGE[s.n - 1])}", surah = s.n,
        norm = Search.normalize("سورة ${s.name}"), normTitle = Search.normalize("سورة ${s.name} ${s.n}"), juz = s.startJuz
    )

    fun ayahItem(data: SurahText, ayahNo: Int): SearchItem? = data.ayahs.firstOrNull { it.num == ayahNo }?.let { ayahItem(data, it) }

    /** Searchable items from already-loaded surahs. Pure (no Android), so it is unit-tested. */
    fun build(surahs: List<SurahText>): List<SearchItem> {
        val out = ArrayList<SearchItem>(6400)
        surahs.forEach { out += surahItem(it.surah) }
        surahs.forEach { st -> st.ayahs.forEach { out += ayahItem(st, it) } }
        return out
    }

    /** Narrows the Quran search to one surah and/or one juz (0 = no limit). */
    data class Filter(val surah: Int = 0, val juz: Int = 0) {
        val active get() = surah != 0 || juz != 0
        fun allows(it: SearchItem) = (surah == 0 || it.surah == surah) && (juz == 0 || it.juz == juz)

        /** What the filter limits the search to, e.g. "سورة البقرة · الجزء الأول"; null when it limits nothing. */
        val label: String? get() = listOfNotNull(
            if (surah != 0) "سورة ${SURAHS[surah - 1].name}" else null,
            if (juz != 0) "الجزء ${JUZ_NAMES[juz - 1]}" else null
        ).joinToString(" · ").ifEmpty { null }
    }

    private val refRe = Regex("^(\\d{1,3})\\s*[:/\\-]\\s*(\\d{1,3})$")

    /** A reference like "2:255" gives that ayah; anything else is a word search. A [filter] limits it to ayahs (no surahs) inside that surah/juz. */
    fun query(items: List<SearchItem>, raw: String, max: Int = Search.MAX_RESULTS, filter: Filter = Filter()): SearchResult {
        refRe.matchEntire(Search.normalize(raw))?.let { m ->
            val sn = m.groupValues[1].toInt(); val an = m.groupValues[2].toInt()
            val hit = items.firstOrNull { it.kind == HitKind.AYAH && it.surah == sn && it.ayah == an && filter.allows(it) }
            return if (hit != null) SearchResult(listOf(hit), 1) else SearchResult(emptyList(), 0)
        }
        // surahs and ayahs are ranked apart, so a broad query cannot push the ayahs out (or the other way round); surahs come first
        val s = if (filter.active) SearchResult(emptyList(), 0) else Search.rank(items.filter { it.kind == HitKind.SURAH }, raw, Int.MAX_VALUE)
        // an ayah's title (its surah name and number) only counts for a reference like "البقرة 255"; a plain word must be in the ayah itself
        val isReference = Search.normalize(raw).any { it.isDigit() }
        val a = Search.rank(items.filter { it.kind == HitKind.AYAH && filter.allows(it) }, raw, max, matchTitle = isReference)
        return SearchResult(s.items + a.items, s.total + a.total, surahTotal = s.total, occurrences = a.occurrences)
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
