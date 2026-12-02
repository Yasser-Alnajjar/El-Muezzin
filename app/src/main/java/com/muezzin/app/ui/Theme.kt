package com.muezzin.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import com.muezzin.app.AppSettings
import com.muezzin.app.isNight
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.muezzin.app.ThemeMode

/** App colors. Each theme (ColorTheme) has a dark and a light variant. */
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
    val north: Color,
    /** Background glow color from the top in dark mode; stars are optional. */
    val glow: Color,
    val stars: Boolean
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF0A0F2E), card = Color(0xFF131A4A), card2 = Color(0xFF1B2362),
    track = Color(0xFF2A3375), line = Color(0xFF283070),
    text = Color(0xFFEEF0FF), muted = Color(0xFF9AA3D6),
    accent = Color(0xFFF2C969), accentText = Color(0xFFF2C969), ring = Color(0xFFF2C969),
    on = Color(0xFF1B1500), done = Color(0xFFF2C969),
    ok = Color(0xFF6EE7B7), okBg = Color(0x246EE7B7), danger = Color(0xFFF07A8A),
    nav = Color(0xFF080C26), north = Color(0xFFF07A8A),
    glow = Color(0xFF1B2468), stars = true
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFF4F5FC), card = Color.White, card2 = Color(0xFFE9ECFA),
    track = Color(0xFFD9DEF5), line = Color(0xFFE3E6F7),
    text = Color(0xFF141B4D), muted = Color(0xFF5B6490),
    accent = Color(0xFFD9A92F), accentText = Color(0xFF8A6612), ring = Color(0xFFD9A92F),
    on = Color(0xFF1B1500), done = Color(0xFFD9A92F),
    ok = Color(0xFF0B7A53), okBg = Color(0x1A0B7A53), danger = Color(0xFFC2334A),
    nav = Color.White, north = Color(0xFFC2334A),
    glow = Color(0xFFF4F5FC), stars = false
)

/** "Sand and brick" theme: warm sand and brick tones, the light variant of design no. 5. */
val SandLightPalette = Palette(
    dark = false,
    bg = Color(0xFFF3EBDD), card = Color(0xFFFBF6EC), card2 = Color(0xFFEADFCB),
    track = Color(0xFFDDD0BA), line = Color(0xFFDDD0BA),
    text = Color(0xFF2B2118), muted = Color(0xFF7C6D5A),
    accent = Color(0xFFB4532A), accentText = Color(0xFFB4532A), ring = Color(0xFFB4532A),
    on = Color(0xFFFFF6EA), done = Color(0xFFB4532A),
    ok = Color(0xFF2E7D4F), okBg = Color(0x1A2E7D4F), danger = Color(0xFFC2334A),
    nav = Color(0xFFFBF6EC), north = Color(0xFFC2334A),
    glow = Color(0xFFF3EBDD), stars = false
)

val SandDarkPalette = Palette(
    dark = true,
    bg = Color(0xFF15100C), card = Color(0xFF2A2119), card2 = Color(0xFF382C21),
    track = Color(0xFF4D3E2F), line = Color(0xFF4A3C2D),
    text = Color(0xFFF6EEE1), muted = Color(0xFFBFAE94),
    accent = Color(0xFFE67E50), accentText = Color(0xFFF08F63), ring = Color(0xFFE67E50),
    on = Color(0xFF1A0F08), done = Color(0xFFE67E50),
    ok = Color(0xFF7BD9A5), okBg = Color(0x247BD9A5), danger = Color(0xFFF07A8A),
    nav = Color(0xFF100C09), north = Color(0xFFF07A8A),
    glow = Color(0xFF3A2A1C), stars = false
)

/** "Emerald and gold" theme: emerald green and gold, from design no. 1. */
val EmeraldDarkPalette = Palette(
    dark = true,
    bg = Color(0xFF0C352C), card = Color(0xFF134A3F), card2 = Color(0xFF1A5C4F),
    track = Color(0xFF24655A), line = Color(0xFF2B7262),
    text = Color(0xFFF7F1DF), muted = Color(0xFFA5CBBD),
    accent = Color(0xFFE8CB85), accentText = Color(0xFFE8CB85), ring = Color(0xFFE8CB85),
    on = Color(0xFF2A1D05), done = Color(0xFFE8CB85),
    ok = Color(0xFF6EE7B7), okBg = Color(0x246EE7B7), danger = Color(0xFFF07A8A),
    nav = Color(0xFF092A22), north = Color(0xFFF07A8A),
    glow = Color(0xFF15604F), stars = false
)

val EmeraldLightPalette = Palette(
    dark = false,
    bg = Color(0xFFFAF7EE), card = Color.White, card2 = Color(0xFFEEF3E8),
    track = Color(0xFFDCE3D3), line = Color(0xFFDCE3D3),
    text = Color(0xFF0B3F33), muted = Color(0xFF5F7D72),
    accent = Color(0xFF0B5A47), accentText = Color(0xFF0B5A47), ring = Color(0xFF0B5A47),
    on = Color(0xFFF8F2E0), done = Color(0xFFA57A1E),
    ok = Color(0xFF0B7A53), okBg = Color(0x1A0B7A53), danger = Color(0xFFC2334A),
    nav = Color.White, north = Color(0xFFC2334A),
    glow = Color(0xFFFAF7EE), stars = false
)

fun paletteFor(theme: com.muezzin.app.ColorTheme, dark: Boolean): Palette = when (theme) {
    com.muezzin.app.ColorTheme.NIGHT -> if (dark) DarkPalette else LightPalette
    com.muezzin.app.ColorTheme.SAND -> if (dark) SandDarkPalette else SandLightPalette
    com.muezzin.app.ColorTheme.EMERALD -> if (dark) EmeraldDarkPalette else EmeraldLightPalette
}

val LocalPalette = staticCompositionLocalOf { DarkPalette }

/** Is the current appearance dark? Respects the time-based auto mode and refreshes every minute. */
@Composable
fun isDark(s: AppSettings): Boolean {
    val system = isSystemInDarkTheme()
    if (!s.autoTheme) return when (s.theme) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> system
    }
    var minute by remember { mutableIntStateOf(currentMinute()) }
    LaunchedEffect(Unit) {
        while (true) {
            minute = currentMinute()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    return isNight(minute, s.darkFrom, s.darkTo)
}

private fun currentMinute(): Int = java.time.LocalTime.now().let { it.hour * 60 + it.minute }

@Composable
fun MuezzinTheme(dark: Boolean, colorTheme: com.muezzin.app.ColorTheme, fontScale: Float = 1f, content: @Composable () -> Unit) {
    val p = paletteFor(colorTheme, dark)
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
            LocalContentColor provides p.text,
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                androidx.compose.ui.platform.LocalDensity.current.density,
                // Independent of the system font: the in-app font size comes only from the app setting
                fontScale
            )
        ) { content() }
    }
}
