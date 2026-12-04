package com.muezzin.app

/** One ayah by its place in the Quran. Ordered canonically (surah, then ayah), never by any list index on screen. */
data class AyahRef(val surah: Int, val ayah: Int) : Comparable<AyahRef> {
    override fun compareTo(other: AyahRef) = if (surah != other.surah) surah.compareTo(other.surah) else ayah.compareTo(other.ayah)
}

/**
 * The ayahs the user is selecting for copy/share: everything from [anchor] to [end] in Quran order, whichever of the two is first.
 * Only the two ends are stored, so ayahs on pages (or surahs) never opened are still part of the selection, and no ayah is counted twice.
 */
data class QuranSelection(val anchor: AyahRef, val end: AyahRef) {
    val lo: AyahRef get() = minOf(anchor, end)
    val hi: AyahRef get() = maxOf(anchor, end)

    operator fun contains(r: AyahRef) = r >= lo && r <= hi

    /** A selection belongs to one surah: seen from any other surah (by its number, never by page) it does not exist. */
    fun forSurah(surahNo: Int): QuranSelection? = if (anchor.surah == surahNo && end.surah == surahNo) this else null

    /** The next tap moves the free end; the first ayah pressed stays the anchor. */
    fun extendTo(r: AyahRef) = copy(end = r)

    /** The selection cut per surah as (surah, firstAyah, lastAyah), in Quran order. */
    fun segments(): List<Triple<Int, Int, Int>> = (lo.surah..hi.surah).map { s ->
        Triple(s, if (s == lo.surah) lo.ayah else 1, if (s == hi.surah) hi.ayah else SURAHS[s - 1].ayahs)
    }

    val count: Int get() = segments().sumOf { it.third - it.second + 1 }

    /** Every selected ayah that exists in the text, in Quran order. */
    fun refs(ayahsOf: (Int) -> List<Ayah>): List<AyahRef> =
        segments().flatMap { (s, from, to) -> ayahsOf(s).filter { it.num in from..to }.map { AyahRef(s, it.num) } }

    /** e.g. "سورة البقرة: الآيات ١ - ٢٠", or "من سورة الفاتحة آية ٧ إلى سورة البقرة آية ٣". */
    fun label(): String {
        val a = lo; val b = hi
        return when {
            a == b -> "سورة ${SURAHS[a.surah - 1].name}: الآية ${Fmt.ar(a.ayah)}"
            a.surah == b.surah -> "سورة ${SURAHS[a.surah - 1].name}: الآيات ${Fmt.ar(a.ayah)} - ${Fmt.ar(b.ayah)}"
            else -> "من سورة ${SURAHS[a.surah - 1].name} آية ${Fmt.ar(a.ayah)} إلى سورة ${SURAHS[b.surah - 1].name} آية ${Fmt.ar(b.ayah)}"
        }
    }

    /**
     * The selected text in Quran order, each ayah exactly as stored followed by its number in ornate brackets.
     * When the selection spans several surahs, each block starts with its surah name.
     */
    fun body(ayahsOf: (Int) -> List<Ayah>): String {
        val segs = segments()
        return segs.joinToString("\n\n") { (s, from, to) ->
            val text = ayahsOf(s).filter { it.num in from..to }.joinToString(" ") { "${it.text} ﴿${Fmt.ar(it.num)}﴾" }
            if (segs.size > 1) "سورة ${SURAHS[s - 1].name}\n$text" else text
        }
    }

    /** The share/copy item; shared with the single-ayah path so image and text sharing both carry the whole range. */
    fun item(ayahsOf: (Int) -> List<Ayah>) = SearchItem(
        id = "r:${lo.surah}:${lo.ayah}-${hi.surah}:${hi.ayah}", kind = HitKind.RANGE, title = label(), body = body(ayahsOf),
        note = null, source = "القرآن الكريم", surah = lo.surah, ayah = lo.ayah
    )
}
