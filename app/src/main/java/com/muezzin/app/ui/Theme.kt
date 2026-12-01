package com.muezzin.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.muezzin.app.ThemeMode

/** ألوان التصميم رقم ٢: أزرق ليلي وذهبي. */
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val card: Color,
    val card2: Color,
    val track: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentText: Color,
    val ring: Color,
    val on: Color,
    val done: Color,
    val ok: Color,
    val okBg: Color,
    val danger: Color,
    val nav: Color,
    val north: Color
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF0A0F2E), card = Color(0xFF131A4A), card2 = Color(0xFF1B2362),
    track = Color(0xFF2A3375), line = Color(0xFF283070),
    text = Color(0xFFEEF0FF), muted = Color(0xFF9AA3D6),
    accent = Color(0xFFF2C969), accentText = Color(0xFFF2C969), ring = Color(0xFFF2C969),
    on = Color(0xFF1B1500), done = Color(0xFFF2C969),
    ok = Color(0xFF6EE7B7), okBg = Color(0x246EE7B7), danger = Color(0xFFF07A8A),
    nav = Color(0xFF080C26), north = Color(0xFFF07A8A)
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFF4F5FC), card = Color.White, card2 = Color(0xFFE9ECFA),
    track = Color(0xFFD9DEF5), line = Color(0xFFE3E6F7),
    text = Color(0xFF141B4D), muted = Color(0xFF5B6490),
    accent = Color(0xFFD9A92F), accentText = Color(0xFF8A6612), ring = Color(0xFFD9A92F),
    on = Color(0xFF1B1500), done = Color(0xFFD9A92F),
    ok = Color(0xFF0B7A53), okBg = Color(0x1A0B7A53), danger = Color(0xFFC2334A),
    nav = Color.White, north = Color(0xFFC2334A)
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

@Composable
fun isDark(mode: ThemeMode) = when (mode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun MuezzinTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val p = if (isDark(mode)) DarkPalette else LightPalette
    val scheme = if (p.dark) darkColorScheme(
        primary = p.accent, onPrimary = p.on, background = p.bg, surface = p.card,
        onSurface = p.text, onBackground = p.text, surfaceVariant = p.card2, outline = p.track
    ) else lightColorScheme(
        primary = p.accent, onPrimary = p.on, background = p.bg, surface = p.card,
        onSurface = p.text, onBackground = p.text, surfaceVariant = p.card2, outline = p.track
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalPalette provides p,
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalContentColor provides p.text
        ) { content() }
    }
}
