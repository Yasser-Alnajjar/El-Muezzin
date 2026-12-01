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
import java.time.DayOfWeek

@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    return now
}

@Composable
fun TimesScreen(s: AppSettings, open: (Page) -> Unit) {
    var weekly by rememberSaveable { mutableStateOf(false) }
    val now = rememberNow()
    val today = PrayerCalc.dateOf(now)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        if (weekly) {
            PageHeader("جدول الأسبوع", "${s.place}، ${Fmt.ar(today.dayOfMonth)} – ${Fmt.greg(today.plusDays(6))}")
        } else {
            Text(PrayerCalc.hijri(today, s.hijriAdjust), fontSize = 26.sp, fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif, color = P.accentText)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Icon(Icons.Filled.LocationOn, null, Modifier.size(14.dp), tint = P.muted)
                Spacer(Modifier.width(4.dp))
                Text("${s.place}، ${Fmt.greg(today)} م", fontSize = 14.sp, color = P.muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Segmented(listOf("اليوم", "الأسبوع"), if (weekly) 1 else 0, Modifier.fillMaxWidth(), height = 36.dp, background = P.card) {
            weekly = it == 1
        }
        Spacer(Modifier.height(12.dp))
        if (weekly) Weekly(s, today, open) else Today(s, now)
    }
}

@Composable
private fun Today(s: AppSettings, now: Long) {
    val today = PrayerCalc.dateOf(now)
    val day = remember(s, today) { PrayerCalc.day(s, today) }
    val next = remember(s, now / 60_000) { PrayerCalc.next(s, now) }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("الصلاة القادمة", fontSize = 14.sp, color = P.accentText, fontWeight = FontWeight.Bold)
        Text(next.prayer.ar, fontSize = 80.sp, lineHeight = 84.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Serif, color = P.text)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(Fmt.time(next.time), fontSize = 22.sp, color = P.muted)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(Fmt.countdown(next.time - now), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = P.accentText)
            }
        }
        SunArc(next.progress(now), Modifier.fillMaxWidth().height(80.dp).padding(top = 8.dp))
    }
    Spacer(Modifier.height(10.dp))

    val rows = listOf<Triple<String, Long, Prayer?>>(
        Triple("الفجر", day.times.getValue(Prayer.FAJR), Prayer.FAJR),
        Triple("الشروق", day.sunrise, null),
        Triple("الظهر", day.times.getValue(Prayer.DHUHR), Prayer.DHUHR),
        Triple("العصر", day.times.getValue(Prayer.ASR), Prayer.ASR),
        Triple("المغرب", day.times.getValue(Prayer.MAGHRIB), Prayer.MAGHRIB),
        Triple("العشاء", day.times.getValue(Prayer.ISHA), Prayer.ISHA)
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (name, t, p) ->
                    val isNext = p != null && p == next.prayer && t == next.time
                    val done = t <= now
                    val bg = if (isNext) P.accent else P.card
                    val fg = when { isNext -> P.on; done -> P.muted; else -> P.text }
                    val icon = when {
                        done -> Icons.Filled.Check
                        p == null -> Icons.Filled.WbSunny
                        else -> when (s.prayers.getValue(p).mode) {
                            AlertMode.ADHAN -> Icons.Filled.NotificationsActive
                            AlertMode.VIBRATE -> Icons.Filled.Vibration
                            AlertMode.SILENT -> Icons.Filled.NotificationsOff
                        }
                    }
                    val tint = when { isNext -> P.on; done -> P.done; else -> P.accentText }
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(bg)
                            .then(if (isNext) Modifier else Modifier.border(1.dp, P.line, RoundedCornerShape(22.dp))).padding(14.dp),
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
    }
}

@Composable
private fun Weekly(s: AppSettings, today: java.time.LocalDate, open: (Page) -> Unit) {
    val days = remember(s, today) { (0L..6L).map { PrayerCalc.day(s, today.plusDays(it)) } }
    val cols = listOf("اليوم") + Prayer.values().map { it.ar }

    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(30.dp), verticalAlignment = Alignment.CenterVertically) {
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
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(14.dp))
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
                    Text(Fmt.time(d.times.getValue(p), false), Modifier.weight(1f), fontSize = 14.sp, color = fg,
                        textAlign = TextAlign.Center, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
    val friday = days.firstOrNull { it.date.dayOfWeek == DayOfWeek.FRIDAY }
    if (friday != null && (s.fridayOn || s.kahfOn)) {
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.Transparent)
                .clickable { open(Page.REMINDERS) }
                .then(Modifier.outlineIf(true, P.track, 14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("الجمعة ${Fmt.gregShort(friday.date)}: تذكير الجمعة وسورة الكهف مفعّل", fontSize = 13.sp, color = P.accentText)
        }
    }
}
