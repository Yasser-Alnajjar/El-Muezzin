package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdaterTagTest {
    @Test fun oldTagsUseThePatchAsCode() {
        assertEquals(27, Updater.codeFromTag("v1.0.27"))
    }

    @Test fun newTagsUseTheMajorMinorPatchRule() {
        assertEquals(10100, Updater.codeFromTag("v1.1.0"))
        assertEquals(10101, Updater.codeFromTag("v1.1.1"))
    }

    @Test fun garbageTagIsZero() {
        assertEquals(0, Updater.codeFromTag("nightly"))
    }
}
