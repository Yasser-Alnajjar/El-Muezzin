package com.muezzin.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import androidx.work.WorkManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors

/**
 * What the Quran audio player is doing: the reciter, the range asked for (it may cross surahs), and [item], the file now
 * sounding or awaited (ayah [WHOLE_SURAH] = a whole-surah file). [waiting]: that file is still being downloaded.
 * [paused]: the user paused it. [interrupted]: another sound (a call, a navigation prompt) took the audio for a moment;
 * it carries on by itself when that sound ends, unless the user paused it meanwhile. [totalMs]: the length of the whole
 * range, once the real length of every file in it is known (null until then; see [QuranAudioPlayer.positionMs]).
 */
data class QuranPlaying(
    val reciterId: String, val range: PlayRange, val item: AyahRef,
    val paused: Boolean = false, val waiting: Boolean = false,
    val interrupted: Boolean = false, val reciterName: String? = null,
    val totalMs: Long? = null
) {
    val surah: Int get() = item.surah
    val ayah: Int get() = item.ayah
}

/**
 * Plays downloaded ayahs one after another, from the app's private files only, so it works with no internet.
 * A range can cross surahs: it steps through a [Playlist] one file at a time (nothing is preloaded, one [MediaPlayer]
 * at a time, released before the next). Built the same way as the app's sound preview (a plain [MediaPlayer] with media
 * audio attributes). It holds audio focus while playing: it pauses when another app takes the audio for good, and waits
 * through a short interruption (a call) and then carries on.
 *
 * It belongs to the process, not to a screen: [QuranPlaybackService] keeps it running with the screen off or the app in
 * the background, and shows it in the media notification, on the lock screen and to headset buttons.
 *
 * Without a reciter to download from, files that are not on the device are skipped (as before). With one ([play]'s
 * `fetch`), the player queues the download of the surah it reaches and of the next one, and waits for each file;
 * a file that cannot be downloaded (unavailable, refused, cancelled) is skipped. Downloads stay on the device.
 */
object QuranAudioPlayer {
    private val _state = MutableStateFlow<QuranPlaying?>(null)
    val state: StateFlow<QuranPlaying?> = _state

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var mp: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var am: AudioManager? = null
    private var appCtx: Context? = null
    private var lib: AudioLibrary? = null
    private var playlist: Playlist? = null
    private var rec = ""
    private var fetch: Reciter? = null
    /** Bumped by every play/stop so callbacks from an earlier playback do nothing. */
    private var session = 0L
    private var damagedTold = false
    /** Surah -> the download queued for its part of the range (null: nothing could be queued, so its missing files are skipped). */
    private val queued = HashMap<Int, String?>()
    private const val POLL_MS = 800L
    /** Bumped by every play, seek and stop, so callbacks of a file (completion, error, download wait) left behind do nothing. */
    private var hop = 0L

    // The continuous timeline: every file of the range in order, their real lengths (null = not known yet) and the
    // timeline they make. The files themselves are still played one at a time, in the same order.
    private var items: List<AyahRef> = emptyList()
    private val indexOf = HashMap<AyahRef, Int>()
    private var lengths: MutableList<Long?> = ArrayList()
    private var timeline = RangeTimeline(emptyList())
    /** The playback whose lengths are being read (-1: none), so a pass is not started twice. */
    private var fillingFor = -1L
    /** A seek that landed in a file not started yet (paused, or still downloading): where to start it. */
    private var pending: PendingSeek? = null
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    /** Plays [ayahs] of [surah] by [reciterId] ([WHOLE_SURAH] alone = the surah file). Returns false if none is on the device. */
    fun play(ctx: Context, reciterId: String, surah: Int, ayahs: List<Int>): Boolean =
        if (ayahs.isEmpty()) false
        else if (ayahs == listOf(WHOLE_SURAH)) play(ctx, reciterId, PlayRange.surah(surah))
        else play(ctx, reciterId, PlayRange.ayahs(surah, ayahs.min()..ayahs.max()))

    /**
     * Plays [range] by [reciterId] in Quran order, crossing surahs. With [fetch] (the same reciter), files not on the device
     * are downloaded a surah ahead and awaited; without it they are skipped. Returns false if nothing can be played.
     */
    fun play(ctx: Context, reciterId: String, range: PlayRange, fetch: Reciter? = null): Boolean {
        stop()
        val app = ctx.applicationContext
        appCtx = app
        val library = QuranAudioDownloads.library(app)
        lib = library; rec = reciterId
        this.fetch = fetch?.takeIf { it.id == reciterId }
        damagedTold = false
        queued.clear()
        // A surah held completely plays from its single file when that is what is on the device (or all the reciter has)
        playlist = Playlist(range) { s -> fetch?.surahOnly == true || library.isDone(reciterId, s, WHOLE_SURAH) }
        items = playlist!!.items().toList()
        items.forEachIndexed { i, it -> indexOf[it] = i }
        lengths = MutableList(items.size) { null }
        timeline = RangeTimeline(lengths)
        if (!requestFocus(app)) return false
        val first = playlist!!.first()
        val name = fetch?.name ?: runCatching { library.reciterOf(reciterId)?.name }.getOrNull()
        _state.value = QuranPlaying(reciterId, range, first, reciterName = name)
        go(first)
        if (_state.value == null) return false
        readLengths()
        QuranPlaybackService.start(app)
        return true
    }

    /**
     * Reads the real lengths of the range's files (from the cache, measuring the files on the device it lacks), off the
     * main thread. Run at the start and again whenever a new file is reached while the timeline is still incomplete (the
     * downloads ahead bring new files); once every length is known it stops.
     */
    private fun readLengths() {
        val ctx = appCtx ?: return
        val s = session
        if (timeline.known || fillingFor == s || items.isEmpty()) return
        fillingFor = s
        QuranDurations.lengths(ctx, rec, items, measure = true) { found ->
            if (fillingFor == s) fillingFor = -1
            if (s != session) return@lengths
            // A length the player measured itself meanwhile is kept
            found.forEachIndexed { i, d -> if (lengths[i] == null) lengths[i] = d }
            updateTimeline()
        }
    }

    private fun updateTimeline() {
        timeline = RangeTimeline(lengths)
        val cur = _state.value ?: return
        if (cur.totalMs != timeline.totalMs) _state.value = cur.copy(totalMs = timeline.totalMs)
    }

    /**
     * Where the playback is on the whole range: the lengths of the files before the current one plus the position in it.
     * Null while the range's length is not known.
     */
    fun positionMs(): Long? {
        val cur = _state.value ?: return null
        val i = indexOf[cur.item] ?: return null
        val local = runCatching { mp?.currentPosition?.toLong() }.getOrNull()
            ?: pending?.offsetFor(cur.item) ?: 0L
        return timeline.positionOf(i, local)
    }

    /** Moves to [globalMs] on the range's timeline: the file holding it, at the offset inside it. False while the length is not known. */
    fun seekTo(globalMs: Long): Boolean {
        val place = timeline.locate(globalMs) ?: return false
        seekTo(items[place.index], place.offsetMs)
        return true
    }

    /**
     * Moves to [offsetMs] inside [item]. In the file now loaded it only moves the position. Otherwise that file is played from
     * there, or, if it is not on the device yet, waited for (its download is queued) and started at that offset when it
     * arrives; a file that cannot arrive is skipped as in normal playback. Pause and interruption stay as they are.
     */
    fun seekTo(item: AyahRef, offsetMs: Long) {
        val cur = _state.value ?: return
        if (item !in indexOf) return
        val p = mp
        if (p != null && item == cur.item) { runCatching { p.seekTo(offsetMs.toInt()) }; return }
        hop++
        p?.let { runCatching { it.stop() }; it.release() }
        mp = null
        pending = PendingSeek(item, offsetMs)
        _state.value = cur.copy(item = item, waiting = false)
        go(item)
    }

    private fun requestFocus(app: Context): Boolean {
        val manager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener({ onFocusChange(it) }, main)
            .build()
        if (manager.requestAudioFocus(req) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        am = manager; focus = req
        return true
    }

    /**
     * Another sound took the audio. For good (another player): pause and keep the place, so it can be resumed. For a moment
     * (a call, a navigation prompt; recitation is not played ducked under it): hold still and carry on when it is back.
     */
    private fun onFocusChange(change: Int) {
        val cur = _state.value ?: return
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> if (!cur.paused && !cur.interrupted) {
                runCatching { mp?.takeIf { it.isPlaying }?.pause() }
                _state.value = cur.copy(interrupted = true)
            }
            AudioManager.AUDIOFOCUS_GAIN -> if (cur.interrupted) {
                _state.value = cur.copy(interrupted = false)
                if (!cur.paused) continuePlaying(cur)
            }
        }
    }

    /** Starts the sound again from where it stood: the paused file, or the place the range had reached. */
    private fun continuePlaying(cur: QuranPlaying) {
        val p = mp
        if (p != null) runCatching { p.start() }.onFailure { mp = null; go(cur.item) } else go(cur.item)
    }

    private fun releaseFocus() {
        focus?.let { f -> am?.abandonAudioFocusRequest(f) }
        focus = null
    }

    /** Plays [from] or the first file after it that can be played; waits for one that is downloading; stops at the end. */
    private fun go(from: AyahRef?) {
        val l = lib ?: return
        val pl = playlist ?: return
        val step = pl.resolve(
            from,
            isDone = { l.isDone(rec, it.surah, it.ayah) },
            // A damaged download is never deleted or silently re-fetched: tell the user, who decides in the downloads screen
            isDamaged = { l.isDamaged(rec, it.surah, it.ayah) },
            canWait = { fetch != null && !(queued.containsKey(it.surah) && queued[it.surah] == null) },
            onDamaged = { notifyDamaged() }
        )
        val cur = _state.value ?: return
        when (step) {
            // a paused (or interrupted) player starts on resume
            is Playlist.Step.Play -> if (cur.paused || cur.interrupted) _state.value = cur.copy(item = step.item, waiting = false) else startFile(step.item)
            is Playlist.Step.Wait -> await(step.item)
            Playlist.Step.End -> stop() // the end of the range
        }
    }

    private fun startFile(item: AyahRef) {
        val l = lib ?: return
        mp?.release(); mp = null
        val s = session
        val h = hop
        val live = { s == session && h == hop }
        // A seek may have asked for a place inside this file
        val offset = pending?.offsetFor(item) ?: 0L
        pending = null
        val p = MediaPlayer()
        val ok = runCatching {
            p.setAudioAttributes(attrs)
            p.setDataSource(l.file(rec, item.surah, item.ayah).path)
            // The finished file is released at once, so a pause while the next one downloads cannot replay it on resume
            p.setOnCompletionListener { if (live()) { if (mp === p) { p.release(); mp = null }; go(playlist?.next(item)) } }
            p.setOnErrorListener { _, _, _ -> if (live()) { damaged(item); main.post { if (live()) go(playlist?.next(item)) } }; true }
            p.prepare()
            noteLength(item, p.duration.toLong())
            if (offset > 0) p.seekTo(offset.toInt())
            p.start()
        }.isSuccess
        if (!ok) { p.release(); damaged(item); main.post { if (live()) go(playlist?.next(item)) }; return }
        mp = p
        _state.value = _state.value?.copy(item = item, waiting = false)
        prefetch(item.surah)
        readLengths() // a file that just arrived may complete the timeline
    }

    /** The player's own length of [item]'s file: the most exact one. Kept for the timeline and in the cache. */
    private fun noteLength(item: AyahRef, ms: Long) {
        if (ms <= 0) return
        val i = indexOf[item] ?: return
        appCtx?.let { QuranDurations.record(it, rec, item, ms) }
        if (lengths[i] == ms) return
        lengths[i] = ms
        updateTimeline()
    }

    /** Keeps the downloads one surah ahead of the playback (only with a reciter to download from). */
    private fun prefetch(surah: Int) {
        val pl = playlist ?: return
        if (fetch == null) return
        queue(surah)
        if (surah < pl.range.to.surah) queue(surah + 1)
    }

    /** Queues (off the main thread) the download of the range's part of [surah], once per playback. */
    private fun queue(surah: Int) {
        val r = fetch ?: return
        val pl = playlist ?: return
        val ctx = appCtx ?: return
        if (queued.containsKey(surah) || pendingQueue.contains(surah)) return
        pendingQueue += surah
        val s = session
        val seg = pl.range.segment(surah)
        io.execute {
            val name = runCatching { if (QuranAudioDownloads.enqueue(ctx, r, surah, seg)) QuranAudioDownloads.workName(r.id, surah, seg) else null }.getOrNull()
            main.post { if (s == session) { pendingQueue -= surah; queued[surah] = name } }
        }
    }
    private val pendingQueue = HashSet<Int>()

    /** Waits for [item] to be downloaded; skips it if its download ends without it (unavailable, failed, cancelled). */
    private fun await(item: AyahRef) {
        _state.value = _state.value?.copy(item = item, waiting = true)
        queue(item.surah)
        val s = session; val h = hop
        main.postDelayed({ if (s == session && h == hop) poll(item) }, POLL_MS)
    }

    private fun poll(item: AyahRef) {
        val l = lib ?: return
        val ctx = appCtx ?: return
        val s = session; val h = hop
        val live = { s == session && h == hop }
        if (l.isDone(rec, item.surah, item.ayah) || l.isDamaged(rec, item.surah, item.ayah)) { go(item); return }
        if (!queued.containsKey(item.surah)) { main.postDelayed({ if (live()) poll(item) }, POLL_MS); return }
        val name = queued[item.surah] ?: run { go(item); return } // nothing could be queued: go() skips it
        val f = runCatching { WorkManager.getInstance(ctx).getWorkInfosForUniqueWork(name) }.getOrNull()
            ?: run { main.postDelayed({ if (live()) poll(item) }, POLL_MS); return }
        f.addListener({
            val info = runCatching { f.get() }.getOrNull()?.lastOrNull()
            main.post {
                if (!live()) return@post
                when {
                    l.isDone(rec, item.surah, item.ayah) -> go(item)
                    // The download ended without this file: skip it and carry on (the next surah queues its own download)
                    info == null || info.state.isFinished -> { queued[item.surah] = null; go(item) }
                    else -> main.postDelayed({ if (live()) poll(item) }, POLL_MS) // still waiting (e.g. for a connection)
                }
            }
        }, { main.post(it) })
    }

    /** Pauses where it is, keeping the place (also while waiting for a download). */
    fun pause() {
        val cur = _state.value ?: return
        if (cur.paused) return
        runCatching { mp?.takeIf { it.isPlaying }?.pause() }
        releaseFocus()
        _state.value = cur.copy(paused = true, interrupted = false)
    }

    /** Continues from the paused place, in the same surah or wherever the range had reached. */
    fun resume(ctx: Context): Boolean {
        val cur = _state.value ?: return false
        if (!cur.paused) return true
        val app = ctx.applicationContext
        if (!requestFocus(app)) return false
        val now = cur.copy(paused = false, interrupted = false)
        _state.value = now
        continuePlaying(now)
        QuranPlaybackService.start(app)
        return true
    }

    /** A file that looked valid did not play: mark it (the file itself stays) and tell the user. */
    private fun damaged(item: AyahRef) {
        lib?.markDamaged(rec, item.surah, item.ayah)
        QuranAudioDownloads.changed()
        notifyDamaged()
    }

    private fun notifyDamaged() {
        if (damagedTold) return
        damagedTold = true
        val c = appCtx ?: return
        android.widget.Toast.makeText(c, "بعض ملفات التلاوة المحمّلة تالفة. يمكنك إعادة تحميلها بموافقتك من قسم التحميلات.", android.widget.Toast.LENGTH_LONG).show()
    }

    /** Stops and releases everything. Downloads already queued keep going (they are listed, and can be cancelled, in the downloads). */
    fun stop() {
        session++
        hop++
        items = emptyList(); indexOf.clear(); lengths = ArrayList(); timeline = RangeTimeline(emptyList())
        pending = null
        main.removeCallbacksAndMessages(null)
        mp?.let { runCatching { it.stop() }; it.release() }
        mp = null
        releaseFocus()
        playlist = null
        fetch = null
        pendingQueue.clear()
        _state.value = null
    }
}
