package com.muezzin.app

import android.hardware.*
import android.hardware.GeomagneticField
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

@Composable
fun QiblaScreen(s: AppSettings, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val qibla = remember(s.lat, s.lon) { PrayerCalc.qibla(s.lat, s.lon).toFloat() }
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
        modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text("اتجاه القبلة", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("${s.place} • ${qibla.toInt()}° من الشمال", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(20.dp))

        if (sensor == null) {
            Text("جهازك لا يحتوي على حساس اتجاه (بوصلة).", color = MaterialTheme.colorScheme.error)
            return@Column
        }
        if (accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text("دقة الحساس ضعيفة. حرّك الموبايل في الهواء على شكل ٨ لمعايرته.", Modifier.padding(12.dp))
            }
            Spacer(Modifier.height(16.dp))
        }

        val diff = ((qibla - azimuth + 540f) % 360f) - 180f
        val aligned = abs(diff) < 4f
        val primary = MaterialTheme.colorScheme.primary
        val outline = MaterialTheme.colorScheme.outline
        val arrow = if (aligned) Color(0xFF2E9E5B) else primary

        Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = center; val rad = size.minDimension / 2 - 8f
                // القرص يدور عكس اتجاه الموبايل ليبقى الشمال الحقيقي للأعلى
                rotate(-azimuth, c) {
                    drawCircle(outline, rad, c, style = Stroke(4f))
                    for (i in 0 until 12) rotate(i * 30f, c) {
                        drawLine(outline, Offset(c.x, c.y - rad), Offset(c.x, c.y - rad + if (i % 3 == 0) 26f else 14f), 4f)
                    }
                    val north = Path().apply {
                        moveTo(c.x, c.y - rad + 4f); lineTo(c.x - 14f, c.y - rad + 40f); lineTo(c.x + 14f, c.y - rad + 40f); close()
                    }
                    drawPath(north, Color.Red)
                }
                // سهم القبلة
                rotate(qibla - azimuth, c) {
                    val a = Path().apply {
                        moveTo(c.x, c.y - rad * 0.8f)
                        lineTo(c.x - 26f, c.y - rad * 0.4f); lineTo(c.x - 8f, c.y - rad * 0.4f)
                        lineTo(c.x - 8f, c.y + rad * 0.3f); lineTo(c.x + 8f, c.y + rad * 0.3f)
                        lineTo(c.x + 8f, c.y - rad * 0.4f); lineTo(c.x + 26f, c.y - rad * 0.4f); close()
                    }
                    drawPath(a, arrow)
                }
            }
            Text("🕋", fontSize = 28.sp)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            if (aligned) "أنت الآن في اتجاه القبلة ✓" else "دُر حتى يشير السهم للأعلى",
            fontSize = 18.sp, fontWeight = FontWeight.Bold,
            color = if (aligned) Color(0xFF2E9E5B) else MaterialTheme.colorScheme.onSurface
        )
        Text("ضع الموبايل أفقياً وبعيداً عن المعادن والمغناطيس.", style = MaterialTheme.typography.bodySmall)
    }
}
