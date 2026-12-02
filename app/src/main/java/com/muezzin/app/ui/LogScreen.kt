package com.muezzin.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.AppSettings
import com.muezzin.app.Azkar
import com.muezzin.app.PrayerCalc
import com.muezzin.app.Fmt
import com.muezzin.app.Prayer
import com.muezzin.app.Store
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Log of the last 14 days: prayers performed and azkar completed. */
@Composable
fun LogView(store: Store, today: LocalDate, s: AppSettings) {
    val now = rememberNow()
    val scope = rememberCoroutineScope()
    val prayers by store.prayerLog.collectAsState(initial = emptyMap())
    val azkar by store.azkarLog.collectAsState(initial = emptyMap())
    val fard = Prayer.values().filter { it.fard }
    val week = (0L..6L).map { today.minusDays(it) }
    // Entries for future days (if the clock changed) are not counted
    val weekPrayed = week.sumOf { d -> if (d.isAfter(today)) 0 else prayers[d]?.count { it.fard } ?: 0 }
    val weekAzkar = week.sumOf { d -> azkar[d]?.values?.sum() ?: 0 }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("الصلوات، آخر ٧ أيام", "${Fmt.ar(weekPrayed)} من ${Fmt.ar(week.size * fard.size)}", Modifier.weight(1f))
            Tile("الأذكار المكتملة", Fmt.ar(weekAzkar), Modifier.weight(1f))
        }
        Text("نسيت تسجيل صلاة؟ اضغط على دائرتها في اليوم المطلوب. لا يمكن تسجيل صلاة لم يحن وقتها.", fontSize = 12.sp, color = P.muted)
        (0L..13L).map { today.minusDays(it) }.forEach { d ->
            val prayed = prayers[d] ?: emptySet()
            val az = azkar[d] ?: emptyMap()
            Panel(radius = 18.dp, padding = PaddingValues(14.dp), gap = 10.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (d == today) "اليوم" else Fmt.weekday(d), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            color = if (d == today) P.accentText else P.text)
                        Text(Fmt.gregShort(d), fontSize = 12.sp, color = P.muted)
                    }
                    Text("${Fmt.ar(prayed.count { it.fard })} من ${Fmt.ar(fard.size)}", fontSize = 13.sp, color = P.muted)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    fard.forEach { p ->
                        val on = p in prayed
                        // Today's prayer can't be logged before its time starts
                        val open = d.isBefore(today) || PrayerCalc.day(s, d).timeOf(p) <= now
                        Column(
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .then(if (open) Modifier.clickable { scope.launch { store.togglePrayer(d, p) } } else Modifier)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                Modifier.size(30.dp).clip(CircleShape)
                                    .then(if (on) Modifier.background(P.accent) else Modifier.border(1.5.dp, P.track, CircleShape)),
                                contentAlignment = Alignment.Center
                            ) { if (on) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = P.on) }
                            Text(p.ar, fontSize = 11.sp, color = if (on) P.text else P.muted.copy(alpha = if (open) 1f else 0.45f))
                        }
                    }
                }
                val line = Azkar.all.mapNotNull { c ->
                    val n = az[c.id] ?: return@mapNotNull null
                    val name = c.name.removePrefix("أذكار ")
                    if (n >= c.items.size) "$name ✓" else "$name ${Fmt.ar(n)}/${Fmt.ar(c.items.size)}"
                }
                Text(
                    if (line.isEmpty()) "لم تُسجَّل أذكار" else "الأذكار: " + line.joinToString("، "),
                    fontSize = 13.sp, color = if (line.isEmpty()) P.muted else P.text
                )
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(P.card).border(1.dp, P.line, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(label, fontSize = 12.sp, color = P.muted)
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = P.accentText, textAlign = TextAlign.Start)
    }
}
