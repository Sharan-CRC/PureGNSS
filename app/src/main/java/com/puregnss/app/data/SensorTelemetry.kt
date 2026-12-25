package com.puregnss.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.OnNmeaMessageListener
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.WindowManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class SensorTelemetryManager(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    private val pressureSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
    private val rotationVectorSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magneticSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val altitudeEngine = AltitudeFusionEngine()

    private val _state = MutableStateFlow(
        TelemetryUiState(
            speedUnit = SpeedUnit.entries.find { it.name == prefs.getString(KEY_SPEED_UNIT, null) }
                ?: SpeedUnit.KMH,
            useTrueNorth = prefs.getBoolean(KEY_TRUE_NORTH, true),
            skyplotHeadingUp = prefs.getBoolean(KEY_HEADING_UP, false),
            altitude = AltitudeTelemetry(hasBarometer = pressureSensor != null)
        )
    )
    val state: StateFlow<TelemetryUiState> = _state.asStateFlow()

    init {
        val savedQnh = prefs.getFloat(KEY_QNH_HPA, AltitudeFusionEngine.ISA_QNH_HPA)
        altitudeEngine.setQnh(savedQnh)
    }

    // Internal tracking fields
    private var isStarted = false
    private var gnssRegistered = false
    private var batteryRegistered = false

    private var lastLocation: Location? = null
    private var lastLocationElapsedMs: Long? = null
    private var lastDistanceLocation: Location? = null
    private var maxSpeedMps = 0.0
    private var speedSampleSumMps = 0.0
    private var speedSampleCount = 0L
    private var tripDistanceM = 0.0
    private var ttffMs: Int? = null
    private var gnssUpdateCounter = 0L

    // NMEA parsed fields
    private var nmeaPdop: Float? = null
    private var nmeaHdop: Float? = null
    private var nmeaVdop: Float? = null
    private var nmeaGeoidSepM: Double? = null
    private var nmeaFixQuality: Int? = null
    private var nmeaMslAltM: Double? = null

    // Compass buffers
    private val rotationMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private val accelValues = FloatArray(3)
    private val magValues = FloatArray(3)
    private var hasAccel = false
    private var hasMag = false
    private var smoothedSinHeading: Double? = null
    private var smoothedCosHeading: Double? = null
    private var lastMagneticHeadingDeg: Float? = null
    private var compassAccuracyLabel = "Unavailable"
    private var lastCompassUiUpdateMs = 0L

    private val useRotationVector = rotationVectorSensor != null

    // Periodically refreshes fix age & fused altitude even when waiting for next GPS tick
    private val tickerRunnable = object : Runnable {
        override fun run() {
            if (!isStarted) return
            publishAltitudeAndClock()
            mainHandler.postDelayed(this, 1000L)
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val pct = if (level >= 0 && scale > 0) (level * 100f / scale).toInt().coerceIn(0, 100) else -1
            _state.update { it.copy(battery = BatteryTelemetry(percent = pct, isCharging = charging)) }
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleNewLocation(location)
        }

        override fun onProviderEnabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                _state.update { it.copy(gpsEnabled = true) }
            }
        }

        override fun onProviderDisabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                _state.update { it.copy(gpsEnabled = false) }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
            // Kept for older API compatibility
        }
    }

    private val gnssStatusCallback = object : GnssStatus.Callback() {
        override fun onFirstFix(ttffMillis: Int) {
            ttffMs = ttffMillis
            _state.update { current ->
                current.copy(fix = current.fix.copy(ttffMs = ttffMillis))
            }
        }

        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val count = status.satelliteCount
            val list = ArrayList<SatelliteInfo>(count)
            for (i in 0 until count) {
                val constellation = Constellation.fromAndroidType(status.getConstellationType(i))
                val carrierHz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && status.hasCarrierFrequencyHz(i)) {
                    status.getCarrierFrequencyHz(i)
                } else {
                    null
                }
                val basebandCn0 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && status.hasBasebandCn0DbHz(i)) {
                    status.getBasebandCn0DbHz(i)
                } else {
                    null
                }
                list.add(
                    SatelliteInfo(
                        constellation = constellation,
                        svid = status.getSvid(i),
                        cn0DbHz = status.getCn0DbHz(i),
                        basebandCn0DbHz = basebandCn0,
                        elevationDeg = status.getElevationDegrees(i),
                        azimuthDeg = status.getAzimuthDegrees(i),
                        carrierFrequencyHz = carrierHz,
                        hasEphemeris = status.hasEphemerisData(i),
                        hasAlmanac = status.hasAlmanacData(i),
                        usedInFix = status.usedInFix(i)
                    )
                )
            }
            // Sort used satellites first, then highest C/N0 signal
            list.sortWith(
                compareByDescending<SatelliteInfo> { it.usedInFix }
                    .thenByDescending { it.cn0DbHz }
                    .thenBy { it.constellation.ordinal }
                    .thenBy { it.svid }
            )
            gnssUpdateCounter++
            _state.update {
                it.copy(
                    satellites = list,
                    gnssUpdateCount = gnssUpdateCounter,
                    nowElapsedMs = SystemClock.elapsedRealtime()
                )
            }
        }
    }

    private val nmeaListener = OnNmeaMessageListener { message, _ ->
        parseNmeaSentence(message)
    }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_PRESSURE -> {
                    altitudeEngine.updatePressure(event.values[0])
                    publishAltitudeAndClock()
                }

                Sensor.TYPE_ROTATION_VECTOR -> {
                    if (useRotationVector) {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        processRotationMatrix()
                    }
                }

                Sensor.TYPE_ACCELEROMETER -> {
                    if (!useRotationVector) {
                        System.arraycopy(event.values, 0, accelValues, 0, 3)
                        hasAccel = true
                        if (hasMag && SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues)) {
                            processRotationMatrix()
                        }
                    }
                }

                Sensor.TYPE_MAGNETIC_FIELD -> {
                    if (!useRotationVector) {
                        System.arraycopy(event.values, 0, magValues, 0, 3)
                        hasMag = true
                        if (hasAccel && SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues)) {
                            processRotationMatrix()
                        }
                    }
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
            if (sensor.type == Sensor.TYPE_ROTATION_VECTOR || sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
                compassAccuracyLabel = when (accuracy) {
                    SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High"
                    SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium"
                    SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low"
                    SensorManager.SENSOR_STATUS_UNRELIABLE -> "Needs cal."
                    else -> "Unknown"
                }
            }
        }
    }

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun start() {
        if (isStarted) return
        isStarted = true

        registerBatteryReceiver()
        registerSensors()
        refreshPermissionAndStartGnss()
        mainHandler.post(tickerRunnable)
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false

        mainHandler.removeCallbacks(tickerRunnable)
        sensorManager.unregisterListener(sensorListener)
        unregisterGnss()
        unregisterBatteryReceiver()
    }

    fun onPermissionResult() {
        refreshPermissionAndStartGnss()
    }

    fun setAltitudeMode(mode: AltitudeMode) {
        _state.update { it.copy(altitudeMode = mode) }
        publishAltitudeAndClock()
    }

    fun adjustQnh(deltaHpa: Float) {
        val next = (altitudeEngine.qnhHpa + deltaHpa).coerceIn(850f, 1100f)
        altitudeEngine.setQnh(next)
        prefs.edit().putFloat(KEY_QNH_HPA, altitudeEngine.qnhHpa).apply()
        publishAltitudeAndClock()
    }

    fun resetQnhToIsa() {
        altitudeEngine.setQnh(AltitudeFusionEngine.ISA_QNH_HPA)
        prefs.edit().putFloat(KEY_QNH_HPA, AltitudeFusionEngine.ISA_QNH_HPA).apply()
        publishAltitudeAndClock()
    }

    fun syncQnhToCurrentGps() {
        val target = currentPreferredGpsAltitude() ?: return
        if (altitudeEngine.syncQnhToAltitude(target)) {
            prefs.edit().putFloat(KEY_QNH_HPA, altitudeEngine.qnhHpa).apply()
            publishAltitudeAndClock()
        }
    }

    fun setSpeedUnit(unit: SpeedUnit) {
        prefs.edit().putString(KEY_SPEED_UNIT, unit.name).apply()
        _state.update { it.copy(speedUnit = unit) }
    }

    fun toggleTrueNorth() {
        val next = !_state.value.useTrueNorth
        prefs.edit().putBoolean(KEY_TRUE_NORTH, next).apply()
        _state.update { current ->
            val mag = lastMagneticHeadingDeg
            val decl = current.motion.magneticDeclinationDeg
            val heading = computeDisplayHeading(mag, decl, next)
            current.copy(
                useTrueNorth = next,
                motion = current.motion.copy(compassHeadingDeg = heading)
            )
        }
    }

    fun toggleSkyplotHeadingUp() {
        val next = !_state.value.skyplotHeadingUp
        prefs.edit().putBoolean(KEY_HEADING_UP, next).apply()
        _state.update { it.copy(skyplotHeadingUp = next) }
    }

    fun selectConstellationFilter(constellation: Constellation?) {
        _state.update { current ->
            val next = if (current.selectedConstellation == constellation) null else constellation
            current.copy(selectedConstellation = next)
        }
    }

    fun resetTripStats() {
        maxSpeedMps = 0.0
        speedSampleSumMps = 0.0
        speedSampleCount = 0L
        tripDistanceM = 0.0
        lastDistanceLocation = lastLocation
        TrackingStore.reset(lastLocation)
        val snap = TrackingStore.snapshot.value
        _state.update { current ->
            current.copy(
                trackPoints = snap.points,
                motion = current.motion.copy(
                    maxSpeedMps = 0.0,
                    avgMovingSpeedMps = 0.0,
                    tripDistanceM = 0.0
                )
            )
        }
    }

    private fun refreshPermissionAndStartGnss() {
        val granted = hasLocationPermission()
        val gpsOn = try {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        } catch (_: Exception) {
            false
        }
        _state.update {
            it.copy(
                locationPermissionGranted = granted,
                gpsEnabled = gpsOn
            )
        }
        if (granted && isStarted && !gnssRegistered) {
            registerGnss()
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerGnss() {
        if (!hasLocationPermission() || gnssRegistered) return
        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                500L,
                0f,
                locationListener,
                Looper.getMainLooper()
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                locationManager.registerGnssStatusCallback(mainExecutor, gnssStatusCallback)
                locationManager.addNmeaListener(mainExecutor, nmeaListener)
            } else {
                @Suppress("DEPRECATION")
                locationManager.registerGnssStatusCallback(gnssStatusCallback, mainHandler)
                @Suppress("DEPRECATION")
                locationManager.addNmeaListener(nmeaListener, mainHandler)
            }
            gnssRegistered = true

            // Seed with last known GPS fix immediately if reasonably recent
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { last ->
                val ageMs = (SystemClock.elapsedRealtimeNanos() - last.elapsedRealtimeNanos) / 1_000_000L
                if (ageMs in 0..60_000L) {
                    handleNewLocation(last)
                }
            }
        } catch (_: SecurityException) {
            gnssRegistered = false
        } catch (_: IllegalArgumentException) {
            gnssRegistered = false
        }
    }

    private fun unregisterGnss() {
        if (!gnssRegistered) return
        try {
            locationManager.removeUpdates(locationListener)
            locationManager.unregisterGnssStatusCallback(gnssStatusCallback)
            locationManager.removeNmeaListener(nmeaListener)
        } catch (_: Exception) {
            // Safe cleanup
        }
        gnssRegistered = false
    }

    private fun registerSensors() {
        pressureSensor?.let {
            sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI)
        }
        if (rotationVectorSensor != null) {
            sensorManager.registerListener(sensorListener, rotationVectorSensor, SensorManager.SENSOR_DELAY_GAME)
            compassAccuracyLabel = "Active"
        } else if (accelSensor != null && magneticSensor != null) {
            sensorManager.registerListener(sensorListener, accelSensor, SensorManager.SENSOR_DELAY_GAME)
            sensorManager.registerListener(sensorListener, magneticSensor, SensorManager.SENSOR_DELAY_GAME)
            compassAccuracyLabel = "Active"
        } else {
            compassAccuracyLabel = "No sensor"
        }
    }

    private fun registerBatteryReceiver() {
        if (batteryRegistered) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = context.registerReceiver(batteryReceiver, filter)
        sticky?.let { batteryReceiver.onReceive(context, it) }
        batteryRegistered = true
    }

    private fun unregisterBatteryReceiver() {
        if (!batteryRegistered) return
        try {
            context.unregisterReceiver(batteryReceiver)
        } catch (_: Exception) {
            // Already unregistered
        }
        batteryRegistered = false
    }

    private fun handleNewLocation(location: Location) {
        val nowElapsedMs = SystemClock.elapsedRealtime()
        lastLocation = location
        lastLocationElapsedMs = nowElapsedMs

        val gpsSpeed = if (location.hasSpeed()) location.speed.coerceAtLeast(0f) else null
        val speedAcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && location.hasSpeedAccuracy()) {
            location.speedAccuracyMetersPerSecond
        } else {
            null
        }
        val bearing = if (location.hasBearing()) location.bearing else null
        val bearingAcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && location.hasBearingAccuracy()) {
            location.bearingAccuracyDegrees
        } else {
            null
        }

        // Trip stats
        if (gpsSpeed != null) {
            if (gpsSpeed.toDouble() > maxSpeedMps) maxSpeedMps = gpsSpeed.toDouble()
            if (gpsSpeed >= 0.4f) {
                speedSampleSumMps += gpsSpeed.toDouble()
                speedSampleCount++
            }
        }
        TrackingStore.recordLocation(location)
        val trackingSnap = TrackingStore.snapshot.value
        tripDistanceM = trackingSnap.tripDistanceM

        // Magnetic declination using onboard GeomagneticField
        val declination = try {
            GeomagneticField(
                location.latitude.toFloat(),
                location.longitude.toFloat(),
                location.altitude.toFloat(),
                System.currentTimeMillis()
            ).declination
        } catch (_: Exception) {
            null
        }

        val altState = buildAltitudeTelemetry(nowElapsedMs)
        val displayHeading = computeDisplayHeading(
            lastMagneticHeadingDeg,
            declination,
            _state.value.useTrueNorth
        )

        _state.update { current ->
            current.copy(
                gpsEnabled = true,
                trackPoints = trackingSnap.points,
                isBackgroundTracking = trackingSnap.isBackgroundRunning,
                nowElapsedMs = nowElapsedMs,
                altitude = altState,
                fix = GnssFixTelemetry(
                    hasFix = true,
                    latitudeDeg = location.latitude,
                    longitudeDeg = location.longitude,
                    horizontalAccuracyM = if (location.hasAccuracy()) location.accuracy else null,
                    fixTimestampMs = location.time,
                    elapsedRealtimeNanos = location.elapsedRealtimeNanos,
                    ttffMs = ttffMs,
                    provider = location.provider ?: "gps",
                    pdop = nmeaPdop,
                    hdop = nmeaHdop,
                    vdop = nmeaVdop,
                    geoidSeparationM = nmeaGeoidSepM,
                    nmeaFixQuality = nmeaFixQuality,
                    nmeaMslAltM = nmeaMslAltM
                ),
                motion = current.motion.copy(
                    speedMps = gpsSpeed,
                    speedAccuracyMps = speedAcc,
                    hasSpeed = gpsSpeed != null,
                    bearingDeg = bearing,
                    bearingAccuracyDeg = bearingAcc,
                    maxSpeedMps = maxSpeedMps,
                    avgMovingSpeedMps = if (speedSampleCount > 0) speedSampleSumMps / speedSampleCount else 0.0,
                    tripDistanceM = trackingSnap.tripDistanceM,
                    magneticDeclinationDeg = declination,
                    compassHeadingDeg = displayHeading
                )
            )
        }
    }

    private fun currentPreferredGpsAltitude(): Double? {
        val loc = lastLocation
        val mslApi34 = if (loc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && loc.hasMslAltitude()) {
            loc.mslAltitudeMeters
        } else {
            null
        }
        return mslApi34 ?: nmeaMslAltM ?: loc?.takeIf { it.hasAltitude() }?.altitude
    }

    private fun buildAltitudeTelemetry(nowElapsedMs: Long): AltitudeTelemetry {
        val loc = lastLocation
        val gpsEllipsoid = loc?.takeIf { it.hasAltitude() }?.altitude
        val gpsMslApi34 = if (loc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && loc.hasMslAltitude()) {
            loc.mslAltitudeMeters
        } else {
            null
        }
        val gpsMsl = gpsMslApi34 ?: nmeaMslAltM
        val vAcc = if (loc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && loc.hasVerticalAccuracy()) {
            loc.verticalAccuracyMeters
        } else {
            null
        }
        val fixAge = lastLocationElapsedMs?.let { (nowElapsedMs - it).coerceAtLeast(0L) }

        return altitudeEngine.compute(
            mode = _state.value.altitudeMode,
            hasBarometer = pressureSensor != null,
            gpsEllipsoidAltM = gpsEllipsoid,
            gpsMslAltM = gpsMsl,
            gpsVerticalAccuracyM = vAcc,
            gpsFixAgeMs = fixAge,
            nowMs = nowElapsedMs
        )
    }

    private fun publishAltitudeAndClock() {
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val altState = buildAltitudeTelemetry(nowElapsedMs)
        val snap = TrackingStore.snapshot.value
        _state.update { current ->
            current.copy(
                altitude = altState,
                trackPoints = snap.points,
                isBackgroundTracking = snap.isBackgroundRunning,
                motion = current.motion.copy(tripDistanceM = snap.tripDistanceM),
                nowElapsedMs = nowElapsedMs
            )
        }
    }

    private fun processRotationMatrix() {
        val rotation = getDisplayRotation()
        val (axisX, axisY) = when (rotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedMatrix)
        SensorManager.getOrientation(remappedMatrix, orientationAngles)

        val rawRad = orientationAngles[0].toDouble()
        val s = sin(rawRad)
        val c = cos(rawRad)
        val prevSin = smoothedSinHeading
        val prevCos = smoothedCosHeading
        if (prevSin == null || prevCos == null) {
            smoothedSinHeading = s
            smoothedCosHeading = c
        } else {
            smoothedSinHeading = prevSin + COMPASS_EMA_ALPHA * (s - prevSin)
            smoothedCosHeading = prevCos + COMPASS_EMA_ALPHA * (c - prevCos)
        }

        val smoothedRad = atan2(smoothedSinHeading ?: s, smoothedCosHeading ?: c)
        val magDeg = (((Math.toDegrees(smoothedRad)) + 360.0) % 360.0).toFloat()
        lastMagneticHeadingDeg = magDeg

        val nowMs = SystemClock.elapsedRealtime()
        if (nowMs - lastCompassUiUpdateMs < COMPASS_UI_THROTTLE_MS) return
        lastCompassUiUpdateMs = nowMs

        _state.update { current ->
            val displayDeg = computeDisplayHeading(
                magDeg,
                current.motion.magneticDeclinationDeg,
                current.useTrueNorth
            )
            current.copy(
                motion = current.motion.copy(
                    compassHeadingDeg = displayDeg,
                    compassAccuracyLabel = compassAccuracyLabel,
                    compassSourceLabel = if (useRotationVector) "Rotation Vector" else "Accel + Mag",
                    hasCompass = true
                )
            )
        }
    }

    private fun computeDisplayHeading(
        magneticDeg: Float?,
        declinationDeg: Float?,
        useTrueNorth: Boolean
    ): Float? {
        val mag = magneticDeg ?: return null
        return if (useTrueNorth && declinationDeg != null) {
            ((mag + declinationDeg) % 360f + 360f) % 360f
        } else {
            mag
        }
    }

    private fun getDisplayRotation(): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.rotation ?: Surface.ROTATION_0
            } else {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                @Suppress("DEPRECATION")
                wm.defaultDisplay.rotation
            }
        } catch (_: Exception) {
            Surface.ROTATION_0
        }
    }

    private fun parseNmeaSentence(raw: String) {
        try {
            val clean = raw.trim().substringBefore('*')
            if (!clean.startsWith("$") || clean.length < 6) return
            val parts = clean.split(',')
            val sentenceType = parts[0].takeLast(3)
            when (sentenceType) {
                "GGA" -> {
                    if (parts.size >= 12) {
                        parts[6].toIntOrNull()?.let { nmeaFixQuality = it }
                        parts[8].toFloatOrNull()?.takeIf { it > 0f }?.let { nmeaHdop = it }
                        if (parts[10].equals("M", ignoreCase = true)) {
                            parts[9].toDoubleOrNull()?.let { nmeaMslAltM = it }
                        }
                        if (parts.size >= 13 && parts[12].equals("M", ignoreCase = true)) {
                            parts[11].toDoubleOrNull()?.let { nmeaGeoidSepM = it }
                        }
                    }
                }

                "GSA" -> {
                    if (parts.size >= 18) {
                        parts[15].toFloatOrNull()?.takeIf { it > 0f }?.let { nmeaPdop = it }
                        parts[16].toFloatOrNull()?.takeIf { it > 0f }?.let { nmeaHdop = it }
                        parts[17].toFloatOrNull()?.takeIf { it > 0f }?.let { nmeaVdop = it }
                    }
                }
            }
        } catch (_: Exception) {
            // Ignore malformed sentences
        }
    }

    companion object {
        private const val PREFS_NAME = "pure_gnss_prefs"
        private const val KEY_SPEED_UNIT = "speed_unit"
        private const val KEY_TRUE_NORTH = "true_north"
        private const val KEY_HEADING_UP = "heading_up"
        private const val KEY_QNH_HPA = "qnh_hpa"
        private const val COMPASS_EMA_ALPHA = 0.14
        private const val COMPASS_UI_THROTTLE_MS = 60L
    }
}
