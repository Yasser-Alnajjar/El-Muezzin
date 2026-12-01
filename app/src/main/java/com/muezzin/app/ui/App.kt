package com.muezzin.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.AppSettings
import com.muezzin.app.Scheduler
import com.muezzin.app.Store

enum class Tab(val label: String) { TIMES("المواقيت"), QIBLA("القبلة"), CALENDAR("التقويم"), SETTINGS("الإعدادات") }

/** الصفحات الفرعية، كل قسم في صفحة لوحده. */
enum class Page { LOCATION, ADHAN, AUDIO, REMINDERS, APPEARANCE, RAMADAN }

@Composable
fun App(store: Store, s: AppSettings) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.TIMES) }
    var page by rememberSaveable { mutableStateOf<Page?>(null) }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Scheduler.scheduleAll(ctx, s)
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // أي تغيير في الإعدادات يعيد الجدولة ويحدّث الشريط الثابت والويدجت
    LaunchedEffect(s) { Scheduler.scheduleAll(ctx, s) }

    BackHandler(enabled = page != null) { page = null }

    val open: (Page) -> Unit = { page = it }
    val back: () -> Unit = { page = null }
    val showNav = page == null || page == Page.RAMADAN

    Scaffold(
        containerColor = P.bg,
        bottomBar = {
            if (showNav) NavigationBar(containerColor = P.nav, tonalElevation = 0.dp) {
                Tab.values().forEach { t ->
                    val icon = when (t) {
                        Tab.TIMES -> Icons.Filled.Schedule
                        Tab.QIBLA -> Icons.Filled.Explore
                        Tab.CALENDAR -> Icons.Filled.CalendarMonth
                        Tab.SETTINGS -> Icons.Filled.Tune
                    }
                    val selected = tab == t && page == null || (t == Tab.CALENDAR && page == Page.RAMADAN)
                    NavigationBarItem(
                        selected = selected,
                        onClick = { tab = t; page = null },
                        icon = { Icon(icon, null) },
                        label = { Text(t.label, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = P.accentText, selectedTextColor = P.accentText,
                            indicatorColor = P.track, unselectedIconColor = P.muted, unselectedTextColor = P.muted
                        )
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.fillMaxSize()) {
            NightSky(Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().padding(pad)) {
            when (page) {
                Page.LOCATION -> LocationPage(s, store, back)
                Page.ADHAN -> AdhanPage(s, store, back, open)
                Page.AUDIO -> AudioPage(s, store, back)
                Page.REMINDERS -> RemindersPage(s, store, back, open)
                Page.APPEARANCE -> AppearancePage(s, store, back)
                Page.RAMADAN -> RamadanScreen(s, store, back)
                null -> when (tab) {
                    Tab.TIMES -> TimesScreen(s, open)
                    Tab.QIBLA -> QiblaScreen(s)
                    Tab.CALENDAR -> CalendarScreen(s, open)
                    Tab.SETTINGS -> SettingsHub(s, open)
                }
            }
            }
        }
    }
}

