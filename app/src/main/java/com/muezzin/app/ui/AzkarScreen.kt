package com.muezzin.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.coroutineScope
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.Azkar
import com.muezzin.app.Fmt
import com.muezzin.app.AzkarSearch
import com.muezzin.app.Store
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun iconFor(id: String): ImageVector = when (id) {
    "salawat" -> Icons.Filled.Favorite
    "morning" -> Icons.Filled.WbSunny
    "evening" -> Icons.Filled.WbTwilight
    "sleep" -> Icons.Filled.Bedtime
    "wake" -> Icons.Filled.Alarm
    "prayer" -> Icons.Filled.SelfImprovement
    "after" -> Icons.Filled.CheckCircle
    "wudu" -> Icons.Filled.WaterDrop
    "mosque" -> Icons.Filled.Home
    else -> Icons.Filled.VolumeUp
}

/** The Reading page: two separate options, the Quran and the azkar. Each opens its own list, search and reader. */
@Composable
fun ReadingHome(store: Store, onQuran: () -> Unit, onAzkar: () -> Unit, onWird: () -> Unit) {
    val counts by store.azkarCounts.collectAsState(initial = emptyMap())
    val last by store.quranLast.collectAsState(initial = null)
    val total = Azkar.all.sumOf { it.items.size }
    val done = Azkar.all.sumOf { c -> c.items.indices.count { (counts["${c.id}:$it"] ?: 0) >= c.items[it].count } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        PageHeader("القراءة", "اختر ما تريد قراءته")
        Spacer(Modifier.height(14.dp))
        Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
            NavRow(
                Icons.Filled.AutoStories, "المصحف",
                last?.let { (s, a) -> "تابع من سورة ${com.muezzin.app.SURAHS[s - 1].name} - الآية ${Fmt.ar(a)}" } ?: "١١٤ سورة، مع البحث والمشاركة", false, onClick = onQuran
            )
            NavRow(
                Icons.Filled.WbSunny, "الأذكار",
                if (done > 0) "أتممت ${Fmt.ar(done)} من ${Fmt.ar(total)} اليوم" else "الصباح والمساء والصلاة وغيرها، مع البحث والمشاركة", true, onClick = onAzkar
            )
            NavRow(Icons.Filled.Checklist, "أورادي", "وردك اليومي من القرآن والأذكار، مع التذكير والتقدم", true, onClick = onWird)
        }
    }
}

/** The azkar groups, with the azkar search at the top. */
@Composable
fun AzkarList(store: Store, onSearch: () -> Unit, onOpen: (String) -> Unit) {
    val counts by store.azkarCounts.collectAsState(initial = emptyMap())
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        PageHeader("الأذكار", "اختر مجموعة الأذكار")
        Spacer(Modifier.height(10.dp))
        SearchEntry("ابحث في الأذكار", onClick = onSearch)
        Spacer(Modifier.height(14.dp))
        Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
            Azkar.all.forEachIndexed { i, c ->
                val done = c.items.indices.count { (counts["${c.id}:$it"] ?: 0) >= c.items[it].count }
                val status = when {
                    done == c.items.size -> "تمّت"
                    done > 0 -> "${Fmt.ar(done)} من ${Fmt.ar(c.items.size)}"
                    else -> c.sub
                }
                NavRow(iconFor(c.id), c.name, status, i > 0) { onOpen(c.id) }
            }
        }
        Text(
            "العدّ يُحفظ على هذا الجهاز ويبدأ من جديد كل يوم.",
            fontSize = 12.sp, color = P.muted, modifier = Modifier.padding(top = 12.dp)
        )
    }
}

/** Reading screen: one zikr at a time; tapping counts and moves on to the next when complete; a long press shares it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AzkarReader(catId: String, store: Store, appScale: Float, startAt: Int? = null, back: () -> Unit) {
    val cat = remember(catId) { Azkar.byId(catId) }
    val items = cat.items
    val scope = rememberCoroutineScope()
    val share = rememberShareAction()
    val saved by store.azkarCounts.collectAsState(initial = null)
    val textSize by store.azkarTextSize.collectAsState(initial = com.muezzin.app.AZKAR_SIZE_DEFAULT)
    val local = remember(catId) { mutableStateMapOf<Int, Int>() }
    var seeded by rememberSaveable(catId) { mutableStateOf(false) }
    var idx by rememberSaveable(catId) { mutableIntStateOf(0) }
    var finished by rememberSaveable(catId) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    // First time the saved values arrive: fill in the counts and start from the first incomplete zikr
    LaunchedEffect(saved, seeded) {
        val m = saved ?: return@LaunchedEffect
        if (seeded) return@LaunchedEffect
        items.indices.forEach { i -> local[i] = m["$catId:$i"] ?: 0 }
        val first = items.indices.firstOrNull { local[it]!! < items[it].count }
        idx = if (startAt != null) startAt.coerceIn(items.indices) else first ?: 0
        seeded = true
    }
    if (!seeded) return

    fun got(i: Int) = local[i] ?: 0
    fun doneCount() = items.indices.count { got(it) >= items[it].count }
    fun advance() {
        val next = items.indices.firstOrNull { it > idx && got(it) < items[it].count }
        when {
            next != null -> idx = next
            doneCount() == items.size -> finished = true
            idx < items.lastIndex -> idx += 1
            else -> finished = true
        }
    }
    fun tap() {
        if (busy) return
        val d = items[idx]
        val c = got(idx)
        if (c >= d.count) { advance(); return }
        local[idx] = c + 1
        scope.launch { store.setAzkarCount("$catId:$idx", c + 1) }
        if (c + 1 >= d.count) {
            busy = true
            scope.launch { delay(220); busy = false; advance() }
        }
    }

    if (finished) {
        val done = doneCount()
        val all = done == items.size
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                if (all) "تقبّل الله منك" else "انتهت الأذكار",
                fontSize = 32.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = P.ok
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (all) "أتممت ${cat.name}" else "تبقّى ${Fmt.ar(items.size - done)} من الأذكار لم تُتمّها",
                fontSize = 15.sp, color = P.muted
            )
            Spacer(Modifier.height(24.dp))
            PrimaryButton("القائمة", modifier = Modifier.fillMaxWidth(), onClick = back)
            if (!all) {
                Spacer(Modifier.height(8.dp))
                OutlineButton("العودة لما تبقّى", Modifier.fillMaxWidth()) {
                    idx = items.indices.first { got(it) < items[it].count }
                    finished = false
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlineButton("إعادة القراءة", Modifier.fillMaxWidth()) {
                items.indices.forEach { local[it] = 0 }
                scope.launch { store.resetAzkar(catId) }
                idx = 0
                finished = false
            }
        }
        return
    }

    val d = items[idx]
    val left = (d.count - got(idx)).coerceAtLeast(0)
    val scroll = rememberScrollState()
    LaunchedEffect(idx) { scroll.scrollTo(0) }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = back) { Text("رجوع", fontSize = 15.sp, color = P.muted) }
            Text(
                cat.name, Modifier.weight(1f), textAlign = TextAlign.Center,
                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = P.accentText
            )
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "مشاركة") { share(AzkarSearch.dhikrItem(cat, idx)) },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Share, "مشاركة", Modifier.size(20.dp), tint = P.accentText) }
            SizeButton("أ−", "تصغير الخط", textSize > com.muezzin.app.AZKAR_SIZE_MIN) { scope.launch { store.setAzkarTextSize(textSize - 2) } }
            SizeButton("أ+", "تكبير الخط", textSize < com.muezzin.app.AZKAR_SIZE_MAX) { scope.launch { store.setAzkarTextSize(textSize + 2) } }
            Text(
                "${Fmt.ar(idx + 1)} / ${Fmt.ar(items.size)}",
                fontSize = 14.sp, color = P.muted, modifier = Modifier.padding(horizontal = 12.dp)
            )
        }
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(P.track)) {
            Box(
                Modifier.fillMaxWidth(doneCount().toFloat() / items.size).fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp)).background(P.accent)
            )
        }

        // Press and hold: after a short moment this card (only) lights up and settles in slightly, then the share options open at the
        // long-press time. Lifting early, or the touch turning into a scroll, fades it back; a plain tap still counts.
        var pressing by remember(idx) { mutableStateOf(false) }
        val glow by animateFloatAsState(if (pressing) 1f else 0f, tween(180), label = "zikrPress")
        val tapNow by rememberUpdatedState({ tap() })
        val shareNow by rememberUpdatedState({ share(AzkarSearch.dhikrItem(cat, idx)) })
        val card = RoundedCornerShape(22.dp)
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .graphicsLayer { val sc = 1f - 0.015f * glow; scaleX = sc; scaleY = sc }
                .clip(card).background(P.accent.copy(alpha = 0.14f * glow)).border(1.5.dp, P.accent.copy(alpha = glow), card)
                .semantics { onClick(label = null) { tapNow(); true }; onLongClick(label = "مشاركة") { shareNow(); true } }
                .pointerInput(idx) {
                    detectTapGestures(
                        onPress = {
                            coroutineScope {
                                val show = launch { delay(140); pressing = true }
                                try { tryAwaitRelease() } finally { show.cancel(); pressing = false }
                            }
                        },
                        onTap = { tapNow() },
                        onLongPress = { shareNow() }
                    )
                }
                .verticalScroll(scroll).padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (d.title != null) {
                Text(d.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = P.accentText)
                Spacer(Modifier.height(10.dp))
            }
            Text(
                d.text, fontSize = (textSize / appScale).sp, lineHeight = (textSize * 1.77f / appScale).sp, fontFamily = FontFamily.Serif,
                textAlign = TextAlign.Center, color = P.text
            )
            if (d.note != null) {
                Spacer(Modifier.height(16.dp))
                Text(d.note, fontSize = 14.sp, lineHeight = 24.sp, color = P.muted, textAlign = TextAlign.Center)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DockButton("السابق", idx > 0) { idx -= 1 }
            Box(
                Modifier.weight(1f).heightIn(min = 64.dp).clip(RoundedCornerShape(18.dp)).background(P.accent)
                    .clickable { tap() },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        left == 0 -> Text("تمّ", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = P.on)
                        d.count == 1 -> Text("اضغط للمتابعة", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = P.on)
                        else -> {
                            Text(Fmt.ar(left), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = P.on)
                            Text("متبقٍ", fontSize = 15.sp, color = P.on)
                        }
                    }
                }
            }
            DockButton("تخطي", idx < items.lastIndex) { idx += 1 }
        }
    }
}

/** Small side button in the bottom reading bar. */
@Composable
private fun DockButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.width(76.dp).heightIn(min = 64.dp).clip(RoundedCornerShape(18.dp)).background(P.card2)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 14.sp, color = if (enabled) P.text else P.muted.copy(alpha = 0.4f))
    }
}

/** Button to enlarge/shrink the zikr font in the reading screen header. */
@Composable
private fun SizeButton(text: String, desc: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp).clip(RoundedCornerShape(12.dp)).background(P.card2)
            .clickable(enabled = enabled, onClickLabel = desc, onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (enabled) P.accentText else P.muted.copy(alpha = 0.4f))
    }
}
