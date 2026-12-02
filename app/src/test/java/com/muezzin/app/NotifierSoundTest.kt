package com.muezzin.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression guard: the sound must be stored by name, not by resource id (the id changes every build, so the channel would lose its sound). */
class NotifierSoundTest {
    @Test fun nameBasedUriIsStable() {
        assertTrue(Notifier.isStableSoundUri("android.resource://io.github.yasseralnajjar.muezzin/raw/reminder_soon"))
    }

    @Test fun numericResourceIdIsRejected() {
        assertFalse(Notifier.isStableSoundUri("android.resource://io.github.yasseralnajjar.muezzin/2131296256"))
        assertFalse(Notifier.isStableSoundUri("android.resource://io.github.yasseralnajjar.muezzin/raw/2131296256"))
        assertFalse(Notifier.isStableSoundUri(null))
    }
}
