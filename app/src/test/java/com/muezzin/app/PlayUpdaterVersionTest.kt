package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayUpdaterVersionTest {
    @Test fun oneZeroVersionsUseThePatchAsTheCode() {
        assertEquals("1.0.28", Updater.versionFor(28))
    }

    @Test fun laterVersionsUseTheEncodedCode() {
        assertEquals("1.1.0", Updater.versionFor(10100))
        assertEquals("2.3.4", Updater.versionFor(20304))
    }

    @Test fun matchesTheBuildRuleBothWays() {
        for ((ma, mi, pa) in listOf(Triple(1, 0, 29), Triple(1, 1, 0), Triple(1, 2, 15), Triple(3, 0, 1)))
            assertEquals("$ma.$mi.$pa", Updater.versionFor(Changelog.codeFor(ma, mi, pa)))
    }
}
