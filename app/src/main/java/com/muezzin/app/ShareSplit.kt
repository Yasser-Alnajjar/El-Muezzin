package com.muezzin.app

/**
 * Decides how many share images a run of ayahs needs and where each image ends. Pure (the drawing is passed in as
 * [plan]'s `fits`), so it is unit-tested.
 *
 * Every part is a contiguous run of whole ayahs: an ayah is never cut, every image ends at the end of an ayah,
 * and each part starts with the ayah right after the last ayah of the part before it.
 */
object ShareSplit {
    /** Upper bound on images for one share; only very long manual selections get near it (a quarter or a page needs at most two). */
    const val MAX_PARTS = 10

    /**
     * One part when everything fits comfortably in one image; otherwise the fewest parts (two first) that each fit,
     * split as evenly as possible by [weights] (the measured text width of each ayah).
     * If even [maxParts] parts do not all fit, the even split into [maxParts] is returned (the renderer then shrinks the font).
     */
    fun plan(weights: List<Int>, fits: (IntRange) -> Boolean, maxParts: Int = MAX_PARTS): List<IntRange> {
        val n = weights.size
        if (n == 0) return emptyList()
        if (n == 1 || fits(0 until n)) return listOf(0 until n)
        val top = maxParts.coerceIn(2, n)
        twoParts(weights, fits)?.let { return it }
        for (k in 3..top) {
            val parts = balanced(weights, k)
            if (parts.all(fits)) return parts
        }
        return balanced(weights, top)
    }

    /**
     * The two-image split: the cut closest to an even split whose two halves both fit. Measured widths only approximate the
     * drawn height, so a few cuts next to the most even one are tried before giving up on two images.
     */
    private fun twoParts(weights: List<Int>, fits: (IntRange) -> Boolean): List<IntRange>? {
        val n = weights.size
        val total = weights.sumOf { it.toLong() }
        var left = 0L
        val cuts = (1 until n).map { c -> left += weights[c - 1]; c to kotlin.math.abs(total - 2 * left) }
        return cuts.sortedWith(compareBy({ it.second }, { it.first })).take(8).firstNotNullOfOrNull { (c, _) ->
            val a = 0 until c; val b = c until n
            if (fits(a) && fits(b)) listOf(a, b) else null
        }
    }

    /** Splits into exactly [k] contiguous non-empty parts (fewer if there are fewer items) with the least sum of squared part weights: the most even split. */
    fun balanced(weights: List<Int>, k: Int): List<IntRange> {
        val n = weights.size
        if (n == 0) return emptyList()
        val parts = k.coerceIn(1, n)
        val pre = LongArray(n + 1).also { for (i in 0 until n) it[i + 1] = it[i] + weights[i] }
        val inf = Long.MAX_VALUE / 4
        val dp = Array(parts + 1) { LongArray(n + 1) { inf } }
        val cut = Array(parts + 1) { IntArray(n + 1) }
        dp[0][0] = 0
        for (p in 1..parts) for (i in p..n) for (j in p - 1 until i) {
            if (dp[p - 1][j] >= inf) continue
            val w = pre[i] - pre[j]
            val c = dp[p - 1][j] + w * w
            if (c < dp[p][i]) { dp[p][i] = c; cut[p][i] = j }
        }
        val out = ArrayList<IntRange>()
        var i = n
        for (p in parts downTo 1) { val j = cut[p][i]; out += j until i; i = j }
        return out.reversed()
    }
}
