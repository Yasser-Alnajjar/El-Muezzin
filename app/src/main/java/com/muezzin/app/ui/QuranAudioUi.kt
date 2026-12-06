package com.muezzin.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Pause
import com.muezzin.app.PlayRange
import com.muezzin.app.QuranPlaying
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.shadow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import com.muezzin.app.AudioJob
import com.muezzin.app.AyahRef
import com.muezzin.app.Fmt
import com.muezzin.app.QuranAudioDownloads
import com.muezzin.app.QuranAudioPlayer
import com.muezzin.app.QuranSelection
import com.muezzin.app.Reciter
import com.muezzin.app.ReciterDownloads
import com.muezzin.app.SURAHS
import com.muezzin.app.Store
import com.muezzin.app.WHOLE_SURAH
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The library on disk, rescanned whenever a download finishes or a file is deleted. */
@Composable
private fun rememberLibrary(): Pair<List<ReciterDownloads>?, Long> {
    val ctx = LocalContext.current
    val tick by QuranAudioDownloads.changes.collectAsState()
    var data by remember { mutableStateOf<Pair<List<ReciterDownloads>?, Long>>(null to 0L) }
    LaunchedEffect(tick) {
        data = withContext(Dispatchers.IO) { val lib = QuranAudioDownloads.library(ctx); lib.scan() to lib.totalBytes() }
    }
    return data
}

@Composable
private fun rememberJobs(): List<AudioJob> {
    val ctx = LocalContext.current
    val flow = remember { QuranAudioDownloads.jobs(ctx) }
    val jobs by flow.collectAsState(initial = emptyList())
    // A job that just finished changes the files on disk
    val finished = jobs.count { it.state == WorkInfo.State.SUCCEEDED }
    LaunchedEffect(finished) { QuranAudioDownloads.changed() }
    return jobs
}

private fun sizeText(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> Fmt.ar(String.format(java.util.Locale.ROOT, "%.2f", bytes / (1024.0 * 1024 * 1024))) + " جيجابايت"
    bytes >= 1024L * 1024 -> Fmt.ar(String.format(java.util.Locale.ROOT, "%.1f", bytes / (1024.0 * 1024))) + " ميجابايت"
    else -> Fmt.ar((bytes / 1024).toString()) + " كيلوبايت"
}

private fun errorText(e: String?) = when (e) {
    "storage" -> "لا توجد مساحة كافية على الجهاز"
    "unavailable" -> "هذه التلاوة غير متاحة لهذا القارئ"
    "damaged" -> "بعض الملفات المحمّلة سابقًا تالفة، ولن يُعاد تحميلها إلا بموافقتك"
    else -> "تعذّر التحميل. تحقق من الاتصال وحاول مرة أخرى"
}

private fun jobLabel(j: AudioJob): String {
    val s = SURAHS[j.surah - 1].name
    val r = j.ayahs
    return when {
        r == null -> "سورة $s كاملة"
        r.first == r.last -> "سورة $s: الآية ${Fmt.ar(r.first)}"
        else -> "سورة $s: الآيات ${Fmt.ar(r.first)} - ${Fmt.ar(r.last)}"
    }
}

/**
 * Starts a download with the preferred reciter, asking for one first if none is set yet. When every file is already on the
 * device nothing is downloaded and [onAlreadyThere] runs instead.
 */
class AudioActions(private val ctx: Context, private val store: Store, private val scope: kotlinx.coroutines.CoroutineScope) {
    var askReciter by mutableStateOf<(() -> Unit)?>(null)

    /** Runs [then] with the preferred reciter, asking for one first if none is set yet. */
    fun withReciter(then: (Reciter) -> Unit) {
        scope.launch {
            val r = store.quranReciter.first()
            if (r == null) askReciter = { withReciter(then) } else then(r)
        }
    }

    fun download(surah: Int, ayahs: IntRange?, onAlreadyThere: (Reciter) -> Unit = {}) {
        scope.launch {
            val r = store.quranReciter.first()
            if (r == null) { askReciter = { download(surah, ayahs, onAlreadyThere) }; return@launch }
            if (r.surahOnly && ayahs != null) {
                Toast.makeText(ctx, "تلاوة ${r.name} متاحة بالسورة كاملة فقط. استمع إلى السورة كاملة، أو اختر قارئًا آخر.", Toast.LENGTH_LONG).show()
                return@launch
            }
            val (queued, damaged) = withContext(Dispatchers.IO) {
                QuranAudioDownloads.enqueue(ctx, r, surah, ayahs) to QuranAudioDownloads.damagedIn(ctx, r, surah, ayahs)
            }
            if (com.muezzin.app.ReciterExclusion.excludes(r)) return@launch
            // Damaged earlier downloads are left as they are: the user decides about them in the downloads section
            if (damaged.isNotEmpty()) Toast.makeText(ctx, "بعض الآيات المحمّلة سابقًا تالفة. أعد تحميلها بموافقتك من قسم التحميلات.", Toast.LENGTH_LONG).show()
            else if (queued) Toast.makeText(ctx, "بدأ تحميل التلاوة بصوت ${r.name}", Toast.LENGTH_SHORT).show()
            else onAlreadyThere(r)
        }
    }
}

@Composable
fun rememberAudioActions(store: Store): AudioActions {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val a = remember { AudioActions(ctx, store, scope) }
    a.askReciter?.let { then -> ReciterSheet(store, onPicked = { a.askReciter = null; then() }, onDismiss = { a.askReciter = null }) }
    return a
}

/** Where one listening target stands with the preferred reciter. */
sealed interface AudioStatus {
    data object Playing : AudioStatus
    data object Ready : AudioStatus
    data class Downloading(val progress: Float, val jobs: List<String>) : AudioStatus
    data object Missing : AudioStatus
}

/**
 * The preferred reciter's recitation, seen from the reader of [surah]. One place to ask whether a range of ayahs (which may
 * cross surahs) is on the device, playing or downloading, and to play, stop or download it.
 */
class SurahAudio(
    private val ctx: Context, val surah: Int, val reciter: Reciter?, private val held: ReciterDownloads?,
    val jobs: List<AudioJob>, val playing: QuranPlaying?, private val actions: AudioActions
) {
    /** Every file of the range is on the device. */
    private fun ready(r: PlayRange) = held != null && r.surahs.all { s ->
        val seg = r.segment(s)
        if (seg == null) held.complete(s) else held.ayahs[s]?.containsAll(seg.toList()) == true
    }

    /** The downloads running for the parts of the range. */
    private fun jobsFor(r: PlayRange, rec: Reciter) =
        jobs.filter { it.active && it.reciterId == rec.id && it.surah in r.surahs && it.ayahs == r.segment(it.surah) }

    fun status(range: PlayRange): AudioStatus {
        val r = reciter ?: return AudioStatus.Missing
        if (playing?.let { it.reciterId == r.id && it.range == range } == true) return AudioStatus.Playing
        val running = jobsFor(range, r)
        if (running.isNotEmpty()) {
            val total = running.sumOf { it.total }
            return AudioStatus.Downloading(if (total > 0) running.sumOf { it.done }.toFloat() / total else 0f, running.map { it.name })
        }
        return if (ready(range)) AudioStatus.Ready else AudioStatus.Missing
    }

    /**
     * Stop it if it plays, cancel its downloads if they run, play it if it is all here (offline). Otherwise play it while
     * it downloads: the first ayah starts as soon as it arrives and the rest is downloaded a surah ahead of the playback
     * (asking for a reciter first if none is chosen).
     */
    fun toggle(range: PlayRange) {
        when (val s = status(range)) {
            AudioStatus.Playing -> QuranAudioPlayer.stop()
            is AudioStatus.Downloading -> s.jobs.forEach { QuranAudioDownloads.cancel(ctx, it) }
            AudioStatus.Ready -> if (!QuranAudioPlayer.play(ctx, reciter!!.id, range)) failed()
            // Starts with the first ayah as soon as it is here and downloads the rest a surah ahead, in one surah or across several
            AudioStatus.Missing -> actions.withReciter { r ->
                if (r.surahOnly && !range.crossesSurahs && range.segment(range.from.surah) != null) {
                    Toast.makeText(ctx, "تلاوة ${r.name} متاحة بالسورة كاملة فقط. استمع إلى السورة كاملة، أو اختر قارئًا آخر.", Toast.LENGTH_LONG).show()
                    return@withReciter
                }
                if (r.surahOnly && (range.segment(range.from.surah) != null || range.segment(range.to.surah) != null))
                    Toast.makeText(ctx, "تلاوة ${r.name} متاحة بالسورة كاملة فقط، فتُتخطّى الآيات من السور غير الكاملة.", Toast.LENGTH_LONG).show()
                if (QuranAudioPlayer.play(ctx, r.id, range, fetch = r)) Toast.makeText(ctx, "يبدأ الاستماع ويُحمَّل ما بعده تباعًا بصوت ${r.name}", Toast.LENGTH_SHORT).show()
                else failed()
            }
        }
    }

    private fun failed() = Toast.makeText(ctx, "تعذّر تشغيل التلاوة", Toast.LENGTH_SHORT).show()
}

@Composable
fun rememberSurahAudio(store: Store, surahNo: Int): SurahAudio {
    val ctx = LocalContext.current
    val actions = rememberAudioActions(store)
    val reciter by store.quranReciter.collectAsState(initial = null)
    val (lib, _) = rememberLibrary()
    val jobs = rememberJobs()
    val playing by QuranAudioPlayer.state.collectAsState()
    val held = reciter?.let { r -> lib?.firstOrNull { it.reciter.id == r.id } }
    return SurahAudio(ctx, surahNo, reciter, held, jobs, playing, actions)
}

/** The icon that says what a tap will do: play, stop, download, or (with its progress) cancel the download. */
@Composable
fun AudioStatusIcon(status: AudioStatus, tint: androidx.compose.ui.graphics.Color, size: androidx.compose.ui.unit.Dp = 22.dp) {
    when (status) {
        is AudioStatus.Downloading -> Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { status.progress }, modifier = Modifier.size(size + 4.dp), color = tint, trackColor = tint.copy(alpha = 0.25f), strokeWidth = 2.5.dp)
            Icon(Icons.Filled.Close, null, Modifier.size(size * 0.55f), tint = tint)
        }
        AudioStatus.Playing -> Icon(Icons.Filled.Stop, null, Modifier.size(size), tint = tint)
        AudioStatus.Ready -> Icon(Icons.Filled.PlayArrow, null, Modifier.size(size), tint = tint)
        AudioStatus.Missing -> Icon(Icons.Filled.Download, null, Modifier.size(size), tint = tint)
    }
}

fun audioStatusLabel(status: AudioStatus, what: String) = when (status) {
    is AudioStatus.Downloading -> "إيقاف تحميل $what"
    AudioStatus.Playing -> "إيقاف التلاوة"
    AudioStatus.Ready -> "تشغيل $what"
    AudioStatus.Missing -> "تحميل $what"
}

/**
 * "Listen to?": the listening destinations around the current ayah, each with what a tap does (play, stop, download),
 * then a custom range (it may end in another surah) and the preferred reciter. Picking a destination closes the sheet;
 * the reader's small now-playing bar then shows the playback or the download.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenSheet(audio: SurahAudio, targets: List<com.muezzin.app.ListenTarget>, initAyah: Int, onReciter: () -> Unit, onDismiss: () -> Unit) {
    val surah = audio.surah
    var custom by remember { mutableStateOf(false) }
    var fromS by remember { mutableStateOf(surah.toString()) }
    var from by remember { mutableStateOf(initAyah.toString()) }
    var toS by remember { mutableStateOf(surah.toString()) }
    var to by remember { mutableStateOf(SURAHS[surah - 1].ayahs.toString()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = P.card) {
        Column(Modifier.fillMaxWidth().verticalScrollIfNeeded().padding(bottom = 16.dp)) {
            Text("الاستماع إلى؟", fontSize = 15.sp, color = P.muted, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            targets.forEach { t ->
                val st = audio.status(t.range)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp)
                        .clickable(onClickLabel = audioStatusLabel(st, t.title)) { audio.toggle(t.range); onDismiss() }
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(t.title, fontSize = 17.sp, color = P.text)
                        t.detail?.let { Text(it, fontSize = 12.sp, color = P.muted) }
                    }
                    AudioStatusIcon(st, if (st == AudioStatus.Missing) P.muted else P.accentText)
                }
            }
            androidx.compose.material3.HorizontalDivider(color = P.line, modifier = Modifier.padding(vertical = 6.dp))
            SheetRow(Icons.Filled.Tune, "مخصص", "اختر آيات من سورة أو أكثر") { custom = !custom }
            if (custom) {
                val (range, problem) = PlayRange.parse(fromS, from, toS, to)
                val digits = { v: String -> v.filter { it in '0'..'9' }.take(3) }
                @Composable fun field(label: String, value: String, isSurah: Boolean, set: (String) -> Unit, m: Modifier) =
                    androidx.compose.material3.OutlinedTextField(value, { set(digits(it)) }, label = { Text(label) }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        supportingText = if (isSurah) ({ Text(value.toIntOrNull()?.takeIf { it in 1..SURAHS.size }?.let { "سورة ${SURAHS[it - 1].name}" } ?: "", maxLines = 1) }) else null,
                        modifier = m, isError = problem != null)
                Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        field("من سورة", fromS, true, { fromS = it }, Modifier.weight(1f))
                        field("من آية", from, false, { from = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        field("إلى سورة", toS, true, { toS = it }, Modifier.weight(1f))
                        field("إلى آية", to, false, { to = it }, Modifier.weight(1f))
                    }
                    problem?.let { Text(it.message, fontSize = 13.sp, color = P.danger) }
                    TextButton(enabled = range != null, onClick = { range?.let { audio.toggle(it); onDismiss() } }, modifier = Modifier.align(Alignment.End)) {
                        Text(if (range != null && audio.status(range) == AudioStatus.Missing) "تحميل والاستماع" else "استماع", fontWeight = FontWeight.Bold, color = if (range != null) P.accentText else P.muted)
                    }
                }
            }
            SheetRow(Icons.Filled.RecordVoiceOver, "القارئ", audio.reciter?.label ?: "لم تختر قارئًا بعد") { onReciter() }
        }
    }
}

@Composable
private fun Modifier.verticalScrollIfNeeded() = this.verticalScroll(androidx.compose.foundation.rememberScrollState())

/** A plain sheet row: icon, title and a short line under it. */
@Composable
fun SheetRow(icon: ImageVector, title: String, sub: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = P.muted)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, color = P.text)
            sub?.let { Text(it, fontSize = 12.sp, color = P.muted) }
        }
    }
}

/**
 * A small floating bar, shown only while a recitation plays (in this surah or, for a range that crossed into it, another
 * one) or this surah's recitation downloads: what is sounding, waiting or paused, with pause/resume and stop; or how far
 * the download is, with cancel. Nothing is shown otherwise.
 */
@Composable
fun NowPlayingBar(audio: SurahAudio, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val p = audio.playing
    val job = audio.jobs.firstOrNull { it.active && it.surah == audio.surah }
    androidx.compose.animation.AnimatedVisibility(
        visible = p != null || job != null, modifier = modifier,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 }
    ) {
        // Keep the last content while it fades out
        var lastP by remember { mutableStateOf<QuranPlaying?>(null) }
        var lastJob by remember { mutableStateOf<AudioJob?>(null) }
        if (p != null || job != null) { lastP = p; lastJob = job }
        val sp = lastP
        val jb = lastJob
        if (sp == null && jb == null) return@AnimatedVisibility
        Row(
            Modifier.shadow(6.dp, CircleShape).clip(CircleShape).background(P.card).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (sp != null) {
                val place = when {
                    sp.ayah == WHOLE_SURAH -> "سورة ${SURAHS[sp.surah - 1].name} كاملة"
                    sp.surah != audio.surah || sp.range.crossesSurahs -> "${SURAHS[sp.surah - 1].name} · الآية ${Fmt.ar(sp.ayah)}"
                    else -> "الآية ${Fmt.ar(sp.ayah)}"
                }
                if (sp.waiting && !sp.paused) CircularProgressIndicator(modifier = Modifier.size(16.dp), color = P.accentText, trackColor = P.line, strokeWidth = 2.dp)
                else Icon(if (sp.paused) Icons.Filled.Pause else Icons.Filled.GraphicEq, null, Modifier.size(18.dp), tint = P.accentText)
                Text(
                    when { sp.paused -> "متوقفة: $place"; sp.waiting -> "بانتظار تحميل $place"; else -> "تلاوة $place" },
                    fontSize = 13.sp, color = P.text, maxLines = 1, modifier = Modifier.padding(start = 4.dp)
                )
                val pl = if (sp.paused) "متابعة التلاوة" else "إيقاف مؤقت"
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = pl) {
                    if (sp.paused) { if (!QuranAudioPlayer.resume(ctx)) Toast.makeText(ctx, "تعذّر متابعة التلاوة", Toast.LENGTH_SHORT).show() }
                    else QuranAudioPlayer.pause()
                }, contentAlignment = Alignment.Center) {
                    Icon(if (sp.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, pl, Modifier.size(20.dp), tint = P.accentText)
                }
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "إيقاف التلاوة") { QuranAudioPlayer.stop() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Stop, "إيقاف التلاوة", Modifier.size(20.dp), tint = P.accentText)
                }
            } else if (jb != null) {
                CircularProgressIndicator(progress = { if (jb.total > 0) jb.done.toFloat() / jb.total else 0f }, modifier = Modifier.size(16.dp), color = P.accentText, trackColor = P.line, strokeWidth = 2.dp)
                Text("جارٍ تحميل التلاوة ${Fmt.ar(if (jb.total > 0) jb.done * 100 / jb.total else 0)}٪", fontSize = 13.sp, color = P.text, modifier = Modifier.padding(start = 4.dp))
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "إلغاء التحميل") { QuranAudioDownloads.cancel(ctx, jb.name) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Close, "إلغاء التحميل", Modifier.size(20.dp), tint = P.accentText)
                }
            }
        }
    }
}

@Composable
private fun AudioIcon(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = label) { onClick() }, contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(22.dp), tint = if (on) P.accentText else P.muted)
    }
}

/** Choose the preferred reciter. The list comes from AlQuran Cloud (never bundled), so it needs a connection. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReciterSheet(store: Store, onPicked: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val current by store.quranReciter.collectAsState(initial = null)
    var list by remember { mutableStateOf<List<Reciter>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        failed = false
        list = withContext(Dispatchers.IO) { runCatching { com.muezzin.app.QuranAudioApi.recitations() }.getOrNull() }
        if (list == null) failed = true
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = P.card) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("القارئ المفضل للتحميل", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = P.text)
            Text("يُستخدم للتحميلات الجديدة فقط، وما حمّلته من قبل يبقى بصوت قارئه.", fontSize = 13.sp, color = P.muted)
            val l = list
            when {
                failed -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                    Text("تعذّر تحميل قائمة القرّاء. تحقق من الاتصال.", fontSize = 14.sp, color = P.danger, textAlign = TextAlign.Center)
                    TextButton(onClick = { attempt++ }) { Text("إعادة المحاولة", color = P.accentText, fontWeight = FontWeight.Bold) }
                }
                l == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = P.accentText) }
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                    items(l, key = { it.id }) { r ->
                        val sel = current?.id == r.id
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (sel) P.accent.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { scope.launch { store.setQuranReciter(r); onPicked() } }.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(r.label, fontSize = 16.sp, color = P.text, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                                Text(if (r.surahOnly) "بالسورة كاملة فقط" else "بالسورة أو بالآية", fontSize = 12.sp, color = P.muted)
                            }
                            if (sel) Icon(Icons.Filled.Check, "المختار", Modifier.size(20.dp), tint = P.accentText)
                        }
                    }
                }
            }
            Text("التلاوات من AlQuran Cloud (alquran.cloud)، وحقوقها لقرّائها.", fontSize = 11.sp, color = P.muted)
        }
    }
}

/** The Downloads tab of the Quran: recitations for offline listening, and Tafsir books for offline reading. */
@Composable
fun QuranDownloads(store: Store) {
    var part by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Segmented(listOf("التلاوات", "التفسير"), part, Modifier.fillMaxWidth(), height = 36.dp, background = P.card) { part = it }
        Spacer(Modifier.height(10.dp))
        if (part == 0) AudioDownloads(store) else TafsirLibrary(store)
    }
}

/** Recitations: preferred reciter, storage used, downloads in progress, and what is on the device. */
@Composable
private fun AudioDownloads(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val reciter by store.quranReciter.collectAsState(initial = null)
    val (lib, bytes) = rememberLibrary()
    val jobs = rememberJobs()
    val playing by QuranAudioPlayer.state.collectAsState()
    var picker by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var redownload by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val actions = rememberAudioActions(store)
    // Only show jobs that are running/waiting, or that failed (so the user sees why); successes appear in the list below
    val shownJobs = jobs.filter { it.active || it.state == WorkInfo.State.FAILED }.distinctBy { it.name }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "reciter") {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("القارئ المفضل للتحميل", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
                        Text(reciter?.label ?: "لم تختر قارئًا بعد", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = P.text)
                    }
                    TextButton(onClick = { picker = true }) { Text(if (reciter == null) "اختيار" else "تغيير", color = P.accentText, fontWeight = FontWeight.Bold) }
                }
                Text("المساحة المستخدمة: ${sizeText(bytes)}", fontSize = 13.sp, color = P.muted)
                Text("لتحميل تلاوة: افتح السورة واضغط على الصفحة ثم زر الاستماع، أو اضغط مطوّلًا على آية ثم زر التشغيل.", fontSize = 12.sp, color = P.muted)
            }
        }
        if (shownJobs.isNotEmpty()) {
            item(key = "h-jobs") { SectionLabel("جارٍ التحميل") }
            items(shownJobs, key = { "j" + it.name }) { j ->
                val name = lib?.firstOrNull { it.reciter.id == j.reciterId }?.reciter?.name ?: if (reciter?.id == j.reciterId) reciter?.name else null
                Panel(gap = 6.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(jobLabel(j), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = P.text)
                            name?.let { Text(it, fontSize = 12.sp, color = P.muted) }
                        }
                        if (j.state == WorkInfo.State.FAILED && j.error == "damaged") {
                            val r = lib?.firstOrNull { it.reciter.id == j.reciterId }?.reciter ?: reciter?.takeIf { it.id == j.reciterId }
                            if (r != null) TextButton(onClick = {
                                redownload = "إعادة تحميل الملفات التالفة من ${jobLabel(j)} بصوت ${r.name}؟ تُستبدل الملفات التالفة فقط." to {
                                    scope.launch(Dispatchers.IO) { QuranAudioDownloads.enqueue(ctx, r, j.surah, j.ayahs, replaceDamaged = true) }
                                }
                            }) { Text("إعادة تحميل التالف", color = P.accentText, fontWeight = FontWeight.Bold) }
                        } else if (j.state == WorkInfo.State.FAILED) {
                            TextButton(onClick = {
                                val r = lib?.firstOrNull { it.reciter.id == j.reciterId }?.reciter ?: reciter?.takeIf { it.id == j.reciterId }
                                if (r != null) scope.launch(Dispatchers.IO) { QuranAudioDownloads.enqueue(ctx, r, j.surah, j.ayahs) }
                                else actions.download(j.surah, j.ayahs)
                            }) { Text("إعادة المحاولة", color = P.accentText, fontWeight = FontWeight.Bold) }
                        } else Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "إلغاء التحميل") { QuranAudioDownloads.cancel(ctx, j.name) }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Close, "إلغاء التحميل", Modifier.size(20.dp), tint = P.muted)
                        }
                    }
                    if (j.state == WorkInfo.State.FAILED) Text(errorText(j.error), fontSize = 12.sp, color = P.danger)
                    else {
                        LinearProgressIndicator(progress = { if (j.total > 0) j.done.toFloat() / j.total else 0f }, modifier = Modifier.fillMaxWidth(), color = P.accentText, trackColor = P.line)
                        Text(
                            if (j.state == WorkInfo.State.RUNNING) "${Fmt.ar(j.done)} من ${Fmt.ar(j.total)}" else "في الانتظار (يبدأ عند توفر الاتصال)",
                            fontSize = 12.sp, color = P.muted
                        )
                    }
                }
            }
        }
        val l = lib
        if (l != null && l.isEmpty() && shownJobs.isEmpty()) item(key = "empty") {
            Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.DownloadDone, null, Modifier.size(44.dp), tint = P.muted)
                Text("لا توجد تلاوات محمّلة", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = P.text)
                Text("التلاوات المحمّلة تعمل بدون إنترنت.", fontSize = 14.sp, color = P.muted)
            }
        }
        l?.forEach { d ->
            val r = d.reciter
            item(key = "h-r${r.id}") {
                Text("بصوت ${r.label}${if (r.legacy) " (تحميل سابق)" else ""}  ·  ${sizeText(d.bytes)}", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            }
            items(d.fullSurahs, key = { "s${r.id}:$it" }) { s ->
                val all = d.playQueue(s)
                val on = playing?.let { it.reciterId == r.id && it.range == com.muezzin.app.PlayRange.surah(s) } == true
                DownloadRow(
                    "سورة ${SURAHS[s - 1].name}", "السورة كاملة - ${Fmt.ar(SURAHS[s - 1].ayahs)} آية", on,
                    onPlay = { if (on) QuranAudioPlayer.stop() else QuranAudioPlayer.play(ctx, r.id, s, all) },
                    onDelete = {
                        confirm = "حذف تلاوة سورة ${SURAHS[s - 1].name} بصوت ${r.name}؟" to {
                            if (playing?.let { it.reciterId == r.id && it.surah == s } == true) QuranAudioPlayer.stop()
                            scope.launch { withContext(Dispatchers.IO) { QuranAudioDownloads.library(ctx).deleteSurah(r.id, s) }; QuranAudioDownloads.changed() }
                        }
                    }
                )
            }
            items(d.singleAyahs, key = { "a${r.id}:${it.surah}:${it.ayah}" }) { ref: AyahRef ->
                val on = playing?.let { it.reciterId == r.id && it.range == com.muezzin.app.PlayRange.ayahs(ref.surah, ref.ayah..ref.ayah) } == true
                DownloadRow(
                    "سورة ${SURAHS[ref.surah - 1].name}", "الآية ${Fmt.ar(ref.ayah)}", on,
                    onPlay = { if (on) QuranAudioPlayer.stop() else QuranAudioPlayer.play(ctx, r.id, ref.surah, listOf(ref.ayah)) },
                    onDelete = {
                        confirm = "حذف تلاوة الآية ${Fmt.ar(ref.ayah)} من سورة ${SURAHS[ref.surah - 1].name}؟" to {
                            if (on) QuranAudioPlayer.stop()
                            scope.launch { withContext(Dispatchers.IO) { QuranAudioDownloads.library(ctx).deleteAyah(r.id, ref.surah, ref.ayah) }; QuranAudioDownloads.changed() }
                        }
                    }
                )
            }
        }
        // Damaged downloads: kept on the device, never deleted or replaced automatically. The user re-downloads or deletes.
        l?.forEach { d ->
            val r = d.reciter
            if (d.damaged.isNotEmpty()) {
                item(key = "h-d${r.id}") {
                    Text("ملفات تالفة بصوت ${r.label}", fontSize = 13.sp, color = P.danger, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                }
                items(d.damaged, key = { "d${r.id}:${it.surah}:${it.ayah}" }) { ref: AyahRef ->
                    Panel(gap = 4.dp) {
                        Text("سورة ${SURAHS[ref.surah - 1].name}: ${if (ref.ayah == WHOLE_SURAH) "السورة كاملة" else "الآية ${Fmt.ar(ref.ayah)}"}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = P.text)
                        Text("هذا الملف لا يعمل. لن يُحذف ولن يُعاد تحميله إلا بطلبك.", fontSize = 12.sp, color = P.muted)
                        Row {
                            val what = if (ref.ayah == WHOLE_SURAH) "سورة ${SURAHS[ref.surah - 1].name} كاملة" else "الآية ${Fmt.ar(ref.ayah)} من سورة ${SURAHS[ref.surah - 1].name}"
                            // A download from the earlier provider cannot be fetched again: it can only be kept or deleted
                            if (!r.legacy) TextButton(onClick = {
                                redownload = "إعادة تحميل $what بصوت ${r.name}؟ يُستبدل الملف التالف فقط." to {
                                    scope.launch(Dispatchers.IO) { QuranAudioDownloads.enqueue(ctx, r, ref.surah, if (ref.ayah == WHOLE_SURAH) null else ref.ayah..ref.ayah, replaceDamaged = true) }
                                }
                            }) { Text("إعادة التحميل", color = P.accentText, fontWeight = FontWeight.Bold) }
                            TextButton(onClick = {
                                confirm = "حذف ملف $what؟" to {
                                    scope.launch { withContext(Dispatchers.IO) { QuranAudioDownloads.library(ctx).deleteAyah(r.id, ref.surah, ref.ayah) }; QuranAudioDownloads.changed() }
                                }
                            }) { Text("حذف", color = P.danger, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
        item(key = "credit") {
            Text(
                "التلاوات مقدّمة من AlQuran Cloud (alquran.cloud)، وحقوقها لقرّائها، ويُذكر اسم القارئ مع كل تلاوة. تُحفظ داخل التطبيق فقط للاستماع الشخصي، وتبقى حتى تحذفها أنت.",
                fontSize = 11.sp, color = P.muted, modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
    if (picker) ReciterSheet(store, onPicked = { picker = false }, onDismiss = { picker = false })
    confirm?.let { (msg, run) ->
        AlertDialog(
            onDismissRequest = { confirm = null }, containerColor = P.card,
            title = { Text("حذف التلاوة") }, text = { Text(msg) },
            confirmButton = { TextButton(onClick = { run(); confirm = null }) { Text("حذف", color = P.danger, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("إلغاء", color = P.muted) } }
        )
    }
    redownload?.let { (msg, run) ->
        AlertDialog(
            onDismissRequest = { redownload = null }, containerColor = P.card,
            title = { Text("إعادة التحميل") }, text = { Text(msg) },
            confirmButton = { TextButton(onClick = { run(); redownload = null }) { Text("إعادة التحميل", color = P.accentText, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { redownload = null }) { Text("إلغاء", color = P.muted) } }
        )
    }
}

@Composable
private fun DownloadRow(title: String, sub: String, playing: Boolean, onPlay: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(P.card).padding(start = 4.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AudioIcon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (playing) "إيقاف" else "تشغيل", true, onPlay)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = P.text)
            Text(sub, fontSize = 13.sp, color = P.muted)
        }
        AudioIcon(Icons.Filled.Delete, "حذف", false, onDelete)
    }
}
