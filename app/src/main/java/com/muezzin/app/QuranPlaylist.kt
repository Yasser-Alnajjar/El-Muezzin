package com.muezzin.app

/**
 * Quran order, independent of Android so it can be unit-tested: ayah ranges that may cross surahs, the step from one
 * ayah to the next (and from the last ayah of a surah to the first of the next), and the juz and quarter boundaries.
 */
object QuranOrder {
    val FIRST = AyahRef(1, 1)
    val LAST: AyahRef get() = AyahRef(SURAHS.size, SURAHS.last().ayahs)

    fun isValid(r: AyahRef) = r.surah in 1..SURAHS.size && r.ayah in 1..SURAHS[r.surah - 1].ayahs

    /** The ayah after [r] in the mushaf, crossing into the next surah; null after the last ayah of the Quran. */
    fun next(r: AyahRef): AyahRef? = when {
        r.ayah < SURAHS[r.surah - 1].ayahs -> AyahRef(r.surah, r.ayah + 1)
        r.surah < SURAHS.size -> AyahRef(r.surah + 1, 1)
        else -> null
    }

    /** The ayah before [r]; null before the first ayah of the Quran. */
    fun prev(r: AyahRef): AyahRef? = when {
        r.ayah > 1 -> AyahRef(r.surah, r.ayah - 1)
        r.surah > 1 -> AyahRef(r.surah - 1, SURAHS[r.surah - 2].ayahs)
        else -> null
    }
}

/** Ayahs [from]..[to] in Quran order, possibly across several surahs (both ends included). */
data class PlayRange(val from: AyahRef, val to: AyahRef) {
    init { require(from <= to) { "range ends before it starts" } }

    operator fun contains(r: AyahRef) = r >= from && r <= to
    val surahs: IntRange get() = from.surah..to.surah
    val crossesSurahs: Boolean get() = from.surah != to.surah

    /** The part of the range in [surah]: its ayahs, or null when the range holds the whole surah. */
    fun segment(surah: Int): IntRange? {
        val a = if (surah == from.surah) from.ayah else 1
        val b = if (surah == to.surah) to.ayah else SURAHS[surah - 1].ayahs
        return if (a == 1 && b == SURAHS[surah - 1].ayahs) null else a..b
    }

    /** The ayahs of [surah] that the range holds. */
    fun ayahsIn(surah: Int): IntRange = segment(surah) ?: 1..SURAHS[surah - 1].ayahs

    val count: Int get() = surahs.sumOf { ayahsIn(it).count() }

    companion object {
        fun surah(s: Int) = PlayRange(AyahRef(s, 1), AyahRef(s, SURAHS[s - 1].ayahs))
        fun ayahs(s: Int, r: IntRange) = PlayRange(AyahRef(s, r.first), AyahRef(s, r.last))

        enum class Problem(val message: String) {
            EMPTY("اكتب رقم السورة والآية"),
            NOT_A_NUMBER("اكتب أرقامًا فقط"),
            NO_SURAH("رقم السورة من ١ إلى ١١٤"),
            OUT_OF_SURAH("رقم الآية خارج حدود السورة"),
            REVERSED("البداية لا يمكن أن تكون بعد النهاية")
        }

        /** A custom range typed by the user: from ayah [fromAyah] of [fromSurah] to ayah [toAyah] of [toSurah] (text fields). */
        fun parse(fromSurah: String, fromAyah: String, toSurah: String, toAyah: String): Pair<PlayRange?, Problem?> {
            val v = listOf(fromSurah, fromAyah, toSurah, toAyah).map { it.trim() }
            if (v.any { it.isEmpty() }) return null to Problem.EMPTY
            val n = v.map { it.toIntOrNull() ?: return null to Problem.NOT_A_NUMBER }
            if (n[0] !in 1..SURAHS.size || n[2] !in 1..SURAHS.size) return null to Problem.NO_SURAH
            val a = AyahRef(n[0], n[1]); val b = AyahRef(n[2], n[3])
            if (!QuranOrder.isValid(a) || !QuranOrder.isValid(b)) return null to Problem.OUT_OF_SURAH
            if (a > b) return null to Problem.REVERSED
            return PlayRange(a, b) to null
        }
    }
}

/**
 * What the player plays for a range, one file at a time, without building the whole list: the ayahs in order, except that
 * a surah the range holds completely is played from its single surah file when [surahFile] says so (reciters the CDN
 * serves only by surah, or surahs downloaded that way). Ayah [WHOLE_SURAH] stands for that file.
 */
class Playlist(val range: PlayRange, private val surahFile: (Int) -> Boolean) {
    private fun wholeFile(s: Int) = range.segment(s) == null && surahFile(s)

    private fun startOf(s: Int): AyahRef = if (wholeFile(s)) AyahRef(s, WHOLE_SURAH) else AyahRef(s, range.ayahsIn(s).first)

    fun first(): AyahRef = startOf(range.from.surah)

    /** The item after [item], crossing into the next surah of the range; null at the end of the range. */
    fun next(item: AyahRef): AyahRef? {
        val s = item.surah
        if (item.ayah != WHOLE_SURAH && item.ayah < range.ayahsIn(s).last) return AyahRef(s, item.ayah + 1)
        return if (s < range.to.surah) startOf(s + 1) else null
    }

    /** What the player does from [from] on (null = past the end). */
    sealed interface Step {
        data class Play(val item: AyahRef) : Step
        data class Wait(val item: AyahRef) : Step
        data object End : Step
    }

    /**
     * The next thing to do from [from]: play the first file that is on the device; wait for one that may still arrive
     * ([canWait]: a download is or can be queued for it); skip damaged files (reported through [onDamaged], never
     * replaced) and files that cannot arrive; end after the last item. Steps through the range without building it.
     */
    fun resolve(from: AyahRef?, isDone: (AyahRef) -> Boolean, isDamaged: (AyahRef) -> Boolean,
                canWait: (AyahRef) -> Boolean, onDamaged: (AyahRef) -> Unit = {}): Step {
        var item = from
        while (item != null) {
            when {
                isDone(item) -> return Step.Play(item)
                isDamaged(item) -> onDamaged(item)
                canWait(item) -> return Step.Wait(item)
            }
            item = next(item)
        }
        return Step.End
    }

    /** Every item, in order (for tests and small ranges; the player itself steps with [next]). */
    fun items(): Sequence<AyahRef> = generateSequence(first()) { next(it) }
}

/**
 * Where each juz and each quarter (rub) of the Quran starts, read once from the bundled text: a juz starts where the
 * juz number changes, and a quarter at every quarter/half/hizb mark (۞) and at every juz start. Only these 30 + 240
 * places are kept, not the text.
 */
class QuranMarks(val juzStarts: List<AyahRef>, val rubStarts: List<AyahRef>) {
    private fun spanOf(starts: List<AyahRef>, r: AyahRef): Pair<Int, PlayRange>? {
        val i = starts.indexOfLast { it <= r }.takeIf { it >= 0 } ?: return null
        val end = starts.getOrNull(i + 1)?.let { QuranOrder.prev(it) } ?: QuranOrder.LAST
        return i to PlayRange(starts[i], end)
    }

    /** The juz holding [r] (its number from 1) and all of its ayahs, whichever surahs they are in. */
    fun juzOf(r: AyahRef) = spanOf(juzStarts, r)?.let { (i, p) -> i + 1 to p }

    /** The quarter holding [r] (its number from 1, 1..240) and all of its ayahs. */
    fun rubOf(r: AyahRef) = spanOf(rubStarts, r)?.let { (i, p) -> i + 1 to p }

    companion object {
        fun from(surahs: Sequence<SurahText>): QuranMarks {
            val juz = ArrayList<AyahRef>(); val rub = ArrayList<AyahRef>()
            var lastJuz = 0
            var prevMarked = false
            for (st in surahs) for (a in st.ayahs) {
                val ref = AyahRef(st.surah.n, a.num)
                val newJuz = a.juz != lastJuz
                if (newJuz) { juz += ref; lastJuz = a.juz }
                // No quarter is one ayah long: a mark right after a mark is the same quarter's label written one ayah
                // late in the text (Al-Hijr 49/50), so it does not start another quarter
                val starts = newJuz || (a.hizbMark && !prevMarked)
                if (starts) rub += ref
                prevMarked = starts
            }
            return QuranMarks(juz, rub)
        }

        @Volatile private var cached: QuranMarks? = null

        /** Built once per process from the bundled text (call off the main thread). The parsed text is not kept. */
        fun load(ctx: android.content.Context): QuranMarks = cached ?: synchronized(this) {
            cached ?: from(SURAHS.asSequence().map { s ->
                val raw = ctx.assets.open(String.format(java.util.Locale.ROOT, "quran/%03d.txt", s.n)).bufferedReader(Charsets.UTF_8).use { it.readText() }
                Quran.parse(s, raw)
            }).also { cached = it }
        }
    }
}
