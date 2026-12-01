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

/** ألوان التصميم (كحلي بنفسجي + بنفسجي #6D4DF6). */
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
    bg = Color(0xFF0E0C21), card = Color(0xFF181633), card2 = Color(0xFF232048),
    track = Color(0xFF2E2A5C), line = Color(0xFF232048),
    text = Color(0xFFF5F3FF), muted = Color(0xFFA9A6C8),
    accent = Color(0xFF6D4DF6), accentText = Color(0xFF9D8DF1), ring = Color(0xFF9D8DF1),
    on = Color.White, done = Color(0xFF8F7DF0),
    ok = Color(0xFF6EE7B7), okBg = Color(0x246EE7B7), danger = Color(0xFFF07A8A),
    nav = Color(0xFF0A091A), north = Color(0xFFF07A8A)
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFF7F5FF), card = Color.White, card2 = Color(0xFFEEEAFF),
    track = Color(0xFFE6E0FF), line = Color(0xFFEEEAFF),
    text = Color(0xFF1A1740), muted = Color(0xFF5E5A80),
    accent = Color(0xFF6D4DF6), accentText = Color(0xFF5B3EE0), ring = Color(0xFF6D4DF6),
    on = Color.White, done = Color(0xFF8F7DF0),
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
