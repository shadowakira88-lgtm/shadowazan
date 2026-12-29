package com.shadowparent.azan

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

object Qibla {
    private const val KAABA_LAT = 21.4225
    private const val KAABA_LON = 39.8262

    /** Direction to the Kaaba in degrees from true north (great circle bearing). */
    fun bearing(lat: Double, lon: Double): Double {
        val p1 = Math.toRadians(lat)
        val p2 = Math.toRadians(KAABA_LAT)
        val dl = Math.toRadians(KAABA_LON - lon)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun hasLocationPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun lastKnown(ctx: Context): Location? {
        if (!hasLocationPermission(ctx)) return null
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.getProviders(true).mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }
            .maxByOrNull { it.time }
    }
}

/** The phone's heading (degrees from true north) and the sensor accuracy. */
@Composable
private fun rememberHeading(loc: Location?): Triple<Float, Int, Boolean> {
    val ctx = LocalContext.current
    var heading by remember { mutableFloatStateOf(0f) }
    var accuracy by remember { mutableStateOf(SensorManager.SENSOR_STATUS_ACCURACY_HIGH) }
    val sm = remember { ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember { sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }
    val decl = remember(loc) {
        if (loc == null) 0f else GeomagneticField(loc.latitude.toFloat(), loc.longitude.toFloat(), loc.altitude.toFloat(), System.currentTimeMillis()).declination
    }
    DisposableEffect(sensor, decl) {
        val rot = FloatArray(9)
        val ori = FloatArray(3)
        var smooth = Float.NaN
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                SensorManager.getOrientation(rot, ori)
                val az = ((Math.toDegrees(ori[0].toDouble()).toFloat() + decl) + 360f) % 360f
                if (smooth.isNaN()) smooth = az else {
                    var d = az - smooth
                    if (d > 180f) d -= 360f
                    if (d < -180f) d += 360f
                    smooth = (smooth + d * 0.2f + 360f) % 360f
                }
                heading = smooth
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) { accuracy = a }
        }
        if (sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(l) }
    }
    return Triple(heading, accuracy, sensor != null)
}

@SuppressLint("MissingPermission")
@Composable
fun QiblaScreen(data: PrayerData?) {
    val ctx = LocalContext.current
    var loc by remember { mutableStateOf(Qibla.lastKnown(ctx)) }
    var perm by remember { mutableStateOf(Qibla.hasLocationPermission(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        perm = Qibla.hasLocationPermission(ctx)
        loc = Qibla.lastKnown(ctx)
    }
    LaunchedEffect(Unit) { if (!perm) ask.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }

    // one fresh position (the last known one can be old)
    DisposableEffect(perm) {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val l = SimpleLoc { loc = it }
        if (perm) {
            lm.getProviders(true).forEach {
                try { lm.requestLocationUpdates(it, 5000L, 100f, l, Looper.getMainLooper()) } catch (e: Exception) { }
            }
        }
        onDispose { try { lm.removeUpdates(l) } catch (e: Exception) { } }
    }

    val bearing: Double
    val source: String
    val here = loc
    if (here != null) {
        bearing = Qibla.bearing(here.latitude, here.longitude)
        source = stringResource(R.string.qibla_from_gps)
    } else if (data != null && !data.bearing.isNaN()) {
        bearing = data.bearing
        source = stringResource(R.string.qibla_from_zone)
    } else {
        bearing = Qibla.bearing(3.139, 101.686)
        source = stringResource(R.string.qibla_from_default)
    }

    val (rawHeading, accuracy, hasSensor) = rememberHeading(here)
    var adj by remember { mutableStateOf(Prefs.qiblaOffset(ctx)) }
    val heading = rawHeading + adj
    val diff = ((bearing - heading + 540.0) % 360.0 - 180.0).toFloat()
    val aligned = hasSensor && abs(diff) < 3f

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.tab_qibla), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
        Text("%.0f°".format(bearing), fontSize = 40.sp, fontWeight = FontWeight.Medium, color = if (aligned) Color(0xFF2E9E5B) else MaterialTheme.colorScheme.onSurface)
        Text(source, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)

        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            val green = Color(0xFF2E9E5B)
            val dark = MaterialTheme.colorScheme.onSurface
            val grey = Color(0xFFB0B5BA)
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, size.height / 2)
                val r = size.minDimension / 2 - 8.dp.toPx()
                // dial turns against the heading, so N always points to true north
                rotate(-heading, c) {
                    drawCircle(grey, r, c, style = Stroke(3.dp.toPx()))
                    for (i in 0 until 72) {
                        val a = Math.toRadians(i * 5.0)
                        val len = if (i % 9 == 0) 14.dp.toPx() else 7.dp.toPx()
                        val s = Offset(c.x + (r - len) * sin(a).toFloat(), c.y - (r - len) * cos(a).toFloat())
                        val e = Offset(c.x + r * sin(a).toFloat(), c.y - r * cos(a).toFloat())
                        drawLine(grey, s, e, strokeWidth = if (i % 9 == 0) 3.dp.toPx() else 1.dp.toPx())
                    }
                    // north marker
                    drawCircle(Color(0xFFD9473F), 7.dp.toPx(), Offset(c.x, c.y - r + 26.dp.toPx()))
                    // qibla marker on the dial
                    rotate(bearing.toFloat(), c) {
                        val tip = Offset(c.x, c.y - r + 4.dp.toPx())
                        val p = Path().apply {
                            moveTo(tip.x, tip.y)
                            lineTo(tip.x - 14.dp.toPx(), tip.y + 34.dp.toPx())
                            lineTo(tip.x + 14.dp.toPx(), tip.y + 34.dp.toPx())
                            close()
                        }
                        drawPath(p, green)
                        drawLine(green.copy(alpha = 0.35f), c, Offset(c.x, tip.y + 34.dp.toPx()), strokeWidth = 4.dp.toPx())
                    }
                }
                // fixed pointer = where the phone points
                val tri = Path().apply {
                    moveTo(c.x, c.y - r - 2.dp.toPx())
                    lineTo(c.x - 10.dp.toPx(), c.y - r + 18.dp.toPx())
                    lineTo(c.x + 10.dp.toPx(), c.y - r + 18.dp.toPx())
                    close()
                }
                drawPath(tri, if (aligned) green else dark)
                drawCircle(dark, 5.dp.toPx(), c)
            }
            Text("🕋", fontSize = 28.sp)
        }

        Text(
            when {
                !hasSensor -> stringResource(R.string.qibla_no_sensor)
                aligned -> stringResource(R.string.qibla_aligned)
                else -> stringResource(R.string.qibla_turn)
            },
            fontWeight = FontWeight.Medium,
            color = if (aligned) Color(0xFF2E9E5B) else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        if (hasSensor && accuracy < SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM) {
            Text(stringResource(R.string.qibla_calibrate), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = Color(0xFFB26A00))
        }
        if (!perm) {
            Button(onClick = {
                ask.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            }) { Text(stringResource(R.string.qibla_allow_location)) }
        }
        if (hasSensor) {
            Text(stringResource(R.string.qibla_adjust, adj), fontWeight = FontWeight.Medium)
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedButton(onClick = { adj = (adj - 1).coerceIn(-90, 90); Prefs.setQiblaOffset(ctx, adj) }) { Text("−1°") }
                androidx.compose.material3.OutlinedButton(onClick = { adj = 0; Prefs.setQiblaOffset(ctx, 0) }) { Text(stringResource(R.string.qibla_adjust_reset)) }
                androidx.compose.material3.OutlinedButton(onClick = { adj = (adj + 1).coerceIn(-90, 90); Prefs.setQiblaOffset(ctx, adj) }) { Text("+1°") }
            }
            Text(stringResource(R.string.qibla_adjust_hint), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        Text(stringResource(R.string.qibla_calibrate_how), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        Text(stringResource(R.string.qibla_tip), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}
