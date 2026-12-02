package com.muezzin.app.ui

import android.hardware.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muezzin.app.AppSettings
import com.muezzin.app.Fmt
import com.muezzin.app.PrayerCalc
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun QiblaScreen(s: AppSettings) {
    val ctx = LocalContext.current
    val qibla = remember(s.lat, s.lon) { PrayerCalc.qibla(s.lat, s.lon).toFloat() }
    val distance = remember(s.lat, s.lon) { PrayerCalc.distanceToMakkah(s.lat, s.lon) }
    val declination = remember(s.lat, s.lon) {
        GeomagneticField(s.lat.toFloat(), s.lon.toFloat(), 0f, System.currentTimeMillis()).declination
    }
    var azimuth by remember { mutableFloatStateOf(0f) }
    var accuracy by remember { mutableIntStateOf(SensorManager.SENSOR_STATUS_ACCURACY_HIGH) }
    val sm = remember { ctx.getSystemService(SensorManager::class.java) }
    val sensor = remember { sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }

    DisposableEffect(sensor) {
        val r = FloatArray(9); val o = FloatArray(3)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(r, e.values)
                SensorManager.getOrientation(r, o)
                val target = (Math.toDegrees(o[0].toDouble()).toFloat() + declination + 360f) % 360f
                var d = target - azimuth
                while (d > 180) d -= 360; while (d < -180) d += 360
                azimuth = (azimuth + d * 0.25f + 360f) % 360f
                accuracy = e.accuracy
            }
            override fun onAccuracyChanged(sn: Sensor?, a: Int) { accuracy = a }
        }
        if (sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(l) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("اتجاه القبلة", Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = P.accentText)
            Text("${Fmt.ar(qibla.roundToInt())}° من الشمال", fontSize = 14.sp, color = P.muted)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoTile("المسافة إلى مكة", "${Fmt.ar(distance)} كم", Modifier.weight(1f))
            InfoTile(if (s.useGps) "الموقع (GPS)" else "الموقع (مدينة)", s.place, Modifier.weight(1f))
        }

        if (sensor == null) {
            Spacer(Modifier.height(40.dp))
            Text("جهازك لا يحتوي على حساس اتجاه (بوصلة).", color = P.danger)
            return@Column
        }

        val diff = ((qibla - azimuth + 540f) % 360f) - 180f
        val aligned = abs(diff) < 4f
        val p = P
        Spacer(Modifier.height(28.dp))
        Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val rad = size.minDimension / 2 - 20f
                drawCircle(p.card, rad, c)
                drawCircle(p.track, rad, c, style = Stroke(32f))
                // The dial rotates opposite to the phone so true north stays up
                rotate(-azimuth, c) {
                    for (i in 0 until 4) rotate(i * 90f, c) {
                        drawLine(p.muted.copy(alpha = 0.5f), Offset(c.x, c.y - rad + 26f), Offset(c.x, c.y - rad + 40f), 4f)
                    }
                    val north = Path().apply {
                        moveTo(c.x, c.y - rad - 6f); lineTo(c.x - 16f, c.y - rad + 30f); lineTo(c.x + 16f, c.y - rad + 30f); close()
                    }
                    drawPath(north, p.north)
                }
                rotate(qibla - azimuth, c) {
                    val a = Path().apply {
                        moveTo(c.x, c.y - rad * 0.72f)
                        lineTo(c.x - 40f, c.y - rad * 0.36f); lineTo(c.x - 14f, c.y - rad * 0.36f)
                        lineTo(c.x - 14f, c.y + rad * 0.32f); lineTo(c.x + 14f, c.y + rad * 0.32f)
                        lineTo(c.x + 14f, c.y - rad * 0.36f); lineTo(c.x + 40f, c.y - rad * 0.36f); close()
                    }
                    drawPath(a, if (aligned) p.ok else p.accent)
                }
                drawCircle(p.card2, 72f, c)
                drawCircle(p.accent, 72f, c, style = Stroke(4f))
                // The Kaaba: a black body with a light frame, a golden band and a door
                val kw = 64f; val kh = 60f
                val tl = Offset(c.x - kw / 2, c.y - kh / 2)
                drawRect(Color(0xFF111111), tl, androidx.compose.ui.geometry.Size(kw, kh))
                drawRect(Color(0xFFD9B35B), Offset(tl.x, tl.y + 14f), androidx.compose.ui.geometry.Size(kw, 9f))
                drawRect(Color(0xFFD9B35B), Offset(c.x + 4f, tl.y + 30f), androidx.compose.ui.geometry.Size(14f, 30f))
                drawRect(Color(0xFFF2E6C8), tl, androidx.compose.ui.geometry.Size(kw, kh), style = Stroke(3f))
            }
        }

        Spacer(Modifier.height(24.dp))
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).background(if (aligned) P.okBg else P.card).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (aligned) { Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = P.ok); Spacer(Modifier.width(8.dp)) }
            Text(
                if (aligned) "أنت الآن في اتجاه القبلة" else "دُر حتى يشير السهم للأعلى",
                fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (aligned) P.ok else P.text
            )
        }

        Spacer(Modifier.height(20.dp))
        val good = accuracy > SensorManager.SENSOR_STATUS_ACCURACY_LOW
        Panel(color = if (good) P.card else P.danger.copy(alpha = 0.15f)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.ScreenRotation, null, Modifier.size(22.dp), tint = P.accentText)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(if (good) "دقة الحساس جيدة" else "دقة الحساس ضعيفة", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("لو السهم غير ثابت، حرّك الموبايل في الهواء على شكل ٨ وابتعد عن المعادن.",
                        fontSize = 13.sp, color = P.muted, lineHeight = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun InfoTile(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(P.card).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(label, fontSize = 12.sp, color = P.muted)
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
