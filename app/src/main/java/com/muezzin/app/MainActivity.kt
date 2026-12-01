package com.muezzin.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifier.ensureChannels(this)
        val store = Store(this)
        setContent {
            val dark = isSystemInDarkTheme()
            val scheme = if (dark) darkColorScheme(primary = Color(0xFF63D6A0), secondary = Color(0xFFE0B84C))
            else lightColorScheme(primary = Color(0xFF1B6B4A), secondary = Color(0xFFB8860B))
            MaterialTheme(colorScheme = scheme) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Root(store)
                }
            }
        }
    }
}

@Composable
private fun Root(store: Store) {
    val ctx = LocalContext.current
    val settings by store.flow.collectAsState(initial = null)
    var tab by remember { mutableIntStateOf(0) }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // أي تغيير في الإعدادات يعيد جدولة المنبّهات
    LaunchedEffect(settings) { settings?.let { Scheduler.scheduleAll(ctx, it) } }

    val s = settings ?: return
    Scaffold(
        bottomBar = {
            NavigationBar {
                listOf(
                    Triple("الرئيسية", Icons.Default.Home, 0),
                    Triple("القبلة", Icons.Default.Explore, 1),
                    Triple("الإعدادات", Icons.Default.Settings, 2)
                ).forEach { (label, icon, i) ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Icon(icon, label) }, label = { Text(label) }
                    )
                }
            }
        }
    ) { pad ->
        val m = Modifier.padding(pad)
        when (tab) {
            0 -> HomeScreen(s, m)
            1 -> QiblaScreen(s, m)
            else -> SettingsScreen(s, store, m)
        }
    }
}
