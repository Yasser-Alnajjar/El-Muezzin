package com.muezzin.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Bundle
import android.os.Looper
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/**
 * Keeps the Quran recitation going with the screen off, the device locked or the app in the background, and shows it as
 * a media notification (also on the lock screen, and to Bluetooth/headset buttons).
 *
 * It plays nothing itself: [QuranAudioPlayer] stays the only player, and [QuranSessionPlayer] shows it to Media3. Media3
 * runs the service in the foreground while the recitation plays (or waits for a download, or for a call to end), keeps
 * the notification without the foreground when it is paused, and removes it when the recitation stops or reaches its
 * end. The service is started by the player when playback starts, and stops itself once nothing is playing.
 */
@OptIn(UnstableApi::class)
class QuranPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var player: QuranSessionPlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wake: PowerManager.WakeLock? = null
    private var noisyOn = false
    /** The service is ending because the recitation ended: nothing to stop on destroy. */
    private var idleStop = false

    /** Headphones unplugged or Bluetooth disconnected: pause rather than play out loud from the speaker. */
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (i.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) QuranAudioPlayer.pause() }
    }

    override fun onCreate() {
        super.onCreate()
        val p = QuranSessionPlayer(this, appArtwork())
        player = p
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL).setChannelName(R.string.quran_playback_channel).build()
                .apply { setSmallIcon(R.drawable.ic_notif) }
        )
        val stopButton = CommandButton.Builder(CommandButton.ICON_STOP)
            .setDisplayName("إيقاف التلاوة").setSessionCommand(STOP).build()
        val builder = MediaSession.Builder(this, p)
            .setCallback(Callback())
            .setMediaButtonPreferences(ImmutableList.of(stopButton))
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            builder.setSessionActivity(PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        // Added at once: Media3 manages the notification only for sessions it holds, and none would be added before a
        // controller binds (the app itself starts the service, it does not bind)
        session = builder.build().also { addSession(it) }
        scope.launch {
            QuranAudioPlayer.state.collect { s ->
                p.refresh()
                val sounding = s != null && !s.paused && !s.interrupted
                hold(sounding)
                listenNoisy(s != null && !s.paused)
                if (s == null) { idleStop = true; stopSelf() }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        scope.cancel()
        hold(false)
        listenNoisy(false)
        session?.run { player.release(); release() }
        session = null
        // The service ended while a recitation was still there (e.g. the app was swiped away while paused): the session
        // and its notification are gone, so the sound must not stay without a way to stop it
        if (!idleStop) QuranAudioPlayer.stop()
        super.onDestroy()
    }

    /**
     * Keeps the CPU awake while the recitation sounds: with the screen off the device would otherwise sleep between two
     * ayah files (or while the next one downloads). Released on pause, interruption and stop.
     */
    private fun hold(on: Boolean) {
        if (on) {
            val w = wake ?: getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "muezzin:quran").apply { setReferenceCounted(false) }
            wake = w
            w.acquire(WAKE_MS) // renewed at every change of state (each new file)
        } else wake?.let { if (it.isHeld) it.release() }
    }

    private fun listenNoisy(on: Boolean) {
        if (on == noisyOn) return
        noisyOn = on
        if (on) ContextCompat.registerReceiver(this, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        else runCatching { unregisterReceiver(noisy) }
    }

    /** The app icon, for the notification and the lock screen. */
    private fun appArtwork(): ByteArray? = runCatching {
        val d = ContextCompat.getDrawable(this, R.mipmap.ic_launcher) ?: return null
        val out = ByteArrayOutputStream()
        d.toBitmap(256, 256).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
    }.getOrNull()

    /** Adds the stop button for every controller (the notification, the system media controls). */
    private inner class Callback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(STOP).build())
                .build()

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            if (customCommand.customAction == STOP.customAction) QuranAudioPlayer.stop()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    companion object {
        private const val CHANNEL = "quran_playback"
        private const val WAKE_MS = 3 * 60 * 60_000L
        private val STOP = SessionCommand("com.muezzin.app.QURAN_STOP", Bundle.EMPTY)

        /** Called by the player when playback starts or resumes (from the app, which is in the foreground then). */
        fun start(ctx: Context) {
            // Starting a service is refused while the app is in the background; then it is already running (it only stops
            // once nothing is playing), so there is nothing to do
            runCatching { ctx.startService(Intent(ctx, QuranPlaybackService::class.java)) }
        }
    }
}

/**
 * [QuranAudioPlayer] as a Media3 [Player], for the media session. The whole selected range is one media item on one
 * continuous timeline: its length is the sum of the real lengths of its files and its position runs on across them, so the
 * progress bar never restarts at a new ayah. The item stays the same while the ayahs change (only its title follows the
 * ayah now sounding), so the session and its timeline are never rebuilt. The boundaries between ayahs stay in the player
 * ([RangeTimeline]): a seek on the bar goes to the ayah holding that place, at the offset inside it.
 *
 * Until every length is known (part of the range is still downloading) the item has no length and cannot be seeked: the
 * bar is not shown rather than shown wrong, and playback carries on as usual.
 */
@OptIn(UnstableApi::class)
class QuranSessionPlayer(private val ctx: Context, private val artwork: ByteArray?) : SimpleBasePlayer(Looper.getMainLooper()) {
    private fun commands(seekable: Boolean) = Player.Commands.Builder().addAll(
        Player.COMMAND_PLAY_PAUSE, Player.COMMAND_STOP, Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
        Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_METADATA, Player.COMMAND_RELEASE
    ).addIf(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, seekable).build()

    fun refresh() = invalidateState()

    override fun getState(): State {
        val p = QuranAudioPlayer.state.value
            ?: return State.Builder().setAvailableCommands(commands(false)).setPlaybackState(Player.STATE_IDLE)
                .setPlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).build()
        val total = p.totalMs
        val surah = SURAHS[p.surah - 1].name
        val title = if (p.ayah == WHOLE_SURAH) "سورة $surah" else "سورة $surah · الآية ${Fmt.ar(p.ayah)}"
        val meta = MediaMetadata.Builder()
            .setTitle(title).setDisplayTitle(title)
            .setArtist(p.reciterName ?: "تلاوة القرآن الكريم")
            .setAlbumTitle(ListenTargets.describe(p.range))
            .setIsPlayable(true).setIsBrowsable(false)
            .apply { artwork?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) } }
            .build()
        // One id for the whole range: a new ayah is not a new item
        val uid = "${p.reciterId}:${p.range.from.surah}.${p.range.from.ayah}-${p.range.to.surah}.${p.range.to.ayah}"
        val item = MediaItemData.Builder(uid)
            .setMediaItem(MediaItem.Builder().setMediaId(uid).setMediaMetadata(meta).build())
            .setDurationUs(total?.let { it * 1000 } ?: C.TIME_UNSET)
            .setIsSeekable(total != null)
            .build()
        return State.Builder().setAvailableCommands(commands(total != null))
            .setPlaylist(listOf(item)).setCurrentMediaItemIndex(0)
            .setPlaybackState(if (p.waiting) Player.STATE_BUFFERING else Player.STATE_READY)
            .setPlayWhenReady(!p.paused, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackSuppressionReason(
                if (p.interrupted) Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS else Player.PLAYBACK_SUPPRESSION_REASON_NONE
            )
            // Read from the player each time it is asked for, so it stays with the sound
            .setContentPositionMs { QuranAudioPlayer.positionMs() ?: 0L }
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) QuranAudioPlayer.resume(ctx) else QuranAudioPlayer.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (positionMs != C.TIME_UNSET) QuranAudioPlayer.seekTo(positionMs)
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        QuranAudioPlayer.stop()
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()
}
