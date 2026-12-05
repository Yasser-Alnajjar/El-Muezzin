package com.muezzin.app.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.muezzin.app.Changelog
import com.muezzin.app.Fmt
import com.muezzin.app.ReleaseNotes
import com.muezzin.app.Updater

/** "Updates" page of the Google Play build: current version, and updating through Google Play only. */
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
        val bundled by produceState<List<ReleaseNotes>?>(null, ctx) {
            value = withContext(Dispatchers.IO) { Changelog.load(ctx) }
        }
        UpdateCard(version)
        bundled?.let { all -> ReleaseHistory(Changelog.visibleFor(Updater.currentCode(ctx), all).take(1)) }
    }
}

@Composable
private fun UpdateCard(version: String) {
    val ctx = LocalContext.current
    val st by Updater.state.collectAsState()
    // After Play's update screen closes without updating (cancelled or failed), ask Play again for the current state
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode != Activity.RESULT_OK) { Updater.reset(); Updater.check(ctx) }
    }
    LaunchedEffect(Unit) { Updater.reset(); Updater.check(ctx) }
    Panel(gap = 8.dp) {
        SectionLabel("الإصدار الحالي")
        Text(Fmt.ar(version), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        HorizontalDivider(color = P.line)
        when (val s = st) {
            is Updater.State.Idle, is Updater.State.Checking ->
                Text("جارٍ التحقق من Google Play…", fontSize = 14.sp, color = P.muted)
            is Updater.State.UpToDate -> {
                Text("أنت على آخر إصدار ✓", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = P.ok)
                OutlineButton("تحقق مرة أخرى") { Updater.reset(); Updater.check(ctx) }
            }
            is Updater.State.Available -> {
                Text("يوجد إصدار جديد ${Fmt.ar(Updater.versionFor(s.code))}", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                PrimaryButton("حدّث من Google Play", Icons.Filled.Download) { Updater.update(ctx, launcher) }
                Text("التحديث بيتم من خلال متجر Google Play.", fontSize = 12.sp, color = P.muted)
            }
            is Updater.State.InProgress -> {
                Text("في تحديث بدأ ولسه ما خلصش.", fontSize = 14.sp, color = P.muted)
                PrimaryButton("كمّل التحديث", Icons.Filled.Download) { Updater.update(ctx, launcher) }
            }
            is Updater.State.Unavailable -> {
                Text("تعذّر التحقق من Google Play. تقدر تشوف آخر إصدار من صفحة التطبيق على المتجر.", fontSize = 14.sp, color = P.muted)
                PrimaryButton("افتح المؤذن على Google Play", Icons.Filled.Download) { Updater.openListing(ctx) }
                OutlineButton("تحقق مرة أخرى") { Updater.reset(); Updater.check(ctx) }
            }
        }
    }
}
