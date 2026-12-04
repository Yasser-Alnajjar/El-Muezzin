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

/** First Quran screen with two tabs: the surahs (reading) and the saved pages (bookmarks). */
@Composable
fun QuranHome(store: Store, tab: Int, onTab: (Int) -> Unit, onSearch: () -> Unit, onOpen: (Int) -> Unit, onOpenPage: (surah: Int, ayah: Int) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Box(Modifier.padding(top = 20.dp)) { PageHeader("المصحف الشريف", if (tab == 0) "اختر السورة التي تريد قراءتها" else "ما حفظته من صفحات وآيات") }
        Spacer(Modifier.height(10.dp))
        SearchEntry("ابحث في القرآن الكريم", onClick = onSearch)
        Spacer(Modifier.height(10.dp))
        Segmented(listOf("المصحف", "المحفوظات"), tab, Modifier.fillMaxWidth(), background = P.card, onSelect = onTab)
        Spacer(Modifier.height(12.dp))
        if (tab == 0) SurahList(store, onOpen) else BookmarksList(store, onOpenPage)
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
            Text("في وضع قلب الصفحات اسحب المقبض الصغير لأسفل لحفظ الصفحة، وفي وضع التمرير اسحبه لاختيار آيات من السورة.", fontSize = 14.sp, color = P.muted, textAlign = TextAlign.Center)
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
                     selBg: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified): AnnotatedString = buildAnnotatedString {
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
            val bg = if (selected(a.num)) SpanStyle(background = selBg) else if (marked(a.num)) SpanStyle(background = markBg) else SpanStyle()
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
 * Long press (or, while a selection is active, a tap) on the text finds the ayah under the finger (from where each ayah starts in the text) and hands its index to [onAyah].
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
            onTap = { pos -> ayahAt(pos).takeIf { it >= 0 }?.let { tapNow(it) } }
        )
    }
}

/** Surah reader: swipe between pages. The text size can be changed and the place is remembered. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuranReader(surahNo: Int, store: Store, appScale: Float, onOpen: (Int) -> Unit, startAt: Int? = null,
                incoming: QuranSelection? = null, onSelection: (QuranSelection?) -> Unit = {}, back: () -> Unit) {
    val ctx = LocalContext.current
    val surah = SURAHS[surahNo - 1]
    val data = remember(surahNo) { Quran.load(ctx, surah) }
    val size by store.quranTextSize.collectAsState(initial = com.muezzin.app.QURAN_SIZE_DEFAULT)
    val scope = rememberCoroutineScope()
    val share = rememberShareAction()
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
    // One surah only: a selection left over from another surah is dropped the moment this surah opens (compared by surah number)
    val selection = incoming?.forSurah(surahNo)
    LaunchedEffect(surahNo, incoming) { if (incoming != null && selection == null) onSelection(null) }
    val selNow by rememberUpdatedState(selection)
    // Long press starts a selection; while one is active, a long press or a tap moves its free end (range = anchor..pressed, in Quran order)
    fun pick(ayahNum: Int, isLong: Boolean) {
        val ref = AyahRef(surahNo, ayahNum)
        val cur = selNow
        if (cur == null) { if (isLong) onSelection(QuranSelection(ref, ref)) } else onSelection(cur.extendTo(ref))
    }
    val selSig = selection?.let { listOf(it.lo, it.hi) }
    val isSel: (Int) -> Boolean = { n -> selection?.contains(AyahRef(surahNo, n)) == true }
    BackHandler(enabled = selection != null) { onSelection(null) }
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
    var pageCount by remember { mutableIntStateOf(1) }
    var juz by remember(surahNo) { mutableIntStateOf(surah.startJuz) }
    // Bookmark button state: Page Flip = the page on screen is saved; Scroll = the ayah on screen is inside a saved range
    val allPages = remember(surahNo) { quranPages(data) }
    val pageMark = QuranBookmark(surahNo, data.ayahs[allPages[pageNo.coerceIn(0, allPages.lastIndex)].first].num)
    val bookmarked = if (scrollMode) AyahRanges.isMarked(surahRanges, surahNo, curAyah) else pageMark in marks

    Column(Modifier.fillMaxSize()) {
        if (selection != null) Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp).clip(RoundedCornerShape(14.dp)).background(P.accent.copy(alpha = 0.16f)).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("وضع التحديد: ${Fmt.ar(selection.count)} ${if (selection.count in 3..10) "آيات" else "آية"}", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
                Text(selection.label(), fontSize = 11.sp, color = P.muted, maxLines = 2)
            }
            TextButton(onClick = {
                scope.launch {
                    val text = withContext(Dispatchers.Default) { ShareText.of(selection.item { Quran.load(ctx, SURAHS[it - 1]).ayahs }) }
                    (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText(selection.label(), text))
                    android.widget.Toast.makeText(ctx, "تم نسخ الآيات", android.widget.Toast.LENGTH_SHORT).show()
                }
            }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("نسخ", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold) }
            TextButton(onClick = {
                // Straight to the system share sheet with the image: no options dialog in between
                if (!sharing) scope.launch {
                    sharing = true
                    try {
                        val ayahsOf = { n: Int -> Quran.load(ctx, SURAHS[n - 1]).ayahs }
                        val outcome = Share.shareImages(ctx, shareSt) {
                            Share.quranParts(selection, ayahsOf, shareSt) { part, i, of -> selectionPartItem(part, i, of, ayahsOf) }
                        }
                        if (outcome == ShareOutcome.FAILED)
                            android.widget.Toast.makeText(ctx, "تعذّرت مشاركة الصورة", android.widget.Toast.LENGTH_SHORT).show()
                    } finally { sharing = false }
                }
            }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("مشاركة كصورة", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold) }
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "إلغاء التحديد") { onSelection(null) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, "إلغاء التحديد", Modifier.size(22.dp), tint = P.muted)
            }
        } else Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // Juz at the top right (start in RTL), outside the text
            Text("الجزء ${JUZ_NAMES[juz - 1]}", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("سورة ${surah.name}", fontSize = 13.sp, color = P.muted)
            TextButton(onClick = {
                // The whole page on screen as one image (independent of any selection): every ayah of the page, in order
                if (!sharing) scope.launch {
                    sharing = true
                    try {
                        val i = (if (scrollMode) allPages.indexOfFirst { data.ayahs[it.last].num >= curAyah } else pageNo).coerceIn(0, allPages.lastIndex)
                        val page = allPages[i]
                        val outcome = Share.shareImages(ctx, shareSt) {
                            Share.quranParts(pageSelection(data, page), { data.ayahs }, shareSt) { part, k, of -> pagePartItem(data, part, k, of) }
                        }
                        if (outcome == ShareOutcome.FAILED)
                            android.widget.Toast.makeText(ctx, "تعذّرت مشاركة الصورة", android.widget.Toast.LENGTH_SHORT).show()
                    } finally { sharing = false }
                }
            }) {
                Text("مشاركة", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { rangeSheet = false; scope.launch { store.setQuranScroll(!scrollMode) } }) {
                Text(if (scrollMode) "قلب الصفحات" else "تمرير", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { onSelection(null); back() }) { Text("رجوع", fontSize = 14.sp, color = P.muted) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { area = it }) {
            if (area.width > 0 && area.height > 0) key(area, scrollMode) {
                val widthPx = area.width - with(density) { (padH * 2).roundToPx() }
                val heightPx = area.height - with(density) { (padV * 2).roundToPx() }
                val pages = remember(surahNo) { quranPages(data) }
                val initial = pages.indexOfFirst { r -> r.last + 1 >= curAyah }.coerceAtLeast(0)
                LaunchedEffect(pages.size) { pageCount = pages.size }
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
                    HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { it }) { i ->
                        val r = pages[i]
                        val starts = remember(i, sz, numC, markC, sajdaC, titleC, mutedC) { ArrayList<Int>() }
                        val txt = remember(i, sz, numC, markC, sajdaC, titleC, mutedC, selSig) {
                            starts.clear()
                            pageText(data, data.ayahs.subList(r.first, r.last + 1), i == 0, sz, numC, markC, sajdaC, titleC, mutedC, starts, selected = isSel, selBg = selBg)
                        }
                        var lay by remember(txt) { mutableStateOf<TextLayoutResult?>(null) }
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = padH, end = padH, top = padV + 30.dp, bottom = padV)) {
                            Text(
                                txt, style = style, onTextLayout = { lay = it },
                                modifier = Modifier.onAyahLongPress(txt, { lay }, starts, onTap = { k -> pick(data.ayahs[r.first + k].num, false) }) { k -> pick(data.ayahs[r.first + k].num, true) }
                            )
                        }
                    }
                } else {
                    // Scroll mode: the whole surah as one continuous text; the place is found from the scroll position
                    val starts = remember(surahNo) { ArrayList<Int>() }
                    val full = remember(surahNo, sz, numC, markC, sajdaC, titleC, mutedC, surahRanges, selSig) {
                        starts.clear()
                        pageText(data, data.ayahs, true, sz, numC, markC, sajdaC, titleC, mutedC, starts, { AyahRanges.isMarked(surahRanges, surahNo, it) }, markBg, isSel, selBg)
                    }
                    val scroll = rememberScrollState()
                    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
                    var restored by remember(surahNo) { mutableStateOf(false) }
                    val startIdx = data.ayahs.indexOfFirst { it.num >= curAyah }.coerceAtLeast(0)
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
                    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(start = padH, end = padH, top = padV + 30.dp, bottom = padV)) {
                        Text(
                            full, style = style, onTextLayout = { layout = it },
                            modifier = Modifier.onAyahLongPress(full, { layout }, starts, onTap = { k -> pick(data.ayahs[k].num, false) }) { k -> pick(data.ayahs[k].num, true) }
                        )
                    }
                }
            }
        }
        // Bottom bar: text size, page number, next surah on the last page
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { scope.launch { store.setQuranTextSize(size - 2) } }) { Text("أ-", fontSize = 16.sp, color = P.muted) }
            TextButton(onClick = { scope.launch { store.setQuranTextSize(size + 2) } }) { Text("أ+", fontSize = 18.sp, color = P.muted) }
            TextButton(onClick = {
                if (scrollMode) rangeSheet = true
                else scope.launch { if (pageMark in marks) store.removeQuranBookmark(pageMark) else store.addQuranBookmark(pageMark) }
            }) {
                Icon(
                    if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    if (scrollMode) "حفظ آيات من السورة" else if (bookmarked) "إزالة الصفحة من المحفوظات" else "حفظ الصفحة",
                    Modifier.size(22.dp), tint = if (bookmarked) P.accentText else P.muted
                )
            }
            if (scrollMode) Spacer(Modifier.weight(1f)) else Text(
                "${Fmt.ar(pageNo + 1)} / ${Fmt.ar(pageCount)}", fontSize = 13.sp, color = P.muted,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
            )
            if (pageNo == pageCount - 1 && surahNo < 114) {
                TextButton(onClick = { onOpen(surahNo + 1) }) { Text("السورة التالية", fontSize = 14.sp, color = P.accentText, fontWeight = FontWeight.Bold) }
            } else Spacer(Modifier.width(96.dp))
        }
    }
    if (rangeSheet && scrollMode) RangeSheet(
        surahNo, surah.ayahs, if (curAyah <= 1) 1 else curAyah, if (curAyah <= 1) surah.ayahs else curAyah, surahRanges,
        onSave = { r -> scope.launch { store.addQuranRange(r) } },
        onRemove = { r -> scope.launch { store.removeQuranRange(r) } },
        onDismiss = { rangeSheet = false }
    )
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
