package com.muezzin.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clipToBounds
import com.muezzin.app.QuranBookmark
import com.muezzin.app.ShareText
import com.muezzin.app.Share
import com.muezzin.app.ShareOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.muezzin.app.AyahRangeBookmark
import com.muezzin.app.AyahRanges
import com.muezzin.app.AyahRef
import com.muezzin.app.QuranSelection
import androidx.activity.compose.BackHandler
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.Ayah
import com.muezzin.app.Fmt
import com.muezzin.app.JUZ_NAMES
import com.muezzin.app.Quran
import com.muezzin.app.QuranSearch
import com.muezzin.app.SURAHS
import com.muezzin.app.surahPageCount
import com.muezzin.app.Store
import com.muezzin.app.SurahText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val BASMALA = "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ"

/** First Quran screen with three tabs: the surahs (reading), the saved pages (bookmarks) and the downloads (recitations and Tafsir). */
@Composable
fun QuranHome(store: Store, tab: Int, onTab: (Int) -> Unit, onSearch: () -> Unit, onOpen: (Int) -> Unit, onOpenPage: (surah: Int, ayah: Int) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Box(Modifier.padding(top = 20.dp)) { PageHeader("المصحف الشريف", when (tab) { 0 -> "اختر السورة التي تريد قراءتها"; 1 -> "ما حفظته من صفحات وآيات"; else -> "التلاوات والتفاسير المحمّلة للاستخدام بدون إنترنت" }) }
        Spacer(Modifier.height(10.dp))
        SearchEntry("ابحث في القرآن الكريم", onClick = onSearch)
        Spacer(Modifier.height(10.dp))
        Segmented(listOf("المصحف", "المحفوظات", "التحميلات"), tab, Modifier.fillMaxWidth(), background = P.card, onSelect = onTab)
        Spacer(Modifier.height(12.dp))
        when (tab) {
            0 -> SurahList(store, onOpen)
            1 -> BookmarksList(store, onOpenPage)
            else -> QuranDownloads(store)
        }
    }
}

@Composable
private fun SurahList(store: Store, onOpen: (Int) -> Unit) {
    val last by store.quranLast.collectAsState(initial = null)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        last?.let { (sn, an) ->
            item {
                Panel(Modifier.padding(bottom = 12.dp).clickable { onOpen(sn) }) {
                    Text("تابع القراءة", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
                    Text("سورة ${SURAHS[sn - 1].name} - الآية ${Fmt.ar(an)}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = P.text)
                }
            }
        }
        item {
            Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
                SURAHS.forEachIndexed { i, s ->
                    if (i > 0) HorizontalDivider(color = P.line)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { onOpen(s.n) }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(P.card2), contentAlignment = Alignment.Center) {
                            Text(Fmt.ar(s.n), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = P.accentText)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("سورة ${s.name}", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = P.text)
                            Text("${Fmt.ar(s.ayahs)} آية", fontSize = 12.sp, color = P.muted)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The saved list, newest first, in two clearly separate groups: saved pages (Page Flip) and saved ayah ranges (Scroll).
 * A page opens in Page Flip view, a range opens in Scroll view at its first ayah. The X removes only that entry.
 */
@Composable
private fun BookmarksList(store: Store, onOpenPage: (Int, Int) -> Unit) {
    val ctx = LocalContext.current
    val marks by store.quranBookmarks.collectAsState(initial = null)
    val ranges by store.quranRanges.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val pageList = marks
    val rangeList = ranges
    when {
        pageList == null || rangeList == null -> Box(Modifier.fillMaxSize())
        pageList.isEmpty() && rangeList.isEmpty() -> Column(Modifier.fillMaxWidth().padding(top = 40.dp, start = 12.dp, end = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Filled.BookmarkBorder, null, Modifier.size(44.dp), tint = P.muted)
            Text("لا توجد محفوظات", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = P.text)
            Text("اضغط على الصفحة ثم زر الحفظ لحفظ الصفحة، أو اضغط مطوّلًا على آية لتحديدها ثم احفظها.", fontSize = 14.sp, color = P.muted, textAlign = TextAlign.Center)
        }
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (rangeList.isNotEmpty()) {
                item(key = "h-ranges") { Text("آيات محفوظة (وضع التمرير)", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold) }
                items(rangeList.asReversed(), key = { "r" + it.key }) { b ->
                    val s = SURAHS[b.surah - 1]
                    BookmarkRow(
                        Icons.Filled.FormatListNumbered, "سورة ${s.name}",
                        if (b.from == b.to) "الآية ${Fmt.ar(b.from)}" else "من الآية ${Fmt.ar(b.from)} إلى الآية ${Fmt.ar(b.to)}",
                        "فتح الآيات", onOpen = { scope.launch { store.setQuranScroll(true); onOpenPage(b.surah, b.from) } },
                        onRemove = { scope.launch { store.removeQuranRange(b) } }
                    )
                }
            }
            if (pageList.isNotEmpty()) {
                item(key = "h-pages") { Text("صفحات محفوظة (وضع قلب الصفحات)", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold) }
                items(pageList.asReversed(), key = { "p" + it.key }) { b ->
                    val s = SURAHS[b.surah - 1]
                    val place = remember(b) {
                        val data = Quran.load(ctx, s)
                        val pages = quranPages(data)
                        val i = pages.indexOfFirst { data.ayahs[it.first].num == b.ayah }.takeIf { it >= 0 } ?: pages.indexOfFirst { data.ayahs[it.last].num >= b.ayah }.coerceAtLeast(0)
                        "الصفحة ${Fmt.ar(i + 1)} من ${Fmt.ar(pages.size)} - من الآية ${Fmt.ar(b.ayah)}"
                    }
                    BookmarkRow(
                        Icons.Filled.Bookmark, "سورة ${s.name}", place, "فتح الصفحة",
                        onOpen = { scope.launch { store.setQuranScroll(false); onOpenPage(b.surah, b.ayah) } },
                        onRemove = { scope.launch { store.removeQuranBookmark(b) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun BookmarkRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, openLabel: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(P.card)
            .clickable(onClickLabel = openLabel) { onOpen() }.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(P.card2), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = P.accentText)
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = P.text)
            Text(sub, fontSize = 13.sp, color = P.muted)
        }
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "إزالة من المحفوظات") { onRemove() }, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Close, "إزالة من المحفوظات", Modifier.size(22.dp), tint = P.muted)
        }
    }
}

/** Builds the text of one page: the ayahs as they are, with the ayah number, sajda and hizb marks colored. */
private fun pageText(data: SurahText, ayahs: List<Ayah>, header: Boolean, size: Float, numColor: androidx.compose.ui.graphics.Color,
                     markColor: androidx.compose.ui.graphics.Color, sajdaColor: androidx.compose.ui.graphics.Color,
                     titleColor: androidx.compose.ui.graphics.Color, mutedColor: androidx.compose.ui.graphics.Color,
                     starts: MutableList<Int>? = null, marked: (Int) -> Boolean = { false },
                     markBg: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
                     selected: (Int) -> Boolean = { false },
                     selBg: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
                     now: Int? = null,
                     nowBg: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified): AnnotatedString = buildAnnotatedString {
    val centered = ParagraphStyle(textAlign = TextAlign.Center)
    if (header) {
        withStyle(centered) {
            withStyle(SpanStyle(fontSize = (size * 1.3f).sp, color = titleColor, fontWeight = FontWeight.Bold)) { append("سورة ${data.surah.name}") }
        }
        data.note?.let { n ->
            withStyle(centered) { withStyle(SpanStyle(fontSize = (size * 0.55f).sp, color = mutedColor)) { append(n) } }
        }
        if (data.basmala) withStyle(centered) { append(BASMALA) }
    }
    withStyle(ParagraphStyle(textAlign = TextAlign.Justify)) {
        ayahs.forEachIndexed { i, a ->
            if (i > 0) append(" ")
            starts?.add(length)
            if (a.hizbMark) {
                withStyle(SpanStyle(color = markColor, fontWeight = FontWeight.Bold, fontSize = (size * 1.15f).sp)) { append("۞") }
                append(" ")
            }
            val parts = a.text.split('۩')
            // The selection first, then the ayah being recited, then saved ranges
            val bg = if (selected(a.num)) SpanStyle(background = selBg) else if (a.num == now) SpanStyle(background = nowBg)
                else if (marked(a.num)) SpanStyle(background = markBg) else SpanStyle()
            withStyle(bg) {
                parts.forEachIndexed { k, part ->
                    append(part)
                    if (k < parts.lastIndex) withStyle(SpanStyle(color = sajdaColor, fontWeight = FontWeight.Bold)) { append("۩") }
                }
            }
            withStyle(SpanStyle(color = numColor, fontWeight = FontWeight.Bold)) { append(" \uFD3F${Fmt.ar(a.num)}\uFD3E") }
            if (a.sajda) withStyle(SpanStyle(color = sajdaColor, fontWeight = FontWeight.Bold, fontSize = (size * 0.7f).sp)) { append(" سجدة") }
        }
    }
}

/**
 * Splits the ayahs into exactly [pages] pages (fewer if there are fewer ayahs). Every page ends at the end of an ayah
 * and holds the same ayahs whatever the screen or font size: the split is balanced by text length only, so a bigger
 * font just makes the page scroll. [weights] is the text length of each ayah (the first one includes the surah header).
 */
private fun paginate(weights: List<Int>, pages: Int): List<IntRange> {
    val n = weights.size
    val k = pages.coerceIn(1, n)
    val pre = IntArray(n + 1).also { for (i in 0 until n) it[i + 1] = it[i] + weights[i] }
    val inf = Long.MAX_VALUE / 4
    val dp = Array(k + 1) { LongArray(n + 1) { inf } }
    val cut = Array(k + 1) { IntArray(n + 1) }
    dp[0][0] = 0
    for (p in 1..k) for (i in p..n) for (j in p - 1 until i) {
        if (dp[p - 1][j] >= inf) continue
        val w = (pre[i] - pre[j]).toLong()
        val c = dp[p - 1][j] + w * w
        if (c < dp[p][i]) { dp[p][i] = c; cut[p][i] = j }
    }
    val out = ArrayList<IntRange>()
    var i = n
    for (p in k downTo 1) { val j = cut[p][i]; out += j until i; i = j }
    return out.reversed()
}

/** The share item for one page: all its ayahs in order, exactly as stored, with their numbers. The page number is deliberately not shown. */
internal fun pageShareItem(data: SurahText, page: IntRange, pageNo: Int, pageCount: Int): com.muezzin.app.SearchItem =
    pagePartItem(data, pageSelection(data, page), 0, 1)

/** The page as a selection of its ayahs. */
internal fun pageSelection(data: SurahText, page: IntRange) =
    QuranSelection(AyahRef(data.surah.n, data.ayahs[page.first].num), AyahRef(data.surah.n, data.ayahs[page.last].num))

/** One image of a page share ([part] of the page's ayahs); numbered only when the page needs more than one image. */
internal fun pagePartItem(data: SurahText, part: QuranSelection, index: Int, of: Int): com.muezzin.app.SearchItem =
    part.item { data.ayahs }.copy(
        title = "سورة ${data.surah.name}",
        source = "الآيات ${Fmt.ar(part.lo.ayah)} - ${Fmt.ar(part.hi.ayah)}" + Share.partSuffix(index, of)
    )

/** One image of a selection share; numbered only when the selection needs more than one image. */
internal fun selectionPartItem(part: QuranSelection, index: Int, of: Int, ayahsOf: (Int) -> List<Ayah>): com.muezzin.app.SearchItem =
    part.item(ayahsOf).let { it.copy(source = it.source + Share.partSuffix(index, of)) }

/** The pages of a surah, as ayah index ranges. The same for everyone: it depends only on the text, never on the screen or font. */
internal fun quranPages(data: SurahText): List<IntRange> {
    val w = data.ayahs.mapIndexed { i, ay -> ay.text.length + 6 + (if (i == 0) 60 + (data.note?.length ?: 0) else 0) }
    return paginate(w, surahPageCount(data.surah.n))
}

/**
 * Long press on the text finds the ayah under the finger (from where each ayah starts in the text) and hands its index to [onAyah];
 * a tap hands the ayah's index (or -1 off the ayahs, e.g. on the surah title) to [onTap].
 * While the finger is held (after a short moment, so a plain scroll never flashes) only that ayah is highlighted behind the text;
 * the highlight fades out when the finger lifts or the touch turns into a scroll.
 */
@Composable
private fun Modifier.onAyahLongPress(key: Any, layout: () -> TextLayoutResult?, starts: List<Int>, onTap: (Int) -> Unit, onAyah: (Int) -> Unit): Modifier {
    val tapNow by rememberUpdatedState(onTap)
    val pressNow by rememberUpdatedState(onAyah)
    var pressed by remember(key) { mutableIntStateOf(-1) }
    var shown by remember(key) { mutableIntStateOf(-1) } // keeps the same ayah while fading out
    val alpha by animateFloatAsState(if (pressed >= 0) 1f else 0f, tween(180), label = "ayahPress")
    val color = P.accent
    fun ayahAt(pos: androidx.compose.ui.geometry.Offset): Int {
        val l = layout() ?: return -1
        val off = l.getOffsetForPosition(pos)
        if (starts.isEmpty() || off < starts[0]) return -1 // the surah title, not an ayah
        return starts.binarySearch(off).let { if (it >= 0) it else -it - 2 }.coerceIn(0, starts.lastIndex)
    }
    return this.drawBehind {
        val l = layout()
        if (l != null && alpha > 0f && shown in starts.indices) {
            val end = if (shown + 1 < starts.size) starts[shown + 1] else l.layoutInput.text.length
            drawPath(l.getPathForRange(starts[shown], end), color.copy(alpha = 0.22f * alpha))
        }
    }.pointerInput(key) {
        detectTapGestures(
            onPress = { pos ->
                val k = ayahAt(pos)
                if (k >= 0) coroutineScope {
                    val show = launch { delay(140); shown = k; pressed = k }
                    try { tryAwaitRelease() } finally { show.cancel(); pressed = -1 }
                }
            },
            onLongPress = { pos -> ayahAt(pos).takeIf { it >= 0 }?.let { pressNow(it) } },
            onTap = { pos -> tapNow(ayahAt(pos)) }
        )
    }
}

/** Where the selected ayahs sit on screen, measured from the text that shows them (a page, or the whole surah in scroll mode). */
private class SelProbe {
    var coords: androidx.compose.ui.layout.LayoutCoordinates? = null
    var layout: () -> TextLayoutResult? = { null }
    var starts: List<Int> = emptyList()
    var base = 0 // index in the surah of the text's first ayah
}

/**
 * Surah reader, built as a quiet mushaf: the page takes the screen, with only the surah, juz and page number in small text.
 * A tap on the page shows a small toolbar (back, bookmark, listen, more); a long press selects ayahs and shows the
 * floating ayah actions around the selection; listening destinations and reading options live in bottom sheets.
 * Swipe between pages (or scroll the whole surah). The text size can be changed and the place is remembered.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuranReader(surahNo: Int, store: Store, appScale: Float, onOpen: (Int) -> Unit, startAt: Int? = null,
                incoming: QuranSelection? = null, onSelection: (QuranSelection?) -> Unit = {}, back: () -> Unit) {
    val ctx = LocalContext.current
    val surah = SURAHS[surahNo - 1]
    val data = remember(surahNo) { Quran.load(ctx, surah) }
    val size by store.quranTextSize.collectAsState(initial = com.muezzin.app.QURAN_SIZE_DEFAULT)
    val scope = rememberCoroutineScope()
    val scrollMode by store.quranScroll.collectAsState(initial = true)
    var startAyah by remember(surahNo) { mutableStateOf<Int?>(null) }
    LaunchedEffect(surahNo) { startAyah = startAt ?: store.quranLast.first()?.takeIf { it.first == surahNo }?.second ?: 1 }
    val marks by store.quranBookmarks.collectAsState(initial = emptyList())
    val ranges by store.quranRanges.collectAsState(initial = emptyList())
    var rangeSheet by remember(surahNo) { mutableStateOf(false) }
    val markBg = P.accent.copy(alpha = 0.18f)
    val surahRanges = remember(ranges, surahNo) { ranges.filter { it.surah == surahNo } }
    val selBg = P.accent.copy(alpha = 0.42f)
    val shareSt = shareStyle()
    var sharing by remember { mutableStateOf(false) }
    val audio = rememberSurahAudio(store, surahNo)
    // The ayah being recited in this surah (none for a whole-surah file): highlighted, and the page follows it
    val nowPlaying = audio.playing
    val nowAyah = nowPlaying?.takeIf { it.surah == surahNo && it.ayah != com.muezzin.app.WHOLE_SURAH }?.ayah
    val nowBg = P.ok.copy(alpha = 0.22f)
    // When a recitation that was in this surah moves on to the next one, the reader moves with it
    var lastPlayingSurah by remember(surahNo) { mutableStateOf(nowPlaying?.surah) }
    LaunchedEffect(nowPlaying?.surah) {
        val s = nowPlaying?.surah
        if (s != null && s != surahNo && lastPlayingSurah == surahNo && nowPlaying.range.crossesSurahs) { onSelection(null); onOpen(s) }
        lastPlayingSurah = s
    }
    // Where every juz and quarter starts (read once, off the main thread) for the listening destinations
    val quranMarks by produceState<com.muezzin.app.QuranMarks?>(null) { value = withContext(Dispatchers.IO) { runCatching { com.muezzin.app.QuranMarks.load(ctx) }.getOrNull() } }
    // Progressive disclosure: the toolbar shows on a tap and hides by itself; the sheets open from it or from the ayah actions
    var chrome by remember(surahNo) { mutableStateOf(false) }
    var listenSheet by remember(surahNo) { mutableStateOf(false) }
    var moreSheet by remember(surahNo) { mutableStateOf(false) }
    var reciterSheet by remember { mutableStateOf(false) }
    // One surah only: a selection left over from another surah is dropped the moment this surah opens (compared by surah number)
    val selection = incoming?.forSurah(surahNo)
    LaunchedEffect(surahNo, incoming) { if (incoming != null && selection == null) onSelection(null) }
    val selNow by rememberUpdatedState(selection)
    LaunchedEffect(selection != null) { if (selection != null) chrome = false }
    LaunchedEffect(chrome, listenSheet, moreSheet) { if (chrome && !listenSheet && !moreSheet) { delay(6000); chrome = false } }
    // Long press starts a selection; while one is active, a long press or a tap moves its free end (range = anchor..pressed, in Quran order)
    fun pick(ayahNum: Int, isLong: Boolean) {
        val ref = AyahRef(surahNo, ayahNum)
        val cur = selNow
        if (cur == null) { if (isLong) onSelection(QuranSelection(ref, ref)) } else onSelection(cur.extendTo(ref))
    }
    // A tap: on an ayah while selecting it extends the selection; otherwise it shows or hides the toolbar
    fun tap(ayahNum: Int?) {
        if (selNow != null) { if (ayahNum != null) pick(ayahNum, false) } else chrome = !chrome
    }
    val selSig = selection?.let { listOf(it.lo, it.hi) }
    val isSel: (Int) -> Boolean = { n -> selection?.contains(AyahRef(surahNo, n)) == true }
    BackHandler(enabled = selection != null) { onSelection(null) }
    // The Tafsir sheet for the first selected ayah (read from the device; it can step to neighbouring ayahs)
    var tafsirFor by remember(surahNo) { mutableStateOf<AyahRef?>(null) }
    tafsirFor?.let { TafsirSheet(store, it) { tafsirFor = null } }
    val start = startAyah ?: return Box(Modifier.fillMaxSize())

    val density = LocalDensity.current
    val numC = P.accentText
    val markC = P.ok
    val sajdaC = P.danger
    val titleC = P.accentText
    val mutedC = P.muted
    val sz = size / appScale
    val style = TextStyle(
        fontSize = sz.sp, lineHeight = (sz * 1.9f).sp, fontFamily = FontFamily.Serif, color = P.text,
        textDirection = TextDirection.Rtl, textAlign = TextAlign.Justify
    )

    val padH = 20.dp
    val padV = 10.dp
    var area by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var curAyah by remember(surahNo) { mutableIntStateOf(start) }
    var pageNo by remember { mutableIntStateOf(0) }
    var juz by remember(surahNo) { mutableIntStateOf(surah.startJuz) }
    val allPages = remember(surahNo) { quranPages(data) }
    // The page on screen: the pager's page, or in scroll mode the page holding the ayah at the top
    val shownPage = (if (scrollMode) allPages.indexOfFirst { data.ayahs[it.last].num >= curAyah } else pageNo).coerceIn(0, allPages.lastIndex)
    // Bookmark state: Page Flip = the page on screen is saved; Scroll = the ayah on screen is inside a saved range
    val pageMark = QuranBookmark(surahNo, data.ayahs[allPages[pageNo.coerceIn(0, allPages.lastIndex)].first].num)
    val bookmarked = if (scrollMode) AyahRanges.isMarked(surahRanges, surahNo, curAyah) else pageMark in marks
    // Where the selection is drawn, for placing the ayah actions next to it
    val probes = remember(surahNo) { HashMap<Int, SelProbe>() }
    var posTick by remember { mutableIntStateOf(0) }
    var boxCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    fun Modifier.probe(key: Int, base: Int, starts: List<Int>, layout: () -> TextLayoutResult?) = this.onGloballyPositioned { c ->
        probes.getOrPut(key) { SelProbe() }.also { it.coords = c; it.layout = layout; it.starts = starts; it.base = base }
        posTick++
    }

    fun sharePage() {
        // The whole page on screen as one image (independent of any selection): every ayah of the page, in order
        if (!sharing) scope.launch {
            sharing = true
            try {
                val page = allPages[shownPage]
                val outcome = Share.shareImages(ctx, shareSt) {
                    Share.quranParts(pageSelection(data, page), { data.ayahs }, shareSt) { part, k, of -> pagePartItem(data, part, k, of) }
                }
                if (outcome == ShareOutcome.FAILED) android.widget.Toast.makeText(ctx, "تعذّرت مشاركة الصورة", android.widget.Toast.LENGTH_SHORT).show()
            } finally { sharing = false }
        }
    }
    fun toggleBookmark() {
        if (scrollMode) rangeSheet = true
        else scope.launch { if (pageMark in marks) store.removeQuranBookmark(pageMark) else store.addQuranBookmark(pageMark) }
    }
    val nextSurah: (@Composable () -> Unit)? = if (surahNo < 114) {
        {
            Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                TextButton(onClick = { onSelection(null); onOpen(surahNo + 1) }) {
                    Text("السورة التالية: ${SURAHS[surahNo].name}", fontSize = 14.sp, color = P.accentText, fontWeight = FontWeight.Bold)
                }
            }
        }
    } else null

    Column(Modifier.fillMaxSize()) {
        // Top line: quiet place information, the toolbar after a tap, or what is selected
        val headerState = when { selection != null -> 2; chrome -> 1; else -> 0 }
        androidx.compose.animation.AnimatedContent(
            headerState, label = "readerHeader",
            transitionSpec = { androidx.compose.animation.fadeIn(tween(180)) togetherWith androidx.compose.animation.fadeOut(tween(120)) },
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { st ->
            when (st) {
                2 -> {
                    val sel = selNow ?: return@AnimatedContent
                    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.Center) {
                        Text(sel.label(), fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text("اضغط آية أخرى لمدّ التحديد", fontSize = 11.sp, color = P.muted, maxLines = 1)
                    }
                }
                1 -> Row(
                    Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 4.dp).shadow(4.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp)).background(P.card),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReaderIcon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") { onSelection(null); back() }
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text("سورة ${surah.name}", fontSize = 15.sp, color = P.text, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text("الجزء ${JUZ_NAMES[juz - 1]}", fontSize = 11.sp, color = P.muted, maxLines = 1)
                    }
                    ReaderIcon(
                        if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        if (scrollMode) "حفظ آيات من السورة" else if (bookmarked) "إزالة الصفحة من المحفوظات" else "حفظ الصفحة",
                        tint = if (bookmarked) P.accentText else P.muted
                    ) { toggleBookmark() }
                    ReaderIcon(Icons.Filled.Headphones, "الاستماع") { listenSheet = true }
                    ReaderIcon(Icons.Filled.MoreVert, "المزيد") { moreSheet = true }
                }
                else -> Row(
                    Modifier.fillMaxSize().clickable(onClickLabel = "إظهار الأدوات", indication = null, interactionSource = null) { chrome = true }.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("سورة ${surah.name}", fontSize = 12.sp, color = P.muted, modifier = Modifier.weight(1f))
                    Text("الجزء ${JUZ_NAMES[juz - 1]}", fontSize = 12.sp, color = P.muted)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { area = it }.onGloballyPositioned { boxCoords = it }) {
            if (area.width > 0 && area.height > 0) key(area, scrollMode) {
                val pages = allPages
                val initial = pages.indexOfFirst { r -> r.last + 1 >= curAyah }.coerceAtLeast(0)
                // A tap on the margins (outside the text) also shows or hides the toolbar
                val tapMargins = Modifier.pointerInput(Unit) { detectTapGestures(onTap = { tap(null) }) }
                if (!scrollMode) {
                    val pager = rememberPagerState(initialPage = initial) { pages.size }
                    // Follow the page the user is on; remember its first ayah
                    LaunchedEffect(pager, pages) {
                        snapshotFlow { pager.currentPage }.collect { p ->
                            pageNo = p
                            pages.getOrNull(p)?.let { juz = data.ayahs[it.first].juz }
                        }
                    }
                    LaunchedEffect(pager, pages) {
                        snapshotFlow { pager.settledPage }.collect { p ->
                            pages.getOrNull(p)?.let { curAyah = data.ayahs[it.first].num; store.setQuranLast(surahNo, curAyah) }
                        }
                    }
                    // With the recitation, turn to the page of the ayah being recited
                    LaunchedEffect(pager, nowAyah) {
                        val a = nowAyah ?: return@LaunchedEffect
                        val p = pages.indexOfFirst { data.ayahs[it.first].num <= a && a <= data.ayahs[it.last].num }
                        if (p >= 0 && p != pager.currentPage && !pager.isScrollInProgress) pager.animateScrollToPage(p)
                    }
                    HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { it }) { i ->
                        val r = pages[i]
                        val starts = remember(i, sz, numC, markC, sajdaC, titleC, mutedC) { ArrayList<Int>() }
                        val nowK = nowAyah?.let { a -> (r.first..r.last).firstOrNull { data.ayahs[it].num == a }?.minus(r.first) }
                        val nowHere = nowK?.let { nowAyah }
                        val txt = remember(i, sz, numC, markC, sajdaC, titleC, mutedC, selSig, nowHere, nowBg) {
                            starts.clear()
                            pageText(data, data.ayahs.subList(r.first, r.last + 1), i == 0, sz, numC, markC, sajdaC, titleC, mutedC, starts, selected = isSel, selBg = selBg, now = nowHere, nowBg = nowBg)
                        }
                        var lay by remember(txt) { mutableStateOf<TextLayoutResult?>(null) }
                        val pageScroll = rememberScrollState()
                        FollowAyah(pageScroll, lay, starts, nowK, area.height)
                        Column(Modifier.fillMaxSize().then(tapMargins).verticalScroll(pageScroll).padding(horizontal = padH, vertical = padV)) {
                            Text(
                                txt, style = style, onTextLayout = { lay = it; posTick++ },
                                modifier = Modifier.probe(i, r.first, starts) { lay }
                                    .onAyahLongPress(txt, { lay }, starts, onTap = { k -> tap(if (k >= 0) data.ayahs[r.first + k].num else null) }) { k -> pick(data.ayahs[r.first + k].num, true) }
                            )
                            if (i == pages.lastIndex) nextSurah?.invoke()
                        }
                    }
                } else {
                    // Scroll mode: the whole surah as one continuous text; the place is found from the scroll position
                    val starts = remember(surahNo) { ArrayList<Int>() }
                    val full = remember(surahNo, sz, numC, markC, sajdaC, titleC, mutedC, surahRanges, selSig, nowAyah, nowBg) {
                        starts.clear()
                        pageText(data, data.ayahs, true, sz, numC, markC, sajdaC, titleC, mutedC, starts, { AyahRanges.isMarked(surahRanges, surahNo, it) }, markBg, isSel, selBg, nowAyah, nowBg)
                    }
                    val scroll = rememberScrollState()
                    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
                    var restored by remember(surahNo) { mutableStateOf(false) }
                    val startIdx = data.ayahs.indexOfFirst { it.num >= curAyah }.coerceAtLeast(0)
                    // With the recitation, keep the ayah being recited on screen
                    FollowAyah(scroll, layout?.takeIf { restored }, starts, nowAyah?.let { a -> data.ayahs.indexOfFirst { it.num == a }.takeIf { it >= 0 } }, area.height)
                    LaunchedEffect(layout) {
                        val l = layout ?: return@LaunchedEffect
                        if (!restored) {
                            restored = true
                            val off = starts.getOrNull(startIdx) ?: 0
                            scroll.scrollTo(l.getLineTop(l.getLineForOffset(off)).toInt())
                        }
                    }
                    LaunchedEffect(layout) {
                        snapshotFlow { scroll.value }.collect { v ->
                            val l = layout ?: return@collect
                            if (!restored) return@collect
                            val off = l.getLineStart(l.getLineForVerticalPosition(v.toFloat()))
                            var idx = starts.binarySearch(off).let { if (it >= 0) it else -it - 2 }.coerceIn(0, data.ayahs.lastIndex)
                            if (v == 0) idx = 0
                            juz = data.ayahs[idx].juz
                            curAyah = data.ayahs[idx].num
                            store.setQuranLast(surahNo, curAyah)
                        }
                    }
                    Column(Modifier.fillMaxSize().then(tapMargins).verticalScroll(scroll).padding(horizontal = padH, vertical = padV)) {
                        Text(
                            full, style = style, onTextLayout = { layout = it; posTick++ },
                            modifier = Modifier.probe(-1, 0, starts) { layout }
                                .onAyahLongPress(full, { layout }, starts, onTap = { k -> tap(if (k >= 0) data.ayahs[k].num else null) }) { k -> pick(data.ayahs[k].num, true) }
                        )
                        nextSurah?.invoke()
                    }
                }
            }

            // The selection's box on screen (null when it is not on the text shown)
            val selRect: androidx.compose.ui.geometry.Rect? = run {
                posTick // re-measured whenever the text moves or is laid out again
                val sel = selection ?: return@run null
                val pr = probes[if (scrollMode) -1 else pageNo] ?: return@run null
                val c = pr.coords?.takeIf { it.isAttached } ?: return@run null
                val b = boxCoords?.takeIf { it.isAttached } ?: return@run null
                val l = pr.layout() ?: return@run null
                val ks = pr.starts.indices.filter { k -> data.ayahs.getOrNull(pr.base + k)?.num?.let { sel.contains(AyahRef(surahNo, it)) } == true }
                if (ks.isEmpty()) return@run null
                val endOff = if (ks.last() + 1 < pr.starts.size) pr.starts[ks.last() + 1] else l.layoutInput.text.length
                val r = runCatching { l.getPathForRange(pr.starts[ks.first()], endOff).getBounds() }.getOrNull() ?: return@run null
                androidx.compose.ui.geometry.Rect(b.localPositionOf(c, r.topLeft), r.size)
            }
            var lastSel by remember { mutableStateOf<QuranSelection?>(null) }
            if (selection != null) lastSel = selection
            val shownSel = selection ?: lastSel
            AyahActions(
                visible = selection != null, anchor = selRect, area = area, modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft),
                actions = shownSel?.let { sel ->
                    val range = sel.lo.ayah..sel.hi.ayah
                    val what = if (sel.count == 1) "الآية" else "الآيات"
                    val playRange = com.muezzin.app.PlayRange.ayahs(surahNo, range)
                    val st = audio.status(playRange)
                    val saved = com.muezzin.app.AyahRangeBookmark(surahNo, range.first, range.last) in surahRanges
                    listOf(
                        RadialAction(audioStatusLabel(st, what), { AudioStatusIcon(st, P.on) }) { audio.toggle(playRange) },
                        RadialAction(if (saved) "إزالة $what من المحفوظات" else "حفظ $what", { Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, null, tint = P.on) }) {
                            scope.launch {
                                val b = com.muezzin.app.AyahRangeBookmark(surahNo, range.first, range.last)
                                if (saved) store.removeQuranRange(b) else store.addQuranRange(b)
                                android.widget.Toast.makeText(ctx, if (saved) "أُزيلت من المحفوظات" else "حُفظت في المحفوظات", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        RadialAction("تفسير", { Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = P.on) }) { tafsirFor = sel.lo },
                        RadialAction("نسخ", { Icon(Icons.Filled.ContentCopy, null, tint = P.on) }) {
                            scope.launch {
                                val text = withContext(Dispatchers.Default) { ShareText.of(sel.item { Quran.load(ctx, SURAHS[it - 1]).ayahs }) }
                                (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                                    .setPrimaryClip(android.content.ClipData.newPlainText(sel.label(), text))
                                android.widget.Toast.makeText(ctx, "تم نسخ الآيات", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        RadialAction("مشاركة كصورة", { Icon(Icons.Filled.Share, null, tint = P.on) }) {
                            // Straight to the system share sheet with the image: no options dialog in between
                            if (!sharing) scope.launch {
                                sharing = true
                                try {
                                    val ayahsOf = { n: Int -> Quran.load(ctx, SURAHS[n - 1]).ayahs }
                                    val outcome = Share.shareImages(ctx, shareSt) {
                                        Share.quranParts(sel, ayahsOf, shareSt) { part, i, of -> selectionPartItem(part, i, of, ayahsOf) }
                                    }
                                    if (outcome == ShareOutcome.FAILED) android.widget.Toast.makeText(ctx, "تعذّرت مشاركة الصورة", android.widget.Toast.LENGTH_SHORT).show()
                                } finally { sharing = false }
                            }
                        },
                        RadialAction("خيارات الاستماع", { Icon(Icons.Filled.Headphones, null, tint = P.on) }) { listenSheet = true }
                    )
                } ?: emptyList(),
                onClose = { onSelection(null) }
            )
            NowPlayingBar(audio, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
        }
        // Bottom line: only the page number, small
        Text(
            "${Fmt.ar(shownPage + 1)} / ${Fmt.ar(allPages.size)}", fontSize = 12.sp, color = P.muted, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        )
    }
    if (rangeSheet && scrollMode) RangeSheet(
        surahNo, surah.ayahs, if (curAyah <= 1) 1 else curAyah, if (curAyah <= 1) surah.ayahs else curAyah, surahRanges,
        onSave = { r -> scope.launch { store.addQuranRange(r) } },
        onRemove = { r -> scope.launch { store.removeQuranRange(r) } },
        onDismiss = { rangeSheet = false }
    )
    if (listenSheet) {
        val sel = selection
        val at = sel?.lo?.ayah ?: curAyah
        val targets = remember(surahNo, at, sel, quranMarks) { com.muezzin.app.ListenTargets.around(data, allPages, at, sel?.let { it.lo.ayah..it.hi.ayah }, quranMarks) }
        ListenSheet(audio, targets, at, onReciter = { listenSheet = false; reciterSheet = true }, onDismiss = { listenSheet = false })
    }
    if (reciterSheet) ReciterSheet(store, onPicked = { reciterSheet = false }, onDismiss = { reciterSheet = false })
    if (moreSheet) ReaderOptionsSheet(
        size = size, scrollMode = scrollMode,
        onSize = { scope.launch { store.setQuranTextSize(it) } },
        onMode = { rangeSheet = false; scope.launch { store.setQuranScroll(it) } },
        onShare = { moreSheet = false; sharePage() },
        next = if (surahNo < 114) SURAHS[surahNo].name else null,
        onNext = { moreSheet = false; onSelection(null); onOpen(surahNo + 1) },
        onDismiss = { moreSheet = false }
    )
}

@Composable
private fun ReaderIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: androidx.compose.ui.graphics.Color = P.muted, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(24.dp), tint = tint)
    }
}

/**
 * Keeps ayah [k] of a text (its index in [starts]) on screen while it is recited: when it is above or below what [scroll]
 * shows, the text scrolls so the ayah sits near the top. Nothing happens when no ayah is given.
 */
@Composable
private fun FollowAyah(scroll: androidx.compose.foundation.ScrollState, layout: TextLayoutResult?, starts: List<Int>, k: Int?, viewport: Int) {
    LaunchedEffect(k, layout) {
        val l = layout ?: return@LaunchedEffect
        val i = k?.takeIf { it in starts.indices } ?: return@LaunchedEffect
        val end = ((if (i + 1 < starts.size) starts[i + 1] else l.layoutInput.text.length) - 1).coerceAtLeast(starts[i])
        val top = l.getLineTop(l.getLineForOffset(starts[i])).toInt()
        val bottom = l.getLineBottom(l.getLineForOffset(end)).toInt()
        if (top < scroll.value || bottom > scroll.value + viewport) scroll.animateScrollTo((top - viewport / 6).coerceAtLeast(0))
    }
}

/** Reading options, out of the way: text size, the view (pages or scroll), sharing the page, and the next surah. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderOptionsSheet(size: Int, scrollMode: Boolean, onSize: (Int) -> Unit, onMode: (Boolean) -> Unit, onShare: () -> Unit,
                               next: String?, onNext: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = P.card) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text("خيارات القراءة", fontSize = 15.sp, color = P.muted, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FormatSize, null, Modifier.size(24.dp), tint = P.muted)
                Text("حجم الخط", fontSize = 17.sp, color = P.text, modifier = Modifier.weight(1f).padding(start = 16.dp))
                ReaderIcon(Icons.Filled.Remove, "تصغير الخط") { onSize(size - 2) }
                Text(Fmt.ar(size), fontSize = 15.sp, color = P.text, textAlign = TextAlign.Center, modifier = Modifier.width(36.dp))
                ReaderIcon(Icons.Filled.Add, "تكبير الخط") { onSize(size + 2) }
            }
            Segmented(
                listOf("قلب الصفحات", "تمرير"), if (scrollMode) 1 else 0, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                background = P.card2, icons = listOf(Icons.AutoMirrored.Filled.MenuBook, Icons.Filled.SwapVert)
            ) { onMode(it == 1) }
            SheetRow(Icons.Filled.Share, "مشاركة الصفحة كصورة", onClick = onShare)
            if (next != null) SheetRow(Icons.AutoMirrored.Filled.ArrowForward, "السورة التالية", "سورة $next", onClick = onNext)
        }
    }
}

/** One button of the floating ayah actions. */
private class RadialAction(val label: String, val icon: @Composable () -> Unit, val onClick: () -> Unit)

/**
 * The floating ayah actions: round buttons in a ring around a close button, shown only while ayahs are selected.
 * Placed above the selection when there is room (over text already read), otherwise below it, and never off screen.
 * The ring opens out from its centre; the close button (or back) ends the selection.
 */
@Composable
private fun AyahActions(modifier: Modifier, visible: Boolean, anchor: androidx.compose.ui.geometry.Rect?, area: androidx.compose.ui.unit.IntSize,
                        actions: List<RadialAction>, onClose: () -> Unit) {
    val density = LocalDensity.current
    val btn = 48.dp
    val radius = 66.dp
    val side = radius * 2 + btn
    val sidePx = with(density) { side.toPx() }
    val gap = with(density) { 6.dp.toPx() }
    val margin = with(density) { 8.dp.toPx() }
    val w = area.width.toFloat(); val h = area.height.toFloat()
    val half = sidePx / 2
    val onScreen = anchor != null && anchor.bottom > 0f && anchor.top < h
    val cx = if (onScreen) anchor!!.center.x.coerceIn(half + margin, (w - half - margin).coerceAtLeast(half + margin)) else w / 2
    val cy = when {
        !onScreen -> h - half - margin
        anchor!!.top - gap - sidePx >= margin -> anchor.top - gap - half
        anchor.bottom + gap + sidePx <= h - margin -> anchor.bottom + gap + half
        else -> h - half - margin
    }
    val target = IntOffset((cx - half).roundToInt(), (cy - half).roundToInt())
    androidx.compose.animation.AnimatedVisibility(
        visible = visible && actions.isNotEmpty(), modifier = modifier,
        enter = androidx.compose.animation.fadeIn(tween(150)),
        exit = androidx.compose.animation.fadeOut(tween(150)) + androidx.compose.animation.scaleOut(targetScale = 0.6f)
    ) {
        val pos by androidx.compose.animation.core.animateIntOffsetAsState(target, spring(stiffness = 500f), label = "ayahActionsPos")
        val open = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(Unit) { open.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 420f)) }
        Box(Modifier.absoluteOffset { pos }.size(side), contentAlignment = Alignment.Center) {
            val n = actions.size
            actions.forEachIndexed { i, a ->
                val angle = Math.toRadians(-90.0 + i * 360.0 / n)
                val rPx = with(density) { radius.toPx() } * open.value
                RoundAction(
                    a.label, Modifier.absoluteOffset { IntOffset((kotlin.math.cos(angle) * rPx).roundToInt(), (kotlin.math.sin(angle) * rPx).roundToInt()) }
                        .graphicsLayer { alpha = open.value.coerceIn(0f, 1f); scaleX = 0.5f + 0.5f * open.value; scaleY = scaleX },
                    onClick = a.onClick
                ) { a.icon() }
            }
            RoundAction("إلغاء التحديد", Modifier, onClick = onClose) { Icon(Icons.Filled.Close, null, tint = P.on) }
        }
    }
}

@Composable
private fun RoundAction(label: String, modifier: Modifier, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Box(
        modifier.size(48.dp).shadow(5.dp, CircleShape).clip(CircleShape).background(P.accent)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { icon() }
}

/**
 * Scroll view: choose the ayahs to save as a range of this surah. Both fields are checked against the surah's real ayah count,
 * the same range is never saved twice (and the sheet says so), and the ranges already saved for this surah are listed to remove.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RangeSheet(
    surahNo: Int, ayahCount: Int, initFrom: Int, initTo: Int, saved: List<AyahRangeBookmark>,
    onSave: (AyahRangeBookmark) -> Unit, onRemove: (AyahRangeBookmark) -> Unit, onDismiss: () -> Unit
) {
    var from by remember { mutableStateOf(initFrom.toString()) }
    var to by remember { mutableStateOf(initTo.toString()) }
    val (range, problem) = AyahRanges.validate(surahNo, from, to)
    val duplicate = range != null && range in saved
    var touched by remember { mutableStateOf(false) }
    val digits = { t: String -> t.filter { it in '0'..'9' }.take(3) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = P.card) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("حفظ آيات من سورة ${SURAHS[surahNo - 1].name}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = P.text)
            Text("السورة فيها ${Fmt.ar(ayahCount)} آية", fontSize = 13.sp, color = P.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Triple("من آية", from, { v: String -> from = digits(v); touched = true }), Triple("إلى آية", to, { v: String -> to = digits(v); touched = true })).forEach { (label, value, set) ->
                    OutlinedTextField(
                        value = value, onValueChange = set, label = { Text(label) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                        isError = problem != null && touched
                    )
                }
            }
            val msg = when {
                problem != null && touched -> problem.message
                duplicate -> "هذه الآيات محفوظة بالفعل"
                else -> null
            }
            if (msg != null) Text(msg, fontSize = 13.sp, color = if (duplicate && problem == null) P.accentText else P.danger, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("إلغاء", color = P.muted) }
                Spacer(Modifier.weight(1f))
                TextButton(enabled = range != null && !duplicate, onClick = { range?.let { onSave(it); onDismiss() } }) {
                    Text("حفظ", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (range != null && !duplicate) P.accentText else P.muted)
                }
            }
            if (saved.isNotEmpty()) {
                HorizontalDivider(color = P.line)
                Text("المحفوظ من هذه السورة", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
                saved.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (r.from == r.to) "الآية ${Fmt.ar(r.from)}" else "من الآية ${Fmt.ar(r.from)} إلى الآية ${Fmt.ar(r.to)}",
                            fontSize = 15.sp, color = P.text, modifier = Modifier.weight(1f)
                        )
                        Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "إزالة من المحفوظات") { onRemove(r) }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Close, "إزالة من المحفوظات", Modifier.size(22.dp), tint = P.muted)
                        }
                    }
                }
            }
        }
    }
}
