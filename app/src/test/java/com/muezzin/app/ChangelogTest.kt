package com.muezzin.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangelogTest {
    private fun n(code: Int) = ReleaseNotes(code, "1.0.$code", "2026-01-01", features = listOf("x"))
    private val sample = listOf(n(3), n(1), n(2))
    private val dir = File("../release-notes")
    private val files get() = dir.listFiles { f -> f.name.startsWith("note-") }.orEmpty()

    @Test fun onlyReleasesUpToTheInstalledVersionAreVisible() {
        assertEquals(listOf(2, 1), Changelog.visibleFor(2, sample).map { it.versionCode })
        assertEquals(listOf(3, 2, 1), Changelog.visibleFor(99, sample).map { it.versionCode })
    }

    @Test fun olderBuildsNeverSeeFutureNotes() {
        assertTrue(Changelog.visibleFor(0, sample).isEmpty())
        assertTrue(Changelog.visibleFor(1, sample).none { it.versionCode > 1 })
    }

    @Test fun visibleListIsNewestFirstEvenIfSourceIsNot() {
        assertEquals(listOf(3, 2, 1), Changelog.visibleFor(3, sample).map { it.versionCode })
    }

    @Test fun parsesAFile() {
        val r = Changelog.parse("note-1-1-0v.md", "date: 2026-12-03\n\n## مميزات جديدة\n- أ\n- ب\n\n## إصلاحات\n- ج\n")!!
        assertEquals("1.1.0", r.versionName)
        assertEquals(10100, r.versionCode)
        assertEquals("2026-12-03", r.date)
        assertEquals(listOf("أ", "ب"), r.features)
        assertTrue(r.improvements.isEmpty())
        assertEquals(listOf("ج"), r.fixes)
    }

    @Test fun legacyVersionCodeRuleAndBadFiles() {
        assertEquals(28, Changelog.parse("note-1-0-28v.md", "date: 2026-12-02\n## تحسينات\n- x")!!.versionCode)
        assertNull(Changelog.parse("note-1-1-0v.md", "## تحسينات\n- no date"))
        assertNull(Changelog.parse("readme.md", "date: 2026-12-02"))
    }

    @Test fun versionCodesIncreaseAcrossTheSchemeChange() {
        assertTrue(Changelog.codeFor(1, 1, 0) > Changelog.codeFor(1, 0, 99))
        assertTrue(Changelog.codeFor(1, 2, 0) > Changelog.codeFor(1, 1, 99))
        assertTrue(Changelog.codeFor(2, 0, 0) > Changelog.codeFor(1, 99, 99))
    }

    @Test fun repoReleaseNotesAreValid() {
        assertTrue("release-notes/ has no notes", files.isNotEmpty())
        val all = files.map { f -> Changelog.parse(f.name, f.readText()) ?: throw AssertionError("${f.name} is invalid") }
        assertEquals("unique versions", all.size, all.map { it.versionCode }.toSet().size)
        for (r in all) assertTrue("${r.versionName} has no changes", r.features.isNotEmpty() || r.improvements.isNotEmpty() || r.fixes.isNotEmpty())
        val byCode = all.sortedBy { it.versionCode }
        assertEquals("dates never go backwards", byCode.map { it.localDate }.sorted(), byCode.map { it.localDate })
    }
}
