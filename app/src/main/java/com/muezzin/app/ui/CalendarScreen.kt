package com.muezzin.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.AppSettings
import com.muezzin.app.FastLog
import com.muezzin.app.Fmt
import com.muezzin.app.PrayerCalc
import com.muezzin.app.Ramadan
import com.muezzin.app.Store
import java.time.LocalDate
import kotlin.math.roundToInt
import java.time.temporal.ChronoUnit

/*
 * Day cell, as in the calendar design: Hijri number (17, line height 1.05, 2 above), Gregorian number (13, line height
 * 1.05, 2 above) and the event dot (4, 2 above and below), centred in a round cell. Both numbers are in sp, so they
 * follow the app's font size setting (0.85 / 1 / 1.15, applied in MuezzinTheme).
 */
private val HijriDaySize = 17.sp
private val GregorianDaySize = 13.sp
private const val DayNumberLineHeight = 1.05f
private val DayNumberGap = 2.dp

/**
 * A line box of exactly [lineHeight] × [fontSize] with the text centred in it, as CSS line-height does. The Arabic
 * font's own box is much taller than its digits, and Compose's lineHeight does not shrink it, so two stacked numbers
 * otherwise sit far apart. The text is never clipped; the box scales with the font size setting.
 */
private fun Modifier.lineBox(fontSize: TextUnit, lineHeight: Float) = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val h = (fontSize.toPx() * lineHeight).roundToInt()
    layout(p.width, h) { p.place(0, (h - p.height) / 2) }
}
/** Minimum only: rows grow with the text at larger font sizes. */
private val DayCellMinHeight = 46.dp
/** Space between day cells, the same across and down, and between the weekday names so they stay over their columns. */
private val DayCellGap = 7.dp
/** Padding at the top and bottom of every cell. */
private val DayCellEdge = 6.dp
/**
 * Fully rounded: a circle when the cell is square, a pill when large text makes it taller than wide (a forced circle
 * would clip the numbers there). The status border uses the same shape so the two always match.
 */
private val DayCellShape = CircleShape
private val EventDotSize = 4.dp
/** Above and below the event dot. */
private val EventDotMargin = 2.dp

@Composable
fun CalendarScreen(s: AppSettings, store: Store, open: (Page) -> Unit) {
    val today = LocalDate.now()
    val adj = s.hijriAdjust
    var offset by rememberSaveable { mutableIntStateOf(0) }
    // Hijri months follow the user's Ramadan correction, so this calendar and the Ramadan screen show the same days
    val cur = Ramadan.hijri(today, s)
    val idx = cur.y * 12 + (cur.m - 1) + offset
    val y = idx / 12
    val m = idx % 12 + 1

    val month = remember(y, m, s) {
        val (first, len) = Ramadan.month(y, m, s)
        Triple(first, len, PrayerCalc.eventDays(y, m))
    }
    val (first, len, events) = month
    val last = first.plusDays(len - 1L)
    val lead = (first.dayOfWeek.value + 1) % 7 // Saturday is the first day of the week
    // Fasting statuses recorded in Ramadan mode, read only; the Ramadan days of this grid all belong to Hijri year y
    val logs by store.fastLogs.collectAsState(initial = emptyMap<Int, FastLog>())
    val fastPeriod = remember(y, s) { Ramadan.period(y, s) }
    val fastLog = logs[y]
    val statuses = remember(first, len, today, fastLog, fastPeriod) {
        (1..len).associateWith { Ramadan.calendarStatus(first.plusDays(it - 1L), today, fastLog, fastPeriod) }
    }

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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DayCellGap)) {
            heads.forEachIndexed { i, h ->
                Text(h, Modifier.weight(1f), fontSize = 11.sp, textAlign = TextAlign.Center,
                    color = if (i == 6) P.accentText else P.muted, fontWeight = if (i == 6) FontWeight.Bold else FontWeight.Normal)
            }
        }
        Spacer(Modifier.height(6.dp))
        val cells = List(lead) { 0 } + (1..len).toList()
        cells.chunked(7).forEach { week ->
            // Every cell of a week takes the height of the tallest one, so larger font sizes grow the row instead of clipping
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = DayCellGap), horizontalArrangement = Arrangement.spacedBy(DayCellGap)) {
                for (col in 0 until 7) {
                    val d = week.getOrNull(col) ?: 0
                    if (d == 0) { Spacer(Modifier.weight(1f).heightIn(min = DayCellMinHeight)); continue }
                    val g = first.plusDays(d - 1L)
                    val isToday = g == today
                    val fri = col == 6
                    val st = statuses[d]
                    val stColor = st?.let { statusColor(it) }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = DayCellMinHeight).clip(DayCellShape)
                            .background(if (isToday) P.accent else P.card)
                            .then(if (stColor != null) Modifier.border(2.dp, stColor, DayCellShape) else Modifier)
                            .then(if (st != null) Modifier.semantics { stateDescription = statusLabel(st) } else Modifier)
                            .padding(vertical = DayCellEdge),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(Fmt.ar(d), Modifier.padding(top = DayNumberGap).lineBox(HijriDaySize, DayNumberLineHeight), fontSize = HijriDaySize,
                            color = if (isToday) P.on else if (fri) P.accentText else P.text,
                            fontWeight = if (isToday || fri) FontWeight.Bold else FontWeight.Normal)
                        Text(Fmt.ar(g.dayOfMonth), Modifier.padding(top = DayNumberGap).lineBox(GregorianDaySize, DayNumberLineHeight), fontSize = GregorianDaySize,
                            color = if (isToday) P.on else P.muted)
                        // The dot's own slot, kept in every cell (empty when there is no occasion)
                        Box(Modifier.padding(vertical = EventDotMargin).size(EventDotSize)
                            .then(if (d in events) Modifier.clip(CircleShape).background(if (isToday) P.on else P.accentText) else Modifier))
                    }
                }
            }
        }

        if (statuses.values.any { it != null }) {
            Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                statusOrder.forEach { st ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(statusColor(st)))
                        Spacer(Modifier.width(4.dp))
                        Text(statusLabel(st), fontSize = 11.sp, color = P.muted)
                    }
                }
                Text("التعديل من وضع رمضان", fontSize = 11.sp, color = P.muted)
            }
        }

        Spacer(Modifier.height(10.dp))
        SectionLabel("المناسبات القادمة")
        Spacer(Modifier.height(8.dp))
        val upcoming = remember(today, s) { PrayerCalc.upcomingEvents(today, s, 3) }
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
            val period = remember(today, s) { Ramadan.current(today, s) }
            val ramadan = today in period
            val start = period.start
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
