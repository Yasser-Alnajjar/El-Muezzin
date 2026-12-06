package com.muezzin.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OfflinePin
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.AyahRef
import com.muezzin.app.Fmt
import com.muezzin.app.SURAHS
import com.muezzin.app.Store
import com.muezzin.app.TafsirBookEntity
import com.muezzin.app.TafsirBookView
import com.muezzin.app.TafsirRepository
import com.muezzin.app.TafsirResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
private fun rememberTafsirBooks(): List<TafsirBookView>? {
    val ctx = LocalContext.current
    val flow = remember { TafsirRepository.get(ctx).books() }
    val books by flow.collectAsState(initial = null)
    return books
}

private fun tafsirError(e: String?) = when (e) {
    "storage" -> "لا توجد مساحة كافية على الجهاز"
    "checksum" -> "لم يجتز الملف فحص السلامة، فلم يُستورد. أعد المحاولة"
    "invalid" -> "ملف الكتاب غير صالح، فلم يُستورد شيء منه"
    "unavailable" -> "هذا الكتاب غير متاح حاليًّا في الموسوعة"
    "withdrawn" -> "سُحب هذا الكتاب من الموسوعة"
    "interrupted" -> "توقف قبل أن يكتمل. أكمِل من حيث توقف"
    else -> "تعذّر التحميل. تحقق من الاتصال وحاول مرة أخرى"
}

private fun deathText(h: Int) = if (h > 0) " (ت ${Fmt.ar(h)}هـ)" else ""

/**
 * The Tafsir of one ayah, read from the device only. Downloaded books can be switched instantly; books not on the device
 * are listed apart, with a download button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TafsirSheet(store: Store, start: AyahRef, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { TafsirRepository.get(ctx) }
    val books = rememberTafsirBooks()
    val preferred by store.tafsirBook.collectAsState(initial = null)
    var ref by remember { mutableStateOf(start) }
    val downloaded = books?.filter { it.available }.orEmpty()
    val bookId = preferred?.takeIf { p -> downloaded.any { it.id == p } } ?: downloaded.firstOrNull()?.id
    var result by remember { mutableStateOf<TafsirResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(bookId, ref, downloaded.firstOrNull { it.id == bookId }?.entity?.activeGeneration) {
        result = null
        if (bookId != null) { loading = true; result = repo.lookup(bookId, ref); loading = false }
    }
    val surah = SURAHS[ref.surah - 1]

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = P.card) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("التفسير", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = P.text)
                    Text("سورة ${surah.name}: الآية ${Fmt.ar(ref.ayah)}", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
                }
                TextButton(enabled = ref.ayah > 1, onClick = { ref = ref.copy(ayah = ref.ayah - 1) }) { Text("السابقة", color = if (ref.ayah > 1) P.accentText else P.muted) }
                TextButton(enabled = ref.ayah < surah.ayahs, onClick = { ref = ref.copy(ayah = ref.ayah + 1) }) { Text("التالية", color = if (ref.ayah < surah.ayahs) P.accentText else P.muted) }
            }
            when {
                books == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = P.accentText) }
                downloaded.isEmpty() -> {
                    Text("لا يوجد كتاب تفسير على جهازك بعد. حمّل كتابًا مرة واحدة، ثم يعمل دون إنترنت.", fontSize = 14.sp, color = P.muted)
                    NotDownloadedList(books.filter { !it.available && !it.withdrawn }, onDownload = { id -> scope.launch(Dispatchers.IO) { repo.download(id) } })
                }
                else -> {
                    // Downloaded books: switching is instant and offline; the choice is remembered, nothing is deleted
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        downloaded.forEach { b -> Chip(b.info.title, b.id == bookId) { scope.launch { store.setTafsirBook(b.id) } } }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Filled.OfflinePin, null, Modifier.size(14.dp), tint = P.ok)
                        Text("محمّل على جهازك · يعمل دون إنترنت", fontSize = 12.sp, color = P.ok)
                    }
                    val r = result
                    Column(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        when {
                            loading || r == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = P.accentText) }
                            r.parts.isEmpty() -> Text("لا يوجد في هذا الكتاب تفسير لهذه الآية.", fontSize = 15.sp, color = P.muted)
                            else -> {
                                if (r.sharedWithEarlier) Text("فسّر المؤلف هذه الآية مع ما قبلها؛ وهذا تفسيره عند الآية ${Fmt.ar(r.sourceAyah)}.", fontSize = 12.sp, color = P.accentText)
                                SelectionContainer {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        r.parts.forEach { Text(it, fontSize = 17.sp, lineHeight = 30.sp, fontFamily = FontFamily.Serif, color = P.text, textAlign = TextAlign.Justify) }
                                    }
                                }
                            }
                        }
                    }
                    r?.book?.let { b ->
                        Text(
                            "${b.title} — ${b.author}. المصدر: ${b.source} quranpedia.net" + (b.licenseVersion?.let { " · إصدار $it" } ?: ""),
                            fontSize = 11.sp, color = P.muted
                        )
                    }
                    val others = books.filter { !it.available && !it.withdrawn }
                    if (others.isNotEmpty()) {
                        var showOthers by remember { mutableStateOf(false) }
                        TextButton(onClick = { showOthers = !showOthers }, contentPadding = PaddingValues(0.dp)) {
                            Text(if (showOthers) "إخفاء الكتب غير المحمّلة" else "كتب غير محمّلة (${Fmt.ar(others.size)})", fontSize = 13.sp, color = P.accentText)
                        }
                        if (showOthers) NotDownloadedList(others, onDownload = { id -> scope.launch(Dispatchers.IO) { repo.download(id) } })
                    }
                }
            }
        }
    }
}

/** Books not on the device: shown apart from the downloaded ones, marked as needing a download (and a connection). */
@Composable
private fun NotDownloadedList(list: List<TafsirBookView>, onDownload: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        list.forEach { b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(b.info.title, fontSize = 14.sp, color = P.text)
                    Text(
                        if (b.busy) "جارٍ التحميل…" else "غير محمّل · يحتاج إلى إنترنت للتحميل · نحو ${Fmt.ar(String.format(java.util.Locale.ROOT, "%.1f", b.info.approxMb))} ميجابايت",
                        fontSize = 11.sp, color = P.muted
                    )
                }
                if (!b.busy) TextButton(onClick = { onDownload(b.id) }) { Text("تحميل", color = P.accentText, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** The Tafsir books: download, follow the import, update, choose the preferred book, delete. */
@Composable
fun TafsirLibrary(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { TafsirRepository.get(ctx) }
    val books = rememberTafsirBooks()
    val preferred by store.tafsirBook.collectAsState(initial = null)
    var confirm by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    LaunchedEffect(Unit) { repo.reconcile() }
    fun io(block: () -> Unit) { scope.launch(Dispatchers.IO) { block() } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "intro") {
            Panel(gap = 6.dp) {
                Text("كتب التفسير", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
                Text(
                    "يُحمَّل الكتاب مرة واحدة من الملفات الرسمية للموسوعة القرآنية، ويُفحص بصمته (SHA-256) قبل استيراده، ثم يُقرأ دون إنترنت. " +
                        "لعرض التفسير: حدّد آية في المصحف بالضغط المطوّل ثم اضغط «تفسير».",
                    fontSize = 12.sp, color = P.muted
                )
                if (books?.any { it.available } == true) TextButton(onClick = {
                    io { repo.checkUpdates() }
                    android.widget.Toast.makeText(ctx, "يجري التحقق من التصحيحات في الخلفية", android.widget.Toast.LENGTH_SHORT).show()
                }, contentPadding = PaddingValues(0.dp)) { Text("التحقق من التصحيحات والتحديثات", color = P.accentText, fontWeight = FontWeight.Bold) }
            }
        }
        val l = books
        if (l == null) item(key = "loading") { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = P.accentText) } }
        else items(l, key = { "t${it.id}" }) { b -> TafsirBookRow(b, preferred == b.id,
            onDownload = { io { repo.download(b.id) } },
            onCancel = { io { repo.cancel(b.id) } },
            onPrefer = { scope.launch { store.setTafsirBook(b.id) } },
            onUpdate = { confirm = Triple("تحديث ${b.info.title}", "يُنزَّل أحدث إصدار من الموسوعة، ويبقى النص الحالي متاحًا حتى يكتمل التحديث فيُستبدل به.", { io { repo.download(b.id) } }) },
            onDelete = { confirm = Triple("حذف ${b.info.title}", "يُحذف نص هذا الكتاب من جهازك، ولا تتأثر الكتب الأخرى. يمكنك تحميله مجددًا لاحقًا.", { io { repo.delete(b.id) } }) }
        ) }
        item(key = "credit") {
            Text(
                "المصدر: الموسوعة القرآنية quranpedia.net (مركز أصول). اقتصرت القائمة على كتب التفسير التراثية التي تتيح رخصة الموسوعة استعمالها داخل التطبيقات؛ " +
                    "إضافةً إلى «التفسير الميسر» من مجمع الملك فهد لطباعة المصحف الشريف. أما بقية التفاسير المعاصرة فحقوقها لمؤلفيها وناشريها فلم تُضمَّن. وإذا سحبت الموسوعة كتابًا لأسباب تتعلق بحقوق النشر حُذف نصه من الجهاز التزامًا بشرطها.",
                fontSize = 11.sp, color = P.muted, modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
    confirm?.let { (title, msg, run) ->
        AlertDialog(
            onDismissRequest = { confirm = null }, containerColor = P.card,
            title = { Text(title) }, text = { Text(msg) },
            confirmButton = { TextButton(onClick = { run(); confirm = null }) { Text("تأكيد", color = P.accentText, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("إلغاء", color = P.muted) } }
        )
    }
}

@Composable
private fun TafsirBookRow(
    b: TafsirBookView, preferred: Boolean,
    onDownload: () -> Unit, onCancel: () -> Unit, onPrefer: () -> Unit, onUpdate: () -> Unit, onDelete: () -> Unit
) {
    val e = b.entity
    Panel(gap = 6.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(b.info.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = P.text)
                Text(b.info.author + deathText(b.info.deathHijri), fontSize = 12.sp, color = P.muted)
            }
            if (b.busy) Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "إيقاف التحميل", onClick = onCancel), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, "إيقاف التحميل", Modifier.size(20.dp), tint = P.muted)
            }
        }
        when {
            b.withdrawn -> Text(
                "سحبت الموسوعة هذا الكتاب لأسباب تتعلق بحقوق النشر، فحُذف نصه من جهازك ولا يمكن تحميله.",
                fontSize = 12.sp, color = P.danger
            )
            b.busy && e != null -> {
                val f = e.progress / 1000f
                if (e.state == TafsirBookEntity.STATE_QUEUED) Text("في الانتظار (يبدأ عند توفر الاتصال)", fontSize = 12.sp, color = P.muted)
                else {
                    LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth(), color = P.accentText, trackColor = P.line)
                    Text((if (e.state == TafsirBookEntity.STATE_DOWNLOADING) "جارٍ التنزيل" else "جارٍ الاستيراد") + " ${Fmt.ar((f * 100).toInt())}٪", fontSize = 12.sp, color = P.muted)
                }
                if (e.available) Text("النسخة الحالية متاحة للقراءة حتى يكتمل التحديث.", fontSize = 11.sp, color = P.muted)
            }
            else -> {
                if (e?.available == true) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Filled.OfflinePin, null, Modifier.size(14.dp), tint = P.ok)
                        Text("محمّل · يعمل دون إنترنت", fontSize = 12.sp, color = P.ok, fontWeight = FontWeight.Bold)
                        if (preferred) Text(" · الكتاب المفضل", fontSize = 12.sp, color = P.accentText)
                    }
                    Text("المصدر: ${e.source} · إصدار البيانات ${e.licenseVersion ?: e.datasetVersion ?: "-"}", fontSize = 11.sp, color = P.muted)
                } else Text("غير محمّل · نحو ${Fmt.ar(String.format(java.util.Locale.ROOT, "%.1f", b.info.approxMb))} ميجابايت للتنزيل", fontSize = 12.sp, color = P.muted)
                if (e?.state == TafsirBookEntity.STATE_FAILED) Text(tafsirError(e.error), fontSize = 12.sp, color = P.danger)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (e?.available != true) TextButton(onClick = onDownload, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text(if (e?.state == TafsirBookEntity.STATE_FAILED || (e?.importedEntries ?: 0) > 0) "إكمال التحميل" else "تحميل", color = P.accentText, fontWeight = FontWeight.Bold)
                    } else {
                        if (e.updateAvailable) TextButton(onClick = onUpdate, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("تحديث متاح", color = P.accentText, fontWeight = FontWeight.Bold) }
                        else if (e.state == TafsirBookEntity.STATE_FAILED) TextButton(onClick = onDownload, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("إعادة المحاولة", color = P.accentText, fontWeight = FontWeight.Bold) }
                        if (!preferred) TextButton(onClick = onPrefer, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("اجعله المفضل", color = P.accentText) }
                        TextButton(onClick = onDelete, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("حذف", color = P.danger) }
                    }
                }
            }
        }
    }
}
