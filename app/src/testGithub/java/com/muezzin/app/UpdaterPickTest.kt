package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterPickTest {
    private val apk = Updater.Asset("El-Muezzin-1.0.28.apk", "https://x/a.apk", 123)
    private val aab = Updater.Asset("El-Muezzin-1.0.28.aab", "https://x/a.aab", 456)

    @Test fun newerReleaseWithApkIsOfferedWithItsRealTag() {
        val a = Updater.pickUpdate("v1.0.28", listOf(aab, apk), 27)!!
        assertEquals("1.0.28", a.version)
        assertEquals("v1.0.28", a.tag)
        assertEquals(28, a.code)
        assertEquals("https://x/a.apk", a.apkUrl)
        assertEquals(123L, a.size)
        assertTrue(a.verified)
    }

    @Test fun sameOrOlderReleaseIsNotOffered() {
        assertNull(Updater.pickUpdate("v1.0.27", listOf(apk), 27))
        assertNull(Updater.pickUpdate("v1.0.26", listOf(apk), 27))
    }

    @Test fun releaseWithoutApkIsNotOffered() {
        assertNull(Updater.pickUpdate("v1.0.28", listOf(aab), 27))
        assertNull(Updater.pickUpdate("v1.0.28", emptyList(), 27))
    }

    @Test fun garbageTagIsNotOffered() {
        assertNull(Updater.pickUpdate("nightly", listOf(apk), 27))
    }
}
