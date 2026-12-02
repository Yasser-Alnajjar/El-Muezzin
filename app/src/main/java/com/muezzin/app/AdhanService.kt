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

        play(soundId)
        if (s.fadeIn) fadeIn()
        if (s.volumeStop) startVolumeKeyStop()
        return START_NOT_STICKY
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /** رفع الصوت تدريجياً خلال ١٥ ثانية. */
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
            true
        }.getOrDefault(false)
        // المختار ← المنشاوي ← نغمة النظام
        if (!tryPlay(soundId) && !tryPlay(Sounds.DEFAULT) && !tryPlay(Sounds.SYSTEM)) stopAdhan()
    }

    /**
     * زر الصوت يوقف الأذان. جلسة الوسائط وحدها مش كفاية: طول ما الأذان بيشتغل محلياً النظام بيعدّل
     * مستوى صوت الميديا مباشرة ومش بيوصّل الضغطة للجلسة. فبنراقب كمان تغيّر مستوى الميديا نفسه.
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
                // نتجاهل أول ثانيتين عشان أي تعديل من النظام وقت البداية ما يوقفش الأذان
                if (v != last && android.os.SystemClock.elapsedRealtime() - startedAt > 2000) stopAdhan()
                last = v
            }
        }
        // البث من النظام، فلازم يكون exported وإلا بعض الإصدارات بتتجاهله
        androidx.core.content.ContextCompat.registerReceiver(
            this, r, android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED
        )
        volumeReceiver = r
        runCatching {
            val s = MediaSession(this, "muezzin")
            // بدون Callback النظام بيوصّل ضغطة الزر للجلسة لكن onAdjustVolume ما بتتنادّيش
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
