package com.puregnss.app.data

import android.location.GnssStatus
import android.os.Build
import androidx.compose.ui.graphics.Color
import kotlin.math.abs

enum class Constellation(
    val code: String,
    val rinexPrefix: String,
    val displayName: String,
    val country: String,
    val color: Color
) {
    GPS("GPS", "G", "GPS", "United States", Color(0xFF4ADE80)),
    GLONASS("GLO", "R", "GLONASS", "Russia", Color(0xFFF87171)),
    GALILEO("GAL", "E", "Galileo", "European Union", Color(0xFF60A5FA)),
    BEIDOU("BDS", "C", "BeiDou", "China", Color(0xFFFBBF24)),
    NAVIC("NVC", "I", "NavIC / IRNSS", "India", Color(0xFFFB923C)),
    QZSS("QZS", "J", "QZSS", "Japan", Color(0xFFC084FC)),
    SBAS("SBS", "S", "SBAS", "Regional Aug.", Color(0xFF2DD4BF)),
    UNKNOWN("UNK", "U", "Unknown", "Unknown", Color(0xFFA3A3A3));

    companion object {
        private const val CONSTELLATION_IRNSS_VALUE = 7

        fun fromAndroidType(type: Int): Constellation = when {
            type == GnssStatus.CONSTELLATION_GPS -> GPS
            type == GnssStatus.CONSTELLATION_GLONASS -> GLONASS
            type == GnssStatus.CONSTELLATION_GALILEO -> GALILEO
            type == GnssStatus.CONSTELLATION_BEIDOU -> BEIDOU
            type == GnssStatus.CONSTELLATION_QZSS -> QZSS
            type == GnssStatus.CONSTELLATION_SBAS -> SBAS
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && type == GnssStatus.CONSTELLATION_IRNSS -> NAVIC
            type == CONSTELLATION_IRNSS_VALUE -> NAVIC
            else -> UNKNOWN
        }
    }
}

data class SatelliteInfo(
    val constellation: Constellation,
    val svid: Int,
    val cn0DbHz: Float,
    val basebandCn0DbHz: Float?,
    val elevationDeg: Float,
    val azimuthDeg: Float,
    val carrierFrequencyHz: Float?,
    val hasEphemeris: Boolean,
    val hasAlmanac: Boolean,
    val usedInFix: Boolean
) {
    val key: String
        get() = "${constellation.code}-$svid-${carrierFrequencyHz?.toLong() ?: 0L}"

    val countryLabel: String
        get() = if (constellation == Constellation.SBAS) {
            sbasRegionLabel(svid)
        } else {
            constellation.country
        }

    val frequencyBandLabel: String?
        get() {
            val hz = carrierFrequencyHz ?: return null
            if (hz <= 0f) return null
            val mhz = hz / 1_000_000f
            val band = decodeGnssBand(constellation, mhz)
            return if (band != null) {
                "%.1f MHz · %s".format(mhz, band)
            } else {
                "%.1f MHz".format(mhz)
            }
        }
}

private fun sbasRegionLabel(svid: Int): String = when (svid) {
    127, 128, 132 -> "India (GAGAN)"
    129, 137 -> "Japan (MSAS)"
    130, 143, 144 -> "China (BDSBAS)"
    134, 142 -> "South Korea (KASS)"
    131, 133, 135, 138 -> "USA (WAAS)"
    123, 126, 136 -> "EU (EGNOS)"
    125, 140, 141 -> "Russia (SDCM)"
    else -> "Regional SBAS"
}

private fun decodeGnssBand(constellation: Constellation, mhz: Float): String? = when (constellation) {
    Constellation.GPS -> when {
        abs(mhz - 1575.42f) < 5f -> "L1"
        abs(mhz - 1227.60f) < 5f -> "L2"
        abs(mhz - 1176.45f) < 5f -> "L5"
        else -> null
    }
    Constellation.GLONASS -> when {
        mhz in 1592f..1612f -> "G1"
        mhz in 1236f..1258f -> "G2"
        mhz in 1196f..1210f -> "G3"
        else -> null
    }
    Constellation.GALILEO -> when {
        abs(mhz - 1575.42f) < 5f -> "E1"
        abs(mhz - 1176.45f) < 5f -> "E5a"
        abs(mhz - 1207.14f) < 5f -> "E5b"
        abs(mhz - 1191.795f) < 12f -> "E5"
        abs(mhz - 1278.75f) < 5f -> "E6"
        else -> null
    }
    Constellation.BEIDOU -> when {
        abs(mhz - 1561.098f) < 5f -> "B1I"
        abs(mhz - 1575.42f) < 5f -> "B1C"
        abs(mhz - 1176.45f) < 5f -> "B2a"
        abs(mhz - 1207.14f) < 5f -> "B2b"
        abs(mhz - 1268.52f) < 5f -> "B3I"
        else -> null
    }
    Constellation.NAVIC -> when {
        abs(mhz - 1176.45f) < 5f -> "L5"
        abs(mhz - 2492.028f) < 10f -> "S"
        abs(mhz - 1575.42f) < 5f -> "L1"
        else -> null
    }
    Constellation.QZSS -> when {
        abs(mhz - 1575.42f) < 5f -> "L1"
        abs(mhz - 1227.60f) < 5f -> "L2"
        abs(mhz - 1176.45f) < 5f -> "L5"
        abs(mhz - 1278.75f) < 5f -> "L6"
        else -> null
    }
    Constellation.SBAS -> when {
        abs(mhz - 1575.42f) < 5f -> "L1"
        abs(mhz - 1176.45f) < 5f -> "L5"
        else -> null
    }
    Constellation.UNKNOWN -> null
}

enum class AltitudeMode(val label: String) {
    AUTO("Auto"),
    BARO_ONLY("Baro"),
    GPS_ONLY("GPS")
}

enum class AltitudeSource(val label: String, val accentColor: Color) {
    FUSED("FUSED · BARO + GPS", Color(0xFF4ADE80)),
    BARO_HOLD("BARO · GPS HOLD", Color(0xFFFBBF24)),
    BARO_ONLY("BAROMETER ONLY", Color(0xFFFBBF24)),
    GPS_ONLY("GPS ONLY", Color(0xFF60A5FA)),
    NONE("WAITING FOR SOURCE", Color(0xFF737373))
}

enum class SpeedUnit(val label: String, val factorFromMps: Double) {
    KMH("km/h", 3.6),
    MPS("m/s", 1.0)
}

data class AltitudeTelemetry(
    val activeAltitudeM: Double? = null,
    val activeSource: AltitudeSource = AltitudeSource.NONE,
    val activeDatum: String = "—",
    val gpsWeightPct: Int = 0,
    val baroWeightPct: Int = 0,
    val baroRawAltitudeM: Double? = null,
    val gpsEllipsoidAltM: Double? = null,
    val gpsMslAltM: Double? = null,
    val gpsVerticalAccuracyM: Float? = null,
    val pressureHpa: Float? = null,
    val qnhHpa: Float = 1013.25f,
    val baroGpsBiasM: Double? = null,
    val verticalSpeedMps: Double? = null,
    val hasBarometer: Boolean = false
)

data class GnssFixTelemetry(
    val hasFix: Boolean = false,
    val latitudeDeg: Double? = null,
    val longitudeDeg: Double? = null,
    val horizontalAccuracyM: Float? = null,
    val fixTimestampMs: Long? = null,
    val elapsedRealtimeNanos: Long? = null,
    val ttffMs: Int? = null,
    val provider: String = "gps",
    val pdop: Float? = null,
    val hdop: Float? = null,
    val vdop: Float? = null,
    val geoidSeparationM: Double? = null,
    val nmeaFixQuality: Int? = null,
    val nmeaMslAltM: Double? = null
)

data class MotionTelemetry(
    val speedMps: Float? = null,
    val speedAccuracyMps: Float? = null,
    val hasSpeed: Boolean = false,
    val bearingDeg: Float? = null,
    val bearingAccuracyDeg: Float? = null,
    val maxSpeedMps: Double = 0.0,
    val avgMovingSpeedMps: Double = 0.0,
    val tripDistanceM: Double = 0.0,
    val compassHeadingDeg: Float? = null,
    val magneticDeclinationDeg: Float? = null,
    val compassAccuracyLabel: String = "Unavailable",
    val compassSourceLabel: String = "None",
    val hasCompass: Boolean = false
)

data class BatteryTelemetry(
    val percent: Int = -1,
    val isCharging: Boolean = false
)

data class TelemetryUiState(
    val locationPermissionGranted: Boolean = false,
    val gpsEnabled: Boolean = false,
    val altitudeMode: AltitudeMode = AltitudeMode.AUTO,
    val speedUnit: SpeedUnit = SpeedUnit.KMH,
    val useTrueNorth: Boolean = true,
    val skyplotHeadingUp: Boolean = false,
    val selectedConstellation: Constellation? = null,
    val altitude: AltitudeTelemetry = AltitudeTelemetry(),
    val fix: GnssFixTelemetry = GnssFixTelemetry(),
    val motion: MotionTelemetry = MotionTelemetry(),
    val satellites: List<SatelliteInfo> = emptyList(),
    val battery: BatteryTelemetry = BatteryTelemetry(),
    val trackPoints: List<TrackPoint> = emptyList(),
    val isBackgroundTracking: Boolean = false,
    val gnssUpdateCount: Long = 0L,
    val nowElapsedMs: Long = 0L
) {
    val visibleCount: Int get() = satellites.size
    val usedCount: Int get() = satellites.count { it.usedInFix }
}


enum class DopQuality(val label: String, val reliable: Boolean, val color: Color) {
    EXCELLENT("EXCELLENT", true, Color(0xFF4ADE80)),
    GOOD("GOOD", true, Color(0xFF4ADE80)),
    MODERATE("MODERATE", true, Color(0xFFFBBF24)),
    FAIR("FAIR", false, Color(0xFFFB923C)),
    POOR("POOR", false, Color(0xFFF87171)),
    UNKNOWN("WAITING", false, Color(0xFF636363));

    companion object {
        fun fromDop(value: Float?): DopQuality = when {
            value == null || !value.isFinite() || value <= 0f -> UNKNOWN
            value <= 1.0f -> EXCELLENT
            value <= 2.0f -> GOOD
            value <= 5.0f -> MODERATE
            value <= 10.0f -> FAIR
            else -> POOR
        }

        fun combined(hdop: Float?, vdop: Float?): DopQuality {
            val h = fromDop(hdop)
            val v = fromDop(vdop)
            if (h == UNKNOWN && v == UNKNOWN) return UNKNOWN
            if (h == UNKNOWN) return v
            if (v == UNKNOWN) return h
            return if (h.ordinal >= v.ordinal) h else v
        }
    }
}

data class TrackPoint(
    val latitudeDeg: Double,
    val longitudeDeg: Double,
    val elapsedMs: Long
)
