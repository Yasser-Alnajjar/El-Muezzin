package com.muezzin.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.Fmt
import com.muezzin.app.HitKind
import com.muezzin.app.AzkarSearch
import com.muezzin.app.QuranSearch
import com.muezzin.app.Search
import com.muezzin.app.SearchItem
import com.muezzin.app.SearchResult
import com.muezzin.app.Share
import com.muezzin.app.ShareOutcome
import com.muezzin.app.ShareStyle
import com.muezzin.app.ShareText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The share image uses the colors of the palette the user is on. */
@Composable
fun shareStyle(): ShareStyle {
    val p = P
    return ShareStyle(p.bg.toArgb(), p.card.toArgb(), p.line.toArgb(), p.text.toArgb(), p.muted.toArgb(), p.accent.toArgb(), p.accentText.toArgb(), p.glow.toArgb())
}

/**
 * Returns the function that starts sharing one item. It never shares by itself: it opens a dialog with exactly two options,
 * image or text, and only the user's choice goes on to the system share sheet. Dismissing the dialog cancels.
 */
@Composable
fun rememberShareAction(): (SearchItem) -> Unit {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val style = shareStyle()
    var pending by remember { mutableStateOf<SearchItem?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun report(o: ShareOutcome, imageTried: Boolean) {
        val msg = when (o) {
            ShareOutcome.IMAGE, ShareOutcome.TEXT -> return
            ShareOutcome.COPIED -> "لا يوجد تطبيق للمشاركة، تم نسخ النص"
            ShareOutcome.FAILED -> if (imageTried) "تعذّرت مشاركة الصورة، جرّب مشاركة النص" else "تعذّرت المشاركة"
        }
        android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    pending?.let { item ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { pending = null }) {
            Panel(padding = PaddingValues(18.dp)) {
                Text("مشاركة", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = P.accentText)
                // The exact text that "share as text" sends, selectable and scrollable
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(
                        ShareText.of(item), fontSize = 16.sp, lineHeight = 28.sp, fontFamily = FontFamily.Serif, color = P.text,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).clip(RoundedCornerShape(12.dp)).background(P.card2)
                            .verticalScroll(rememberScrollState()).padding(12.dp)
                    )
                }
                PrimaryButton("مشاركة كصورة", Icons.Filled.Image, Modifier.fillMaxWidth()) {
                    pending = null
                    if (!busy) {
                        busy = true
                        scope.launch { try { report(Share.shareImage(ctx, item, style), true) } finally { busy = false } }
                    }
                }
                OutlineButton("مشاركة كنص", Modifier.fillMaxWidth()) {
                    pending = null
                    report(Share.shareText(ctx, item), false)
                }
            }
        }
    }
    return { item -> haptic.performHapticFeedback(HapticFeedbackType.LongPress); pending = item }
}

/** The fake search field shown at the top of a reading list; tapping it opens that list's own search page. */
@Composable
fun SearchEntry(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(P.card)
            .clickable(onClickLabel = "بحث", onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Filled.Search, null, Modifier.size(22.dp), tint = P.accentText)
        Text(label, fontSize = 15.sp, color = P.muted)
    }
}

/** Quran search page: Quran only. A tap opens the reader at that ayah. */
@Composable
fun QuranSearchScreen(query: String, onQuery: (String) -> Unit, onOpen: (surah: Int, ayah: Int) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    SearchPage(
        query, onQuery, back,
        placeholder = "ابحث في القرآن الكريم",
        tips = listOf(
            "يبحث في كل آيات القرآن وأسماء السور، بدون إنترنت.",
            "جرّب: «الرحمن الرحيم» أو «البقرة ٢٥٥» أو «٢:٢٥٥».",
            "اضغط مطولًا على أي آية، أو اضغط أيقونة المشاركة، لمشاركتها."
        ),
        loadIndex = { QuranSearch.index(ctx) }, run = { items, q -> QuranSearch.query(items, q) },
        onOpen = { onOpen(it.surah, if (it.kind == HitKind.AYAH) it.ayah else 1) }
    )
}

/** Azkar search page: azkar only. A tap opens that zikr in its reader. */
@Composable
fun AzkarSearchScreen(query: String, onQuery: (String) -> Unit, onOpen: (catId: String, index: Int) -> Unit, back: () -> Unit) {
    SearchPage(
        query, onQuery, back,
        placeholder = "ابحث في الأذكار",
        tips = listOf(
            "يبحث في كل الأذكار والأدعية، بدون إنترنت.",
            "جرّب: «الكرسي» أو «الوضوء» أو «سبحان الله».",
            "اضغط مطولًا على أي ذكر، أو اضغط أيقونة المشاركة، لمشاركته."
        ),
        loadIndex = { AzkarSearch.index }, run = { items, q -> AzkarSearch.query(items, q) },
        onOpen = { onOpen(it.catId, it.index) }
    )
}

/** The layout both search pages share; each page passes its own index, search function, texts and open action (no content is shared). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchPage(
    query: String, onQuery: (String) -> Unit, back: () -> Unit, placeholder: String, tips: List<String>,
    loadIndex: () -> List<SearchItem>, run: (List<SearchItem>, String) -> SearchResult, onOpen: (SearchItem) -> Unit
) {
    val share = rememberShareAction()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    // The index is built once, in the background (the first search after a fresh start waits a moment)
    val index by produceState<List<SearchItem>?>(null) { value = withContext(Dispatchers.Default) { loadIndex() } }
    var result by remember { mutableStateOf(SearchResult(emptyList(), 0)) }
    LaunchedEffect(index, query) {
        val idx = index ?: return@LaunchedEffect
        if (query.isBlank()) { result = SearchResult(emptyList(), 0); return@LaunchedEffect }
        delay(120) // wait while the user is still typing
        result = withContext(Dispatchers.Default) { run(idx, query) }
    }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(P.card).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Filled.Search, null, Modifier.size(22.dp), tint = P.accentText)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(placeholder, fontSize = 16.sp, color = P.muted)
                    BasicTextField(
                        value = query, onValueChange = onQuery, singleLine = true,
                        textStyle = TextStyle(fontSize = 17.sp, color = P.text, textDirection = TextDirection.Content),
                        cursorBrush = SolidColor(P.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus)
                    )
                }
                if (query.isNotEmpty()) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = "مسح") { onQuery(""); focus.requestFocus() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Close, "مسح", Modifier.size(20.dp), tint = P.muted)
                    }
                }
            }
            TextButton(onClick = back) { Text("رجوع", fontSize = 15.sp, color = P.muted) }
        }
        Spacer(Modifier.height(10.dp))

        when {
            index == null -> Hint("جارٍ تجهيز البحث...")
            query.isBlank() -> Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tips.forEachIndexed { n, t -> Text(t, fontSize = 14.sp, color = if (n == tips.lastIndex) P.accentText else P.muted, fontWeight = if (n == tips.lastIndex) FontWeight.Bold else FontWeight.Normal) }
            }
            result.items.isEmpty() -> Hint("لا توجد نتائج لـ «${query.trim()}»\nجرّب كلمة أخرى أو اكتبها بشكل مختلف.")
            else -> {
                Text(
                    if (result.total > result.items.size) "${Fmt.ar(result.total)} نتيجة، يظهر أول ${Fmt.ar(result.items.size)}، أضف كلمة لتضييق البحث"
                    else "${Fmt.ar(result.total)} نتيجة",
                    fontSize = 13.sp, color = P.muted, modifier = Modifier.padding(bottom = 8.dp)
                )
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(result.items, key = { it.id }) { it ->
                        ResultRow(it, onClick = { focusManager.clearFocus(); onOpen(it) }, onShare = { share(it) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, fontSize = 15.sp, color = P.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 48.dp, start = 12.dp, end = 12.dp))
}

/** Tap = open, long press or the share icon = share. A press that turns into a scroll cancels the long press by itself. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ResultRow(it: SearchItem, onClick: () -> Unit, onShare: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(P.card)
            .combinedClickable(onClickLabel = "فتح", onLongClickLabel = "مشاركة", onClick = onClick, onLongClick = onShare)
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(it.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = P.accentText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                it.body, fontSize = 17.sp, lineHeight = 30.sp, fontFamily = FontFamily.Serif, color = P.text,
                maxLines = 3, overflow = TextOverflow.Ellipsis
            )
            Text(it.source, fontSize = 12.sp, color = P.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(onClickLabel = "مشاركة", onClick = onShare), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Share, "مشاركة", Modifier.size(22.dp), tint = P.accentText)
        }
    }
}
