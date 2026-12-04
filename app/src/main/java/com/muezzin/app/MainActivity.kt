package com.muezzin.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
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

open class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_UPDATES = "open_updates"
        const val ACTION_OPEN_UPDATES = "com.muezzin.app.OPEN_UPDATES"
    }

    // Switching launcher entries can close the running task on some launchers, so it is applied when the app leaves the foreground
    private var pendingLauncher: Pair<ColorTheme, Boolean?>? = null

    override fun onStop() {
        super.onStop()
        pendingLauncher?.let { (theme, dark) -> LauncherIcon.apply(this, theme, dark) }
    }

    /**
     * The whole app is RTL, also on a device whose language is LTR. Compose provides RTL inside the app, but a dialog
     * opens in its own window that starts from the activity's configuration: without this it draws its first frames
     * LTR and then flips to RTL. Only the layout direction is overridden; the locale (numbers, dates) is unchanged.
     */
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(newBase)
        applyOverrideConfiguration(android.content.res.Configuration().apply {
            fontScale = 0f // A blank Configuration has 1 here, which would override the system font size; 0 = unset
            setLayoutDirection(java.util.Locale.forLanguageTag("ar"))
        })
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATES, false)) Updater.openRequest.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Notifier.ensureChannels(this)
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATES, false)) Updater.openRequest.value = true
        Quiet.restoreIfExpired(this)
        Registration.registerIfNeeded(this)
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
            // Follows the device appearance only in plain "System" mode; otherwise the launch splash is pinned to the resolved light/dark
            val followSystem = !s.autoTheme && s.theme == ThemeMode.SYSTEM
            LaunchedEffect(s.colorTheme, followSystem, dark) {
                pendingLauncher = s.colorTheme to (if (followSystem) null else dark)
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

// Same activity with a theme whose splash/window background matches a color theme and appearance (see LauncherIcon).
class MainActivitySand : MainActivity()
class MainActivityEmerald : MainActivity()
class MainActivityNightLight : MainActivity()
class MainActivityNightDark : MainActivity()
class MainActivitySandLight : MainActivity()
class MainActivitySandDark : MainActivity()
class MainActivityEmeraldLight : MainActivity()
class MainActivityEmeraldDark : MainActivity()
