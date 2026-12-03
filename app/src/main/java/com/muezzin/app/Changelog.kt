package com.muezzin.app

import android.content.Context
import java.time.LocalDate

/**
 * One release's notes, shown on the Updates page. They come from the markdown files in the repo's
 * `release-notes/` directory (note-1-1-0v.md -> version 1.1.0), which are bundled into the app, so they work offline.
 */
data class ReleaseNotes(
    val versionCode: Int,
    val versionName: String,
    /** ISO date (yyyy-MM-dd) */
    val date: String,
    val features: List<String> = emptyList(),
    val improvements: List<String> = emptyList(),
    val fixes: List<String> = emptyList()
) {
    val localDate: LocalDate get() = LocalDate.parse(date)
}

object Changelog {
    val FILE_NAME = Regex("""note-(\d+)-(\d+)-(\d+)v\.md""")

    /** Must mirror the versionCode rule in .github/workflows/build.yml. */
    fun codeFor(major: Int, minor: Int, patch: Int) =
        if (major == 1 && minor == 0) patch else major * 10000 + minor * 100 + patch

    /** Parses one note file; null when the name or content is not valid. */
    fun parse(fileName: String, text: String): ReleaseNotes? {
        val m = FILE_NAME.matchEntire(fileName) ?: return null
        val (ma, mi, pa) = m.destructured.toList().map { it.toInt() }
        var date: String? = null
        val lists = HashMap<String, MutableList<String>>()
        var section: String? = null
        for (raw in text.removePrefix("\uFEFF").lines()) {
            val line = raw.trim()
            when {
                line.startsWith("date:") -> date = line.removePrefix("date:").trim()
                line.startsWith("##") -> {
                    val title = line.trimStart('#').trim()
                    section = when {
                        "مميزات" in title -> "f"
                        "تحسينات" in title -> "i"
                        "إصلاحات" in title -> "x"
                        else -> null
                    }
                }
                line.startsWith("- ") && section != null -> lists.getOrPut(section) { mutableListOf() }.add(line.removePrefix("- ").trim())
            }
        }
        val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
        return ReleaseNotes(
            codeFor(ma, mi, pa), "$ma.$mi.$pa", d.toString(),
            lists["f"].orEmpty(), lists["i"].orEmpty(), lists["x"].orEmpty()
        )
    }

    /** Reads every bundled note from the app assets (call off the main thread). */
    fun load(ctx: Context): List<ReleaseNotes> =
        runCatching {
            ctx.assets.list("").orEmpty().filter { FILE_NAME.matches(it) }.mapNotNull { name ->
                runCatching { parse(name, ctx.assets.open(name).bufferedReader().use { it.readText() }) }.getOrNull()
            }
        }.getOrDefault(emptyList())

    /**
     * The notes a build may show: only releases up to [currentCode] (never future versions),
     * newest first, regardless of the order of [all].
     */
    fun visibleFor(currentCode: Int, all: List<ReleaseNotes>): List<ReleaseNotes> =
        all.filter { it.versionCode <= currentCode }.sortedByDescending { it.versionCode }
}
