package com.muezzin.app

import android.content.Context

/** One ayah as read from the surah text file. [text] is the ayah exactly as written (without the number and the layout markers). */
data class Ayah(
    val num: Int,
    val text: String,
    val juz: Int,
    /** A hizb/quarter/half marker (۞) sits right before this ayah. */
    val hizbMark: Boolean,
    /** This ayah is a prostration (sajda) ayah. */
    val sajda: Boolean
)

data class SurahText(
    val surah: Surah,
    val basmala: Boolean,
    /** The note line at the top of the file, e.g. the prostration notice. */
    val note: String?,
    val ayahs: List<Ayah>
)

object Quran {
    private const val BASMALA = "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ"
    private val numRe = Regex("\\(([٠-٩]+)\\)")
    private val juzRe = Regex("^\\s*الجزء ([^\\n]+)\\n?")
    private val hizbRe = Regex("^\\s*(?:(?:[٠-٩]/[٠-٩]\\s+)?(?:ربع |نصف )?الحزب\\s+[٠-٩]+(?:\\s*۞)?|۞)")
    private val sajdaRe = Regex("^\\s*سجدة")

    private val cache = HashMap<Int, SurahText>()

    private fun digits(s: String): Int = s.fold(0) { a, c -> a * 10 + (c - '٠') }

    /** Reads and parses assets/quran/NNN.txt (cached). */
    @Synchronized
    fun load(ctx: Context, surah: Surah): SurahText = cache.getOrPut(surah.n) {
        val raw = ctx.assets.open(String.format(java.util.Locale.ROOT, "quran/%03d.txt", surah.n)).bufferedReader(Charsets.UTF_8).use { it.readText() }
        parse(surah, raw)
    }

    fun parse(surah: Surah, raw: String): SurahText {
        val lines = raw.lines().toMutableList()
        var basmala = false
        var note: String? = null
        // Header lines: the basmala on its own line, and the notice line
        while (lines.isNotEmpty()) {
            val l = lines.first().trim()
            when {
                l.isEmpty() -> lines.removeAt(0)
                l == BASMALA -> { basmala = true; lines.removeAt(0) }
                l.startsWith("تنبيه") -> { note = l; lines.removeAt(0) }
                else -> break
            }
        }
        val body = lines.joinToString("\n")
        val ayahs = ArrayList<Ayah>()
        var juz = surah.startJuz
        var prevEnd = 0
        var pendingHizb = false
        var open: Triple<Int, String, Int>? = null // number, text, juz of the current ayah
        var openHizb = false

        fun close(sajdaFlag: Boolean) {
            val o = open ?: return
            ayahs += Ayah(o.first, o.second.trim(), o.third, openHizb, sajdaFlag || o.second.contains('۩'))
            open = null
        }

        val matches = numRe.findAll(body).toList()
        // Segment i is the text before the number of ayah i; what follows the last number is the trailer
        for ((i, m) in matches.withIndex()) {
            var seg = body.substring(prevEnd, m.range.first)
            prevEnd = m.range.last + 1
            // Leading markers of this segment: sajda label of the previous ayah, juz line, hizb marker
            var sajdaPrev = false
            pendingHizb = false
            while (true) {
                val s = sajdaRe.find(seg)
                if (s != null) { sajdaPrev = true; seg = seg.substring(s.range.last + 1); continue }
                val j = juzRe.find(seg)
                if (j != null) {
                    val idx = JUZ_NAMES.indexOf(j.groupValues[1].trim())
                    if (idx >= 0) juz = idx + 1
                    seg = seg.substring(j.range.last + 1); continue
                }
                val h = hizbRe.find(seg)
                if (h != null) { pendingHizb = true; seg = seg.substring(h.range.last + 1); continue }
                break
            }
            if (i > 0) close(sajdaPrev)
            open = Triple(digits(m.groupValues[1]), seg, juz)
            openHizb = pendingHizb
        }
        // Trailer after the last ayah (may hold its sajda label)
        val trailer = if (prevEnd <= body.length) body.substring(prevEnd) else ""
        close(sajdaRe.containsMatchIn(trailer))
        return SurahText(surah, basmala, note, ayahs)
    }
}
