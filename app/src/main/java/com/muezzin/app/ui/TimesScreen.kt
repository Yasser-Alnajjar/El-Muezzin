package com.muezzin.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection
import com.muezzin.app.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek

@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    return now
}

@Composable
fun TimesScreen(s: AppSettings, store: Store, open: (Page) -> Unit) {
    var view by rememberSaveable { mutableIntStateOf(0) }
    val now = rememberNow()
    val today = PrayerCalc.dateOf(now)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        if (view == 2) {
            PageHeader("السجل", "الصلوات والأذكار في آخر ١٤ يوماً")
        } else if (view == 1) {
            PageHeader("جدول الأسبوع", "${s.place}، ${Fmt.ar(today.dayOfMonth)} – ${Fmt.greg(today.plusDays(6))}")
        } else {
            Text(PrayerCalc.hijri(today, s), fontSize = 26.sp, fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif, color = P.accentText)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Icon(Icons.Filled.LocationOn, null, Modifier.size(14.dp), tint = P.muted)
                Spacer(Modifier.width(4.dp))
                Text("${s.place}، ${Fmt.greg(today)} م", fontSize = 14.sp, color = P.muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Segmented(listOf("اليوم", "الأسبوع", "السجل"), view, Modifier.fillMaxWidth(), height = 36.dp, background = P.card) {
            view = it
        }
        Spacer(Modifier.height(12.dp))
        when (view) {
            1 -> Weekly(s, today, open)
            2 -> LogView(store, today, s)
            else -> Today(s, store, now)
        }
    }
}

@Composable
private fun Today(s: AppSettings, store: Store, now: Long) {
    val today = PrayerCalc.dateOf(now)
    val scope = rememberCoroutineScope()
    val log by store.prayerLog.collectAsState(initial = emptyMap())
    val prayedToday = log[today] ?: emptySet()
    val day = remember(s, today) { PrayerCalc.day(s, today) }
    // Recomputed from timestamps every second, the same state the widgets and the pinned bar use
    val st = remember(s, now) { PrayerDisplay.of(s, now) }
    val next = st.next

    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(if (st.showElapsed) "${st.elapsedTitle} · ${Fmt.sinceMinutes(st.elapsedMs)}" else "الصلاة القادمة",
            fontSize = 14.sp, color = P.accentText, fontWeight = FontWeight.Bold)
        Text(st.focus.ar, fontSize = 80.sp, lineHeight = 84.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Serif, color = P.text)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(Fmt.time(st.focusTime), fontSize = 22.sp, color = P.muted)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(if (st.showElapsed) Fmt.elapsed(st.elapsedMs) else Fmt.countdown(next.time - now),
                    fontSize = 30.sp, fontWeight = FontWeight.Bold, color = P.accentText)
            }
        }
        SunArc(next.progress(now), Modifier.fillMaxWidth().height(80.dp).padding(top = 8.dp))
    }
    Spacer(Modifier.height(10.dp))

    val rows = listOf<Triple<String, Long, Prayer?>>(
        Triple("الفجر", day.times.getValue(Prayer.FAJR), Prayer.FAJR),
        Triple("الشروق", day.sunrise, Prayer.SHURUQ),
        Triple("الظهر", day.times.getValue(Prayer.DHUHR), Prayer.DHUHR),
        Triple("العصر", day.times.getValue(Prayer.ASR), Prayer.ASR),
        Triple("المغرب", day.times.getValue(Prayer.MAGHRIB), Prayer.MAGHRIB),
        Triple("العشاء", day.times.getValue(Prayer.ISHA), Prayer.ISHA)
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (name, t, p) ->
                    // Same day's occurrence; computed times differ by a few ms between calls, so not an exact match
                    val isNext = p != null && p == st.focus && kotlin.math.abs(t - st.focusTime) < 60_000L
                    val done = t <= now
                    val prayed = p != null && p in prayedToday
                    val bg = if (isNext) P.accent else P.card
                    val fg = when { isNext -> P.on; done && !prayed -> P.muted; else -> P.text }
                    val icon = when {
                        done -> if (prayed) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked
                        p == null -> Icons.Filled.WbSunny
                        else -> when (s.prayers.getValue(p).mode) {
                            AlertMode.ADHAN -> Icons.Filled.NotificationsActive
                            AlertMode.VIBRATE -> Icons.Filled.Vibration
                            AlertMode.SILENT -> Icons.Filled.NotificationsOff
                        }
                    }
                    val tint = when { isNext -> P.on; done && prayed -> P.ok; done -> P.muted; else -> P.accentText }
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(bg)
                            .then(if (isNext) Modifier else Modifier.border(1.dp, if (prayed) P.ok else P.line, RoundedCornerShape(22.dp)))
                            .then(if (done && p != null) Modifier.clickable { scope.launch { store.togglePrayer(today, p) } } else Modifier)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), fontSize = 18.sp, color = fg, fontFamily = FontFamily.Serif,
                                fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal)
                            Icon(icon, null, Modifier.size(18.dp), tint = tint)
                        }
                        Text(Fmt.time(t), fontSize = 20.sp, color = fg, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Text("اضغط على الصلاة بعد أدائها لتسجيلها في السجل.", fontSize = 12.sp, color = P.muted,
            modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Weekly(s: AppSettings, today: java.time.LocalDate, open: (Page) -> Unit) {
    val days = remember(s, today) { (0L..6L).map { PrayerCalc.day(s, today.plusDays(it)) } }
    val cols = listOf("اليوم") + Prayer.values().map { it.ar }

    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
        cols.forEachIndexed { i, c ->
            Text(c, if (i == 0) Modifier.width(76.dp) else Modifier.weight(1f), fontSize = 12.sp, color = P.muted,
                textAlign = if (i == 0) TextAlign.Start else TextAlign.Center)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        days.forEachIndexed { i, d ->
            val isToday = i == 0
            val friday = d.date.dayOfWeek == DayOfWeek.FRIDAY
            val fg = if (isToday) P.on else P.text
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (isToday) P.accent else P.card).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.width(76.dp)) {
                    Text(Fmt.weekday(d.date), fontSize = 14.sp,
                        color = if (isToday) P.on else if (friday) P.accentText else P.text,
                        fontWeight = if (isToday || friday) FontWeight.Bold else FontWeight.Normal)
                    Text(Fmt.gregShort(d.date), fontSize = 11.sp, color = if (isToday) P.on else P.muted)
                }
                Prayer.values().forEach { p ->
                    Text(Fmt.time(d.times.getValue(p), false), Modifier.weight(1f), fontSize = 12.sp, color = fg,
                        textAlign = TextAlign.Center, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
    val friday = days.firstOrNull { it.date.dayOfWeek == DayOfWeek.FRIDAY }
    if (friday != null && (s.fridayOn || s.kahfOn)) {
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(Color.Transparent)
                .clickable { open(Page.REMINDERS) }
                .then(Modifier.outlineIf(true, P.track, 14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("الجمعة ${Fmt.gregShort(friday.date)}: تذكير الجمعة وسورة الكهف مفعّل", fontSize = 13.sp, color = P.accentText)
        }
    }
}
