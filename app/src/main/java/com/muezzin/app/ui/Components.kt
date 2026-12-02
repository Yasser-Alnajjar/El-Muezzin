package com.muezzin.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val P: Palette @Composable get() = LocalPalette.current

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    color: Color = P.card,
    radius: Dp = 20.dp,
    padding: PaddingValues = PaddingValues(16.dp),
    gap: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(radius)).background(color).padding(padding),
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content
    )
}

@Composable
fun SectionLabel(text: String, color: Color = P.accentText) =
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)

/** Page title, with a "back" button for sub-pages. */
@Composable
fun PageHeader(title: String, sub: String? = null, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = P.accentText)
            if (sub != null) Text(sub, fontSize = 14.sp, color = P.muted)
        }
        if (onBack != null) {
            TextButton(onClick = onBack) { Text("رجوع", fontSize = 15.sp, color = P.muted) }
        }
    }
}

/** Side-by-side buttons for choosing one option. */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    background: Color = P.bg,
    icons: List<ImageVector>? = null,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(background).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Row(
                Modifier.weight(1f).heightIn(min = height).clip(RoundedCornerShape(10.dp))
                    .background(if (on) P.accent else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(i) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val c = if (on) P.on else P.muted
                icons?.getOrNull(i)?.let { Icon(it, null, Modifier.size(16.dp), tint = c); Spacer(Modifier.width(6.dp)) }
                Text(label, color = c, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit) = Switch(
    checked = checked, onCheckedChange = onChange,
    colors = SwitchDefaults.colors(
        checkedThumbColor = P.on, checkedTrackColor = P.accent, checkedBorderColor = P.accent,
        uncheckedThumbColor = Color.White, uncheckedTrackColor = P.track, uncheckedBorderColor = P.track
    )
)

@Composable
fun ToggleRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (sub != null) Text(sub, fontSize = 12.sp, color = P.muted)
        }
        Toggle(checked, onChange)
    }
}

@Composable
fun Stepper(label: String, value: String, valueColor: Color = P.text, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp)
        StepButton("+", "زيادة", onPlus)
        Text(value, Modifier.width(60.dp), textAlign = TextAlign.Center, fontSize = 14.sp, color = valueColor)
        StepButton("−", "نقص", onMinus)
    }
}

@Composable
private fun StepButton(text: String, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp, 36.dp).clip(RoundedCornerShape(11.dp)).background(P.track)
            .clickable(onClickLabel = desc, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 18.sp) }
}

@Composable
fun PrimaryButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(26.dp),
        colors = ButtonDefaults.buttonColors(containerColor = P.accent, contentColor = P.on)
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)) }
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(24.dp),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, P.track)
    ) { Text(text, fontSize = 15.sp, color = P.accentText) }
}

/** A row in the settings list that opens a sub-page. */
@Composable
fun NavRow(icon: ImageVector, title: String, sub: String, divider: Boolean, iconTint: Color = P.accentText, subColor: Color = P.muted, badge: Boolean = false, onClick: () -> Unit) {
    Column {
        if (divider) HorizontalDivider(color = P.line)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(P.card2),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, Modifier.size(20.dp), tint = iconTint) }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    if (badge) Box(Modifier.size(9.dp).clip(CircleShape).background(P.accent))
                }
                Text(sub, fontSize = 12.sp, color = subColor, maxLines = 2)
            }
            Icon(Icons.Filled.ChevronLeft, null, Modifier.size(20.dp), tint = P.muted)
        }
    }
}

/** Progress dashes as in the design (e.g. 3 of 5 prayers). */
@Composable
fun Dashes(done: Int, total: Int, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { i ->
            Box(
                Modifier.weight(1f).height(height).clip(RoundedCornerShape(height / 2))
                    .background(if (i < done) P.done else P.track)
            )
        }
    }
}

/** Circular progress ring with content in the middle. */
@Composable
fun Ring(progress: Float, size: Dp, stroke: Dp, content: @Composable BoxScope.() -> Unit) {
    val p = P
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val d = this.size.minDimension - w
            val tl = Offset(w / 2, w / 2)
            drawCircle(p.card, radius = d / 2)
            drawArc(p.track, 0f, 360f, false, tl, Size(d, d), style = Stroke(w))
            drawArc(p.ring, -90f, 360f * progress, false, tl, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) P.accent else P.card2)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 13.sp, color = if (selected) P.on else P.muted,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

fun Modifier.outlineIf(on: Boolean, color: Color, radius: Dp) =
    if (on) this.border(2.dp, color, RoundedCornerShape(radius)) else this

/** Night background: a blue gradient with small stars in dark mode, a plain color in light mode. */
@Composable
fun NightSky(modifier: Modifier = Modifier) {
    val p = P
    Canvas(modifier) {
        if (!p.dark) { drawRect(p.bg); return@Canvas }
        drawRect(
            Brush.radialGradient(
                listOf(p.glow, p.bg),
                center = Offset(size.width / 2, 0f), radius = size.width * 1.15f
            )
        )
        if (!p.stars) return@Canvas
        val k = size.width / 390f
        for (i in 0 until 26) {
            val x = ((i * 97) % 390) * k
            val y = ((i * 53) % 330) * k
            val r = (if (i % 4 == 0) 1.6f else 1f) * k * 1.4f
            drawCircle(Color.White.copy(alpha = 0.3f + (i % 5) * 0.12f), r, Offset(x, y))
        }
    }
}

/** Sun arc: starts from the right, and the dot stops at the progress fraction. */
@Composable
fun SunArc(progress: Float, modifier: Modifier = Modifier) {
    val p = P
    Canvas(modifier) {
        val w = size.width
        val base = size.height - 10.dp.toPx()
        val peak = base - (base * 0.78f)
        val path = Path().apply {
            moveTo(w, base)
            quadraticBezierTo(w / 2, peak - (base - peak), 0f, base)
        }
        val sw = 3.dp.toPx()
        drawLine(p.line, Offset(0f, base), Offset(w, base), strokeWidth = 1.dp.toPx())
        drawPath(path, p.muted.copy(alpha = 0.4f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx()))))
        val m = PathMeasure().apply { setPath(path, false) }
        val seg = Path()
        m.getSegment(0f, m.length * progress, seg, true)
        drawPath(seg, p.accent, style = Stroke(sw, cap = StrokeCap.Round))
        val pos = m.getPosition(m.length * progress)
        drawCircle(p.accent.copy(alpha = 0.3f), 15.dp.toPx(), pos, style = Stroke(1.dp.toPx()))
        drawCircle(p.accent, 9.dp.toPx(), pos)
    }
}
