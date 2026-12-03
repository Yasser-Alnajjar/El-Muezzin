package com.muezzin.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.muezzin.app.Changelog
import com.muezzin.app.Fmt
import com.muezzin.app.ReleaseNotes
import com.muezzin.app.Updater

/** "Updates" page: current version, whether it is the latest, and in-app download + install. */
@Composable
fun UpdatesPage(back: () -> Unit) {
    val ctx = LocalContext.current
    val version = remember(ctx) {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PageHeader("التحديثات", onBack = back)
        UpdateCard(version)
        // Read from the bundled assets off the main thread, so the page and app startup never wait for it
        val releases by produceState<List<ReleaseNotes>?>(null, ctx) {
            value = withContext(Dispatchers.IO) { Changelog.visibleFor(Updater.currentCode(ctx), Changelog.load(ctx)) }
        }
        releases?.let { ReleaseHistory(it) }
    }
}

/** "What's new": bundled release notes (offline), newest first; only versions up to the installed one. */
@Composable
private fun ReleaseHistory(releases: List<ReleaseNotes>) {
    SectionLabel("ما الجديد")
    if (releases.isEmpty()) {
        Text("لا توجد ملاحظات إصدار لهذه النسخة.", fontSize = 14.sp, color = P.muted)
        return
    }
    releases.forEachIndexed { i, r -> ReleaseCard(r, latest = i == 0) }
}

@Composable
private fun ReleaseCard(r: ReleaseNotes, latest: Boolean) {
    // The latest release starts open; older ones are collapsed but one tap away
    var open by remember(r.versionCode) { mutableStateOf(latest) }
    Panel(
        modifier = Modifier
            .then(if (latest) Modifier.border(BorderStroke(1.5.dp, P.accent), RoundedCornerShape(20.dp)) else Modifier)
            .clickable { open = !open },
        color = if (latest) P.card else P.card2,
        gap = 10.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الإصدار ${Fmt.ar(r.versionName)}", fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        color = if (latest) P.accentText else P.text)
                    if (latest) Text("الأحدث", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = P.on,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(P.accent).padding(horizontal = 8.dp, vertical = 2.dp))
                }
                Text(Fmt.greg(r.localDate), fontSize = 12.sp, color = P.muted)
            }
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = P.muted)
        }
        if (open) {
            ChangeGroup("مميزات جديدة", Icons.Filled.AutoAwesome, r.features)
            ChangeGroup("تحسينات", Icons.Filled.Tune, r.improvements)
            ChangeGroup("إصلاحات", Icons.Filled.BugReport, r.fixes)
        }
    }
}

@Composable
private fun ChangeGroup(title: String, icon: ImageVector, items: List<String>) {
    if (items.isEmpty()) return
    HorizontalDivider(color = P.line)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = P.accentText, modifier = Modifier.size(18.dp))
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = P.accentText)
    }
    items.forEach { Text("• $it", fontSize = 14.sp, lineHeight = 22.sp) }
}

@Composable
private fun UpdateCard(version: String) {
    val ctx = LocalContext.current
    val st by Updater.state.collectAsState()
    LaunchedEffect(st) { if (st is Updater.State.Idle) Updater.check(ctx) }
    Panel(gap = 8.dp) {
        SectionLabel("الإصدار الحالي")
        Text(Fmt.ar(version), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        HorizontalDivider(color = P.line)
        when (val s = st) {
            is Updater.State.Idle, is Updater.State.Checking ->
                Text("جارٍ التحقق من آخر إصدار…", fontSize = 14.sp, color = P.muted)
            is Updater.State.UpToDate -> {
                Text("أنت على آخر إصدار ✓", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = P.ok)
                OutlineButton("تحقق مرة أخرى") { Updater.reset(); Updater.check(ctx) }
            }
            is Updater.State.Available -> {
                Text("يوجد إصدار جديد ${Fmt.ar(s.version)}", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (s.size > 0) Text("الحجم ${Fmt.ar(String.format(java.util.Locale.US, "%.1f", s.size / 1_048_576f))} ميجابايت", fontSize = 13.sp, color = P.muted)
                PrimaryButton("حدّث الآن", Icons.Filled.Download) {
                    if (ctx.packageManager.canRequestPackageInstalls()) Updater.install(ctx, s)
                    else runCatching {
                        ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${ctx.packageName}")))
                    }
                }
                Text("لو ظهرت شاشة الإعدادات، فعّل «السماح من هذا المصدر» ثم ارجع واضغط تحديث.",
                    fontSize = 12.sp, color = P.muted)
            }
            is Updater.State.Downloading -> {
                Text("جارٍ التحميل… ${Fmt.ar((s.progress * 100).toInt().toString())}٪", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { s.progress }, modifier = Modifier.fillMaxWidth(),
                    color = P.accent, trackColor = P.card2)
            }
            is Updater.State.Installing ->
                Text("جارٍ التثبيت… أكّد من النافذة اللي ظهرت", fontSize = 14.sp, color = P.muted)
            is Updater.State.Error -> {
                Text(s.message, fontSize = 14.sp, color = P.muted)
                OutlineButton("حاول مرة أخرى") { Updater.reset(); Updater.check(ctx) }
            }
        }
    }
}

