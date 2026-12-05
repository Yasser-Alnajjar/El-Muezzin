package com.muezzin.app

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CallGuardTest {
    @Test fun callModes() {
        assertFalse(CallGuard.isCallMode(AudioManager.MODE_NORMAL))
        assertTrue(CallGuard.isCallMode(AudioManager.MODE_IN_CALL))         // cellular call
        assertTrue(CallGuard.isCallMode(AudioManager.MODE_RINGTONE))        // incoming call ringing
        assertTrue(CallGuard.isCallMode(AudioManager.MODE_IN_COMMUNICATION)) // VoIP apps that use the platform mode
        assertTrue(CallGuard.isCallMode(4)); assertTrue(CallGuard.isCallMode(5)); assertTrue(CallGuard.isCallMode(6))
        assertFalse(CallGuard.isCallMode(-2)) // MODE_INVALID / unknown
    }

    @Test fun noCallPlaysTheAdhan() {
        assertEquals(CallGuard.Start.PLAY_ADHAN, CallGuard.atPrayerTime(inCall = false))
    }

    @Test fun activeCallGivesSilentNoticeOnly() {
        assertEquals(CallGuard.Start.SILENT_NOTICE, CallGuard.atPrayerTime(inCall = true))
    }

    @Test fun callStartingDuringAdhanStopsIt() {
        val w = CallGuard.Watch()
        assertEquals(CallGuard.Action.NONE, w.onCallState(false))
        assertEquals(CallGuard.Action.STOP_AND_NOTIFY, w.onCallState(true))
        assertTrue(w.stopped)
    }

    @Test fun callEndingNeverBringsTheAdhanBack() {
        val w = CallGuard.Watch()
        w.onCallState(true)
        assertEquals(CallGuard.Action.NONE, w.onCallState(false)) // call ended
        assertEquals(CallGuard.Action.NONE, w.onCallState(true))  // a second call: already stopped, one notice only
        // The only outcomes are "nothing" or "stop": there is no deferred play
        assertEquals(setOf("NONE", "STOP_AND_NOTIFY"), CallGuard.Action.values().map { it.name }.toSet())
    }

    private fun src(path: String): String {
        val f = listOf(File("src/main/java/com/muezzin/app/$path"), File("app/src/main/java/com/muezzin/app/$path")).first { it.exists() }
        return f.readText()
    }

    /** The adhan and call code only reads the audio state: no volume, mode, ringer, DND, or audio focus changes. */
    @Test fun noAudioSettingsAreModified() {
        val forbidden = listOf(
            "setMode(", ".mode =", "setStreamVolume", "adjustStreamVolume", "adjustVolume(", "adjustSuggestedStreamVolume",
            "setRingerMode", "ringerMode =", "setInterruptionFilter", "requestAudioFocus", "setSpeakerphoneOn",
            "setMicrophoneMute", "setStreamMute", "isSpeakerphoneOn ="
        )
        for (file in listOf("AdhanService.kt", "CallGuard.kt")) {
            val code = src(file)
            for (f in forbidden) assertFalse("$file must not call $f", code.contains(f))
        }
    }

    /** The during-call notice uses the channel with no sound or vibration and is also marked silent. */
    @Test fun duringCallNoticeIsSilent() {
        val n = src("Notifier.kt")
        val body = n.substringAfter("fun duringCall(").substringBefore("fun prayer(")
        assertTrue(body.contains("CH_SILENT"))
        assertTrue(body.contains(".setSilent(true)"))
        assertTrue("shows the silence-for-a-while button", body.contains(".addAction(quietAction(ctx))"))
        val channel = n.substringAfter("NotificationChannel(CH_SILENT").substringBefore("},")
        assertTrue(channel.contains("setSound(null, null)"))
        assertTrue(channel.contains("enableVibration(false)"))
    }

    /** The receiver checks for a call before starting the adhan, and the service checks again before playing. */
    @Test fun bothEntryPointsAreGuarded() {
        assertTrue(src("Receivers.kt").contains("CallGuard.atPrayerTime(CallGuard.inCall(ctx))"))
        val svc = src("AdhanService.kt")
        assertTrue(svc.indexOf("CallGuard.inCall(this)") in 0 until svc.indexOf("play(soundId)"))
    }
}
