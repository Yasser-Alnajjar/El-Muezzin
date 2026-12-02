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
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.*
import kotlinx.coroutines.launch
import java.time.temporal.ChronoUnit

@Composable
fun RamadanScreen(s: AppSettings, store: Store, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val now = rememberNow()
    val today = PrayerCalc.dateOf(now)
    val adj = s.hijriAdjust
    val h = PrayerCalc.h(today, adj)
    val inRamadan = h.m == 9
    val start = PrayerCalc.ramadanStart(today, adj)
    val year = if (inRamadan) h.y else PrayerCalc.h(start, adj).y
    val dayNo = if (inRamadan) h.d else 0
    val day = remember(s, today) { PrayerCalc.day(s, today) }
    val log by store.fastLog(year).collectAsState(initial = "0".repeat(30))

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        PageHeader(
            Fmt.ar("رمضان $year"),
            if (inRamadan) "اليوم ${Fmt.ar(dayNo)}، ${Fmt.weekday(today)} ${Fmt.greg(today)}"
            else "يبدأ تقريباً ${Fmt.weekday(start)} ${Fmt.greg(start)}، بعد ${Fmt.ar(ChronoUnit.DAYS.between(today, start))} يوم",
            back
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeTile("الإمساك", Fmt.time(day.imsak), Icons.Filled.DarkMode, false, Modifier.weight(1f))
            TimeTile("الإفطار", Fmt.time(day.times.getValue(Prayer.MAGHRIB)), Icons.Filled.WbTwilight, true, Modifier.weight(1f))
        }
        if (!inRamadan) {
            Text("مواعيد اليوم، لمن يصوم تطوعاً.", fontSize = 12.sp, color = P.muted, modifier = Modifier.padding(top = 6.dp))
        }

        // Countdown to iftar, or to imsak after Maghrib
        val iftar = day.times.getValue(Prayer.MAGHRIB)
        val (label, target, from) = if (now < iftar && now >= day.imsak) Triple("متبقي على الإفطار", iftar, day.imsak)
        else {
            val tomorrow = PrayerCalc.day(s, if (now < day.imsak) today else today.plusDays(1))
            Triple("متبقي على الإمساك", tomorrow.imsak, iftar)
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Ring(((now - from).toFloat() / (target - from)).coerceIn(0f, 1f), 180.dp, 12.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, fontSize = 13.sp, color = P.accentText)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(Fmt.countdown(target - now), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("متابعة الصيام", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(if (inRamadan) "اضغط على اليوم لتغييره" else "تُفعّل في رمضان", fontSize = 12.sp, color = P.muted)
            }
            (0 until 30).chunked(10).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { i ->
                        val v = log.getOrElse(i) { '0' }
                        val n = i + 1
                        val editable = inRamadan && n <= dayNo
                        Box(
                            Modifier.weight(1f).heightIn(min = 28.dp).clip(CircleShape)
                                .background(if (v == '1') P.accent else if (v == '2') Color.Transparent else P.card2)
                                .then(
                                    if (v == '2') Modifier.border(1.5.dp, P.danger, CircleShape)
                                    else if (n == dayNo) Modifier.border(1.5.dp, P.accentText, CircleShape) else Modifier
                                )
                                .clickable(enabled = editable, role = Role.Button, onClickLabel = "اليوم ${Fmt.ar(n)}") {
                                    val next = when (v) { '1' -> '2'; '2' -> '0'; else -> '1' }
                                    val arr = log.padEnd(30, '0').toCharArray(); arr[i] = next
                                    scope.launch { store.setFastLog(year, String(arr)) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(Fmt.ar(n), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                color = when (v) { '1' -> P.on; '2' -> P.danger; else -> P.muted })
                        }
                    }
                }
            }
            val fasted = log.count { it == '1' }
            val missed = log.count { it == '2' }
            val left = if (inRamadan) PrayerCalc.monthLength(year, 9) - dayNo + 1 else PrayerCalc.monthLength(year, 9)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("صُمت", fasted, Modifier.weight(1f))
                Stat("فاتني", missed, Modifier.weight(1f))
                Stat("متبقي", left, Modifier.weight(1f))
            }
        }

        Spacer(Modifier.height(12.dp))
        Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            ToggleRow("تذكير السحور", "قبل الإمساك بـ ${Fmt.ar(s.suhoorMinutes)} دقيقة", s.suhoorOn) {
                scope.launch { store.set(Store.K.suhoorOn, it) }
            }
        }
    }
}

@Composable
private fun TimeTile(label: String, time: String, icon: androidx.compose.ui.graphics.vector.ImageVector, accent: Boolean, modifier: Modifier) {
    val fg = if (accent) P.on else P.text
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(if (accent) P.accent else P.card).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(16.dp), tint = if (accent) P.on else P.muted)
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 13.sp, color = if (accent) P.on else P.muted)
        }
        Text(time, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = fg, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(P.card2).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(Fmt.ar(value), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(label, fontSize = 12.sp, color = P.muted)
    }
}
