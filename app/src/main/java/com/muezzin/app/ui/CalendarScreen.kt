package com.muezzin.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.AppSettings
import com.muezzin.app.Fmt
import com.muezzin.app.PrayerCalc
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Composable
fun CalendarScreen(s: AppSettings, open: (Page) -> Unit) {
    val today = LocalDate.now()
    val adj = s.hijriAdjust
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val cur = PrayerCalc.h(today, adj)
    val idx = cur.y * 12 + (cur.m - 1) + offset
    val y = idx / 12
    val m = idx % 12 + 1

    val month = remember(y, m, adj) {
        val first = PrayerCalc.gregOf(y, m, 1, adj)
        val len = PrayerCalc.monthLength(y, m)
        Triple(first, len, PrayerCalc.eventDays(y, m))
    }
    val (first, len, events) = month
    val last = first.plusDays(len - 1L)
    val lead = (first.dayOfWeek.value + 1) % 7 // Saturday is the first day of the week

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("التقويم", Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = P.accentText)
            Text("أم القرى، تعديل ${Fmt.ar(adj)} يوم", fontSize = 13.sp, color = P.muted)
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(18.dp)).background(P.card).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { offset-- }) { Icon(Icons.Filled.ChevronRight, "الشهر السابق", tint = P.muted) }
            Column(Modifier.weight(1f).clickable { offset = 0 }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Fmt.ar("${PrayerCalc.hijriMonths[m - 1]} $y"), fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                val gm = if (first.monthValue == last.monthValue) Fmt.gregMonths[first.monthValue - 1]
                else "${Fmt.gregMonths[first.monthValue - 1]} – ${Fmt.gregMonths[last.monthValue - 1]}"
                Text(Fmt.ar("$gm ${last.year}"), fontSize = 12.sp, color = P.muted)
            }
            IconButton(onClick = { offset++ }) { Icon(Icons.Filled.ChevronLeft, "الشهر التالي", tint = P.muted) }
        }

        Spacer(Modifier.height(10.dp))
        val heads = listOf("سبت", "أحد", "إثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            heads.forEachIndexed { i, h ->
                Text(h, Modifier.weight(1f), fontSize = 11.sp, textAlign = TextAlign.Center,
                    color = if (i == 6) P.accentText else P.muted, fontWeight = if (i == 6) FontWeight.Bold else FontWeight.Normal)
            }
        }
        Spacer(Modifier.height(6.dp))
        val cells = List(lead) { 0 } + (1..len).toList()
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in 0 until 7) {
                    val d = week.getOrNull(col) ?: 0
                    if (d == 0) { Spacer(Modifier.weight(1f).height(46.dp)); continue }
                    val g = first.plusDays(d - 1L)
                    val isToday = g == today
                    val fri = col == 6
                    Column(
                        Modifier.weight(1f).heightIn(min = 46.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (isToday) P.accent else P.card),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(Fmt.ar(d), fontSize = 16.sp, lineHeight = 17.sp,
                            color = if (isToday) P.on else if (fri) P.accentText else P.text,
                            fontWeight = if (isToday || fri) FontWeight.Bold else FontWeight.Normal)
                        Text(Fmt.ar(g.dayOfMonth), fontSize = 10.sp, lineHeight = 11.sp, color = if (isToday) P.on else P.muted)
                        if (d in events) Box(Modifier.size(4.dp).clip(CircleShape).background(if (isToday) P.on else P.accentText))
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        SectionLabel("المناسبات القادمة")
        Spacer(Modifier.height(8.dp))
        val upcoming = remember(today, adj) { PrayerCalc.upcomingEvents(today, adj, 3) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            upcoming.forEach { e ->
                val days = ChronoUnit.DAYS.between(today, e.date)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(16.dp)).background(P.card).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(e.name, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(Fmt.ar("${e.h.d} ${PrayerCalc.hijriMonths[e.h.m - 1]} ${e.h.y}") + "، " + Fmt.weekday(e.date) + " " + Fmt.gregShort(e.date),
                            fontSize = 12.sp, color = P.muted)
                    }
                    Text(if (days == 0L) "اليوم" else "بعد ${Fmt.ar(days)} يوم", fontSize = 12.sp, color = P.accentText)
                }
            }
            val ramadan = PrayerCalc.isRamadan(today, adj)
            val start = PrayerCalc.ramadanStart(today, adj)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(16.dp)).background(P.accent)
                    .clickable { open(Page.RAMADAN) }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (ramadan) "رمضان كريم" else "رمضان (تقريبي)", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = P.on)
                    Text(if (ramadan) "الإمساك والإفطار ومتابعة الصيام" else "يبدأ ${Fmt.weekday(start)} ${Fmt.greg(start)}",
                        fontSize = 12.sp, color = P.on)
                }
                Text("وضع رمضان", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = P.on)
                Icon(Icons.Filled.ChevronLeft, null, Modifier.size(18.dp), tint = P.on)
            }
        }
    }
}
