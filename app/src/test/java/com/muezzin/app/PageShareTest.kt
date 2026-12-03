package com.muezzin.app

import com.muezzin.app.ui.pageShareItem
import com.muezzin.app.ui.quranPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageShareTest {
    private fun surah(n: Int, count: Int, len: (Int) -> Int = { 40 }) =
        SurahText(SURAHS[n - 1], false, null, (1..count).map { Ayah(it, "ن".repeat(len(it)) + it, 1, false, false) })

    @Test fun everyPageSharesAllItsAyahsInOrderAndPagesCoverTheSurah() {
        val data = surah(18, 110) { 20 + it % 50 } // uneven ayah lengths, many ayahs
        val pages = quranPages(data)
        val seen = ArrayList<Int>()
        pages.forEachIndexed { i, r ->
            val item = pageShareItem(data, r, i + 1, pages.size)
            val nums = Regex("﴿([٠-٩]+)﴾").findAll(item.body).map { m -> m.groupValues[1].fold(0) { a, c -> a * 10 + (c - '٠') } }.toList()
            assertEquals(data.ayahs.subList(r.first, r.last + 1).map { it.num }, nums) // all of the page, none missing
            seen += nums
        }
        assertEquals((1..110).toList(), seen)
    }

    @Test fun smallAndSingleAyahPages() {
        val data = surah(108, 3)
        val pages = quranPages(data)
        val item = pageShareItem(data, pages[0], 1, pages.size)
        assertTrue(item.body.contains("١") && item.body.contains("٣"))
        assertEquals("سورة الكوثر", item.title)
        assertTrue(!item.title.contains("الصفحة") && !item.source.contains("الصفحة") && !item.body.contains("الصفحة"))
    }

    @Test fun pageShareIgnoresAnySelection() {
        val data = surah(2, 60)
        val pages = quranPages(data)
        val sel = QuranSelection(AyahRef(2, 3), AyahRef(2, 4)) // a selection elsewhere must not leak into the page
        val page = pageShareItem(data, pages.last(), pages.size, pages.size)
        assertTrue(page.body != sel.item { data.ayahs }.body)
        assertTrue(page.body.contains("﴿${Fmt.ar(60)}﴾"))
    }
}
