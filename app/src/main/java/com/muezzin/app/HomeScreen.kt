package com.muezzin.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

private val ar = Locale("ar")
fun fmtTime(t: Long): String = SimpleDateFormat("hh:mm a", ar).format(Date(t))

@Composable
fun HomeScreen(s: AppSettings, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    val days = remember(s, today) { listOf(PrayerCalc.day(s, today), PrayerCalc.day(s, today.plusDays(1))) }
    val upcoming = remember(days) {
        days.flatMap { d -> d.times.map { it.key to it.value } }.sortedBy { it.second }
    }
    val next = upcoming.firstOrNull { it.second > now }
    val remain = ((next?.second ?: now) - now) / 1000

    LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(PrayerCalc.hijri(today, s.hijriAdjust), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                SimpleDateFormat("EEEE d MMMM yyyy", ar).format(Date(now)) + " م  •  " + s.place,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        item {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(Modifier.padding(20.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("الصلاة القادمة", style = MaterialTheme.typography.titleMedium)
                    Text(next?.first?.ar ?: "-", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Text(next?.let { fmtTime(it.second) } ?: "", fontSize = 18.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        String.format(ar, "%02d:%02d:%02d", remain / 3600, remain % 3600 / 60, remain % 60),
                        fontSize = 40.sp, fontWeight = FontWeight.Light
                    )
                    Text("متبقي على الأذان", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        val d = days[0]
        val rows = buildList {
            add(Triple("الفجر", d.times.getValue(Prayer.FAJR), Prayer.FAJR))
            add(Triple("الشروق", d.sunrise, null))
            add(Triple("الظهر", d.times.getValue(Prayer.DHUHR), Prayer.DHUHR))
            add(Triple("العصر", d.times.getValue(Prayer.ASR), Prayer.ASR))
            add(Triple("المغرب", d.times.getValue(Prayer.MAGHRIB), Prayer.MAGHRIB))
            add(Triple("العشاء", d.times.getValue(Prayer.ISHA), Prayer.ISHA))
        }
        items(rows) { (name, t, p) ->
            val isNext = p != null && p == next?.first && next.second == t
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (isNext) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(name, fontSize = 18.sp, fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal)
                    Text(fmtTime(t), fontSize = 18.sp, fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}
