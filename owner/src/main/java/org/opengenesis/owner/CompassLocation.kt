package org.opengenesis.owner

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import java.time.Duration
import java.time.Instant
import kotlin.math.*

internal enum class GpsQuality(val bars: Int, val approximate: Boolean) {
    HIGH(3, false),
    APPROX(2, true),
    LOW(1, true)
}

internal data class LiveLocationState(
    val hasPermission: Boolean = false,
    val phoneLat: Double? = null,
    val phoneLon: Double? = null,
    val phoneAltMeters: Double = 0.0,
    val phoneAccuracyMeters: Float? = null,
    val phoneHeadingDeg: Float? = null,
    val fixElapsedNanos: Long? = null
)

internal data class VehicleBearing(
    val distanceMeters: Double,
    val distanceLabel: String,
    val cardinal: String,
    val bearingToVehicleDeg: Float,
    val arrowRotationDeg: Float?,
    val quality: GpsQuality
)

internal fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

internal fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    val c = 2 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
    return r * c
}

internal fun displayAxes(rotation: Int): Pair<Int, Int> = when (rotation) {
    android.view.Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
    android.view.Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
    android.view.Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
    else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
}

internal fun initialBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
    val p1 = Math.toRadians(lat1)
    val p2 = Math.toRadians(lat2)
    val dl = Math.toRadians(lon2 - lon1)
    val y = sin(dl) * cos(p2)
    val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
    val deg = Math.toDegrees(atan2(y, x))
    return ((deg + 360.0) % 360.0).toFloat()
}

internal fun cardinalDirection(bearingDeg: Float): String {
    val dirs = listOf("North", "NE", "East", "SE", "South", "SW", "West", "NW")
    val norm = ((bearingDeg % 360f) + 360f) % 360f
    val idx = ((norm + 22.5f) / 45f).toInt() % 8
    return dirs[idx]
}

internal fun formatDistanceImperial(meters: Double): String {
    val feet = meters * 3.28084
    if (feet < 1056.0) {
        val rounded = (feet / 10.0).roundToInt() * 10
        val safeFt = if (rounded < 10) feet.roundToInt().coerceAtLeast(5) else rounded
        return "$safeFt ft"
    }
    val miles = meters / 1609.344
    return if (miles < 10.0) "${"%.1f".format(miles)} mi" else "${miles.roundToInt()} mi"
}

internal const val PHONE_FIX_NANOS = 30_000_000_000L
private const val STALE_MINUTES = 15L

internal fun needsRouteConfirmation(observed: Instant?, now: Instant) =
    observed == null || observed > now || Duration.between(observed, now).toMinutes() >= STALE_MINUTES

internal fun locationAgeLabel(observed: Instant?, now: Instant): String {
    if (observed == null || observed > now) return "Last known · age unknown"
    val minutes = Duration.between(observed, now).toMinutes()
    return when {
        minutes == 0L -> "Updated just now"
        minutes < STALE_MINUTES -> "Last known · $minutes min ago"
        minutes < 60 -> "Stale · $minutes min ago"
        else -> "Stale · ${minutes / 60} h ago"
    }
}

internal fun computeGpsQuality(
    phoneAccuracyMeters: Float?,
    vehicleObserved: Instant?,
    now: Instant
): GpsQuality {
    val ageMinutes = vehicleObserved?.takeIf { it <= now }?.let { Duration.between(it, now).toMinutes() } ?: Long.MAX_VALUE
    val acc = phoneAccuracyMeters ?: 120f
    return when {
        acc > 65f || ageMinutes >= 60 -> GpsQuality.LOW
        acc > 22f || ageMinutes >= STALE_MINUTES -> GpsQuality.APPROX
        else -> GpsQuality.HIGH
    }
}

internal fun formatDistanceForUnit(meters: Double, distUnit: DistUnit): String {
    if (distUnit == DistUnit.KM) {
        if (meters < 1000.0) {
            val rounded = (meters / 5.0).roundToInt() * 5
            return "${rounded.coerceAtLeast(5)} m"
        }
        val km = meters / 1000.0
        return if (km < 10.0) String.format(java.util.Locale.US, "%.1f km", km) else "${km.roundToInt()} km"
    }
    return formatDistanceImperial(meters)
}

internal fun computeVehicleBearing(
    live: LiveLocationState,
    carLat: Double?,
    carLon: Double?,
    vehicleObserved: Instant?,
    now: Instant,
    distUnit: DistUnit = DistUnit.MI
): VehicleBearing? {
    if (carLat == null || carLon == null || !validFix(carLat, carLon)) return null
    val pLat = live.phoneLat ?: return null
    val pLon = live.phoneLon ?: return null
    if (!validFix(pLat, pLon)) return null
    val dist = haversineMeters(pLat, pLon, carLat, carLon)
    val bearing = initialBearingDeg(pLat, pLon, carLat, carLon)
    val relative = live.phoneHeadingDeg?.takeIf {
        it.isFinite() && live.phoneAccuracyMeters != null && live.phoneAccuracyMeters <= 65f &&
            dist > live.phoneAccuracyMeters
    }?.let { ((bearing - it) % 360f + 360f) % 360f }
    val quality = computeGpsQuality(live.phoneAccuracyMeters, vehicleObserved, now)
    val distText = formatDistanceForUnit(dist, distUnit)
    return VehicleBearing(
        distanceMeters = dist,
        distanceLabel = if (quality.approximate) "~$distText" else distText,
        cardinal = cardinalDirection(bearing),
        bearingToVehicleDeg = bearing,
        arrowRotationDeg = relative,
        quality = quality
    )
}

internal fun validFix(lat: Double, lon: Double) =
    lat in -90.0..90.0 && lon in -180.0..180.0 && (lat != 0.0 || lon != 0.0)

internal fun mapLinks(lat: Double, lon: Double, label: String, directions: Boolean): List<String> {
    if (!validFix(lat, lon)) return emptyList()
    val point = "$lat,$lon"
    val encoded = java.net.URLEncoder.encode(label, "UTF-8").replace("+", "%20")
    return if (directions) listOf(
        "google.navigation:q=$point",
        "https://www.google.com/maps/dir/?api=1&destination=$point"
    ) else listOf(
        "geo:0,0?q=$point($encoded)",
        "https://www.google.com/maps/search/?api=1&query=$point"
    )
}

private fun openMap(context: Context, links: List<String>) = links.any { link ->
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

internal fun openRawLocationInMaps(context: Context, lat: Double, lon: Double, label: String) =
    openMap(context, mapLinks(lat, lon, label, directions = false))

internal fun openVehicleDirections(context: Context, lat: Double, lon: Double, label: String) =
    openMap(context, mapLinks(lat, lon, label, directions = true))

@SuppressLint("MissingPermission")
@Composable
internal fun rememberLiveLocationState(active: Boolean, permissionTick: Int): State<LiveLocationState> {
    val context = LocalContext.current
    val location = remember { mutableStateOf(LiveLocationState(hasPermission = hasLocationPermission(context))) }
    var state by location

    LaunchedEffect(active, state.fixElapsedNanos) {
        val fix = state.fixElapsedNanos ?: return@LaunchedEffect
        if (!active) return@LaunchedEffect
        val remaining = fix + PHONE_FIX_NANOS - android.os.SystemClock.elapsedRealtimeNanos()
        kotlinx.coroutines.delay((remaining.coerceAtLeast(0L) / 1_000_000L) + 1L)
        if (state.fixElapsedNanos == fix) state = state.copy(
            phoneLat = null, phoneLon = null, phoneAccuracyMeters = null, fixElapsedNanos = null)
    }

    DisposableEffect(active, permissionTick) {
        val permitted = hasLocationPermission(context)
        state = LiveLocationState(hasPermission = permitted)
        if (!active || !permitted) {
            return@DisposableEffect onDispose {}
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

        var declination = 0f
        var lastFixNanos = 0L
        fun applyLocation(loc: Location?) {
            if (loc == null || loc.elapsedRealtimeNanos < lastFixNanos ||
                android.os.SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos !in 0 until PHONE_FIX_NANOS) return
            lastFixNanos = loc.elapsedRealtimeNanos
            declination = GeomagneticField(
                loc.latitude.toFloat(), loc.longitude.toFloat(),
                if (loc.hasAltitude()) loc.altitude.toFloat() else 0f, System.currentTimeMillis()
            ).declination
            state = state.copy(
                hasPermission = true,
                fixElapsedNanos = loc.elapsedRealtimeNanos,
                phoneLat = loc.latitude,
                phoneLon = loc.longitude,
                phoneAltMeters = if (loc.hasAltitude()) loc.altitude else 0.0,
                phoneAccuracyMeters = if (loc.hasAccuracy()) loc.accuracy else null
            )
        }

        // Grab freshest cached fix immediately so distance appears without delay
        if (lm != null) {
            val bestLast = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .mapNotNull { provider ->
                    try { lm.getLastKnownLocation(provider) } catch (_: Exception) { null }
                }
                .maxByOrNull { it.elapsedRealtimeNanos }
            applyLocation(bestLast)
        }

        val locListener = object : LocationListener {
            override fun onLocationChanged(location: Location) = applyLocation(location)
            @Deprecated("Deprecated in Android API")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        if (lm != null) {
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                try {
                    if (lm.isProviderEnabled(provider)) {
                        lm.requestLocationUpdates(provider, 3_000L, 0f, locListener, Looper.getMainLooper())
                    }
                } catch (_: Exception) {
                    // Skip unavailable provider
                }
            }
        }

        // Circular sin/cos low-pass smoothing prevents 359° -> 0° needle whip
        var smoothSin = 0.0
        var smoothCos = 1.0
        var hasHeading = false
        val rotMat = FloatArray(9)
        val orientation = FloatArray(3)
        var gravity: FloatArray? = null
        var geomagnetic: FloatArray? = null

        fun updateHeading(rawMagneticDeg: Float) {
            val trueDeg = ((rawMagneticDeg + declination) % 360f + 360f) % 360f
            val rad = Math.toRadians(trueDeg.toDouble())
            if (!hasHeading) {
                smoothSin = sin(rad)
                smoothCos = cos(rad)
                hasHeading = true
            } else {
                val alpha = 0.14
                smoothSin += alpha * (sin(rad) - smoothSin)
                smoothCos += alpha * (cos(rad) - smoothCos)
            }
            val filtered = ((Math.toDegrees(atan2(smoothSin, smoothCos)) + 360.0) % 360.0).toFloat()
            val change = state.phoneHeadingDeg?.let { abs(filtered - it) } ?: 180f
            if (min(change, 360f - change) >= 1f) state = state.copy(phoneHeadingDeg = filtered)
        }

        @Suppress("DEPRECATION")
        val display = if (android.os.Build.VERSION.SDK_INT >= 30) context.display
            else (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay
        val adjusted = FloatArray(9)
        var lastRotation = -1
        fun readHeading() {
            val rotation = display?.rotation ?: android.view.Surface.ROTATION_0
            if (rotation != lastRotation) {
                hasHeading = false
                lastRotation = rotation
            }
            val (x, y) = displayAxes(rotation)
            if (!SensorManager.remapCoordinateSystem(rotMat, x, y, adjusted)) return
            SensorManager.getOrientation(adjusted, orientation)
            updateHeading(Math.toDegrees(orientation[0].toDouble()).toFloat())
        }

        val sensorListener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type != Sensor.TYPE_ACCELEROMETER &&
                    event.accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) {
                    hasHeading = false
                    geomagnetic = null
                    state = state.copy(phoneHeadingDeg = null)
                    return
                }
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotMat, event.values)
                        readHeading()
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        gravity = event.values.clone()
                        val g = gravity ?: return
                        val m = geomagnetic ?: return
                        if (SensorManager.getRotationMatrix(rotMat, null, g, m)) {
                            readHeading()
                        } else {
                            hasHeading = false
                            state = state.copy(phoneHeadingDeg = null)
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        geomagnetic = event.values.clone()
                        val g = gravity ?: return
                        val m = geomagnetic ?: return
                        if (SensorManager.getRotationMatrix(rotMat, null, g, m)) {
                            readHeading()
                        } else {
                            hasHeading = false
                            state = state.copy(phoneHeadingDeg = null)
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                if (accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) {
                    hasHeading = false
                    geomagnetic = null
                    state = state.copy(phoneHeadingDeg = null)
                }
            }
        }

        if (sm != null) {
            val rotSensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            if (rotSensor != null) {
                sm.registerListener(sensorListener, rotSensor, SensorManager.SENSOR_DELAY_UI)
            } else {
                val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                val mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
                if (acc != null && mag != null) {
                    sm.registerListener(sensorListener, acc, SensorManager.SENSOR_DELAY_UI)
                    sm.registerListener(sensorListener, mag, SensorManager.SENSOR_DELAY_UI)
                }
            }
        }

        onDispose {
            try { lm?.removeUpdates(locListener) } catch (_: Exception) {}
            try { sm?.unregisterListener(sensorListener) } catch (_: Exception) {}
        }
    }

    return location
}
