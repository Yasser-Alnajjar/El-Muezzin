package com.muezzin.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.muezzin.app.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** "٨:٠٠ م" for a minute of the day. */
internal fun minuteLabel(m: Int): String {
    val h = m / 60
    val h12 = (h % 12).let { if (it == 0) 12 else it }
    return Fmt.ar(String.format(java.util.Locale.US, "%d:%02d", h12, m % 60)) + if (h < 12) " ص" else " م"
}

private fun reminderSummary(w: WirdEntity): String = when (w.reminderMode) {
    ReminderMode.NONE -> "بدون تذكير"
    ReminderMode.ONCE -> "تذكير يوميًا ${minuteLabel(w.onceMinute)}"
    ReminderMode.MULTI -> "${Fmt.ar(w.multiCount)} تذكيرات: " +
        WirdReminders.minutes(w.reminderMode, w.onceMinute, w.multiCount).joinToString("، ") { minuteLabel(it) }
}

/** Today's local date; changes by itself at midnight and whenever the app is resumed. */
@Composable
private fun rememberToday(): LocalDate {
    var d by remember { mutableStateOf(LocalDate.now()) }
    val resume = rememberResumeTick()
    LaunchedEffect(resume) {
        while (true) {
            d = LocalDate.now()
            val next = d.plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            delay((next - System.currentTimeMillis()).coerceAtLeast(1000L) + 500L)
        }
    }
    return d
}

/** The Quran units of this app (reader pages, quarters), built once off the main thread. */
@Composable
private fun rememberQuranUnitMap(): State<QuranUnitMap?> {
    val ctx = LocalContext.current.applicationContext
    return produceState<QuranUnitMap?>(null) {
        value = withContext(Dispatchers.Default) { runCatching { QuranUnitMap.load(ctx) { quranPages(it) } }.getOrNull() }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// أورادي: the list
// ---------------------------------------------------------------------------------------------------------------

@Composable
fun WirdHome(onNew: () -> Unit, onEdit: (Long) -> Unit, onQuran: (AyahRef) -> Unit, onDhikr: (String) -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { WirdRepository.of(ctx) }
    val scope = rememberCoroutineScope()
    val today = rememberToday()
    val map by rememberQuranUnitMap()
    val wirds by repo.wirds.collectAsState(initial = null)
    val rows by remember(today) { repo.progressSince(today.minusDays(6)) }.collectAsState(initial = emptyList())
    var deleting by remember { mutableStateOf<WirdEntity?>(null) }

    val list = wirds
    val todayDay = WirdProgress.dayOf(today)
    val active = list.orEmpty().filter { !it.paused }
    val completeToday = active.count { w -> rows.firstOrNull { it.wirdId == w.id && it.epochDay == todayDay }?.let { WirdProgress.isComplete(it.done, w.target) } == true }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PageHeader("أورادي", "ورد القرآن والأذكار اليومي")
        PrimaryButton("ورد جديد", Icons.Filled.Add, onClick = onNew)

        if (list != null && list.isEmpty()) {
            Panel {
                Icon(Icons.Filled.AutoStories, null, Modifier.size(36.dp).align(Alignment.CenterHorizontally), tint = P.accentText)
                Text("لا أوراد بعد", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text(
                    "أنشئ وردًا قرآنيًا (صفحات أو أرباع أو أجزاء) أو وردَ أذكار بعدد تكرار يومي، واضبط تذكيرًا يناسبك. كل شيء يُحفظ على هذا الجهاز فقط.",
                    fontSize = 14.sp, color = P.muted, textAlign = TextAlign.Center
                )
            }
        }
        if (active.isNotEmpty()) {
            Panel(gap = 8.dp) {
                Text("إنجاز اليوم", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = P.accentText)
                Text("أتممت ${Fmt.ar(completeToday)} من ${Fmt.ar(active.size)} ${if (active.size > 10) "وردًا" else "أوراد"}", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Dashes(completeToday, active.size)
            }
        }
        list.orEmpty().forEach { w ->
            val mine = rows.filter { it.wirdId == w.id }
            WirdCard(
                w, mine.firstOrNull { it.epochDay == todayDay }, mine, today, map,
                onEdit = { onEdit(w.id) },
                onPause = { scope.launch { repo.setPaused(w.id, !w.paused) } },
                onDelete = { deleting = w },
                onRecord = { delta -> scope.launch { if (w.kind == WirdKind.QURAN) map?.let { repo.recordQuran(w.id, delta, it) } else repo.recordAdhkar(w.id, delta) } },
                onQuran = { onQuran(w.cursor) },
                onDhikr = { w.dhikrRef?.let(onDhikr) }
            )
        }
        Text(
            "التقدم يُحفظ على هذا الجهاز ويبدأ من جديد كل يوم، وسجل الأيام السابقة يبقى. فتح المصحف وحده لا يحتسب قراءة: سجّل ما قرأته بنفسك.",
            fontSize = 12.sp, color = P.muted
        )
    }

    deleting?.let { w ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = P.card,
            title = { Text("حذف الورد؟") },
            text = { Text("سيُحذف «${w.title}» مع سجله وتذكيراته، ولا يمكن التراجع.") },
            confirmButton = { TextButton(onClick = { scope.launch { repo.delete(w.id) }; deleting = null }) { Text("حذف", color = P.danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء", color = P.muted) } }
        )
    }
}

@Composable
private fun WirdCard(
    w: WirdEntity, today: WirdProgressEntity?, week: List<WirdProgressEntity>, date: LocalDate, map: QuranUnitMap?,
    onEdit: () -> Unit, onPause: () -> Unit, onDelete: () -> Unit,
    onRecord: (Int) -> Unit, onQuran: () -> Unit, onDhikr: () -> Unit
) {
    val quran = w.kind == WirdKind.QURAN
    val done = today?.done ?: 0
    val percent = WirdProgress.percent(done, w.target)
    val complete = WirdProgress.isComplete(done, w.target)
    var menu by remember { mutableStateOf(false) }
    val doneText = if (quran) "${WirdUnits.number(w.unit, done)} من ${WirdUnits.label(w.unit, w.target)}" else "${Fmt.ar(done)} من ${Fmt.ar(w.target)}"

    Panel(gap = 10.dp, modifier = Modifier.semantics { contentDescription = "${w.title}، ${Fmt.ar(percent)} بالمئة" }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(P.card2), contentAlignment = Alignment.Center) {
                Icon(if (quran) Icons.Filled.AutoStories else Icons.Filled.WbSunny, null, Modifier.size(20.dp), tint = P.accentText)
            }
            Column(Modifier.weight(1f)) {
                Text(w.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(
                    if (quran) "ورد قرآني · ${WirdUnits.label(w.unit, w.target)} يوميًا" else "ورد أذكار · ${Fmt.ar(w.target)} مرة يوميًا",
                    fontSize = 12.sp, color = P.muted
                )
            }
            if (w.paused) Text("متوقف", fontSize = 12.sp, color = P.danger, fontWeight = FontWeight.Bold)
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.MoreVert, "خيارات ${w.title}", tint = P.muted) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = P.card) {
                    DropdownMenuItem(text = { Text("تعديل") }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(
                        text = { Text(if (w.paused) "استئناف" else "إيقاف مؤقت") },
                        leadingIcon = { Icon(if (w.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, null) },
                        onClick = { menu = false; onPause() }
                    )
                    DropdownMenuItem(text = { Text("حذف", color = P.danger) }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = P.danger) }, onClick = { menu = false; onDelete() })
                }
            }
        }

        if (!quran) Text((w.dhikrText ?: WirdValidation.dhikrOf(w.dhikrRef)?.text).orEmpty(), fontSize = 15.sp, maxLines = 3, color = P.text)

        // Progress
        LinearProgressIndicator(
            progress = { WirdProgress.fraction(done, w.target) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            color = if (complete) P.done else P.accent, trackColor = P.track, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round, drawStopIndicator = {}
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(doneText, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (complete) {
                Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp), tint = P.done)
                Spacer(Modifier.width(4.dp))
                Text("أتممت ورد اليوم", fontSize = 13.sp, color = P.done, fontWeight = FontWeight.Bold)
            } else Text("${Fmt.ar(percent)}٪", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = P.accentText)
        }
        if (!complete && !w.paused) Text(
            "المتبقي: " + if (quran) WirdUnits.label(w.unit, WirdProgress.remaining(done, w.target)) else "${Fmt.ar(WirdProgress.remaining(done, w.target))} مرة",
            fontSize = 12.sp, color = P.muted
        )

        if (quran) {
            Text("القراءة التالية: سورة ${SURAHS[w.cursorSurah - 1].name} - الآية ${Fmt.ar(w.cursorAyah)}", fontSize = 13.sp, color = P.muted)
            if (!w.paused) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlineButton("تابع القراءة", Modifier.weight(1f), onClick = onQuran)
                Button(
                    onClick = { onRecord(1) }, enabled = map != null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = P.accent, contentColor = P.on)
                ) { Text("قرأت ${WirdUnits.label(w.unit, 1)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
            if (!w.paused) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onRecord(-1) }, enabled = done > 0 && map != null) { Text("تراجع عن آخر تسجيل", color = P.muted, fontSize = 13.sp) }
                if (!complete) TextButton(onClick = { onRecord(WirdProgress.remaining(done, w.target)) }, enabled = map != null) { Text("أتممت الباقي", color = P.accentText, fontSize = 13.sp) }
            }
        } else if (!w.paused) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(72.dp).clip(CircleShape).background(if (complete) P.done else P.accent)
                        .clickable(onClickLabel = "تسجيل تكرار واحد") { onRecord(1) }
                        .semantics { contentDescription = "تسجيل تكرار، العدد ${Fmt.ar(done)}" },
                    contentAlignment = Alignment.Center
                ) { Text(Fmt.ar(done), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = P.on) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("اضغط الدائرة لتسجيل تكرار", fontSize = 13.sp, color = P.muted)
                    Row {
                        TextButton(onClick = { onRecord(-1) }, enabled = done > 0) { Text("تراجع", color = P.muted) }
                        if (w.dhikrRef != null) TextButton(onClick = onDhikr) { Text("افتح الذكر", color = P.accentText) }
                    }
                }
            }
        }

        // Last seven days, oldest first: full = done that day, half = started
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("آخر ٧ أيام", fontSize = 11.sp, color = P.muted)
            (6 downTo 0).forEach { back ->
                val d = WirdProgress.dayOf(date.minusDays(back.toLong()))
                val r = week.firstOrNull { it.epochDay == d }
                val state = when { r == null || r.done == 0 -> "لم يبدأ"; r.complete -> "أتم الورد"; else -> "بدأ" }
                Box(
                    Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp))
                        .background(when { r == null || r.done == 0 -> P.track; r.complete -> P.done; else -> P.accent.copy(alpha = 0.5f) })
                        .semantics { contentDescription = "قبل ${Fmt.ar(back)} يوم: $state" }
                )
            }
        }
        Text(reminderSummary(w), fontSize = 12.sp, color = P.muted)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Create / edit
// ---------------------------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WirdForm(editId: Long?, back: () -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { WirdRepository.of(ctx) }
    val scope = rememberCoroutineScope()
    val map by rememberQuranUnitMap()
    val editing = editId != null

    var kind by rememberSaveable { mutableStateOf(WirdKind.QURAN) }
    var title by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf(QuranUnit.PAGE) }
    var amount by rememberSaveable { mutableIntStateOf(5) } // pages, quarters or repetitions
    var halves by rememberSaveable { mutableIntStateOf(2) } // juz, in halves
    var useExisting by rememberSaveable { mutableStateOf(false) }
    var customText by rememberSaveable { mutableStateOf("") }
    var ref by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf(ReminderMode.NONE) }
    var onceMinute by rememberSaveable { mutableIntStateOf(WirdReminders.DEFAULT_ONCE_MINUTE) }
    var multi by rememberSaveable { mutableIntStateOf(WirdReminders.DEFAULT_MULTI) }
    var startSurah by rememberSaveable { mutableIntStateOf(1) }
    var showErrors by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(!editing) }
    var pickTime by remember { mutableStateOf(false) }
    var pickDhikr by remember { mutableStateOf(false) }
    var pickSurah by remember { mutableStateOf(false) }

    if (editId != null) LaunchedEffect(editId) {
        repo.get(editId)?.let { w ->
            kind = w.kind; title = w.title; unit = w.unit
            if (w.kind == WirdKind.QURAN) { if (w.unit == QuranUnit.JUZ) halves = w.target else amount = w.target }
            else amount = w.target
            useExisting = w.dhikrRef != null; customText = w.dhikrText.orEmpty(); ref = w.dhikrRef
            mode = w.reminderMode; onceMinute = w.onceMinute; multi = w.multiCount
        } ?: back()
        loaded = true
    }
    if (!loaded) return

    val quran = kind == WirdKind.QURAN
    val draft = WirdDraft(
        kind = kind, title = title, unit = unit,
        target = if (quran && unit == QuranUnit.JUZ) halves else amount,
        dhikrText = if (useExisting) null else customText, dhikrRef = if (useExisting) ref else null,
        reminderMode = mode, onceMinute = onceMinute, multiCount = multi, startSurah = startSurah
    )
    val errors = WirdValidation.validate(draft, map)
    val targetError = errors.firstOrNull { it == WirdError.TARGET_EMPTY || it == WirdError.TARGET_RANGE }
        ?.takeIf { showErrors }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PageHeader(if (editing) "تعديل الورد" else "ورد جديد", "الورد اليومي وتذكيره", onBack = back)

        if (!editing) {
            SectionLabel("نوع الورد")
            Segmented(listOf("ورد قرآني", "ورد أذكار"), kind.ordinal, Modifier.fillMaxWidth()) {
                kind = WirdKind.values()[it]; amount = if (it == 0) 5 else 100; showErrors = false
            }
        }

        if (quran) {
            SectionLabel("الكمية اليومية")
            Panel(gap = 10.dp) {
                Segmented(QuranUnit.values().map { it.ar }, unit.ordinal, Modifier.fillMaxWidth(), background = P.card2) {
                    unit = QuranUnit.values()[it]; amount = if (it == QuranUnit.RUB.ordinal) 4 else 5; showErrors = false
                }
                if (unit == QuranUnit.JUZ) {
                    Stepper(
                        "الكمية يوميًا", WirdUnits.label(QuranUnit.JUZ, halves),
                        onMinus = { if (halves > 1) halves-- }, onPlus = { if (halves < WirdValidation.maxQuran(QuranUnit.JUZ, map)) halves++ }
                    )
                } else {
                    val max = WirdValidation.maxQuran(unit, map)
                    Stepper(
                        "الكمية يوميًا", WirdUnits.label(unit, amount.coerceIn(1, max)),
                        onMinus = { if (amount > 1) amount-- }, onPlus = { if (amount < max) amount++ },
                        input = StepperInput(unit.ar, amount, 1, max) { amount = it }
                    )
                }
                val max = WirdValidation.maxQuran(unit, map)
                Text(
                    "الحد الأقصى ${if (unit == QuranUnit.JUZ) WirdUnits.label(unit, max) else WirdUnits.label(unit, max)}. " +
                        if (unit == QuranUnit.PAGE) "الصفحة هنا هي صفحة قارئ المصحف في التطبيق." else if (unit == QuranUnit.RUB) "الربع هو ربع الحزب (٢٤٠ ربعًا في المصحف)." else "الجزء ثمانية أرباع، ويمكن اختيار نصف جزء.",
                    fontSize = 12.sp, color = P.muted
                )
                if (targetError != null) ErrorText(targetError.ar)
            }
            if (!editing) {
                SectionLabel("البداية")
                Panel(gap = 8.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ابدأ من سورة ${SURAHS[startSurah - 1].name}", Modifier.weight(1f), fontSize = 15.sp)
                        TextButton(onClick = { pickSurah = true }) { Text("تغيير", color = P.accentText) }
                    }
                }
            }
        } else {
            SectionLabel("الذكر")
            Panel(gap = 10.dp) {
                Segmented(listOf("ذكر مخصص", "ذكر من التطبيق"), if (useExisting) 1 else 0, Modifier.fillMaxWidth(), background = P.card2) { useExisting = it == 1 }
                if (!useExisting) {
                    OutlinedTextField(
                        value = customText, onValueChange = { customText = it.take(WirdValidation.MAX_TEXT + 1) },
                        label = { Text("نص الذكر") }, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth(),
                        isError = showErrors && errors.any { it == WirdError.DHIKR_EMPTY || it == WirdError.DHIKR_TOO_LONG }
                    )
                } else {
                    val d = WirdValidation.dhikrOf(ref)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(d?.let { it.title ?: it.text.take(60) } ?: "لم تختر ذكرًا بعد", Modifier.weight(1f), fontSize = 15.sp, color = if (d == null) P.muted else P.text, maxLines = 2)
                        TextButton(onClick = { pickDhikr = true }) { Text(if (d == null) "اختيار" else "تغيير", color = P.accentText) }
                    }
                }
                errors.firstOrNull { it == WirdError.DHIKR_EMPTY || it == WirdError.DHIKR_TOO_LONG || it == WirdError.DHIKR_UNKNOWN }
                    ?.takeIf { showErrors }?.let { ErrorText(it.ar) }
            }
            SectionLabel("العدد اليومي")
            Panel(gap = 8.dp) {
                Stepper(
                    "عدد التكرار يوميًا", Fmt.ar(amount),
                    onMinus = { if (amount > 1) amount-- }, onPlus = { if (amount < WirdValidation.MAX_ADHKAR_TARGET) amount++ },
                    input = StepperInput("مرة", amount, 1, WirdValidation.MAX_ADHKAR_TARGET, maxDigits = 6) { amount = it }
                )
                if (targetError != null) ErrorText(targetError.ar)
            }
        }

        SectionLabel("اسم الورد (اختياري)")
        OutlinedTextField(
            value = title, onValueChange = { title = it.take(WirdValidation.MAX_TITLE + 1) }, singleLine = true,
            placeholder = { Text(if (quran) "ورد القرآن" else "مثال: الاستغفار") }, modifier = Modifier.fillMaxWidth(),
            isError = WirdError.TITLE_TOO_LONG in errors
        )

        SectionLabel("التذكير")
        Panel(gap = 10.dp) {
            Segmented(ReminderMode.values().map { it.ar }, mode.ordinal, Modifier.fillMaxWidth(), background = P.card2) { mode = ReminderMode.values()[it] }
            when (mode) {
                ReminderMode.NONE -> Text("لن يصلك إشعار لهذا الورد.", fontSize = 13.sp, color = P.muted)
                ReminderMode.ONCE -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("كل يوم الساعة ${minuteLabel(onceMinute)}", Modifier.weight(1f), fontSize = 15.sp)
                    TextButton(onClick = { pickTime = true }) { Text("تغيير الوقت", color = P.accentText) }
                }
                ReminderMode.MULTI -> {
                    Stepper(
                        "عدد التذكيرات يوميًا", Fmt.ar(multi),
                        onMinus = { if (multi > WirdReminders.MIN_MULTI) multi-- }, onPlus = { if (multi < WirdReminders.MAX_MULTI) multi++ }
                    )
                    val w = ReminderWindow()
                    Text(
                        "تتوزع بالتساوي بين ${minuteLabel(w.startMinute)} و${minuteLabel(w.endMinute)}\n" +
                            WirdReminders.minutes(mode, onceMinute, multi, w).joinToString("، ") { minuteLabel(it) },
                        fontSize = 13.sp, color = P.muted
                    )
                }
            }
            if (mode != ReminderMode.NONE && !NotificationManagerCompat.from(ctx).areNotificationsEnabled())
                Text("الإشعارات متوقفة لهذا التطبيق في إعدادات الجهاز، فلن تصلك التذكيرات حتى تفعّلها.", fontSize = 12.sp, color = P.danger)
            errors.firstOrNull { it == WirdError.MULTI_RANGE || it == WirdError.TIME_RANGE }?.let { ErrorText(it.ar) }
        }

        PrimaryButton(if (editing) "حفظ التعديل" else "إنشاء الورد") {
            showErrors = true
            if (errors.isEmpty()) scope.launch {
                val r = if (editId != null) repo.update(editId, draft, map) else repo.create(draft, map)
                if (r.ok) back()
            }
        }
        OutlineButton("إلغاء", onClick = back)
    }

    if (pickTime) {
        val state = rememberTimePickerState(onceMinute / 60, onceMinute % 60, false)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            containerColor = P.card,
            title = { Text("وقت التذكير") },
            text = { TimePicker(state) },
            confirmButton = { TextButton(onClick = { onceMinute = state.hour * 60 + state.minute; pickTime = false }) { Text("حفظ") } },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text("إلغاء") } }
        )
    }
    if (pickDhikr) DhikrPicker(
        onPick = { r, d -> ref = r; amount = d.count; pickDhikr = false },
        onDismiss = { pickDhikr = false }
    )
    if (pickSurah) SurahPicker(onPick = { startSurah = it; pickSurah = false }, onDismiss = { pickSurah = false })
}

@Composable
private fun ErrorText(text: String) = Text(text, fontSize = 12.sp, color = P.danger)

@Composable
private fun DhikrPicker(onPick: (String, Dhikr) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = P.card,
        title = { Text("اختر ذكرًا") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                Azkar.all.forEach { cat ->
                    item(key = "c-${cat.id}") { Text(cat.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = P.accentText, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) }
                    items(cat.items.size, key = { "${cat.id}:$it" }) { i ->
                        val d = cat.items[i]
                        Text(
                            d.title ?: d.text.take(70), fontSize = 15.sp, maxLines = 2,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick("${cat.id}:$i", d) }.padding(vertical = 10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء", color = P.muted) } }
    )
}

@Composable
private fun SurahPicker(onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = P.card,
        title = { Text("ابدأ من سورة") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(SURAHS.size, key = { it }) { i ->
                    Text(
                        "${Fmt.ar(i + 1)}. ${SURAHS[i].name}", fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(i + 1) }.padding(vertical = 12.dp)
                    )
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء", color = P.muted) } }
    )
}
