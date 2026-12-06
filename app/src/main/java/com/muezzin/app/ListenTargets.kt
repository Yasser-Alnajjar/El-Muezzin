package com.muezzin.app

/** One place the reader can play: a range of ayahs in Quran order, which may cross surahs. */
data class ListenTarget(val title: String, val range: PlayRange, val detail: String? = null)

object ListenTargets {
    private fun span(r: IntRange) = if (r.first == r.last) "الآية ${Fmt.ar(r.first)}" else "الآيات ${Fmt.ar(r.first)} - ${Fmt.ar(r.last)}"

    private fun where(a: AyahRef) = "${SURAHS[a.surah - 1].name} ${Fmt.ar(a.ayah)}"

    /** "الآيات ١ - ٢٥" inside one surah, or "من البقرة ١٤٢ إلى البقرة ٢٥٢" / "من الفاتحة ١ إلى البقرة ١٤١" across surahs. */
    fun describe(r: PlayRange): String =
        if (!r.crossesSurahs) span(r.from.ayah..r.to.ayah) + " من سورة ${SURAHS[r.from.surah - 1].name}"
        else "من ${where(r.from)} إلى ${where(r.to)}"

    /**
     * The listening destinations around ayah [at] of [data]: the selection (if any), the ayah, its page, the whole surah,
     * the surah from that ayah, its whole juz and quarter (from [marks], across surahs; left out until the marks are
     * read), and the rest of the Quran from that ayah. [pages] are the surah's pages as ayah index ranges.
     * Entries that would play exactly the same ayahs as an earlier one are dropped.
     */
    fun around(data: SurahText, pages: List<IntRange>, at: Int, selection: IntRange? = null, marks: QuranMarks? = null): List<ListenTarget> {
        val ay = data.ayahs
        if (ay.isEmpty()) return emptyList()
        val s = data.surah.n
        val name = data.surah.name
        val idx = ay.indexOfFirst { it.num >= at }.let { if (it < 0) ay.lastIndex else it }
        val num = ay[idx].num
        val here = AyahRef(s, num)
        val inSurah = { r: IntRange -> PlayRange.ayahs(s, r) }
        val out = ArrayList<ListenTarget>()
        if (selection != null && selection.first != selection.last) out += ListenTarget("الآيات المحددة", inSurah(selection), span(selection))
        out += ListenTarget("آية ${Fmt.ar(num)}", inSurah(num..num))
        pages.indexOfFirst { idx in it }.takeIf { it >= 0 }?.let { p ->
            val r = ay[pages[p].first].num..ay[pages[p].last].num
            out += ListenTarget("صفحة ${Fmt.ar(p + 1)}", inSurah(r), span(r))
        }
        out += ListenTarget("سورة $name", PlayRange.surah(s), "السورة كاملة")
        val last = SURAHS[s - 1].ayahs
        if (num > 1) out += ListenTarget("سورة $name من الآية ${Fmt.ar(num)}", inSurah(num..last), span(num..last))
        marks?.juzOf(here)?.let { (j, r) -> out += ListenTarget("الجزء ${JUZ_NAMES[j - 1]}", r, describe(r)) }
        marks?.rubOf(here)?.let { (q, r) ->
            out += ListenTarget("الربع ${Fmt.ar((q - 1) % 4 + 1)} من الحزب ${Fmt.ar((q - 1) / 4 + 1)}", r, describe(r))
        }
        if (here != QuranOrder.LAST) out += ListenTarget("القرآن كاملًا من هنا", PlayRange(here, QuranOrder.LAST), "حتى آخر سورة الناس")
        return out.distinctBy { it.range }
    }
}
