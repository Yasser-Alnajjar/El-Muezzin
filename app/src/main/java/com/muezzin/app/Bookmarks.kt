package com.muezzin.app

/**
 * A saved Quran page. A page is identified by its surah and the number of the first ayah on it, never by a list index:
 * the reader splits every surah into the same pages whatever the screen or font size, so this pair stays valid.
 */
data class QuranBookmark(val surah: Int, val ayah: Int) {
    val key: String get() = "$surah:$ayah"
}

/** Pure encode/decode/edit of the saved pages list (no Android), so it is unit-tested. Stored as "s:a,s:a", oldest first. */
object QuranBookmarks {
    fun decode(raw: String?): List<QuranBookmark> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = LinkedHashSet<QuranBookmark>()
        for (part in raw.split(',')) {
            val v = part.trim().split(':')
            if (v.size != 2) continue
            val s = v[0].toIntOrNull() ?: continue
            val a = v[1].toIntOrNull() ?: continue
            if (s in 1..SURAHS.size && a in 1..SURAHS[s - 1].ayahs) out += QuranBookmark(s, a) // duplicates and bad entries are dropped
        }
        return out.toList()
    }

    fun encode(list: List<QuranBookmark>): String = list.joinToString(",") { it.key }

    /** Saving a page that is already saved changes nothing. */
    fun add(list: List<QuranBookmark>, b: QuranBookmark): List<QuranBookmark> = if (b in list) list else list + b

    fun remove(list: List<QuranBookmark>, b: QuranBookmark): List<QuranBookmark> = list.filterNot { it == b }
}

/**
 * A saved ayah range of one surah (Scroll view), both ends included. Kept separate from page bookmarks: they live under their
 * own storage key, so the saved pages written by older versions are read exactly as before and need no migration.
 */
data class AyahRangeBookmark(val surah: Int, val from: Int, val to: Int) {
    val key: String get() = "$surah:$from-$to"
    fun contains(ayah: Int) = ayah in from..to
}

/** Pure validation/encode/decode/edit of the saved ranges (no Android), so it is unit-tested. Stored as "s:from-to,...", oldest first. */
object AyahRanges {
    enum class Problem(val message: String) {
        EMPTY("اكتب رقم الآية في الخانتين"),
        NOT_A_NUMBER("اكتب أرقامًا فقط"),
        OUT_OF_SURAH("رقم الآية خارج حدود السورة"),
        REVERSED("آية البداية لا يمكن أن تكون بعد آية النهاية")
    }

    /** Checks the two text fields against the surah's real ayah count; returns the range or why it is rejected. */
    fun validate(surah: Int, fromText: String, toText: String): Pair<AyahRangeBookmark?, Problem?> {
        if (surah !in 1..SURAHS.size) return null to Problem.OUT_OF_SURAH
        val f = fromText.trim(); val t = toText.trim()
        if (f.isEmpty() || t.isEmpty()) return null to Problem.EMPTY
        val from = f.toIntOrNull() ?: return null to Problem.NOT_A_NUMBER
        val to = t.toIntOrNull() ?: return null to Problem.NOT_A_NUMBER
        val max = SURAHS[surah - 1].ayahs
        if (from !in 1..max || to !in 1..max) return null to Problem.OUT_OF_SURAH
        if (from > to) return null to Problem.REVERSED
        return AyahRangeBookmark(surah, from, to) to null
    }

    fun decode(raw: String?): List<AyahRangeBookmark> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = LinkedHashSet<AyahRangeBookmark>()
        for (part in raw.split(',')) {
            val v = part.trim().split(':')
            if (v.size != 2) continue
            val r = v[1].split('-')
            if (r.size != 2) continue
            val s = v[0].toIntOrNull() ?: continue
            val f = r[0].toIntOrNull() ?: continue
            val t = r[1].toIntOrNull() ?: continue
            if (s in 1..SURAHS.size && f >= 1 && f <= t && t <= SURAHS[s - 1].ayahs) out += AyahRangeBookmark(s, f, t)
        }
        return out.toList()
    }

    fun encode(list: List<AyahRangeBookmark>): String = list.joinToString(",") { it.key }

    /** An identical range is never saved twice. */
    fun add(list: List<AyahRangeBookmark>, b: AyahRangeBookmark): List<AyahRangeBookmark> = if (b in list) list else list + b

    fun remove(list: List<AyahRangeBookmark>, b: AyahRangeBookmark): List<AyahRangeBookmark> = list.filterNot { it == b }

    fun isMarked(list: List<AyahRangeBookmark>, surah: Int, ayah: Int) = list.any { it.surah == surah && it.contains(ayah) }
}
