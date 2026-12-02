package com.muezzin.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.muezzin.app.ui.Intro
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
            MuezzinTheme(dark, s.colorTheme, s.fontScale) {
                // The intro overlay shows once per app launch (not repeated on screen rotation)
                var showIntro by rememberSaveable { mutableStateOf(savedInstanceState == null) }
                Box {
                    App(store, s)
                    if (showIntro) Intro(s.colorTheme) { showIntro = false }
                }
            }
        }
    }
}
