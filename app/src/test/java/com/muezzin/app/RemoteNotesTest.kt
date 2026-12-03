package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteNotesTest {
    private class MemStore : NotesRepo.Store {
        val m = HashMap<String, String>()
        override fun get(key: String) = m[key]
        override fun put(key: String, value: String) { m[key] = value }
        override fun removeAllExcept(keep: Set<String>) { m.keys.retainAll(keep) }
    }

    private val md = "date: 2026-12-03\n\n## مميزات جديدة\n\n- بحث منفصل\n\n## تحسينات\n- زر العلامة\n"

    private class Net(var reply: NotesRepo.Reply) {
        val urls = ArrayList<String>()
        fun get(url: String): NotesRepo.Reply { urls += url; return reply }
    }

    private fun repo(store: MemStore, net: Net) = NotesRepo(store, net::get)

    @Test fun fileAndUrlUseTheRealTag() {
        assertEquals("note-1-0-28v.md", RemoteNotes.fileFor("1.0.28"))
        assertEquals(
            "https://api.github.com/repos/Yasser-Alnajjar/El-Muezzin/contents/release-notes/note-1-0-28v.md?ref=v1.0.28",
            RemoteNotes.urlFor("1.0.28", "v1.0.28")
        )
        // the ref is exactly what was passed, not derived from the version
        assertTrue(RemoteNotes.urlFor("1.0.28", "release/1.0.28").endsWith("?ref=release%2F1.0.28"))
    }

    @Test fun successIsParsedWithDateAndCachedByVersion() {
        val store = MemStore(); val net = Net(NotesRepo.Reply(200, md))
        val first = repo(store, net).load("1.0.28", "v1.0.28") as NotesRepo.Outcome.Found
        assertEquals("2026-12-03", first.notes.date)
        assertEquals(28, first.notes.versionCode)
        assertEquals(listOf("بحث منفصل"), first.notes.features)
        assertEquals(listOf("زر العلامة"), first.notes.improvements)
        // second load (e.g. after a restart) never touches the network
        assertTrue(repo(store, net).load("1.0.28", "v1.0.28") is NotesRepo.Outcome.Found)
        assertEquals(1, net.urls.size)
    }

    @Test fun a404IsCachedAsMissing() {
        val store = MemStore(); val net = Net(NotesRepo.Reply(404, null))
        assertEquals(NotesRepo.Outcome.Missing, repo(store, net).load("1.0.29", "v1.0.29"))
        assertEquals(NotesRepo.Outcome.Missing, repo(store, net).load("1.0.29", "v1.0.29"))
        assertEquals(1, net.urls.size)
    }

    @Test fun temporaryFailuresAreNeverCachedAndCanBeRetried() {
        for (code in listOf(403, 429, 500, 503, -1)) {
            val store = MemStore(); val net = Net(NotesRepo.Reply(code, null))
            assertEquals("code $code", NotesRepo.Outcome.Temporary, repo(store, net).load("1.0.28", "v1.0.28"))
            assertTrue("code $code cached something", store.m.isEmpty())
            net.reply = NotesRepo.Reply(200, md)                       // the next try works
            assertTrue(repo(store, net).load("1.0.28", "v1.0.28") is NotesRepo.Outcome.Found)
            assertEquals(2, net.urls.size)
        }
    }

    @Test fun unparsableContentIsTemporaryAndNotCached() {
        val store = MemStore(); val net = Net(NotesRepo.Reply(200, "no date here"))
        assertEquals(NotesRepo.Outcome.Temporary, repo(store, net).load("1.0.28", "v1.0.28"))
        assertTrue(store.m.isEmpty())
    }

    @Test fun onlyTheOfferedReleaseStaysCached() {
        val store = MemStore(); val net = Net(NotesRepo.Reply(200, md))
        repo(store, net).load("1.0.28", "v1.0.28")
        repo(store, net).load("1.0.29", "v1.0.29")
        assertEquals(setOf("md_1.0.29"), store.m.keys)
    }

    @Test fun byteOrderMarkAndWindowsLineEndingsStillParse() {
        val n = Changelog.parse("note-1-0-28v.md", "﻿date: 2026-12-03\r\n\r\n## تحسينات\r\n- x\r\n")!!
        assertEquals("2026-12-03", n.date)
        assertEquals(listOf("x"), n.improvements)
    }
}
