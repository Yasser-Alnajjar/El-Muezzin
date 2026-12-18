package com.muezzin.app

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.muezzin.app.Store.K
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuezzinChoiceTest {
    private val basit = "builtin:اذان_عبد_الباسط.mp3"
    private val makka = "builtin:اذان_مكة.mp3"
    private val mine = "custom:my.mp3"
    private val fard = Prayer.values().filter { it.fard }

    private fun fresh() = mutablePreferencesOf()
    private fun read(p: MutablePreferences) = MuezzinChoice.read(p)

    @Test fun freshInstallEveryPrayerFollowsTheDefault() {
        val r = read(fresh())
        assertEquals(Sounds.DEFAULT, r.default)
        (Prayer.values().toList() - Prayer.FAJR).forEach { assertEquals(Sounds.DEFAULT, r.soundOf(it)); assertFalse(r.isOwn(it)) }
        assertEquals(Sounds.FAJR_DEFAULT, r.soundOf(Prayer.FAJR)); assertFalse(r.isOwn(Prayer.FAJR))
    }

    @Test fun fajrDefaultsToItsOwnAdhanAndIgnoresTheDefaultMuezzin() {
        val p = fresh()
        MuezzinChoice.setDefault(p, makka)
        val r = read(p)
        assertEquals(Sounds.FAJR_DEFAULT, r.soundOf(Prayer.FAJR))
        assertFalse(r.isOwn(Prayer.FAJR))
        (fard - Prayer.FAJR).forEach { assertEquals(makka, r.soundOf(it)) }
    }

    @Test fun fajrCanChooseTheMadinaAdhanAndGoBack() {
        val p = fresh()
        MuezzinChoice.setOwn(p, Prayer.FAJR, Sounds.FAJR_MADINA)
        assertEquals(Sounds.FAJR_MADINA, read(p).soundOf(Prayer.FAJR))
        assertTrue(read(p).isOwn(Prayer.FAJR))
        MuezzinChoice.setDefault(p, mine)
        assertEquals(Sounds.FAJR_MADINA, read(p).soundOf(Prayer.FAJR)) // a new default Muezzin does not touch it
        MuezzinChoice.clearOwn(p, Prayer.FAJR)
        assertEquals(Sounds.FAJR_DEFAULT, read(p).soundOf(Prayer.FAJR))
    }

    @Test fun fajrAdhansAreOfferedOnlyToFajr() {
        assertEquals(listOf(Sounds.FAJR_DEFAULT, Sounds.FAJR_MADINA), Sounds.FAJR.map { it.id })
        val dir = java.io.File("src/main/assets/adhan")
        Sounds.FAJR.forEach { assertTrue(it.id, java.io.File(dir, it.id.removePrefix("builtin:")).isFile) }
        // the general list only reads files directly inside adhan/, so the fajr folder never shows up there
        assertTrue(dir.listFiles()!!.filter { it.isFile }.none { "الفجر" in it.name })
    }

    @Test fun initialDefaultSelectionAppliesToAllFivePrayers() {
        val p = fresh()
        MuezzinChoice.setDefault(p, basit)
        val r = read(p)
        assertEquals(basit, r.default)
        (fard - Prayer.FAJR).forEach { assertEquals(basit, r.soundOf(it)); assertFalse(r.isOwn(it)) }
        assertEquals(Sounds.FAJR_DEFAULT, r.soundOf(Prayer.FAJR))
    }

    @Test fun changingTheDefaultKeepsOwnChoices() {
        val p = fresh()
        MuezzinChoice.setDefault(p, basit)
        MuezzinChoice.setOwn(p, Prayer.FAJR, makka)
        MuezzinChoice.setDefault(p, mine)
        val r = read(p)
        assertEquals(makka, r.soundOf(Prayer.FAJR))
        assertTrue(r.isOwn(Prayer.FAJR))
        (fard - Prayer.FAJR).forEach { assertEquals(mine, r.soundOf(it)); assertFalse(r.isOwn(it)) }
    }

    @Test fun ownChoiceEqualToTheDefaultStaysPinned() {
        val p = fresh()
        MuezzinChoice.setOwn(p, Prayer.ASR, Sounds.DEFAULT)
        MuezzinChoice.setDefault(p, basit)
        assertEquals(Sounds.DEFAULT, read(p).soundOf(Prayer.ASR))
        assertTrue(read(p).isOwn(Prayer.ASR))
    }

    @Test fun removingAnOwnChoiceFollowsTheDefaultAgain() {
        val p = fresh()
        MuezzinChoice.setDefault(p, basit)
        MuezzinChoice.setOwn(p, Prayer.ISHA, makka)
        MuezzinChoice.clearOwn(p, Prayer.ISHA)
        assertEquals(basit, read(p).soundOf(Prayer.ISHA))
        assertFalse(read(p).isOwn(Prayer.ISHA))
        // and it now follows later changes of the default
        MuezzinChoice.setDefault(p, mine)
        assertEquals(mine, read(p).soundOf(Prayer.ISHA))
    }

    @Test fun savedValuesSurviveARestart() {
        val p = fresh()
        MuezzinChoice.setDefault(p, basit)
        MuezzinChoice.setOwn(p, Prayer.MAGHRIB, makka)
        // A restart reads the same stored keys again
        val copy = mutablePreferencesOf().apply { p.asMap().forEach { (k, v) -> @Suppress("UNCHECKED_CAST") set(k as androidx.datastore.preferences.core.Preferences.Key<Any>, v) } }
        val r = read(copy)
        assertEquals(basit, r.default)
        assertEquals(makka, r.soundOf(Prayer.MAGHRIB))
        assertEquals(setOf(Prayer.MAGHRIB), r.own.keys)
    }

    // ---- Users who chose sounds before the default existed ----

    @Test fun oldLayoutKeepsEveryPrayersSound() {
        val p = fresh()
        fard.forEach { p[K.snd(it)] = basit }
        p[K.snd(Prayer.FAJR)] = makka
        val r = read(p)
        assertEquals(basit, r.default)            // what most prayers used becomes the default
        assertEquals(setOf(Prayer.FAJR), r.own.keys) // only the different one is its own choice
        assertEquals(makka, r.soundOf(Prayer.FAJR))
        fard.forEach { assertEquals(if (it == Prayer.FAJR) makka else basit, r.soundOf(it)) }
    }

    @Test fun oldLayoutUnsavedPrayersCountAsTheBuiltInDefault() {
        val p = fresh()
        p[K.snd(Prayer.DHUHR)] = basit
        val r = read(p)
        assertEquals(Sounds.DEFAULT, r.default)
        assertEquals(setOf(Prayer.DHUHR), r.own.keys)
    }

    @Test fun oldLegacyDefaultValueIsNormalized() {
        val p = fresh()
        p[K.snd(Prayer.ASR)] = "default"
        assertEquals(Sounds.DEFAULT, read(p).soundOf(Prayer.ASR))
        assertFalse(read(p).isOwn(Prayer.ASR))
    }

    @Test fun firstWriteSavesTheMigrationWithoutChangingSounds() {
        val p = fresh()
        fard.forEach { p[K.snd(it)] = basit }
        p[K.snd(Prayer.FAJR)] = makka
        val before = Prayer.values().associateWith { read(p).soundOf(it) }
        MuezzinChoice.setDefault(p, mine)
        val r = read(p)
        assertEquals(makka, r.soundOf(Prayer.FAJR))           // the exception is preserved
        (fard - Prayer.FAJR).forEach { assertEquals(mine, r.soundOf(it)) } // the followers follow the new default
        assertNull(p[K.snd(Prayer.DHUHR)])
        // An unrelated write (own choice) after migration changes nothing else
        val q = fresh(); fard.forEach { q[K.snd(it)] = basit }; q[K.snd(Prayer.FAJR)] = makka
        MuezzinChoice.setOwn(q, Prayer.ISHA, mine)
        assertEquals(before - Prayer.ISHA, Prayer.values().associateWith { read(q).soundOf(it) } - Prayer.ISHA)
        assertEquals(basit, read(q).default)
    }

    @Test fun deletingASoundSendsItsPrayersBackToTheDefault() {
        val p = fresh()
        MuezzinChoice.setDefault(p, basit)
        MuezzinChoice.setOwn(p, Prayer.FAJR, mine)
        MuezzinChoice.forget(p, mine)
        assertEquals(Sounds.FAJR_DEFAULT, read(p).soundOf(Prayer.FAJR))
        assertFalse(read(p).isOwn(Prayer.FAJR))

        MuezzinChoice.setDefault(p, mine)
        MuezzinChoice.forget(p, mine)
        assertEquals(Sounds.DEFAULT, read(p).default)
    }
}
