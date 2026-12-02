package com.muezzin.app.ui

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.muezzin.app.*

private enum class CheckState { OK, WARN, TODO }

/**
 * An item in the checkup list.
 * [manual]: the user confirms it (e.g. a sound test) and it is saved on the device. Otherwise it is checked automatically from the system.
 * [required]: items that are not required (optional) are not included in the counter.
 */
private class CheckItem(
    val id: String,
    val title: String,
    val desc: String,
    val state: CheckState,
    val required: Boolean,
    val actionLabel: String? = null,
    val manual: Boolean = false,
    val action: (() -> Unit)? = null
)

private fun prefs(ctx: Context) = ctx.getSharedPreferences("checkup", Context.MODE_PRIVATE)
private fun confirmedIds(ctx: Context): Set<String> = prefs(ctx).getStringSet("done", emptySet()) ?: emptySet()
private fun toggleConfirmed(ctx: Context, id: String) {
    val cur = confirmedIds(ctx).toMutableSet()
    if (!cur.add(id)) cur.remove(id)
    prefs(ctx).edit().putStringSet("done", cur).apply()
}

private fun launch(ctx: Context, intent: Intent) {
    runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

private fun appNotifSettings(ctx: Context) = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)

private fun buildItems(ctx: Context, s: AppSettings, open: (Page) -> Unit): List<CheckItem> {
    val done = confirmedIds(ctx)
    val h = Health.status(ctx)
    val items = mutableListOf<CheckItem>()

    // ---- Essential: all of this is checked automatically from the system ----
    items += CheckItem("notif", "الإشعارات مفعّلة",
        if (h.notifOn) "تمام، الأذان والتذكيرات هتظهر" else "الإشعارات مقفولة، ومن غيرها مفيش أذان ولا تذكير",
        if (h.notifOn) CheckState.OK else CheckState.WARN, true, if (h.notifOn) null else "فتح الإعدادات") { launch(ctx, appNotifSettings(ctx)) }

    items += CheckItem("exact", "المنبّهات الدقيقة",
        if (h.exactOk) "مسموحة، الأذان هييجي في موعده بالثانية" else "غير مسموحة، الأذان ممكن يتأخر",
        if (h.exactOk) CheckState.OK else CheckState.WARN, true, if (h.exactOk) null else "سماح") {
        if (Build.VERSION.SDK_INT >= 31) launch(ctx, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
    }

    items += CheckItem("battery", "استثناء من توفير البطارية",
        if (h.batteryExempt) "مستثنى، النظام مش هيوقف التطبيق في الخلفية" else "من غيره النظام ممكن يؤخّر الأذان أو يمنعه",
        if (h.batteryExempt) CheckState.OK else CheckState.WARN, true, if (h.batteryExempt) null else "استثناء") {
        // App details: the user sets the battery usage there themselves (the generic list page is not the right place)
        launch(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    }

    // Background work: the app detects it by itself from the system state and from the alarms that actually fired
    val reasons = buildList {
        if (h.bgRestricted) add("التطبيق مقيّد في الخلفية من إعدادات البطارية")
        if (h.standbyRestricted) add("النظام حطّ التطبيق في أقصى درجات التقييد")
        if (h.missed) add("الأذان الأخير ما اشتغلش في موعده")
    }
    val oem = Oem.label
    items += CheckItem("background", "التطبيق شغال في الخلفية",
        if (h.restricted) reasons.joinToString("، ") + (if (oem != null) ". فعّل التشغيل التلقائي وخلّي البطارية \"بدون قيود\" على جهاز $oem" else "")
        else (if (h.autostartOff) "ملاحظة: قراءة \"التشغيل التلقائي\" على جهازك مش مضمونة، لو مفعّله من الإعدادات تجاهل الملاحظة. " else if (oem != null) "جهاز $oem بيقفل التطبيقات أحياناً، بس لحد دلوقتي مفيش أي تقييد. " else "") + "بنراقب الأذان في موعده، ولو اتأخر هتتبلّغ هنا",
        if (h.restricted) CheckState.WARN else CheckState.OK, true, if (h.restricted) "فتح إعدادات الشركة" else null) { Oem.openSettings(ctx) }

    items += CheckItem("place", "الموقع وطريقة الحساب",
        "${s.place}، لو مش مدينتك غيّرها علشان المواقيت تطلع صح",
        CheckState.OK, true, "تغيير") { open(Page.LOCATION) }

    // ---- Sound ----
    items += CheckItem("ringer", "الموبايل على الوضع العادي",
        if (h.quietActive) "الموبايل صامت مؤقتاً من زر \"صامت\" في التطبيق، وهيرجع تلقائياً" else if (h.ringerNormal) "الوضع عادي، تنبيه التذكير هيطلع بصوت" else "على الصامت أو عدم الإزعاج: تنبيه التذكير هيظهر من غير صوت (الأذان نفسه بيشتغل بصوت الميديا)",
        if (h.ringerNormal) CheckState.OK else CheckState.WARN, true, if (h.ringerNormal) null else "إعدادات الصوت") { launch(ctx, Intent(Settings.ACTION_SOUND_SETTINGS)) }

    items += CheckItem("volume", "صوت الميديا مرفوع",
        if (!h.volumeOk) "الأذان بيشتغل بصوت الميديا وهو صفر دلوقتي" else "مستواه ${Fmt.ar(h.volumePct)}٪ والأذان بيشتغل بيه",
        if (!h.volumeOk) CheckState.WARN else CheckState.OK, true, if (!h.volumeOk) "ارفع الصوت" else null) {
        // Without opening settings: raise the media volume to the maximum directly
        val a = ctx.getSystemService(AudioManager::class.java)
        runCatching { a.setStreamVolume(AudioManager.STREAM_MUSIC, a.getStreamMaxVolume(AudioManager.STREAM_MUSIC), AudioManager.FLAG_SHOW_UI) }
    }

    items += CheckItem("channel", "صوت تنبيه \"اقترب موعد الأذان\"",
        if (h.channelOk) "مفعّل بصوت" else "الصوت مقفول أو أهمية الإشعار منخفضة من إعدادات النظام",
        if (h.channelOk) CheckState.OK else CheckState.WARN, true, if (h.channelOk) null else "فتح الإعدادات") {
        launch(ctx, Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, Notifier.CH_PRAYER_REMINDER))
    }

    // ---- Tests the user must hear for themselves (the app can't know you heard it) ----
    items += CheckItem("test_adhan", "جرّب الأذان",
        if ("test_adhan" in done) "سمعته وتمام" else "شغّله وتأكد إنك سامعه، وزر الصوت بيوقفه",
        if ("test_adhan" in done) CheckState.OK else CheckState.TODO, true, "شغّل الأذان", manual = true) { AdhanService.test(ctx) }

    items += CheckItem("test_reminder", "جرّب تنبيه \"اقترب موعد الأذان\"",
        if ("test_reminder" in done) "سمعته وتمام" else "هيظهر إشعار تجريبي بصوته",
        if ("test_reminder" in done) CheckState.OK else CheckState.TODO, true, "ابعت تجربة", manual = true) { Notifier.testReminder(ctx) }

    // ---- Optional ----
    items += CheckItem("quiet", "السماح بكتم الموبايل",
        if (h.quiet) "مسموح، زر \"صامت ٣٠ دقيقة\" شغال" else "علشان زر \"صامت\" في إشعار الأذان يقدر يكتم الموبايل وقت الصلاة",
        if (h.quiet) CheckState.OK else CheckState.WARN, false, if (h.quiet) null else "سماح") {
        launch(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }
    return items
}

/** Checkup list counter: (ready, required). Used on the main settings page. */
fun checkupSummary(ctx: Context, s: AppSettings): Pair<Int, Int> {
    val req = buildItems(ctx, s) {}.filter { it.required }
    return req.count { it.state == CheckState.OK } to req.size
}

/** Increments a number each time the user returns to the app (e.g. from system settings), so the list refreshes itself. */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    return tick
}

@Composable
fun CheckupPage(s: AppSettings, open: (Page) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val resume = rememberResumeTick()
    var local by remember { mutableIntStateOf(0) } // Incremented when the user confirms an item
    val items = remember(resume, local, s) { buildItems(ctx, s, open) }
    val required = items.filter { it.required }
    val ok = required.count { it.state == CheckState.OK }
    val allGood = ok == required.size

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        PageHeader("فحص التشغيل", "امشي على البنود واحد واحد", back)
        Spacer(Modifier.height(12.dp))
        Panel {
            Text(
                if (allGood) "كل حاجة جاهزة" else "${Fmt.ar(ok)} من ${Fmt.ar(required.size)} جاهزة",
                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (allGood) P.ok else P.text
            )
            LinearProgressIndicator(
                progress = { ok.toFloat() / required.size.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = if (allGood) P.ok else P.accent, trackColor = P.track
            )
            Text(
                if (allGood) "التطبيق متظبط علشان الأذان يوصلك في موعده. ارجع هنا أي وقت تحب تتأكد."
                else "اضغط على زر البند اللي محتاج ضبط. بعد ما ترجع من إعدادات النظام الحالة بتتحدّث لوحدها.",
                fontSize = 13.sp, color = P.muted
            )
        }
        Spacer(Modifier.height(16.dp))
        Group("أساسي", items.filter { it.required && it.id in setOf("notif", "exact", "battery", "background", "place") }, ctx) { local++ }
        Spacer(Modifier.height(16.dp))
        Group("الصوت", items.filter { it.required && it.id in setOf("ringer", "volume", "channel", "test_adhan", "test_reminder") }, ctx) { local++ }
        Spacer(Modifier.height(16.dp))
        Group("اختياري", items.filter { !it.required }, ctx) { local++ }
    }
}

@Composable
private fun Group(title: String, list: List<CheckItem>, ctx: Context, onChanged: () -> Unit) {
    SectionLabel(title, P.muted)
    Spacer(Modifier.height(8.dp))
    Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
        list.forEachIndexed { i, it ->
            if (i > 0) HorizontalDivider(color = P.line)
            CheckRow(it, onAction = onChanged) { toggleConfirmed(ctx, it.id); onChanged() }
        }
    }
}

@Composable
private fun CheckRow(item: CheckItem, onAction: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val c = when (item.state) { CheckState.OK -> P.ok; CheckState.WARN -> if (item.required) P.danger else P.accentText; CheckState.TODO -> P.muted }
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .background(if (item.state == CheckState.TODO) androidx.compose.ui.graphics.Color.Transparent else c.copy(alpha = 0.18f))
                .border(1.5.dp, c, CircleShape)
                .then(if (item.manual) Modifier.clickable(onClick = onToggle) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            when (item.state) {
                CheckState.OK -> Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = c)
                CheckState.WARN -> Icon(Icons.Filled.Warning, null, Modifier.size(15.dp), tint = c)
                CheckState.TODO -> {}
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(item.desc, fontSize = 12.sp, color = P.muted)
            if ((item.actionLabel != null && item.action != null) || item.manual) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.actionLabel != null && item.action != null) Pill(item.actionLabel, true) { item.action.invoke(); onAction() }
                if (item.manual) Pill(if (item.state == CheckState.OK) "اتأكدت ✓" else "اتأكدت", item.state != CheckState.OK, onToggle)
            }
        }
    }
}

@Composable
private fun Pill(text: String, strong: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.padding(top = 4.dp).clip(RoundedCornerShape(10.dp))
            .background(if (strong) P.card2 else androidx.compose.ui.graphics.Color.Transparent)
            .border(BorderStroke(1.dp, if (strong) P.accent else P.track), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 13.sp, color = if (strong) P.accentText else P.muted, fontWeight = FontWeight.Bold) }
}
