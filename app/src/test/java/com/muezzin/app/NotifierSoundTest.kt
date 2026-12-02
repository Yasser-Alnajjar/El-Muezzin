package com.muezzin.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** حماية من رجوع مشكلة تخزين الصوت برقم المورد (بيتغير مع كل نسخة فالقناة تفقد الصوت). */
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
