package com.muezzin.app

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.runBlocking

class AdhanService : Service() {
    private var player: MediaPlayer? = null
    private var session: MediaSession? = null
    private var wake: PowerManager.WakeLock? = null
    private var prayer: Prayer? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAdhan(); return START_NOT_STICKY
        }
        val prayer = runCatching { Prayer.valueOf(intent?.getStringExtra(Scheduler.EXTRA_PRAYER)!!) }
            .getOrDefault(Prayer.FAJR)
        this.prayer = prayer
        Notifier.ensureChannels(this)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, AdhanService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val s = runBlocking { Store(this@AdhanService).get() }
        val soundId = s.prayers.getValue(prayer).sound
        val n = Notifier.adhan(this, prayer, Sounds.nameOf(this, soundId), s.volumeStop, stop)
        if (android.os.Build.VERSION.SDK_INT >= 29)
            startForeground(Notifier.ID_ADHAN, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(Notifier.ID_ADHAN, n)

        releaseAll()
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "muezzin:adhan").apply { acquire(10 * 60_000L) }

        val takbirOnly = s.prayers.getValue(prayer).takbirOnly
        val ps = s.prayers.getValue(prayer)
        // A takbir-only exception has its own stop time; a prayer that follows the general takbir-only choice uses the general one
        val takbirMs = if (ps.takbirException) ps.takbirMs else s.takbirMs
        play(soundId)
        // The reminder version is short, so it starts at full volume and fades out at the end of the takbir
        if (takbirOnly) scheduleTakbirEnd(Sounds.takbirEndMs(playedId, takbirMs)) else if (s.fadeIn) fadeIn()
        if (s.volumeStop) startVolumeKeyStop()
        return START_NOT_STICKY
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /** Gradually raises the volume over 15 seconds. */
    private fun fadeIn() {
        var v = 0.1f
        player?.setVolume(v, v)
        handler.post(object : Runnable {
            override fun run() {
                val p = player ?: return
                v = (v + 0.06f).coerceAtMost(1f)
                runCatching { p.setVolume(v, v) }
                if (v < 1f) handler.postDelayed(this, 1000)
            }
        })
    }

    /** The sound that is actually playing (the chosen one, or a fallback). */
    private var playedId = Sounds.DEFAULT

    /** Stops after the opening takbir: a short fade-out around [endMs], then the adhan ends like a normal one. */
    private fun scheduleTakbirEnd(endMs: Int) {
        val fadeStart = (endMs - 100L).coerceAtLeast(0)
        val fadeLen = 600L
        handler.postDelayed(object : Runnable {
            var t = 0L
            override fun run() {
                val p = player ?: return
                t += 60
                val v = (1f - t / fadeLen.toFloat()).coerceAtLeast(0f)
                runCatching { p.setVolume(v, v) }
                if (t < fadeLen) handler.postDelayed(this, 60) else stopAdhan()
            }
        }, fadeStart)
    }

    private fun play(soundId: String) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        fun tryPlay(id: String): Boolean = runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(attrs)
            if (!Sounds.setSource(this, mp, id)) { mp.release(); return false }
            mp.setOnCompletionListener { stopAdhan() }
            mp.setOnErrorListener { _, _, _ -> stopAdhan(); true }
            mp.prepare(); mp.start()
            player = mp
            playedId = id
            true
        }.getOrDefault(false)
        // Chosen -> Minshawi -> system tone
        if (!tryPlay(soundId) && !tryPlay(Sounds.DEFAULT) && !tryPlay(Sounds.SYSTEM)) stopAdhan()
    }

    /**
     * The volume button stops the adhan. A media session alone is not enough: while the adhan plays locally the system adjusts
     * the media volume directly and does not deliver the key press to the session. So we also watch the media volume itself for changes.
     */
    private var volumeReceiver: android.content.BroadcastReceiver? = null

    private fun startVolumeKeyStop() {
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val am = getSystemService(android.media.AudioManager::class.java)
        var last = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != android.media.AudioManager.STREAM_MUSIC) return
                val v = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", last)
                // Ignore the first two seconds so any system adjustment at startup does not stop the adhan
                if (v != last && android.os.SystemClock.elapsedRealtime() - startedAt > 2000) stopAdhan()
                last = v
            }
        }
        // The broadcast comes from the system, so it must be exported or some versions ignore it
        androidx.core.content.ContextCompat.registerReceiver(
            this, r, android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED
        )
        volumeReceiver = r
        runCatching {
            val s = MediaSession(this, "muezzin")
            // Without a Callback the system delivers the key press to the session, but onAdjustVolume is never called
            s.setCallback(object : MediaSession.Callback() {})
            s.setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 100, 50) {
                override fun onAdjustVolume(direction: Int) { stopAdhan() }
            })
            s.setPlaybackState(
                PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build()
            )
            s.isActive = true
            session = s
        }
    }

    private fun releaseAll() {
        handler.removeCallbacksAndMessages(null)
        volumeReceiver?.let { runCatching { unregisterReceiver(it) } }; volumeReceiver = null
        runCatching { player?.stop() }
        player?.release(); player = null
        session?.release(); session = null
        wake?.takeIf { it.isHeld }?.release(); wake = null
    }

    private fun stopAdhan() {
        releaseAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        prayer?.let { Notifier.afterAdhan(this, it) }
        stopSelf()
    }

    override fun onDestroy() { releaseAll(); super.onDestroy() }

    companion object {
        const val ACTION_STOP = "com.muezzin.app.STOP"
        fun test(ctx: Context, p: Prayer = Prayer.FAJR) = androidx.core.content.ContextCompat.startForegroundService(
            ctx, Intent(ctx, AdhanService::class.java).putExtra(Scheduler.EXTRA_PRAYER, p.name)
        )
    }
}
