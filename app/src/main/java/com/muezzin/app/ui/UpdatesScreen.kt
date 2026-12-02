package com.muezzin.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.Fmt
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
    }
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

