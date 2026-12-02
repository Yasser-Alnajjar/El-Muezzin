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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin
import kotlin.math.PI
import com.muezzin.app.ColorTheme

/**
 * أنيميشن الافتتاح: هلال يظهر بتوهّج ذهبي ونجوم تلمع حواليه، يتبعه اسم التطبيق،
 * ثم يتلاشى الغطاء ويكشف الشاشة الرئيسية. بياخد حوالي ثانيتين ولكل نمط ألوان التصميم الحالي مشهده الخاص: ليل (هلال ونجوم)، رمل (شمس تطلع من وراء كثبان)، زمرد (نجمة هندسية تترسم).
 */
@Composable
fun Intro(theme: ColorTheme, onDone: () -> Unit) {
    IntroContent(theme, onDone)
}

@Composable
private fun IntroContent(theme: ColorTheme, onDone: () -> Unit) {
    val p = P
    val moon = remember { Animatable(0f) }    // ظهور الهلال
    val title = remember { Animatable(0f) }   // ظهور الاسم
    val twinkle = remember { Animatable(0f) } // لمعان النجوم
    val exit = remember { Animatable(0f) }    // خروج الغطاء

    LaunchedEffect(Unit) {
        // كل مرحلة بتبدأ قبل ما اللي قبلها تخلص، فالحركة متصلة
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
            // يمنع اللمس من النفاذ للشاشة اللي تحته
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center
    ) {
        // توهّج خلفي ذهبي ناعم
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(p.glow.copy(alpha = 0.9f * moon.value), p.bg),
                    center = Offset.Unspecified, radius = 900f
                )
            )
        )
        // نجوم صغيرة بتلمع بالتتابع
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
            when (theme) {
                ColorTheme.NIGHT -> Crescent(
                    hero.scale(0.55f + 0.45f * moon.value).alpha(moon.value)
                        .graphicsLayer { rotationZ = (1f - moon.value) * -35f }
                )
                ColorTheme.SAND -> SunDunes(hero, moon.value, twinkle.value)
                ColorTheme.EMERALD -> GeometricStar(hero, moon.value, twinkle.value)
            }
            Spacer(Modifier.height(28.dp))
            Text(
                "المؤذن",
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

/** هلال ذهبي: دايرة مطروح منها دايرة مزاحة، ومعاه هالة خفيفة. */
@Composable
private fun Crescent(modifier: Modifier) {
    val p = P
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension * 0.28f
        // هالة
        drawCircle(
            Brush.radialGradient(listOf(p.accent.copy(alpha = 0.35f), p.accent.copy(alpha = 0f)), c, size.minDimension * 0.5f),
            size.minDimension * 0.5f, c
        )
        val outer = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
        val cut = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.42f, c.y - r * 0.12f), r * 0.86f))
        }
        val crescent = Path.combine(PathOperation.Difference, outer, cut)
        drawPath(crescent, Brush.linearGradient(listOf(p.accent, p.accent.copy(alpha = 0.75f)), Offset(0f, 0f), Offset(size.width, size.height)))
    }
}

/** نمط الرمل: شمس دافئة تطلع من وراء كثبان، وأشعتها بتدور ببطء. */
@Composable
private fun SunDunes(modifier: Modifier, t: Float, spin: Float) {
    val p = P
    val sun = if (p.dark) androidx.compose.ui.graphics.Color(0xFFF2A65A) else androidx.compose.ui.graphics.Color(0xFFD9822B)
    Canvas(modifier.alpha(minOf(1f, t * 2.5f))) {
        val w = size.width; val h = size.height
        val horizon = h * 0.68f
        val rise = (1f - t) * h * 0.38f
        val c = Offset(w / 2, horizon - h * 0.16f + rise)
        val r = w * 0.17f
        // هالة
        drawCircle(
            Brush.radialGradient(listOf(sun.copy(alpha = 0.40f), sun.copy(alpha = 0f)), c, w * 0.5f), w * 0.5f, c
        )
        // أشعة
        val rays = 14
        for (i in 0 until rays) {
            val ang = (i.toFloat() / rays) * 2f * PI.toFloat() + spin * 0.9f
            val a = Offset(c.x + cos2(ang) * r * 1.35f, c.y + sin(ang) * r * 1.35f)
            val b = Offset(c.x + cos2(ang) * r * (1.6f + if (i % 2 == 0) 0.35f else 0f), c.y + sin(ang) * r * (1.6f + if (i % 2 == 0) 0.35f else 0f))
            drawLine(sun.copy(alpha = 0.75f * t), a, b, strokeWidth = 3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
        drawCircle(sun, r, c)
        // كثبان: قطعتين تغطّوا نص الشمس من تحت
        fun dune(top: Float, amp: Float, phase: Float, color: androidx.compose.ui.graphics.Color) {
            val path = Path().apply {
                moveTo(0f, h)
                lineTo(0f, top)
                val steps = 40
                for (i in 0..steps) {
                    val x = w * i / steps
                    lineTo(x, top + sin(i.toFloat() / steps * 2f * PI.toFloat() + phase) * amp)
                }
                lineTo(w, h); close()
            }
            drawPath(path, Brush.verticalGradient(listOf(color, color.copy(alpha = 0f)), top - amp, h))
        }
        dune(horizon, h * 0.045f, 0.6f, p.accent.copy(alpha = 0.28f))
        dune(horizon + h * 0.1f, h * 0.05f, 2.8f, p.accent.copy(alpha = 0.55f))
    }
}

private fun cos2(x: Float) = kotlin.math.cos(x)

/** نمط الزمرد: سلويت مسجد (قبة ومئذنتين وهلال) بتدرج ذهبي بيطلع بنعومة، ونوافذه بتنور. */
@Composable
private fun GeometricStar(modifier: Modifier, t: Float, twinkle: Float) {
    val p = P
    Canvas(modifier.alpha(minOf(1f, t * 2f))) {
        val w = size.width; val h = size.height
        val cx = w / 2
        val rise = (1f - t) * h * 0.10f
        val base = h * 0.90f + rise
        val gold = p.accent
        val fill = Brush.verticalGradient(listOf(gold, gold.copy(alpha = 0.55f)), base - h * 0.62f, base)

        // توهّج خلف القبة
        val glowC = Offset(cx, base - h * 0.42f)
        drawCircle(Brush.radialGradient(listOf(gold.copy(alpha = 0.28f * t), gold.copy(alpha = 0f)), glowC, w * 0.5f), w * 0.5f, glowC)

        // القبة الرئيسية: نص دايرة فوق رقبة مستطيلة
        val rx = w * 0.21f; val bodyTop = base - h * 0.20f; val domeTop = bodyTop - rx * 1.05f
        val dome = Path().apply {
            moveTo(cx - rx, bodyTop)
            cubicTo(cx - rx, bodyTop - rx * 0.95f, cx - rx * 0.28f, bodyTop - rx * 1.05f, cx, domeTop)
            cubicTo(cx + rx * 0.28f, bodyTop - rx * 1.05f, cx + rx, bodyTop - rx * 0.95f, cx + rx, bodyTop)
            close()
        }
        drawPath(dome, fill)
        drawRect(fill, Offset(cx - rx * 0.92f, bodyTop), androidx.compose.ui.geometry.Size(rx * 1.84f, base - bodyTop))

        // قبتين صغيرين على الجانبين
        for (s in listOf(-1f, 1f)) {
            val sx = cx + s * rx * 1.28f; val sr = rx * 0.42f; val st = base - h * 0.11f
            val sd = Path().apply {
                moveTo(sx - sr, st)
                cubicTo(sx - sr, st - sr * 0.95f, sx - sr * 0.25f, st - sr * 1.1f, sx, st - sr * 1.1f)
                cubicTo(sx + sr * 0.25f, st - sr * 1.1f, sx + sr, st - sr * 0.95f, sx + sr, st)
                close()
            }
            drawPath(sd, fill)
            drawRect(fill, Offset(sx - sr * 0.9f, st), androidx.compose.ui.geometry.Size(sr * 1.8f, base - st))
        }

        // مئذنتين: عمود وشرفة وطرف مخروطي
        for (s in listOf(-1f, 1f)) {
            val mx = cx + s * w * 0.40f; val mw = w * 0.055f
            val top = base - h * 0.62f
            drawRect(fill, Offset(mx - mw / 2, top), androidx.compose.ui.geometry.Size(mw, base - top))
            drawRect(fill, Offset(mx - mw * 0.95f, top + h * 0.12f), androidx.compose.ui.geometry.Size(mw * 1.9f, h * 0.025f))
            drawRect(fill, Offset(mx - mw * 0.95f, top + h * 0.30f), androidx.compose.ui.geometry.Size(mw * 1.9f, h * 0.02f))
            val cap = Path().apply { moveTo(mx - mw * 0.75f, top); lineTo(mx, top - h * 0.09f); lineTo(mx + mw * 0.75f, top); close() }
            drawPath(cap, fill)
            drawCircle(gold, mw * 0.28f, Offset(mx, top - h * 0.10f))
        }

        // نوافذ مقوّسة بتنوّر في الآخر
        val win = p.bg
        val lit = gold.copy(alpha = 0.9f * ((t - 0.5f) / 0.5f).coerceIn(0f, 1f))
        for (k in -1..1) {
            val wx = cx + k * rx * 0.55f; val ww = rx * 0.26f; val wt = bodyTop + h * 0.035f; val wb = base - h * 0.015f
            val arch = Path().apply {
                moveTo(wx - ww / 2, wb); lineTo(wx - ww / 2, wt + ww / 2)
                arcTo(androidx.compose.ui.geometry.Rect(wx - ww / 2, wt, wx + ww / 2, wt + ww), 180f, 180f, false)
                lineTo(wx + ww / 2, wb); close()
            }
            drawPath(arch, win)
            drawPath(arch, lit)
        }

        // الهلال على القبة: بيظهر آخر حاجة
        val ct = ((t - 0.65f) / 0.35f).coerceIn(0f, 1f)
        if (ct > 0f) {
            val cr = w * 0.045f * (0.4f + 0.6f * ct)
            val cc = Offset(cx, domeTop - h * 0.055f)
            drawLine(gold.copy(alpha = ct), Offset(cx, domeTop), Offset(cx, cc.y + cr), strokeWidth = 2.dp.toPx())
            val o = Path().apply { addOval(androidx.compose.ui.geometry.Rect(cc, cr)) }
            val cut = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(cc.x + cr * 0.45f, cc.y - cr * 0.1f), cr * 0.85f)) }
            drawPath(Path.combine(PathOperation.Difference, o, cut), gold.copy(alpha = ct))
        }

        // نجوم صغيرة فوق السلويت
        for (i in 0 until 9) {
            val sx = w * ((i * 37 % 100) / 100f); val sy = h * (0.04f + ((i * 53 % 100) / 100f) * 0.32f)
            val tw = (sin(((twinkle * 2f + i * 0.17f) % 1f) * 2f * PI.toFloat()) * 0.5f + 0.5f)
            drawCircle(gold.copy(alpha = (0.2f + 0.6f * tw) * t), (1.2f + (i % 3) * 0.6f) * density, Offset(sx, sy))
        }
    }
}
