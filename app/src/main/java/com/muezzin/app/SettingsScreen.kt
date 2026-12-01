package com.muezzin.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** معاينة الصوت قبل اختياره. */
private class Previewer(val ctx: android.content.Context) {
    var mp: MediaPlayer? = null
    fun stop() { runCatching { mp?.stop() }; mp?.release(); mp = null }
    fun play(id: String) {
        stop()
        val p = MediaPlayer()
        p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        if (!Sounds.setSource(ctx, p, id)) { p.release(); return }
        runCatching {
            p.setOnCompletionListener { stop() }
            p.prepare(); p.start(); mp = p
        }.onFailure { p.release() }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, unit: String, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        OutlinedButton(onClick = { onChange(value - 1) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("−") }
        Text("$value $unit", Modifier.widthIn(min = 72.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        OutlinedButton(onClick = { onChange(value + 1) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("+") }
    }
}

@Composable
private fun PickerDialog(
    title: String, items: List<Pair<String, String>>, selected: String,
    onPick: (String) -> Unit, onDismiss: () -> Unit, onPreview: ((String) -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn {
                items(items) { (id, name) ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(id) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = id == selected, onClick = { onPick(id) })
                        Text(name, Modifier.weight(1f))
                        if (onPreview != null) IconButton(onClick = { onPreview(id) }) { Icon(Icons.Default.PlayArrow, "معاينة") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}

@Composable
fun SettingsScreen(s: AppSettings, store: Store, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val previewer = remember { Previewer(ctx) }
    DisposableEffect(Unit) { onDispose { previewer.stop() } }

    var soundsVersion by remember { mutableIntStateOf(0) }
    val sounds = remember(soundsVersion) { Sounds.all(ctx) }
    var dialog by remember { mutableStateOf<String?>(null) } // city | method | sound:<PRAYER>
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
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { Sounds.add(ctx, uri) }
            soundsVersion++; msg = if (ok) "تمت إضافة الأذان" else "تعذّرت إضافة الملف"
        }
    }

    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 16.dp)) {
        item { Text("الإعدادات", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
        msg?.let { item { Text(it, color = MaterialTheme.colorScheme.secondary) } }

        item {
            Section("الموقع") {
                Text("الموقع الحالي: ${s.place}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        if (granted) fetchGps() else locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }) { Text("تحديد بـ GPS") }
                    OutlinedButton(onClick = { dialog = "city" }) { Text("اختيار مدينة") }
                }
            }
        }
        item {
            Section("طريقة الحساب") {
                OutlinedButton(onClick = { dialog = "method" }, Modifier.fillMaxWidth()) {
                    Text(PrayerCalc.methods.firstOrNull { it.first == s.method }?.second ?: s.method)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(s.madhab == "SHAFI", { scope.launch { store.setMadhab("SHAFI") } }); Text("العصر: شافعي")
                    Spacer(Modifier.width(16.dp))
                    RadioButton(s.madhab == "HANAFI", { scope.launch { store.setMadhab("HANAFI") } }); Text("حنفي")
                }
            }
        }
        items(Prayer.values().toList()) { p ->
            val ps = s.prayers.getValue(p)
            Section(p.ar) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("تشغيل الأذان", Modifier.weight(1f))
                    Switch(ps.adhanOn, { scope.launch { store.setAdhanOn(p, it) } })
                }
                Stepper("تعديل الوقت", ps.offset, "دقيقة") { scope.launch { store.setOffset(p, it) } }
                Stepper("تذكير قبل الأذان (0 = بدون)", ps.reminder, "دقيقة") { scope.launch { store.setReminder(p, it) } }
                OutlinedButton(onClick = { dialog = "sound:${p.name}" }, Modifier.fillMaxWidth()) {
                    Text("الصوت: " + Sounds.nameOf(ctx, ps.sound))
                }
            }
        }
        item {
            Section("إضافة أذان") {
                Button(onClick = { picker.launch(arrayOf("audio/*")) }) { Text("إضافة أذان من الموبايل") }
                val custom = sounds.filter { it.custom }
                if (custom.isEmpty()) Text("لا توجد أذانات مضافة.", style = MaterialTheme.typography.bodySmall)
                custom.forEach { snd ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(snd.name, Modifier.weight(1f))
                        IconButton(onClick = { previewer.play(snd.id) }) { Icon(Icons.Default.PlayArrow, "معاينة") }
                        IconButton(onClick = {
                            previewer.stop(); Sounds.delete(ctx, snd.id)
                            scope.launch { // أي صلاة تستخدم الصوت المحذوف ترجع للافتراضي
                                Prayer.values().filter { s.prayers.getValue(it).sound == snd.id }.forEach { store.setSound(it, Sounds.DEFAULT) }
                            }
                            soundsVersion++
                        }) { Icon(Icons.Default.Delete, "حذف") }
                    }
                }
                IconButton(onClick = { previewer.stop() }) { Icon(Icons.Default.Stop, "إيقاف المعاينة") }
            }
        }
        item {
            Section("التاريخ الهجري") {
                Stepper("تعديل (أم القرى)", s.hijriAdjust, "يوم") { scope.launch { store.setHijri(it) } }
                Text(PrayerCalc.hijri(java.time.LocalDate.now(), s.hijriAdjust), style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Section("النظام") {
                Button(onClick = { AdhanService.test(ctx) }) { Text("تجربة الأذان الآن") }
                OutlinedButton(onClick = {
                    val pm = ctx.getSystemService(PowerManager::class.java)
                    if (pm.isIgnoringBatteryOptimizations(ctx.packageName)) msg = "التطبيق مستثنى من توفير البطارية بالفعل"
                    else ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                }) { Text("استثناء التطبيق من توفير البطارية") }
                Text("على أجهزة شاومي وأوبو: فعّل أيضاً \"التشغيل التلقائي\" من إعدادات التطبيق.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    when (val d = dialog) {
        "city" -> PickerDialog("اختر المدينة", Cities.all.map { it.name to it.name }, if (s.useGps) "" else s.place,
            onPick = { n -> Cities.all.first { it.name == n }.let { c -> scope.launch { store.setLocation(false, c.lat, c.lon, c.name) } }; dialog = null },
            onDismiss = { dialog = null })
        "method" -> PickerDialog("طريقة الحساب", PrayerCalc.methods, s.method,
            onPick = { scope.launch { store.setMethod(it) }; dialog = null }, onDismiss = { dialog = null })
        null -> {}
        else -> if (d.startsWith("sound:")) {
            val p = Prayer.valueOf(d.removePrefix("sound:"))
            PickerDialog("صوت أذان ${p.ar}", sounds.map { it.id to it.name }, s.prayers.getValue(p).sound,
                onPick = { previewer.stop(); scope.launch { store.setSound(p, it) }; dialog = null },
                onDismiss = { previewer.stop(); dialog = null },
                onPreview = { previewer.play(it) })
        }
    }
}
