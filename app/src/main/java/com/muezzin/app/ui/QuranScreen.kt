package com.muezzin.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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

/** First Quran screen: all 114 surahs, plus a "continue reading" card. */
@Composable
fun QuranHome(store: Store, onSearch: () -> Unit, onOpen: (Int) -> Unit) {
    val last by store.quranLast.collectAsState(initial = null)
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Box(Modifier.padding(top = 20.dp)) { PageHeader("المصحف الشريف", "اختر السورة التي تريد قراءتها") }
        Spacer(Modifier.height(10.dp))
        SearchEntry("ابحث في القرآن الكريم", onClick = onSearch)
        Spacer(Modifier.height(12.dp))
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
}

/** Builds the text of one page: the ayahs as they are, with the ayah number, sajda and hizb marks colored. */
private fun pageText(data: SurahText, ayahs: List<Ayah>, header: Boolean, size: Float, numColor: androidx.compose.ui.graphics.Color,
                     markColor: androidx.compose.ui.graphics.Color, sajdaColor: androidx.compose.ui.graphics.Color,
                     titleColor: androidx.compose.ui.graphics.Color, mutedColor: androidx.compose.ui.graphics.Color,
                     starts: MutableList<Int>? = null): AnnotatedString = buildAnnotatedString {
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
            parts.forEachIndexed { k, part ->
                append(part)
                if (k < parts.lastIndex) withStyle(SpanStyle(color = sajdaColor, fontWeight = FontWeight.Bold)) { append("۩") }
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

/** Long press on the text finds the ayah under the finger (from where each ayah starts in the text) and hands its index to [onAyah]. */
private fun Modifier.onAyahLongPress(key: Any, layout: () -> TextLayoutResult?, starts: List<Int>, onAyah: (Int) -> Unit): Modifier =
    pointerInput(key) {
        detectTapGestures(onLongPress = { pos ->
            val l = layout() ?: return@detectTapGestures
            val off = l.getOffsetForPosition(pos)
            if (starts.isEmpty() || off < starts[0]) return@detectTapGestures // the surah title, not an ayah
            onAyah(starts.binarySearch(off).let { if (it >= 0) it else -it - 2 }.coerceIn(0, starts.lastIndex))
        })
    }

/** Surah reader: swipe between pages. The text size can be changed and the place is remembered. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuranReader(surahNo: Int, store: Store, appScale: Float, onOpen: (Int) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val surah = SURAHS[surahNo - 1]
    val data = remember(surahNo) { Quran.load(ctx, surah) }
    val size by store.quranTextSize.collectAsState(initial = com.muezzin.app.QURAN_SIZE_DEFAULT)
    val scope = rememberCoroutineScope()
    val share = rememberShareAction()
    val scrollMode by store.quranScroll.collectAsState(initial = true)
    var startAyah by remember(surahNo) { mutableStateOf<Int?>(null) }
    LaunchedEffect(surahNo) { startAyah = store.quranLast.first()?.takeIf { it.first == surahNo }?.second ?: 1 }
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

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // Juz at the top right (start in RTL), outside the text
            Text("الجزء ${JUZ_NAMES[juz - 1]}", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("سورة ${surah.name}", fontSize = 13.sp, color = P.muted)
            TextButton(onClick = { QuranSearch.ayahItem(data, curAyah)?.let(share) }) {
                Text("مشاركة", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { scope.launch { store.setQuranScroll(!scrollMode) } }) {
                Text(if (scrollMode) "قلب الصفحات" else "تمرير", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = back) { Text("رجوع", fontSize = 14.sp, color = P.muted) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { area = it }) {
            if (area.width > 0 && area.height > 0) key(area, scrollMode) {
                val widthPx = area.width - with(density) { (padH * 2).roundToPx() }
                val heightPx = area.height - with(density) { (padV * 2).roundToPx() }
                val pages = remember(surahNo) {
                    val w = data.ayahs.mapIndexed { i, ay -> ay.text.length + 6 + (if (i == 0) 60 + (data.note?.length ?: 0) else 0) }
                    paginate(w, surahPageCount(surahNo))
                }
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
                        val txt = remember(i, sz, numC, markC, sajdaC, titleC, mutedC) {
                            starts.clear()
                            pageText(data, data.ayahs.subList(r.first, r.last + 1), i == 0, sz, numC, markC, sajdaC, titleC, mutedC, starts)
                        }
                        var lay by remember(txt) { mutableStateOf<TextLayoutResult?>(null) }
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = padH, vertical = padV)) {
                            Text(
                                txt, style = style, onTextLayout = { lay = it },
                                modifier = Modifier.onAyahLongPress(txt, { lay }, starts) { k -> QuranSearch.ayahItem(data, data.ayahs[r.first + k].num)?.let(share) }
                            )
                        }
                    }
                } else {
                    // Scroll mode: the whole surah as one continuous text; the place is found from the scroll position
                    val starts = remember(surahNo) { ArrayList<Int>() }
                    val full = remember(surahNo, sz, numC, markC, sajdaC, titleC, mutedC) {
                        starts.clear()
                        pageText(data, data.ayahs, true, sz, numC, markC, sajdaC, titleC, mutedC, starts)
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
                    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = padH, vertical = padV)) {
                        Text(
                            full, style = style, onTextLayout = { layout = it },
                            modifier = Modifier.onAyahLongPress(full, { layout }, starts) { k -> QuranSearch.ayahItem(data, data.ayahs[k].num)?.let(share) }
                        )
                    }
                }
            }
        }
        // Bottom bar: text size, page number, next surah on the last page
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { scope.launch { store.setQuranTextSize(size - 2) } }) { Text("أ-", fontSize = 16.sp, color = P.muted) }
            TextButton(onClick = { scope.launch { store.setQuranTextSize(size + 2) } }) { Text("أ+", fontSize = 18.sp, color = P.muted) }
            if (scrollMode) Spacer(Modifier.weight(1f)) else Text(
                "${Fmt.ar(pageNo + 1)} / ${Fmt.ar(pageCount)}", fontSize = 13.sp, color = P.muted,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
            )
            if (pageNo == pageCount - 1 && surahNo < 114) {
                TextButton(onClick = { onOpen(surahNo + 1) }) { Text("السورة التالية", fontSize = 14.sp, color = P.accentText, fontWeight = FontWeight.Bold) }
            } else Spacer(Modifier.width(96.dp))
        }
    }
}
