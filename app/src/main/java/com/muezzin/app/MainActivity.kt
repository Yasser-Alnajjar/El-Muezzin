package com.muezzin.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.muezzin.app.ui.App
import com.muezzin.app.ui.MuezzinTheme
import com.muezzin.app.ui.isDark

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Notifier.ensureChannels(this)
        Quiet.restoreIfExpired(this)
        val store = Store(this)
        setContent {
            val settings by store.flow.collectAsState(initial = null)
            val s = settings ?: return@setContent
            val dark = isDark(s)
            val view = LocalView.current
            SideEffect {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            MuezzinTheme(dark, s.colorTheme, s.fontScale) { App(store, s) }
        }
    }
}
