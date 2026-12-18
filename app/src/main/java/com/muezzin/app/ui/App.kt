package com.muezzin.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.MenuBook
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
import com.muezzin.app.Health
import com.muezzin.app.QuranSelection
import com.muezzin.app.Scheduler
import com.muezzin.app.Updater
import com.muezzin.app.Store
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(val label: String) { TIMES("المواقيت"), AZKAR("القراءة"), QIBLA("القبلة"), CALENDAR("التقويم"), SETTINGS("الإعدادات") }

/** Sub-pages, each section on its own page. */
enum class Page { LOCATION, ADHAN, AUDIO, REMINDERS, APPEARANCE, RAMADAN, ABOUT, SUPPORT, UPDATES, CHECKUP }

@Composable
fun App(store: Store, s: AppSettings, openAzkar: String? = null) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(if (openAzkar != null) Tab.AZKAR else Tab.TIMES) }
    // Stack of open sub-pages
    var pageStack by rememberSaveable { mutableStateOf(intArrayOf()) }
    val page: Page? = pageStack.lastOrNull()?.let { Page.values()[it] }
    var azkarCat by rememberSaveable { mutableStateOf<String?>(openAzkar) }
    // The two searches keep their own text, so it is still there after opening a result and coming back
    var quranQuery by rememberSaveable { mutableStateOf("") }
    var quranFilterSurah by rememberSaveable { mutableStateOf(0) }
    var quranFilterJuz by rememberSaveable { mutableStateOf(0) }
    var azkarQuery by rememberSaveable { mutableStateOf("") }
    // The ayahs selected for copy/share. Lives here, not in the reader, so it survives moving to another surah.
    var quranSel by remember { mutableStateOf<QuranSelection?>(null) }
    var quranTab by rememberSaveable { mutableIntStateOf(0) } // 0 = المصحف, 1 = المحفوظات, 2 = التحميلات

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Scheduler.scheduleAll(ctx, s)
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // Update badge: asks Google Play once when the app opens
    val pendingUpdate by Updater.pending.collectAsState()
    LaunchedEffect(Unit) { Updater.start(ctx) }
    // Any settings change reschedules and refreshes the pinned bar and widgets
    LaunchedEffect(s) { Scheduler.scheduleAll(ctx, s) }
    // Wird reminders: make sure every wird has its next alarms (they are also restored after boot and app updates)
    LaunchedEffect(Unit) { withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.muezzin.app.WirdRepository.of(ctx).syncAll() } } }

    // Back button: goes back one step inside sub-pages. On any main tab it shows a "press twice to exit" hint.
    // Two presses in a row (within two seconds) anywhere exit the app.
    var lastBack by remember { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()
    BackHandler {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastBack < 2000) { (ctx as? android.app.Activity)?.finish(); return@BackHandler }
        lastBack = now
        when {
            azkarCat == "wird" -> azkarCat = null
            azkarCat?.startsWith("wird:") == true || azkarCat?.startsWith("wq:") == true || azkarCat?.startsWith("wz:") == true -> azkarCat = "wird"
            azkarCat?.startsWith("quran:") == true || azkarCat?.startsWith("qb:") == true || azkarCat == "qsearch" -> azkarCat = "quran"
            azkarCat?.startsWith("sq:") == true -> azkarCat = "qsearch"
            azkarCat?.startsWith("sz:") == true -> azkarCat = "asearch"
            azkarCat == "quran" || azkarCat == "azkar" -> azkarCat = null
            azkarCat != null -> azkarCat = "azkar" // an azkar reader or the azkar search
            pageStack.isNotEmpty() -> pageStack = pageStack.copyOf(pageStack.size - 1)
            else -> android.widget.Toast.makeText(ctx, "اضغط مرتين للخروج", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    val open: (Page) -> Unit = { pageStack = pageStack + it.ordinal }

    // Global banner above all pages: once per app launch, and the user can dismiss it.
    // Shown only if something actually prevents the adhan or reminder from working, and disappears by itself once fixed.
    var bannerDismissed by rememberSaveable { mutableStateOf(false) }
    var bannerReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(2400); bannerReady = true } // After the intro animation finishes
    val resume = rememberResumeTick()
    val issues = remember(resume, s) { Health.blocking(ctx) }
    val back: () -> Unit = { pageStack = pageStack.copyOf(maxOf(pageStack.size - 1, 0)) }
    val showNav = (page == null && (azkarCat == null || azkarCat == "quran" || azkarCat == "azkar" || azkarCat == "wird")) || page == Page.RAMADAN

    Scaffold(
        containerColor = P.bg,
        bottomBar = {
            if (showNav) NavigationBar(containerColor = P.nav, tonalElevation = 0.dp) {
                Tab.values().forEach { t ->
                    val icon = when (t) {
                        Tab.TIMES -> Icons.Filled.Schedule
                        Tab.AZKAR -> Icons.Filled.MenuBook
                        Tab.QIBLA -> Icons.Filled.Explore
                        Tab.CALENDAR -> Icons.Filled.CalendarMonth
                        Tab.SETTINGS -> Icons.Filled.Tune
                    }
                    val selected = tab == t && page == null || (t == Tab.CALENDAR && page == Page.RAMADAN)
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            tab = t; pageStack = intArrayOf(); azkarCat = null
                        },
                        icon = {
                            if (t == Tab.SETTINGS && pendingUpdate != null)
                                BadgedBox(badge = { Badge(containerColor = P.accent) }) { Icon(icon, null) }
                            else Icon(icon, null)
                        },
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
            Column(Modifier.fillMaxSize().padding(pad)) {
            androidx.compose.animation.AnimatedVisibility(
                visible = bannerReady && !bannerDismissed && issues.isNotEmpty() && page != Page.CHECKUP,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                enter = androidx.compose.animation.slideInVertically { -it } + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutVertically { -it } + androidx.compose.animation.fadeOut()
            ) {
                IssueBanner(issues, onOpen = { bannerDismissed = true; open(Page.CHECKUP) }, onClose = { bannerDismissed = true })
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
            when (page) {
                Page.LOCATION -> LocationPage(s, store, back)
                Page.ADHAN -> AdhanPage(s, store, back, open)
                Page.AUDIO -> AudioPage(s, store, back)
                Page.REMINDERS -> RemindersPage(s, store, back, open)
                Page.APPEARANCE -> AppearancePage(s, store, back)
                Page.RAMADAN -> RamadanScreen(s, store, back)
                Page.ABOUT -> AboutPage(back)
                Page.SUPPORT -> SupportPage(back)
                Page.UPDATES -> UpdatesPage(back)
                Page.CHECKUP -> CheckupPage(s, open, back)
                null -> when (tab) {
                    Tab.TIMES -> TimesScreen(s, store, open)
                    Tab.AZKAR -> azkarCat.let { c ->
                        when {
                            c == null -> ReadingHome(store, onQuran = { azkarCat = "quran" }, onAzkar = { azkarCat = "azkar" }, onWird = { azkarCat = "wird" })
                            c == "quran" -> QuranHome(
                                store, quranTab, { quranTab = it }, onSearch = { azkarCat = "qsearch" },
                                onOpen = { azkarCat = "quran:$it" }, onOpenPage = { sn, an -> azkarCat = "qb:$sn:$an" }
                            )
                            c == "wird" -> WirdHome(
                                onNew = { azkarCat = "wird:new" }, onEdit = { azkarCat = "wird:edit:$it" },
                                onQuran = { r -> azkarCat = "wq:${r.surah}:${r.ayah}" }, onDhikr = { azkarCat = "wz:$it" }
                            )
                            c == "wird:new" -> WirdForm(null) { azkarCat = "wird" }
                            c.startsWith("wird:edit:") -> key(c) { WirdForm(c.removePrefix("wird:edit:").toLong()) { azkarCat = "wird" } }
                            // Opened from a wird: the same readers, but "back" returns to the wird list (the reader never records progress)
                            c.startsWith("wq:") -> {
                                val (n, a) = c.removePrefix("wq:").split(":").map { it.toInt() }
                                key(c) { QuranReader(n, store, s.fontScale, incoming = quranSel, onSelection = { quranSel = it }, onOpen = { azkarCat = "quran:$it" }, startAt = a, back = { azkarCat = "wird" }) }
                            }
                            c.startsWith("wz:") -> {
                                val (id, i) = c.removePrefix("wz:").split(":")
                                key(c) { AzkarReader(id, store, s.fontScale, startAt = i.toInt()) { azkarCat = "wird" } }
                            }
                            c == "azkar" -> AzkarList(store, onSearch = { azkarCat = "asearch" }) { azkarCat = it }
                            c == "qsearch" -> QuranSearchScreen(
                                quranQuery, { quranQuery = it },
                                filter = com.muezzin.app.QuranSearch.Filter(quranFilterSurah, quranFilterJuz),
                                onFilter = { quranFilterSurah = it.surah; quranFilterJuz = it.juz },
                                onOpen = { sn, an -> scope.launch { store.setQuranLast(sn, an); azkarCat = "sq:$sn" } },
                                back = { azkarCat = "quran" }
                            )
                            c == "asearch" -> AzkarSearchScreen(azkarQuery, { azkarQuery = it }, onOpen = { id, i -> azkarCat = "sz:$id:$i" }, back = { azkarCat = "azkar" })
                            // Opened from a search result: the same readers, but "back" returns to that search
                            c.startsWith("sq:") -> {
                                val n = c.removePrefix("sq:").toInt()
                                key(n) { QuranReader(n, store, s.fontScale, incoming = quranSel, onSelection = { quranSel = it }, onOpen = { azkarCat = "sq:$it" }, back = { azkarCat = "qsearch" }) }
                            }
                            c.startsWith("sz:") -> {
                                val (id, i) = c.removePrefix("sz:").split(":")
                                key(c) { AzkarReader(id, store, s.fontScale, startAt = i.toInt()) { azkarCat = "asearch" } }
                            }
                            // Opened from the saved pages: starts at the first ayah of that page, without touching the last-read place
                            c.startsWith("qb:") -> {
                                val (n, a) = c.removePrefix("qb:").split(":").map { it.toInt() }
                                key(c) { QuranReader(n, store, s.fontScale, incoming = quranSel, onSelection = { quranSel = it }, onOpen = { azkarCat = "quran:$it" }, startAt = a, back = { azkarCat = "quran" }) }
                            }
                            c.startsWith("quran:") -> {
                                val n = c.removePrefix("quran:").toInt()
                                key(n) { QuranReader(n, store, s.fontScale, incoming = quranSel, onSelection = { quranSel = it }, onOpen = { azkarCat = "quran:$it" }, back = { azkarCat = "quran" }) }
                            }
                            else -> AzkarReader(c, store, s.fontScale) { azkarCat = "azkar" }
                        }
                    }
                    Tab.QIBLA -> QiblaScreen(s)
                    Tab.CALENDAR -> CalendarScreen(s, store, open)
                    Tab.SETTINGS -> SettingsHub(s, open)
                }
            }
            }
            }
        }
    }
}


/** Red banner explaining what prevents the adhan from working, with a button that opens the checkup and an X button to dismiss. */
@Composable
private fun IssueBanner(issues: List<String>, onOpen: () -> Unit, onClose: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .background(P.card)
            .border(1.5.dp, P.danger, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen).padding(start = 6.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Filled.Warning, null, Modifier.size(24.dp), tint = P.danger)
        Column(Modifier.weight(1f)) {
            Text("في حاجة بتمنع الأذان يشتغل صح", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = P.text)
            Text(
                issues.take(2).joinToString("، ") + if (issues.size > 2) "، و${com.muezzin.app.Fmt.ar(issues.size - 2)} كمان" else "",
                fontSize = 12.sp, color = P.muted
            )
            Text("اضغط وافتح فحص التشغيل", fontSize = 12.sp, color = P.danger, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(onClick = onClose), contentAlignment = androidx.compose.ui.Alignment.Center) {
            Icon(Icons.Filled.Close, "إغلاق", Modifier.size(18.dp), tint = P.muted)
        }
    }
}
