package com.muezzin.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.muezzin.app.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------- Main settings page ----------------

@Composable
fun SettingsHub(s: AppSettings, open: (Page) -> Unit) {
    val ctx = LocalContext.current
    var msg by remember { mutableStateOf<String?>(null) }
    val method = PrayerCalc.methods.firstOrNull { it.first == s.method }?.second ?: s.method
    val custom = remember { Sounds.custom(ctx).size }
    val builtin = remember { Sounds.builtin(ctx).size }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        PageHeader("الإعدادات")
        msg?.let { Text(it, color = P.accentText, fontSize = 13.sp) }
        Spacer(Modifier.height(10.dp))
        SectionLabel("الصلاة", P.muted)
        Spacer(Modifier.height(8.dp))
        Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
            NavRow(Icons.Filled.LocationOn, "الموقع والحساب", "${s.place}، $method", false) { open(Page.LOCATION) }
            NavRow(Icons.Filled.NotificationsActive, "الأذان والتنبيهات", "أذان، اهتزاز أو صامت لكل صلاة", true) { open(Page.ADHAN) }
            NavRow(Icons.Filled.LibraryMusic, "مكتبة الأصوات",
                Fmt.ar("$builtin مدمج") + (if (custom > 0) Fmt.ar("، $custom مضاف") else "، إضافة من الموبايل"), true) { open(Page.AUDIO) }
            NavRow(Icons.Filled.Alarm, "التذكيرات", "الجمعة، سورة الكهف، قبل الصلاة", true) { open(Page.REMINDERS) }
        }
        Spacer(Modifier.height(16.dp))
        SectionLabel("التطبيق", P.muted)
        Spacer(Modifier.height(8.dp))
        Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
            NavRow(Icons.Filled.DarkMode, "وضع رمضان", "الإمساك والإفطار ومتابعة الصيام", false) { open(Page.RAMADAN) }
            NavRow(Icons.Filled.Contrast, "المظهر والإشعار الثابت",
                (if (s.autoTheme) "تلقائي حسب الوقت، " else "${s.theme.ar}، ") + if (s.bar) "شريط المواقيت مفعّل" else "شريط المواقيت متوقف", true) { open(Page.APPEARANCE) }
        }
        Spacer(Modifier.height(16.dp))
        SectionLabel("تأكد من التشغيل", P.muted)
        Spacer(Modifier.height(8.dp))
        val resume = rememberResumeTick()
        val (ready, total) = remember(resume, s, msg) { checkupSummary(ctx, s) }
        Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
            val all = ready == total
            NavRow(if (all) Icons.Filled.TaskAlt else Icons.Filled.Warning, "فحص التشغيل",
                if (all) "كل حاجة جاهزة" else "${Fmt.ar(total - ready)} محتاجة تتظبط، اضغط وكمّلها",
                false, if (all) P.ok else P.danger, if (all) P.muted else P.danger) { open(Page.CHECKUP) }
        }
        Spacer(Modifier.height(16.dp))
        SectionLabel("عن أُنْس", P.muted)
        Spacer(Modifier.height(8.dp))
        Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
            NavRow(Icons.Filled.Favorite, "ادعم المطوّر", "اختياري، والتطبيق هيفضل بلا إعلانات", false) { open(Page.SUPPORT) }
            val upd by com.muezzin.app.Updater.pending.collectAsState()
            NavRow(Icons.Filled.Download, "التحديثات",
                upd?.let { "إصدار جديد متاح ${Fmt.ar(it.version)}" } ?: "الإصدار الحالي والتحقق من إصدار أحدث",
                true, subColor = if (upd != null) P.accentText else P.muted, badge = upd != null) { open(Page.UPDATES) }
            NavRow(Icons.Filled.Info, "حول", "أُنْس ومعلومات عن المطوّر", true) { open(Page.ABOUT) }
        }
    }
}

// ---------------- Location and calculation ----------------

@Composable
fun LocationPage(s: AppSettings, store: Store, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }

    fun fetchGps() {
        msg = "جارٍ تحديد الموقع..."
        Loc.fetch(ctx) { loc ->
            if (loc == null) msg = "تعذّر تحديد الموقع. فعّل GPS وجرّب في مكان مفتوح."
            else scope.launch { store.setLocation(true, loc.latitude, loc.longitude, "موقعي (GPS)"); msg = "تم تحديث الموقع" }
        }
    }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) fetchGps() else msg = "لم يتم منح صلاحية الموقع"
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader("الموقع والحساب", onBack = back)
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("الموقع"); Spacer(Modifier.weight(1f))
                Text(Fmt.ar(String.format(java.util.Locale.US, "%.2f ، %.2f", s.lat, s.lon)), fontSize = 12.sp, color = P.muted)
            }
            Text(s.place, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            msg?.let { Text(it, fontSize = 13.sp, color = P.accentText) }
            Segmented(listOf("اختيار مدينة", "تحديد بـ GPS"), if (s.useGps) 1 else 0, Modifier.fillMaxWidth()) {
                if (it == 0) dialog = "city"
                else {
                    val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (granted) fetchGps() else locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
        }
        Panel {
            SectionLabel("طريقة الحساب")
            Row(
                Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(14.dp)).background(P.card2)
                    .clickable { dialog = "method" }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(PrayerCalc.methods.firstOrNull { it.first == s.method }?.second ?: s.method, Modifier.weight(1f), fontSize = 15.sp)
                Icon(Icons.Filled.ChevronLeft, null, tint = P.muted)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("مذهب العصر", Modifier.weight(1f), fontSize = 15.sp)
                Segmented(listOf("شافعي", "حنفي"), if (s.madhab == "HANAFI") 1 else 0, Modifier.width(170.dp), height = 34.dp) {
                    scope.launch { store.set(Store.K.madhab, if (it == 1) "HANAFI" else "SHAFI") }
                }
            }
        }
        Panel(gap = 4.dp) {
            SectionLabel("تعديل المواقيت بالدقائق")
            Prayer.values().forEach { p ->
                val v = s.prayers.getValue(p).offset
                Stepper(p.ar, if (v == 0) "٠ د" else Fmt.ar((if (v > 0) "+" else "") + "$v د"),
                    if (v == 0) P.muted else P.accentText,
                    onMinus = { scope.launch { store.setOffset(p, v - 1) } },
                    onPlus = { scope.launch { store.setOffset(p, v + 1) } },
                    input = StepperInput("دقيقة", v, -60, 60) { scope.launch { store.setOffset(p, it) } })
            }
        }
        Panel(gap = 4.dp) {
            SectionLabel("التاريخ الهجري")
            Stepper(PrayerCalc.hijriShort(java.time.LocalDate.now(), s), Fmt.ar("${s.hijriAdjust} يوم"),
                onMinus = { scope.launch { store.setHijri(s.hijriAdjust - 1) } },
                onPlus = { scope.launch { store.setHijri(s.hijriAdjust + 1) } },
                input = StepperInput("يوم", s.hijriAdjust, -2, 2) { scope.launch { store.setHijri(it) } })
            Text("لمطابقة رؤية الهلال في مصر (± يومين).", fontSize = 12.sp, color = P.muted)
        }
    }

    when (dialog) {
        "city" -> CityPickerDialog(
            current = if (s.useGps) "" else s.place,
            onPick = { place, lat, lon -> scope.launch { store.setLocation(false, lat, lon, place) }; dialog = null },
            onDismiss = { dialog = null })
        "method" -> PickerDialog("طريقة الحساب", PrayerCalc.methods, s.method,
            onPick = { scope.launch { store.set(Store.K.method, it) }; dialog = null }, onDismiss = { dialog = null })
    }
}

// ---------------- Adhan and alerts ----------------

@Composable
fun AdhanPage(s: AppSettings, store: Store, back: () -> Unit, open: (Page) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val previewer = rememberPreviewer()
    var soundFor by remember { mutableStateOf<Prayer?>(null) }
    var pickDefault by remember { mutableStateOf(false) }
    val modeIcons = listOf(Icons.Filled.VolumeUp, Icons.Filled.Vibration, Icons.Filled.NotificationsOff)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader("الأذان والتنبيهات", onBack = back)
        Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), gap = 0.dp) {
            ToggleRow("إيقاف الأذان بزر الصوت", "زر رفع أو خفض الصوت يوقف الأذان", s.volumeStop) {
                scope.launch { store.set(Store.K.volumeStop, it) }
            }
            HorizontalDivider(color = P.line)
            ToggleRow("رفع الصوت تدريجياً", "يبدأ الأذان بصوت منخفض", s.fadeIn) {
                scope.launch { store.set(Store.K.fadeIn, it) }
            }
        }
        // The "Silent" notification button needs Do Not Disturb access; we track its state every second
        var tick by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); tick++ } }
        val quietOk = remember(tick) { com.muezzin.app.Quiet.granted(ctx) }
        var quietMinutes by remember { mutableIntStateOf(com.muezzin.app.Quiet.minutes(ctx)) }
        Panel(radius = 18.dp, padding = PaddingValues(14.dp), gap = 8.dp) {
            Text("كتم الموبايل في المسجد", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
                "يظهر في إشعار الأذان والتذكير زر \"صامت ${com.muezzin.app.Quiet.label(quietMinutes)}\"، ويرجع الصوت تلقائياً بعدها.",
                fontSize = 13.sp, color = P.muted
            )
            QuietDuration(quietMinutes) { com.muezzin.app.Quiet.setMinutes(ctx, it); quietMinutes = com.muezzin.app.Quiet.minutes(ctx) }
            if (quietOk) Text("الصلاحية ممنوحة", fontSize = 13.sp, color = P.ok)
            else OutlineButton("السماح بالتحكم في الصوت") {
                ctx.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        // The default Muezzin for all the prayers; a prayer with its own Muezzin below keeps it
        val ownSound = Prayer.values().filter { s.prayers.getValue(it).soundOwn }
        Panel(radius = 18.dp, padding = PaddingValues(14.dp), gap = 8.dp) {
            Text("المؤذن الافتراضي لكل الصلوات", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            SoundRow(Sounds.nameOf(ctx, s.sound)) { pickDefault = true }
            Text(
                "كل الصلوات بتأذّن بالصوت ده. لو اخترت لصلاة معينة مؤذن تاني من تحت، هتفضل على اختيارها " +
                    "حتى لو غيّرت الافتراضي.",
                fontSize = 12.sp, color = P.muted
            )
            if (ownSound.isNotEmpty()) Text(
                "ليها مؤذن خاص: " + ownSound.joinToString("، ") { it.ar } + "، ومش هتتغير لو غيّرت الافتراضي.",
                fontSize = 12.sp, color = P.accentText, fontWeight = FontWeight.Bold
            )
        }
        // The general choice for all the prayers; a prayer that is different below is an exception
        val exceptions = Prayer.values().filter { s.prayers.getValue(it).mode == AlertMode.ADHAN && s.prayers.getValue(it).takbirException }
        Panel(radius = 18.dp, padding = PaddingValues(14.dp), gap = 8.dp) {
            Text("الأذان الافتراضي لكل الصلوات", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Segmented(listOf("الأذان كامل", "التكبير فقط"), if (s.takbirAll) 1 else 0, Modifier.fillMaxWidth(), height = 38.dp) {
                scope.launch { store.setTakbirAll(it == 1) }
            }
            Text(
                "ده الاختيار الأساسي لكل الصلوات. لو عايز صلاة معينة تبقى مختلفة، غيّرها من تحت وتبقى استثناء، " +
                    "والباقي يفضل زي ما اخترت هنا.",
                fontSize = 12.sp, color = P.muted
            )
            if (exceptions.isNotEmpty()) Text(
                "الاستثناءات: " + exceptions.joinToString("، ") { it.ar } + "، ومش هتتغير لو غيّرت الاختيار ده.",
                fontSize = 12.sp, color = P.accentText, fontWeight = FontWeight.Bold
            )
            // The general stop time, for every prayer that follows the general takbir-only choice
            if (s.takbirAll) {
                val follower = Prayer.values().firstOrNull { s.prayers.getValue(it).mode == AlertMode.ADHAN && !s.prayers.getValue(it).takbirException }
                val testSound = follower?.let { s.prayers.getValue(it).sound } ?: Sounds.DEFAULT
                HorizontalDivider(color = P.line)
                TakbirExplain()
                TakbirTuner(testSound, Sounds.nameOf(ctx, testSound), s.takbirMs, previewer, { scope.launch { store.setTakbirMs(it) } },
                    "الثواني دي بتتطبق على كل الصلوات اللي ماشية على الاختيار العام.")
            }
        }
        val day = remember(s) { PrayerCalc.day(s, java.time.LocalDate.now()) }
        Prayer.values().forEach { p ->
            val ps = s.prayers.getValue(p)
            Panel(radius = 18.dp, padding = PaddingValues(14.dp), gap = 10.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.ar, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if (!p.fard) Text("  ·  سنة", fontSize = 13.sp, color = P.accentText)
                    Spacer(Modifier.weight(1f))
                    Text(Fmt.time(day.timeOf(p)), fontSize = 13.sp, color = P.muted)
                }
                Segmented(AlertMode.values().map { it.ar }, ps.mode.ordinal, Modifier.fillMaxWidth(), height = 38.dp, icons = modeIcons) {
                    scope.launch { store.setMode(p, AlertMode.values()[it]) }
                }
                if (ps.mode == AlertMode.ADHAN) {
                    SoundRow(Sounds.nameOf(ctx, ps.sound), if (ps.soundOwn) null else "الافتراضي") { soundFor = p }
                    if (ps.soundOwn) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("مؤذن خاص بالصلاة دي", fontSize = 12.sp, color = P.accentText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { previewer.stop(); scope.launch { store.clearSound(p) } }) {
                            Text("رجّعها للافتراضي", fontSize = 12.sp, color = P.muted)
                        }
                    }
                    Segmented(listOf("الأذان كامل", "التكبير فقط"), if (ps.takbirOnly) 1 else 0, Modifier.fillMaxWidth(), height = 38.dp) {
                        scope.launch { store.setTakbirOnly(p, it == 1) }
                    }
                    if (ps.takbirException) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("استثناء من الاختيار العام", fontSize = 12.sp, color = P.accentText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { previewer.stop(); scope.launch { store.clearTakbirException(p) } }) {
                            Text("رجّعها للعام", fontSize = 12.sp, color = P.muted)
                        }
                    }
                    // Only a takbir-only exception to a full-adhan general choice needs a stop time (with its test and explanation)
                    if (!s.takbirAll && ps.takbirException && ps.takbirOnly) {
                        TakbirExplain()
                        TakbirTuner(ps.sound, Sounds.nameOf(ctx, ps.sound), ps.takbirMs, previewer,
                            { scope.launch { store.setTakbirMsFor(p, it) } }, "الثواني دي لـ ${p.ar} بس.")
                    }
                }
            }
        }
        TextButton(onClick = { open(Page.AUDIO) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("إدارة مكتبة الأصوات", color = P.accentText)
        }
    }

    if (pickDefault) {
        PickerDialog("المؤذن الافتراضي", Sounds.all(ctx).map { it.id to it.name }, s.sound,
            onPick = { previewer.stop(); scope.launch { store.setDefaultSound(it) }; pickDefault = false },
            onDismiss = { previewer.stop(); pickDefault = false },
            onPreview = { previewer.toggle(it) })
    }
    soundFor?.let { p ->
        val ps = s.prayers.getValue(p)
        if (p == Prayer.FAJR) {
            // Fajr picks between its own two adhans; the first one is its default
            PickerDialog("أذان الفجر", Sounds.FAJR.map { it.id to it.name }, ps.sound,
                onPick = { id ->
                    previewer.stop()
                    scope.launch { if (id == Sounds.FAJR_DEFAULT) store.clearSound(p) else store.setSound(p, id) }
                    soundFor = null
                },
                onDismiss = { previewer.stop(); soundFor = null },
                onPreview = { previewer.toggle(it) })
        } else {
            // The first choice ("" here) means: no own Muezzin, follow the default
            val items = listOf("" to "الافتراضي (${Sounds.nameOf(ctx, s.sound)})") + Sounds.all(ctx).map { it.id to it.name }
            PickerDialog("صوت أذان ${p.ar}", items, if (ps.soundOwn) ps.sound else "",
                onPick = { id ->
                    previewer.stop()
                    scope.launch { if (id.isEmpty()) store.clearSound(p) else store.setSound(p, id) }
                    soundFor = null
                },
                onDismiss = { previewer.stop(); soundFor = null },
                onPreview = { previewer.toggle(it.ifEmpty { s.sound }) })
        }
    }
}

/** The chosen sound, with an optional tag (e.g. "الافتراضي"); tapping it opens the picker. */
@Composable
private fun SoundRow(name: String, tag: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(P.card2)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.MusicNote, null, Modifier.size(16.dp), tint = P.accentText)
        Spacer(Modifier.width(8.dp))
        Text(name, Modifier.weight(1f), fontSize = 14.sp)
        if (tag != null) Text(tag, fontSize = 12.sp, color = P.muted, modifier = Modifier.padding(end = 10.dp))
        Text("تغيير", fontSize = 13.sp, color = P.accentText)
    }
}

// ---------------- Sound library ----------------

@Composable
fun AudioPage(s: AppSettings, store: Store, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val previewer = rememberPreviewer()
    var version by remember { mutableIntStateOf(0) }
    val builtin = remember(version) { Sounds.builtin(ctx) }
    val custom = remember(version) { Sounds.custom(ctx) }
    var msg by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<SoundItem?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { Sounds.add(ctx, uri) }
            version++; msg = if (ok) "تمت إضافة الأذان" else "تعذّرت إضافة الملف"
        }
    }

    fun usedIn(id: String): String {
        val list = Prayer.values().filter { s.prayers.getValue(it).sound == id && s.prayers.getValue(it).mode == AlertMode.ADHAN }
        return if (list.isEmpty()) "غير مستخدم" else "مستخدم في: " + list.joinToString("، ") { it.ar }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader("مكتبة الأصوات", onBack = back)
        msg?.let { Text(it, color = P.accentText, fontSize = 13.sp) }
        SectionLabel("الأذانات المدمجة", P.muted)
        builtin.forEach { snd -> SoundCard(snd, "مدمج، " + usedIn(snd.id), previewer, null) }
        if (builtin.isEmpty()) Text("لا توجد أذانات مدمجة.", fontSize = 13.sp, color = P.muted)

        SectionLabel("أذانات أضفتها", P.muted)
        if (custom.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).border(1.5.dp, P.track, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) { Text("لم تُضف أذانات بعد", fontSize = 13.sp, color = P.muted) }
        }
        custom.forEach { snd -> SoundCard(snd, "مضاف من الموبايل، " + usedIn(snd.id), previewer) { confirmDelete = snd } }

        PrimaryButton("إضافة أذان من الموبايل", Icons.Filled.Add) { picker.launch(arrayOf("audio/*")) }
        Text("ملف MP3، التطبيق يحتفظ بنسخة منه حتى لو اتمسح الأصل", fontSize = 12.sp, color = P.muted,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }

    confirmDelete?.let { snd ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("حذف ${snd.name}؟") },
            text = { Text("الصلوات التي تستخدمه سترجع للمؤذن الافتراضي.") },
            confirmButton = {
                TextButton(onClick = {
                    previewer.stop(); Sounds.delete(ctx, snd.id)
                    scope.launch { store.forgetSound(snd.id) }
                    version++; confirmDelete = null
                }) { Text("حذف", color = P.danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun SoundCard(snd: SoundItem, sub: String, previewer: Previewer, onDelete: (() -> Unit)?) {
    val playing = previewer.playing == snd.id
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(P.card)
            .outlineIf(playing, P.accent, 20.dp).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { previewer.toggle(snd.id) },
            modifier = Modifier.size(48.dp).clip(CircleShape).background(P.accent)
        ) {
            Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                if (playing) "إيقاف المعاينة" else "معاينة", tint = P.on)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(snd.name, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(sub, fontSize = 12.sp, color = P.muted)
        }
        if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "حذف", tint = P.danger) }
    }
}

// ---------------- Reminders ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersPage(s: AppSettings, store: Store, back: () -> Unit, open: (Page) -> Unit) {
    val scope = rememberCoroutineScope()
    var kahfTime by remember { mutableStateOf(false) }
    var qiyamTime by remember { mutableStateOf(false) }
    val presets = listOf(0, 10, 15, 30)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader("التذكيرات", onBack = back)
        Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), gap = 0.dp) {
            SectionLabel("يوم الجمعة")
            ToggleRow("تذكير صلاة الجمعة", "قبل أذان الظهر بـ ${Fmt.ar(s.fridayMinutes)} دقيقة", s.fridayOn) {
                scope.launch { store.set(Store.K.fridayOn, it) }
            }
            if (s.fridayOn) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                listOf(30, 45, 60, 90).forEach { m ->
                    Chip(Fmt.ar("$m د"), s.fridayMinutes == m, Modifier.weight(1f)) { scope.launch { store.set(Store.K.fridayMinutes, m) } }
                }
            }
            HorizontalDivider(color = P.line)
            ToggleRow("قراءة سورة الكهف", "الجمعة ${Fmt.minuteOfDay(s.kahfMinute)}", s.kahfOn) {
                scope.launch { store.set(Store.K.kahfOn, it) }
            }
            if (s.kahfOn) TextButton(onClick = { kahfTime = true }) { Text("تغيير الوقت", color = P.accentText) }
        }

        Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), gap = 0.dp) {
            SectionLabel("قيام الليل")
            val qiyamNext = remember(s) { Qiyam.next(s) }
            ToggleRow("تذكير قيام الليل",
                if (!s.qiyamOn) "متوقف"
                else if (s.qiyamAuto) "تلقائي: بداية الثلث الأخير من الليل، التذكير القادم ${Fmt.time(qiyamNext)}"
                else "يدوي: كل ليلة الساعة ${Fmt.minuteOfDay(s.qiyamMinute)}",
                s.qiyamOn) { scope.launch { store.set(Store.K.qiyamOn, it) } }
            if (s.qiyamOn) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    Chip("تلقائي (الثلث الأخير)", s.qiyamAuto, Modifier.weight(1f)) { scope.launch { store.set(Store.K.qiyamAuto, true) } }
                    Chip("وقت أختاره", !s.qiyamAuto, Modifier.weight(1f)) { scope.launch { store.set(Store.K.qiyamAuto, false) } }
                }
                if (s.qiyamAuto) Text("يُحسب كل ليلة من وقت المغرب إلى الفجر في مدينتك", fontSize = 12.sp, color = P.muted,
                    modifier = Modifier.padding(bottom = 8.dp))
                else TextButton(onClick = { qiyamTime = true }) { Text("تغيير الوقت", color = P.accentText) }
            }
        }

        Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), gap = 0.dp) {
            SectionLabel("الصلاة على النبي ﷺ")
            ToggleRow(
                "تذكير كل ساعة", if (s.salawatOn) "إشعار هادئ بلا صوت كل ساعة: اللهم صل وسلم على نبينا محمد" else "متوقف",
                s.salawatOn
            ) { scope.launch { store.set(Store.K.salawatOn, it) } }
        }

        AzkarReminderPanel(s, store, AzkarReminder.Kind.MORNING)
        AzkarReminderPanel(s, store, AzkarReminder.Kind.EVENING)

        Panel(gap = 4.dp) {
            SectionLabel("تذكير قبل الأذان")
            Prayer.values().forEach { p ->
                val v = s.prayers.getValue(p).reminder
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(p.ar, Modifier.width(64.dp), fontSize = 15.sp)
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        presets.forEach { m ->
                            Chip(if (m == 0) "إيقاف" else Fmt.ar("$m د"), v == m, Modifier.weight(1f)) {
                                scope.launch { store.setReminder(p, m) }
                            }
                        }
                    }
                }
            }
        }

        Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
            NavRow(Icons.Filled.DarkMode, "تذكير السحور (رمضان)",
                suhoorSummary(s, remember(s) { Suhoor.next(s) }), false) { open(Page.RAMADAN) }
        }
    }

    if (kahfTime) {
        val state = rememberTimePickerState(s.kahfMinute / 60, s.kahfMinute % 60, false)
        AlertDialog(
            onDismissRequest = { kahfTime = false },
            title = { Text("وقت تذكير سورة الكهف") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { store.set(Store.K.kahfMinute, state.hour * 60 + state.minute) }
                    kahfTime = false
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { kahfTime = false }) { Text("إلغاء") } }
        )
    }

    if (qiyamTime) {
        val state = rememberTimePickerState(s.qiyamMinute / 60, s.qiyamMinute % 60, false)
        AlertDialog(
            onDismissRequest = { qiyamTime = false },
            title = { Text("وقت تذكير قيام الليل") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { store.set(Store.K.qiyamMinute, state.hour * 60 + state.minute) }
                    qiyamTime = false
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { qiyamTime = false }) { Text("إلغاء") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AzkarReminderPanel(s: AppSettings, store: Store, k: AzkarReminder.Kind) {
    val scope = rememberCoroutineScope()
    var pick by remember { mutableStateOf(false) }
    val morning = k == AzkarReminder.Kind.MORNING
    val c = AzkarReminder.cfg(s, k)
    val keyOn = if (morning) Store.K.morningOn else Store.K.eveningOn
    val keyAuto = if (morning) Store.K.morningAuto else Store.K.eveningAuto
    val keyAfter = if (morning) Store.K.morningAfter else Store.K.eveningAfter
    val keyMinute = if (morning) Store.K.morningMinute else Store.K.eveningMinute
    val prayerAr = k.prayer.ar
    val next = remember(s) { AzkarReminder.next(s, k) }

    Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), gap = 0.dp) {
        SectionLabel(k.ar)
        ToggleRow("تذكير ${k.ar}",
            if (!c.on) "متوقف"
            else if (c.auto) "تلقائي: ${if (c.after == 0) "مع" else "بعد"} $prayerAr${if (c.after == 0) "" else " بـ ${Fmt.ar(c.after)} دقيقة"}، التذكير القادم ${Fmt.time(next!!)}"
            else "يدوي: كل يوم الساعة ${Fmt.minuteOfDay(c.minute)}",
            c.on) { scope.launch { store.set(keyOn, it) } }
        if (c.on) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                Chip("تلقائي (بعد $prayerAr)", c.auto, Modifier.weight(1f)) { scope.launch { store.set(keyAuto, true) } }
                Chip("وقت أختاره", !c.auto, Modifier.weight(1f)) { scope.launch { store.set(keyAuto, false) } }
            }
            if (c.auto) {
                Text("المدة بعد أذان $prayerAr، ويتحسب الوقت كل يوم في مدينتك", fontSize = 12.sp, color = P.muted,
                    modifier = Modifier.padding(bottom = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    AzkarReminder.AFTER_PRESETS.forEach { m ->
                        Chip(if (m == 0) "مع الأذان" else Fmt.ar("$m د"), c.after == m, Modifier.weight(1f)) {
                            scope.launch { store.set(keyAfter, m) }
                        }
                    }
                }
            } else TextButton(onClick = { pick = true }) { Text("تغيير الوقت", color = P.accentText) }
        }
    }

    if (pick) {
        val state = rememberTimePickerState(c.minute / 60, c.minute % 60, false)
        AlertDialog(
            onDismissRequest = { pick = false },
            title = { Text("وقت تذكير ${k.ar}") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { store.set(keyMinute, state.hour * 60 + state.minute) }
                    pick = false
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { pick = false }) { Text("إلغاء") } }
        )
    }
}

// ---------------- Appearance and pinned notification ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearancePage(s: AppSettings, store: Store, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pick by remember { mutableStateOf(-1) } // 0 = start of dark, 1 = its end
    val now = rememberNow()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader("المظهر والإشعار الثابت", onBack = back)
        Panel {
            ToggleRow("تغيير المظهر تلقائياً", "داكن بالليل وفاتح بالنهار حسب الوقت", s.autoTheme) {
                scope.launch { store.set(Store.K.autoTheme, it) }
            }
            if (s.autoTheme) {
                HorizontalDivider(color = P.line)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeField("داكن من", s.darkFrom, Modifier.weight(1f)) { pick = 0 }
                    TimeField("إلى", s.darkTo, Modifier.weight(1f)) { pick = 1 }
                }
                Text("خارج الفترة دي المظهر فاتح.", fontSize = 12.sp, color = P.muted)
            }
        }
        Panel {
            SectionLabel("نمط الألوان")
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorTheme.values().forEach { ct ->
                    val on = s.colorTheme == ct
                    val pal = paletteFor(ct, P.dark)
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(P.card2)
                            .outlineIf(on, P.accent, 16.dp)
                            .clickable { scope.launch { store.set(Store.K.colorTheme, ct.name) } }.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp))) {
                            listOf(pal.bg, pal.card, pal.accent, pal.text).forEach { c ->
                                Box(Modifier.weight(1f).fillMaxHeight().background(c))
                            }
                        }
                        Column {
                            Text(ct.ar, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                            Text(ct.sub, fontSize = 11.sp, color = P.muted)
                        }
                    }
                }
            }
        }
        Panel(modifier = Modifier.alpha(if (s.autoTheme) 0.4f else 1f)) {
            SectionLabel("المظهر")
            if (s.autoTheme) Text("متوقف لأن التغيير التلقائي شغّال.", fontSize = 12.sp, color = P.muted)
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.values().forEach { t ->
                    val on = s.theme == t
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(P.card2)
                            .outlineIf(on && !s.autoTheme, P.accent, 16.dp)
                            .clickable(enabled = !s.autoTheme) { scope.launch { store.setTheme(t) } }.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ThemeThumb(t, s.colorTheme)
                        Spacer(Modifier.height(8.dp))
                        Text(t.ar, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
        Panel {
            SectionLabel("حجم الخط")
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("صغير" to 0.85f, "عادي" to 1f, "كبير" to 1.15f).forEach { (label, v) ->
                    val on = kotlin.math.abs(s.fontScale - v) < 0.01f
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(P.card2)
                            .outlineIf(on, P.accent, 14.dp)
                            .clickable { scope.launch { store.set(Store.K.fontScale, v) } }.padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            Text("يغيّر حجم الخط في التطبيق والويدجت والإشعار المثبت، ومش بيتأثر بحجم خط النظام.", fontSize = 12.sp, color = P.muted)
        }
        Panel(gap = 8.dp) {
            ToggleRow("شريط المواقيت الثابت", "يظهر دائماً في الإشعارات", s.bar) {
                scope.launch { store.set(Store.K.bar, it) }
            }
            if (s.bar) BarPreview(s, now)
            HorizontalDivider(color = P.line)
            ToggleRow("إظهار العدّاد التنازلي", "الوقت المتبقي للصلاة القادمة", s.barCountdown) {
                scope.launch { store.set(Store.K.barCountdown, it) }
            }
        }
        Text("الويدجت: اضغط مطولاً على الشاشة الرئيسية ← الأدوات (Widgets) ← أُنْس.",
            fontSize = 12.sp, color = P.muted)
    }

    if (pick >= 0) {
        val init = if (pick == 0) s.darkFrom else s.darkTo
        val state = rememberTimePickerState(init / 60, init % 60, false)
        AlertDialog(
            onDismissRequest = { pick = -1 },
            title = { Text(if (pick == 0) "بداية المظهر الداكن" else "نهاية المظهر الداكن") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    val v = state.hour * 60 + state.minute
                    scope.launch { store.set(if (pick == 0) Store.K.darkFrom else Store.K.darkTo, v) }
                    pick = -1
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { pick = -1 }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun TimeField(label: String, minute: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(P.card2).clickable(onClick = onClick).padding(12.dp)
    ) {
        Text(label, fontSize = 12.sp, color = P.muted)
        Text(Fmt.minuteOfDay(minute), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = P.accentText)
    }
}

@Composable
private fun ThemeThumb(t: ThemeMode, ct: ColorTheme) {
    val l = paletteFor(ct, false); val d = paletteFor(ct, true)
    val (left, right) = when (t) { ThemeMode.LIGHT -> l to l; ThemeMode.DARK -> d to d; ThemeMode.SYSTEM -> l to d }
    Row(Modifier.size(72.dp, 96.dp).clip(RoundedCornerShape(12.dp))) {
        listOf(left, right).forEach { pal ->
            Column(Modifier.weight(1f).fillMaxHeight().background(pal.bg).padding(horizontal = 6.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(pal.accent))
                repeat(2) { Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(pal.track)) }
            }
        }
    }
}

@Composable
private fun BarPreview(s: AppSettings, now: Long) {
    val next = remember(s, now / 60_000) { PrayerCalc.next(s, now) }
    val day = remember(s) { PrayerCalc.day(s, java.time.LocalDate.now()) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(P.bg).border(1.dp, P.track, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(P.accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.DarkMode, null, Modifier.size(12.dp), tint = P.on)
            }
            Spacer(Modifier.width(8.dp))
            Text("أُنْس، مثبّت", fontSize = 12.sp, color = P.muted)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${next.prayer.ar} ${Fmt.time(next.time)}", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (s.barCountdown) Text("بعد ${Fmt.short(next.time - now)}", fontSize = 14.sp, color = P.accentText, fontWeight = FontWeight.Bold)
        }
        Row {
            Prayer.values().forEach { p ->
                val on = p == next.prayer
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(p.ar, fontSize = 11.sp, color = if (on) P.accentText else P.muted, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                    Text(Fmt.time(day.times.getValue(p), false), fontSize = 11.sp, color = if (on) P.accentText else P.muted)
                }
            }
        }
    }
}

// ---------------- Shared helpers ----------------

/** What "takbir only" does and how to set where it stops; shown only for a takbir-only exception. */
/** How long the "Silent" button keeps the phone silent: ready-made durations, or hours and minutes of the user's own. */
@Composable
private fun QuietDuration(minutes: Int, onSet: (Int) -> Unit) {
    val presets = com.muezzin.app.Quiet.PRESETS
    val default = com.muezzin.app.Quiet.DEFAULT_MINUTES
    val custom = minutes !in presets
    var editing by remember { mutableStateOf(false) }
    HorizontalDivider(color = P.line)
    Text("مدة الصمت", fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        presets.forEach { m ->
            Chip(if (m == 60) "ساعة" else Fmt.ar("$m د"), minutes == m, Modifier.weight(1f).outlineIf(m == default && minutes != m, P.accent, 10.dp)) { onSet(m) }
        }
        Chip(if (!custom) "مخصص" else if (minutes < 60) Fmt.ar("$minutes د") else Fmt.short(minutes * 60_000L), custom, Modifier.weight(1.2f)) { editing = true }
    }
    if (minutes == default) Text("${com.muezzin.app.Quiet.label(default)}، المدة الافتراضية", fontSize = 12.sp, color = P.muted)
    else Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${com.muezzin.app.Quiet.label(minutes)}. الافتراضي ${com.muezzin.app.Quiet.label(default)}", Modifier.weight(1f), fontSize = 12.sp, color = P.accentText)
        TextButton(onClick = { onSet(default) }) { Text("رجّعها للافتراضي", fontSize = 12.sp, color = P.muted) }
    }
    Text("العدّ يبدأ من لحظة الضغط على الزر، وتغيير المدة مش بيأثر على صمت شغّال دلوقتي.", fontSize = 12.sp, color = P.muted)
    if (editing) QuietCustomDialog(minutes, onSave = { onSet(it); editing = false }, onDismiss = { editing = false })
}

@Composable
private fun QuietCustomDialog(minutes: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    val min = com.muezzin.app.Quiet.MIN_MINUTES
    val max = com.muezzin.app.Quiet.MAX_MINUTES
    var h by remember { mutableIntStateOf(minutes / 60) }
    var m by remember { mutableIntStateOf(minutes % 60 / 5 * 5) }
    val total = h * 60 + m
    val ok = total in min..max
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("مدة صمت مخصصة") },
        text = {
            Column {
                Stepper("ساعات", Fmt.ar(h), onMinus = { if (h > 0) h-- }, onPlus = { if ((h + 1) * 60 + m <= max) h++ },
                    input = StepperInput("ساعة", h, 0, max / 60) { h = it; if (h * 60 + m > max) m = 0 })
                // Typed minutes are taken as typed (1 to 59); the + and − buttons still move in steps of 5
                Stepper("دقائق", Fmt.ar(m), onMinus = { if (m >= 5) m -= 5 }, onPlus = { if (m < 55 && total + 5 <= max) m += 5 },
                    input = StepperInput("دقيقة", m, 0, 59) { m = if (h * 60 + it > max) max - h * 60 else it })
                Spacer(Modifier.height(6.dp))
                Text(
                    if (ok) "الموبايل هيفضل صامت ${com.muezzin.app.Quiet.label(total)}"
                    else "أقل مدة ${com.muezzin.app.Quiet.label(min)}",
                    fontSize = 13.sp, color = if (ok) P.accentText else P.danger
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(total) }, enabled = ok) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun TakbirExplain() {
    Text(
        "هيقول \"الله أكبر، الله أكبر\" كتذكير بدخول الوقت وبعدها يقف.\n\n" +
            "إزاي تظبط مكان الوقوف:\n" +
            "١. اضغط \"تجربة\" واسمع الصوت لحد ما يقف.\n" +
            "٢. لو وقف قبل ما تخلص التكبيرتين، زوّد الثواني بزرار +.\n" +
            "٣. لو كمّل بعد التكبيرتين، قلّل الثواني بزرار −.\n" +
            "٤. جرّب تاني لحد ما يقف في المكان الصح.\n\n" +
            "ولو ضفت صوت جديد من مكتبة الأصوات، ظبطه بنفس الطريقة.",
        fontSize = 12.sp, lineHeight = 20.sp, color = P.muted
    )
}

/** Stop time of the takbir-only reminder: − / + in half seconds, a test button that plays it exactly as it will stop, and how to use them. */
@Composable
private fun TakbirTuner(sound: String, soundName: String, savedMs: Int, previewer: Previewer, onSet: (Int) -> Unit, scopeNote: String) {
    val endMs = Sounds.takbirEndMs(sound, savedMs)
    val testing = previewer.playing == "takbir:$sound"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("يقف عند", fontSize = 14.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = { onSet(endMs - Sounds.TAKBIR_STEP_MS) }) { Text("−", fontSize = 20.sp, color = P.accentText) }
        Text(Fmt.ar(String.format(java.util.Locale.US, "%.1f", endMs / 1000f)) + " ث", fontSize = 15.sp, fontWeight = FontWeight.Bold)
        TextButton(onClick = { onSet(endMs + Sounds.TAKBIR_STEP_MS) }) { Text("+", fontSize = 20.sp, color = P.accentText) }
        TextButton(onClick = { if (testing) previewer.stop() else previewer.takbir(sound, endMs) }) {
            Text(if (testing) "إيقاف" else "تجربة", fontSize = 13.sp, color = P.accentText, fontWeight = FontWeight.Bold)
        }
    }
    Text("التجربة بصوت: $soundName. $scopeNote", fontSize = 12.sp, color = P.muted)
    if (savedMs > 0) TextButton(onClick = { previewer.stop(); onSet(0) }) { Text("رجّعه تلقائي", fontSize = 12.sp, color = P.muted) }
}

/** Preview the sound before choosing it. */
class Previewer(private val ctx: Context) {
    var playing by mutableStateOf<String?>(null)
        private set
    private var mp: MediaPlayer? = null

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        runCatching { mp?.stop() }; mp?.release(); mp = null; playing = null
    }

    /** Plays the sound the way the takbir-only reminder does: until [endMs], with a short fade-out. */
    fun takbir(id: String, endMs: Int) {
        stop()
        val p = MediaPlayer()
        p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        if (!Sounds.setSource(ctx, p, id)) { p.release(); return }
        runCatching {
            p.setOnCompletionListener { stop() }
            p.prepare(); p.start(); mp = p; playing = "takbir:$id"
            handler.postDelayed(object : Runnable {
                var t = 0L
                override fun run() {
                    val m = mp ?: return
                    t += 60
                    val v = (1f - t / 600f).coerceAtLeast(0f)
                    runCatching { m.setVolume(v, v) }
                    if (t < 600) handler.postDelayed(this, 60) else stop()
                }
            }, (endMs - 100L).coerceAtLeast(0))
        }.onFailure { p.release() }
    }

    fun toggle(id: String) {
        if (playing == id) { stop(); return }
        stop()
        val p = MediaPlayer()
        p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        if (!Sounds.setSource(ctx, p, id)) { p.release(); return }
        runCatching {
            p.setOnCompletionListener { stop() }
            p.prepare(); p.start(); mp = p; playing = id
        }.onFailure { p.release() }
    }
}

@Composable
fun rememberPreviewer(): Previewer {
    val ctx = LocalContext.current
    val p = remember { Previewer(ctx) }
    DisposableEffect(Unit) { onDispose { p.stop() } }
    return p
}

@Composable
fun PickerDialog(
    title: String, items: List<Pair<String, String>>, selected: String,
    onPick: (String) -> Unit, onDismiss: () -> Unit, onPreview: ((String) -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = P.card,
        title = { Text(title) },
        text = {
            LazyColumn {
                items(items) { (id, name) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(id) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = id == selected, onClick = { onPick(id) },
                            colors = RadioButtonDefaults.colors(selectedColor = P.accent))
                        Text(name, Modifier.weight(1f))
                        if (onPreview != null) IconButton(onClick = { onPreview(id) }) {
                            Icon(Icons.Filled.PlayArrow, "معاينة", tint = P.accentText)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق", color = P.accentText) } }
    )
}

/**
 * Choosing a place in two steps: governorate, then district/neighbourhood, with search across all districts.
 * Districts use the governorate capital's coordinates.
 */
@Composable
fun CityPickerDialog(current: String, onPick: (String, Double, Double) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val egypt = remember { Cities.egypt(ctx) }
    var gov by remember { mutableStateOf<Governorate?>(null) }
    var abroad by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    data class Row(val label: String, val sub: String?, val chevron: Boolean, val action: () -> Unit)

    val q = query.trim()
    val rows: List<Row> = when {
        q.isNotEmpty() -> {
            // The governorate first if it matches, then highest score; search in Arabic or English, with a partial word
            val found = mutableListOf<Pair<Int, Row>>()
            egypt.forEach { g ->
                Cities.score(q, g.name, g.en).takeIf { it > 0 }?.let {
                    found += (it + 10) to Row(g.name, "المحافظة · ${g.en.substringBefore('|')}", false) { onPick(g.name, g.lat, g.lon) }
                }
                g.centers.forEach { c ->
                    Cities.score(q, c.name, c.en).takeIf { it > 0 }?.let {
                        found += it to Row(c.name, "${g.name} · ${c.en}", false) { onPick("${c.name}، ${g.name}", g.lat, g.lon) }
                    }
                }
            }
            Cities.abroad.forEach { c ->
                Cities.score(q, c.name, c.en).takeIf { it > 0 }?.let {
                    found += it to Row(c.name, "خارج مصر · ${c.en.substringBefore('|')}", false) { onPick(c.name, c.lat, c.lon) }
                }
            }
            found.sortedByDescending { it.first }.map { it.second }.take(80)
        }
        abroad -> Cities.abroad.map { c -> Row(c.name, null, false) { onPick(c.name, c.lat, c.lon) } }
        gov != null -> {
            val g = gov!!
            listOf(Row("${g.name} (عاصمة المحافظة)", null, false) { onPick(g.name, g.lat, g.lon) }) +
                g.centers.map { c -> Row(c.name, c.en, false) { onPick("${c.name}، ${g.name}", g.lat, g.lon) } }
        }
        else -> egypt.map { g -> Row(g.name, Fmt.ar("${g.centers.size} مركز وحي"), true) { gov = g } } +
            Row("خارج مصر", Fmt.ar("${Cities.abroad.size} مدينة"), true) { abroad = true }
    }
    val title = when { q.isNotEmpty() -> "نتائج البحث"; abroad -> "خارج مصر"; gov != null -> gov!!.name; else -> "اختر المحافظة" }
    val inner = gov != null || abroad

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = P.card,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("ابحث بالعربي أو English") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(8.dp))
                if (rows.isEmpty()) Text("لا توجد نتائج", color = P.muted, modifier = Modifier.padding(8.dp))
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(rows) { r ->
                        val selected = r.label == current || current.startsWith(r.label + "،")
                        Row(
                            Modifier.fillMaxWidth().clickable(onClick = r.action).padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(r.label, fontSize = 16.sp, color = if (selected) P.accentText else P.text,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                                if (r.sub != null) Text(r.sub, fontSize = 12.sp, color = P.muted)
                            }
                            if (r.chevron) Icon(Icons.Filled.ChevronLeft, null, tint = P.muted)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق", color = P.accentText) } },
        dismissButton = if (inner && q.isEmpty()) {
            { TextButton(onClick = { gov = null; abroad = false }) { Text("رجوع", color = P.muted) } }
        } else null
    )
}
