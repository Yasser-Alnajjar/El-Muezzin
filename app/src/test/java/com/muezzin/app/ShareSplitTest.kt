package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareSplitTest {
    /** A stand-in for the drawn height: a part fits when its total width is at most [limit]. */
    private fun fitsUnder(weights: List<Int>, limit: Int) = { r: IntRange -> r.sumOf { weights[it] } <= limit }

    /** Whole ayahs, in order, none twice, none missing; each part starts right after the previous one ends. */
    private fun assertContinuous(n: Int, parts: List<IntRange>) {
        assertTrue(parts.all { !it.isEmpty() })
        assertEquals(0, parts.first().first)
        assertEquals(n - 1, parts.last().last)
        parts.zipWithNext().forEach { (a, b) -> assertEquals(a.last + 1, b.first) }
    }

    @Test fun shortQuarterIsOneImage() {
        val w = List(12) { 300 }
        assertEquals(listOf(0 until 12), ShareSplit.plan(w, fitsUnder(w, 5000)))
    }

    @Test fun longQuarterIsTwoEvenImages() {
        val w = List(30) { 200 + (it * 37) % 150 } // uneven lengths
        val parts = ShareSplit.plan(w, fitsUnder(w, w.sum() * 6 / 10))
        assertEquals(2, parts.size)
        assertContinuous(w.size, parts)
        val (a, b) = parts.map { r -> r.sumOf { w[it] } }
        // The most even cut: moving it by one ayah either way would not make the two closer
        val c = parts[1].first
        val diff = kotlin.math.abs(a - b)
        assertTrue(diff <= kotlin.math.abs((a - w[c - 1]) - (b + w[c - 1])))
        assertTrue(diff <= kotlin.math.abs((a + w[c]) - (b - w[c])))
    }

    @Test fun unusuallyLongAyahIsNeverCut() {
        // One very long ayah (like the debt ayah) among short ones
        val w = listOf(100, 120, 90, 2400, 110, 100, 130, 95)
        val parts = ShareSplit.plan(w, fitsUnder(w, 2900))
        assertEquals(2, parts.size)
        assertContinuous(w.size, parts)
        assertTrue(parts.any { 3 in it }) // the long ayah is whole in one part
        assertTrue(parts.all { r -> r.sumOf { w[it] } <= 2900 })
    }

    @Test fun longAyahAtTheEdge() {
        val w = listOf(2500, 100, 100, 100, 100)
        val parts = ShareSplit.plan(w, fitsUnder(w, 2600))
        assertEquals(listOf(0..0, 1..4), parts)
    }

    @Test fun nearlyEvenCutIsSkippedWhenItDoesNotFit() {
        // The drawn height is not exactly the width: the most even cut fails, the next best one is taken
        val w = List(10) { 100 }
        val parts = ShareSplit.plan(w, { r -> r.sumOf { w[it] } <= 600 && r != (0..4) })
        assertEquals(2, parts.size)
        assertContinuous(w.size, parts)
        assertTrue(parts.all { r -> r.count() in 4..6 })
    }

    @Test fun veryLongSelectionUsesMoreImagesInsteadOfCuttingText() {
        val w = List(100) { 100 }
        val parts = ShareSplit.plan(w, fitsUnder(w, 2600))
        assertEquals(4, parts.size)
        assertContinuous(w.size, parts)
        assertTrue(parts.all { r -> r.sumOf { w[it] } <= 2600 })
    }

    @Test fun singleAyahAndEmpty() {
        assertEquals(listOf(0..0), ShareSplit.plan(listOf(9999), { false }))
        assertEquals(emptyList<IntRange>(), ShareSplit.plan(emptyList(), { true }))
    }

    @Test fun nothingFitsStopsAtMaxParts() {
        val w = List(50) { 100 }
        val parts = ShareSplit.plan(w, { false }, maxParts = 3)
        assertEquals(3, parts.size)
        assertContinuous(w.size, parts)
    }

    @Test fun selectionRefsKeepQuranOrderAcrossSurahs() {
        val text = { s: Int -> (1..SURAHS[s - 1].ayahs).map { Ayah(it, "ن$it", 1, false, false) } }
        val sel = QuranSelection(AyahRef(2, 3), AyahRef(1, 6)) // reversed ends
        assertEquals(listOf(AyahRef(1, 6), AyahRef(1, 7), AyahRef(2, 1), AyahRef(2, 2), AyahRef(2, 3)), sel.refs(text))
        // Parts made from consecutive refs rebuild exactly the original text, in order
        val refs = sel.refs(text)
        val a = QuranSelection(refs[0], refs[2]); val b = QuranSelection(refs[3], refs[4])
        assertEquals(sel.refs(text), a.refs(text) + b.refs(text))
    }
}
