package com.puregnss.app.data

import android.hardware.SensorManager
import kotlin.math.pow

/**
 * Complementary tandem altimeter combining barometric pressure altitude
 * (fast, smooth short-term precision) with GNSS altitude (drift-free long-term anchor).
 *
 * When both sensors are healthy, the barometric offset bias relative to GNSS altitude
 * is tracked via an adaptive low-pass filter weighted inversely by GPS vertical variance.
 */
class AltitudeFusionEngine {

    private var smoothedPressureHpa: Double? = null
    private var baroBiasM: Double? = null
    private var lastActiveAltM: Double? = null
    private var lastActiveTimestampMs: Long? = null
    private var smoothedVerticalSpeedMps: Double? = null

    var qnhHpa: Float = ISA_QNH_HPA
        private set

    fun setQnh(newQnhHpa: Float) {
        qnhHpa = newQnhHpa.coerceIn(850f, 1100f)
        // Reset bias so manual QNH changes are reflected immediately in baro readouts.
        baroBiasM = null
    }

    fun resetBias() {
        baroBiasM = null
        lastActiveAltM = null
        lastActiveTimestampMs = null
        smoothedVerticalSpeedMps = null
    }

    fun updatePressure(rawPressureHpa: Float) {
        if (!rawPressureHpa.isFinite() || rawPressureHpa <= 0f) return
        val prev = smoothedPressureHpa
        smoothedPressureHpa = if (prev == null) {
            rawPressureHpa.toDouble()
        } else {
            prev + PRESSURE_EMA_ALPHA * (rawPressureHpa.toDouble() - prev)
        }
    }

    /**
     * Solves p0 = p / (1 - h / 44330)^5.255 so barometric altitude equals targetAltitudeM.
     */
    fun syncQnhToAltitude(targetAltitudeM: Double): Boolean {
        val pressure = smoothedPressureHpa ?: return false
        val base = 1.0 - (targetAltitudeM / 44330.0)
        if (base <= 0.1) return false
        val solvedQnh = pressure / base.pow(5.255)
        if (!solvedQnh.isFinite()) return false
        qnhHpa = solvedQnh.toFloat().coerceIn(850f, 1100f)
        baroBiasM = 0.0
        return true
    }

    fun compute(
        mode: AltitudeMode,
        hasBarometer: Boolean,
        gpsEllipsoidAltM: Double?,
        gpsMslAltM: Double?,
        gpsVerticalAccuracyM: Float?,
        gpsFixAgeMs: Long?,
        nowMs: Long
    ): AltitudeTelemetry {
        val pressure = smoothedPressureHpa
        val baroRaw = if (hasBarometer && pressure != null) {
            SensorManager.getAltitude(qnhHpa, pressure.toFloat()).toDouble()
        } else {
            null
        }

        // Prefer orthometric MSL altitude when available; otherwise use WGS84 ellipsoid height.
        val preferredGpsAlt = gpsMslAltM ?: gpsEllipsoidAltM
        val gpsDatum = when {
            gpsMslAltM != null -> "MSL"
            gpsEllipsoidAltM != null -> "WGS84"
            else -> "—"
        }
        val gpsFresh = preferredGpsAlt != null && (gpsFixAgeMs == null || gpsFixAgeMs <= GPS_FRESH_MS)
        val sigmaV = gpsVerticalAccuracyM?.takeIf { it.isFinite() && it > 0f }?.toDouble() ?: DEFAULT_GPS_SIGMA_M

        val source: AltitudeSource
        val activeAlt: Double?
        val activeDatum: String
        var gpsWeightPct = 0
        var baroWeightPct = 0

        when (mode) {
            AltitudeMode.BARO_ONLY -> {
                if (baroRaw != null) {
                    source = AltitudeSource.BARO_ONLY
                    activeAlt = baroRaw
                    activeDatum = "QNH"
                    baroWeightPct = 100
                } else {
                    source = AltitudeSource.NONE
                    activeAlt = null
                    activeDatum = "—"
                }
            }

            AltitudeMode.GPS_ONLY -> {
                if (gpsFresh && preferredGpsAlt != null) {
                    source = AltitudeSource.GPS_ONLY
                    activeAlt = preferredGpsAlt
                    activeDatum = gpsDatum
                    gpsWeightPct = 100
                } else {
                    source = AltitudeSource.NONE
                    activeAlt = null
                    activeDatum = "—"
                }
            }

            AltitudeMode.AUTO -> {
                when {
                    baroRaw != null && gpsFresh && preferredGpsAlt != null && sigmaV <= MAX_FUSION_SIGMA_M -> {
                        val observedBias = preferredGpsAlt - baroRaw
                        val gain = (2.0 / (sigmaV * sigmaV + 10.0)).coerceIn(0.005, 0.12)
                        val prevBias = baroBiasM
                        baroBiasM = if (prevBias == null) {
                            observedBias
                        } else {
                            prevBias + gain * (observedBias - prevBias)
                        }
                        val fused = baroRaw + (baroBiasM ?: 0.0)
                        gpsWeightPct = (gain * 100.0).toInt().coerceIn(1, 99)
                        baroWeightPct = 100 - gpsWeightPct
                        source = AltitudeSource.FUSED
                        activeAlt = fused
                        activeDatum = gpsDatum
                    }

                    baroRaw != null && baroBiasM != null -> {
                        source = AltitudeSource.BARO_HOLD
                        activeAlt = baroRaw + (baroBiasM ?: 0.0)
                        activeDatum = if (gpsMslAltM != null) "MSL" else "WGS84"
                        baroWeightPct = 100
                    }

                    baroRaw != null -> {
                        source = AltitudeSource.BARO_ONLY
                        activeAlt = baroRaw
                        activeDatum = "QNH"
                        baroWeightPct = 100
                    }

                    gpsFresh && preferredGpsAlt != null -> {
                        source = AltitudeSource.GPS_ONLY
                        activeAlt = preferredGpsAlt
                        activeDatum = gpsDatum
                        gpsWeightPct = 100
                    }

                    else -> {
                        source = AltitudeSource.NONE
                        activeAlt = null
                        activeDatum = "—"
                    }
                }
            }
        }

        // Compute smoothed vertical speed (variometer) in m/s
        if (activeAlt != null) {
            val prevAlt = lastActiveAltM
            val prevTime = lastActiveTimestampMs
            if (prevAlt != null && prevTime != null) {
                val dtSec = (nowMs - prevTime) / 1000.0
                if (dtSec in 0.25..5.0) {
                    val rawVario = ((activeAlt - prevAlt) / dtSec).coerceIn(-30.0, 30.0)
                    val prevVario = smoothedVerticalSpeedMps
                    smoothedVerticalSpeedMps = if (prevVario == null) {
                        rawVario
                    } else {
                        prevVario + VARIO_EMA_ALPHA * (rawVario - prevVario)
                    }
                    lastActiveAltM = activeAlt
                    lastActiveTimestampMs = nowMs
                } else if (dtSec > 5.0) {
                    lastActiveAltM = activeAlt
                    lastActiveTimestampMs = nowMs
                    smoothedVerticalSpeedMps = 0.0
                }
            } else {
                lastActiveAltM = activeAlt
                lastActiveTimestampMs = nowMs
                smoothedVerticalSpeedMps = 0.0
            }
        } else {
            lastActiveAltM = null
            lastActiveTimestampMs = null
            smoothedVerticalSpeedMps = null
        }

        return AltitudeTelemetry(
            activeAltitudeM = activeAlt,
            activeSource = source,
            activeDatum = activeDatum,
            gpsWeightPct = gpsWeightPct,
            baroWeightPct = baroWeightPct,
            baroRawAltitudeM = baroRaw,
            gpsEllipsoidAltM = gpsEllipsoidAltM,
            gpsMslAltM = gpsMslAltM,
            gpsVerticalAccuracyM = gpsVerticalAccuracyM,
            pressureHpa = pressure?.toFloat(),
            qnhHpa = qnhHpa,
            baroGpsBiasM = baroBiasM,
            verticalSpeedMps = smoothedVerticalSpeedMps,
            hasBarometer = hasBarometer
        )
    }

    companion object {
        const val ISA_QNH_HPA = 1013.25f
        private const val PRESSURE_EMA_ALPHA = 0.25
        private const val VARIO_EMA_ALPHA = 0.22
        private const val GPS_FRESH_MS = 10_000L
        private const val DEFAULT_GPS_SIGMA_M = 15.0
        private const val MAX_FUSION_SIGMA_M = 35.0
    }
}
