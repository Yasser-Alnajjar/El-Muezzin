package com.muezzin.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin
import kotlin.math.PI
import com.muezzin.app.ColorTheme

/**
 * Opening animation: the أُنْس logo (crescent and star, as on the launcher icon) appears with a glow in the theme's
 * accent, followed by the app name, then the overlay fades out to reveal the home screen. Takes about two seconds.
 * The night theme also has twinkling stars in the background.
 */
@Composable
fun Intro(theme: ColorTheme, onDone: () -> Unit) {
    IntroContent(theme, onDone)
}

@Composable
private fun IntroContent(theme: ColorTheme, onDone: () -> Unit) {
    val p = P
    val moon = remember { Animatable(0f) }    // Crescent fade-in
    val title = remember { Animatable(0f) }   // Title fade-in
    val twinkle = remember { Animatable(0f) } // Star twinkle
    val exit = remember { Animatable(0f) }    // Overlay exit

    LaunchedEffect(Unit) {
        // Each phase starts before the previous one ends, so the motion is continuous
        val ease = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
        kotlinx.coroutines.coroutineScope {
            launch { moon.animateTo(1f, tween(900, easing = ease)) }
            launch { twinkle.animateTo(1f, tween(1700, easing = LinearEasing)) }
            launch { kotlinx.coroutines.delay(450); title.animateTo(1f, tween(700, easing = ease)) }
        }
        kotlinx.coroutines.delay(350)
        exit.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        onDone()
    }

    val a = 1f - exit.value
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = a; val sc = 1f + exit.value * 0.06f; scaleX = sc; scaleY = sc }
            .background(p.bg)
            // Stops touches from passing through to the screen below
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center
    ) {
        // Soft golden background glow
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(p.glow.copy(alpha = 0.9f * moon.value), p.bg),
                    center = Offset.Unspecified, radius = 900f
                )
            )
        )
        // Small stars twinkling in sequence
        if (theme == ColorTheme.NIGHT) Canvas(Modifier.fillMaxSize()) {
            val n = 22
            for (i in 0 until n) {
                val seed = (i * 7919) % 1000 / 1000f
                val seed2 = (i * 104729) % 1000 / 1000f
                val phase = (twinkle.value * 2.2f + seed) % 1f
                val tw = (sin(phase * 2f * Math.PI.toFloat()) * 0.5f + 0.5f)
                val r = (1.2f + seed2 * 2.2f) * density
                drawCircle(
                    p.accent.copy(alpha = (0.15f + 0.65f * tw) * moon.value),
                    r, Offset(size.width * seed, size.height * (0.08f + 0.84f * seed2))
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val hero = Modifier.size(200.dp)
            AppLogo(
                hero.scale(0.55f + 0.45f * moon.value).alpha(moon.value)
                    .graphicsLayer { rotationZ = (1f - moon.value) * -35f },
                twinkle.value
            )
            Spacer(Modifier.height(28.dp))
            Text(
                "أُنْس",
                color = p.accentText, fontSize = 40.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.alpha(title.value)
                    .graphicsLayer { translationY = (1f - title.value) * 24f }
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "مواقيت الصلاة",
                color = p.muted, fontSize = 15.sp,
                modifier = Modifier.alpha(title.value * title.value)
            )
        }
    }
}

/**
 * The أُنْس logo, the same crescent and four-point star as the launcher icon (ic_launcher_fg.xml), drawn in the
 * current theme's accent with a soft halo. The star pulses gently while the intro plays.
 */
@Composable
private fun AppLogo(modifier: Modifier, twinkle: Float) {
    val p = P
    val crescent = remember { PathParser().parsePathString("M54,30 a22,22 0 1,0 14,39 a17,17 0 1,1 -14,-39 z").toPath() }
    val star = remember { PathParser().parsePathString("M70,34 l2,5 5,2 -5,2 -2,5 -2,-5 -5,-2 5,-2 z").toPath() }
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        drawCircle(
            Brush.radialGradient(listOf(p.accent.copy(alpha = 0.35f), p.accent.copy(alpha = 0f)), c, size.minDimension * 0.5f),
            size.minDimension * 0.5f, c
        )
        // The icon's 108-unit viewport; the drawing spans about 46 units around (55, 50), scaled to fill ~80% of the canvas
        val k = size.minDimension * 0.8f / 46f
        withTransform({
            translate(c.x - 55f * k, c.y - 50f * k)
            scale(k, k, Offset.Zero)
        }) {
            val brush = Brush.linearGradient(listOf(p.accent, p.accent.copy(alpha = 0.8f)), Offset(30f, 30f), Offset(80f, 70f))
            drawPath(crescent, brush)
            val pulse = 0.85f + 0.15f * sin(twinkle * 4f * PI.toFloat())
            scale(pulse, pulse, Offset(70f, 41f)) { drawPath(star, brush) }
        }
    }
}
