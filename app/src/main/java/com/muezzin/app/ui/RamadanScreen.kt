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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.*
import kotlinx.coroutines.launch
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RamadanScreen(s: AppSettings, store: Store, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val now = rememberNow()
    val today = PrayerCalc.dateOf(now)
    // The current Ramadan (or the next one), with the user's start correction applied to all of its dates
    val period = remember(s, today) { Ramadan.current(today, s) }
    val inRamadan = today in period
    val start = period.start
    val year = period.year
    val dayNo = period.dayOf(today)
    val day = remember(s, today) { PrayerCalc.day(s, today) }
    val log by store.fastLog(year).collectAsState(initial = null)
    // Records are tied to Gregorian dates, so a day's status is looked up by the date that day falls on now
    fun statusOf(n: Int) = log?.statusOn(period.dateOf(n)) ?: FastStatus.UNSPECIFIED
    var pickDay by remember { mutableStateOf<Int?>(null) }
    var suhoorTime by remember { mutableStateOf(false) }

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
                Text(if (inRamadan) "اضغط على اليوم لتحديد حالته" else "تُفعّل في رمضان", fontSize = 12.sp, color = P.muted)
            }
            (1..FastStatus.DAYS).chunked(10).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { n ->
                        if (n > period.length) { Spacer(Modifier.weight(1f)); return@forEach }
                        val v = statusOf(n)
                        val editable = FastStatus.editable(n, dayNo, period.length)
                        val c = statusColor(v)
                        Box(
                            Modifier.weight(1f).heightIn(min = 32.dp).alpha(if (editable) 1f else 0.4f).clip(CircleShape)
                                .background(if (v == FastStatus.UNSPECIFIED) P.card2 else c)
                                .then(if (n == dayNo) Modifier.border(2.5.dp, P.accentText, CircleShape) else Modifier)
                                .clickable(enabled = editable, role = Role.Button, onClickLabel = "حالة اليوم ${Fmt.ar(n)}") { pickDay = n }
                                .semantics { stateDescription = if (editable) statusLabel(v) else "لم يأتِ بعد" },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(Fmt.ar(n), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                color = if (v == FastStatus.UNSPECIFIED) P.muted else P.bg)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                statusOrder.forEach { st ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(statusColor(st)))
                        Spacer(Modifier.width(4.dp))
                        Text(statusLabel(st), fontSize = 11.sp, color = P.muted)
                    }
                }
                Text("الباهت: لم يأتِ بعد", fontSize = 11.sp, color = P.muted)
            }
            Text("تظهر الألوان نفسها على أيام رمضان في التقويم للمراجعة فقط، والتعديل من هنا.", fontSize = 11.sp, color = P.muted)
            val days = (1..period.length).map(::statusOf)
            val fasted = days.count { it == FastStatus.FASTED }
            val missed = days.count { it == FastStatus.MISSED }
            val left = if (inRamadan) period.length - dayNo + 1 else period.length
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("صُمت", fasted, Modifier.weight(1f))
                Stat("فاتني", missed, Modifier.weight(1f))
                Stat("متبقي", left, Modifier.weight(1f))
            }
        }

        // Moon sighting correction: an absolute choice per year, so changing it again replaces it instead of adding up
        Spacer(Modifier.height(12.dp))
        Panel {
            Text("بداية رمضان", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("المحسوبة: ${Fmt.weekday(period.calculatedStart)} ${Fmt.greg(period.calculatedStart)}" +
                (if (period.shift != 0) "\nالمعتمدة: ${Fmt.weekday(start)} ${Fmt.greg(start)}" else "") +
                "\nعدد الأيام ${Fmt.ar(period.length)}، وعيد الفطر ${Fmt.weekday(period.eid)} ${Fmt.greg(period.eid)}",
                fontSize = 12.sp, color = P.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1 to "قبلها بيوم", 0 to "كما حُسبت", -1 to "بعدها بيوم").forEach { (v, t) ->
                    Chip(t, period.shift == v, Modifier.weight(1f)) { scope.launch { store.setRamadanShift(year, v) } }
                }
            }
            Text("إن ثبتت رؤية الهلال في يوم مختلف، عدّل البداية هنا وتتبعها أيام الشهر وتذكير السحور. يبقى العيد على موعده المحسوب، والشهر بين ٢٩ و٣٠ يوماً.",
                fontSize = 12.sp, color = P.muted)
        }

        Spacer(Modifier.height(12.dp))
        Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), gap = 0.dp) {
            val next = remember(s, today) { Suhoor.next(s) }
            ToggleRow("تذكير السحور", suhoorSummary(s, next), s.suhoorOn) {
                scope.launch { store.set(Store.K.suhoorOn, it) }
            }
            if (s.suhoorOn) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    Chip("تلقائي (قبل الفجر)", s.suhoorAuto, Modifier.weight(1f)) { scope.launch { store.set(Store.K.suhoorAuto, true) } }
                    Chip("وقت أختاره", !s.suhoorAuto, Modifier.weight(1f)) { scope.launch { store.set(Store.K.suhoorAuto, false) } }
                }
                if (s.suhoorAuto) {
                    Stepper("قبل الفجر بـ", Fmt.ar("${s.suhoorBeforeFajr} د"),
                        onMinus = { scope.launch { store.setSuhoorBeforeFajr(s.suhoorBeforeFajr - Suhoor.STEP) } },
                        onPlus = { scope.launch { store.setSuhoorBeforeFajr(s.suhoorBeforeFajr + Suhoor.STEP) } },
                        input = StepperInput("دقيقة", s.suhoorBeforeFajr, Suhoor.MIN_BEFORE_FAJR, Suhoor.MAX_BEFORE_FAJR) {
                            scope.launch { store.setSuhoorBeforeFajr(it) }
                        })
                    Text("يُحسب كل ليلة من وقت الفجر في مدينتك", fontSize = 12.sp, color = P.muted,
                        modifier = Modifier.padding(bottom = 8.dp))
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("كل ليلة الساعة ${Fmt.minuteOfDay(s.suhoorMinute)}", Modifier.weight(1f), fontSize = 14.sp)
                    TextButton(onClick = { suhoorTime = true }) { Text("تغيير الوقت", color = P.accentText) }
                }
            }
        }
    }

    pickDay?.let { n ->
        val date = period.dateOf(n)
        AlertDialog(
            onDismissRequest = { pickDay = null },
            title = { Text("اليوم ${Fmt.ar(n)} من رمضان") },
            text = {
                Column {
                    Text("${Fmt.weekday(date)} ${Fmt.greg(date)}", fontSize = 13.sp, color = P.muted)
                    Spacer(Modifier.height(8.dp))
                    statusOrder.forEach { st ->
                        val selected = statusOf(n) == st
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (selected) P.card2 else Color.Transparent)
                                .clickable(role = Role.RadioButton) {
                                    scope.launch { store.setFastStatus(year, date, st) }
                                    pickDay = null
                                }
                                .semantics { this.selected = selected }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(14.dp).clip(CircleShape).background(statusColor(st)))
                            Spacer(Modifier.width(10.dp))
                            Text(statusLabel(st), Modifier.weight(1f), fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                            if (selected) Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = P.accentText)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pickDay = null }) { Text("إلغاء") } }
        )
    }

    if (suhoorTime) {
        val state = rememberTimePickerState(s.suhoorMinute / 60, s.suhoorMinute % 60, false)
        AlertDialog(
            onDismissRequest = { suhoorTime = false },
            title = { Text("وقت تذكير السحور") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { store.setSuhoorMinute(state.hour * 60 + state.minute) }
                    suhoorTime = false
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { suhoorTime = false }) { Text("إلغاء") } }
        )
    }
}

/** Summary line of the Suhoor reminder, shared by the Ramadan screen and the reminders page. */
fun suhoorSummary(s: AppSettings, next: Long?): String {
    if (!s.suhoorOn) return "متوقف"
    val mode = if (s.suhoorAuto) "قبل الفجر بـ ${Fmt.ar(s.suhoorBeforeFajr)} دقيقة" else "الساعة ${Fmt.minuteOfDay(s.suhoorMinute)}"
    return if (next == null) mode else "$mode، القادم ${Fmt.weekday(PrayerCalc.dateOf(next))} ${Fmt.time(next)}"
}

internal val statusOrder = listOf(FastStatus.FASTED, FastStatus.MISSED, FastStatus.UNSPECIFIED)

/** Fasting status colors, shared with the calendar so both read the same: green, red, gray. */
@Composable
internal fun statusColor(st: FastStatus): Color = when (st) {
    FastStatus.FASTED -> P.ok
    FastStatus.MISSED -> P.danger
    FastStatus.UNSPECIFIED -> P.muted
}

internal fun statusLabel(st: FastStatus) = when (st) {
    FastStatus.FASTED -> "صُمت"
    FastStatus.MISSED -> "فاتني"
    FastStatus.UNSPECIFIED -> "غير محدد"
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
