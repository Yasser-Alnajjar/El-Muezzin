package com.muezzin.app

import android.content.Context
import android.media.AudioManager

/**
 * Keeps the adhan out of phone calls. Detection only READS the audio mode (AudioManager.getMode), which needs no permission:
 * the telephony APIs (TelephonyManager call state, TelecomManager.isInCall) need READ_PHONE_STATE on current Android.
 * Nothing here changes any volume, the audio mode, the ringer, Do Not Disturb, or requests audio focus.
 */
object CallGuard {
    /**
     * Audio modes that mean a call is ringing or in progress: a cellular call (IN_CALL), a call ringing (RINGTONE),
     * a VoIP app that uses the platform communication mode (IN_COMMUNICATION), and the call screening/redirect modes
     * (4, 5, 6: MODE_CALL_SCREENING, MODE_CALL_REDIRECT, MODE_COMMUNICATION_REDIRECT, written as numbers because they are newer than minSdk).
     */
    fun isCallMode(mode: Int): Boolean = when (mode) {
        AudioManager.MODE_IN_CALL, AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_COMMUNICATION -> true
        4, 5, 6 -> true
        else -> false
    }

    /** If the mode can't be read we behave exactly as before (the adhan plays): the safe fallback is the existing behavior. */
    fun inCall(ctx: Context): Boolean =
        runCatching { isCallMode(ctx.getSystemService(AudioManager::class.java).mode) }.getOrDefault(false)

    /** What happens when an adhan prayer time arrives. */
    enum class Start { PLAY_ADHAN, SILENT_NOTICE }

    fun atPrayerTime(inCall: Boolean): Start = if (inCall) Start.SILENT_NOTICE else Start.PLAY_ADHAN

    /** What the playing adhan does when the audio mode changes. There is deliberately no "play later" action. */
    enum class Action { NONE, STOP_AND_NOTIFY }

    /** Follows one adhan playback: the first call stops it for good; a call ending afterwards never brings it back. */
    class Watch {
        var stopped = false
            private set

        fun onCallState(inCall: Boolean): Action {
            if (stopped || !inCall) return Action.NONE
            stopped = true
            return Action.STOP_AND_NOTIFY
        }
    }
}
