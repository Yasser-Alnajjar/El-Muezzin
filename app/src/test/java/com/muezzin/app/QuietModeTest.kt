package com.muezzin.app

import android.media.AudioManager.RINGER_MODE_NORMAL as NORMAL
import android.media.AudioManager.RINGER_MODE_SILENT as SILENT
import android.media.AudioManager.RINGER_MODE_VIBRATE as VIBRATE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietModeTest {
    @Test fun targetFollowsPermission() {
        assertEquals(SILENT, Quiet.target(granted = true))
        assertEquals(VIBRATE, Quiet.target(granted = false))
    }

    @Test fun onlyMakesRingerQuieter() {
        assertTrue(Quiet.shouldSilence(NORMAL, SILENT))
        assertTrue(Quiet.shouldSilence(VIBRATE, SILENT))
        assertTrue(Quiet.shouldSilence(NORMAL, VIBRATE))
        // Already vibrate, or already silent (or the user's Do Not Disturb is on, which reads SILENT): nothing to do
        assertFalse(Quiet.shouldSilence(VIBRATE, VIBRATE))
        assertFalse(Quiet.shouldSilence(SILENT, SILENT))
        assertFalse(Quiet.shouldSilence(SILENT, VIBRATE))
    }

    @Test fun restoresSavedModeOnlyIfStillTheSessionMode() {
        // Permission granted (SILENT session)
        assertTrue(Quiet.shouldRestore(SILENT, SILENT, NORMAL))
        assertTrue(Quiet.shouldRestore(SILENT, SILENT, VIBRATE))
        assertFalse(Quiet.shouldRestore(SILENT, SILENT, SILENT))
        // Fallback (VIBRATE session)
        assertTrue(Quiet.shouldRestore(VIBRATE, VIBRATE, NORMAL))
        assertFalse(Quiet.shouldRestore(VIBRATE, VIBRATE, VIBRATE))
        // The user changed the mode or turned on Do Not Disturb during the session: leave it alone
        assertFalse(Quiet.shouldRestore(NORMAL, SILENT, NORMAL))
        assertFalse(Quiet.shouldRestore(SILENT, VIBRATE, NORMAL))
        assertFalse(Quiet.shouldRestore(NORMAL, VIBRATE, NORMAL))
    }
}
