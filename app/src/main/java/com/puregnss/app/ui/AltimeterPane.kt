package com.puregnss.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.puregnss.app.data.AltitudeMode
import com.puregnss.app.data.DopQuality
import com.puregnss.app.data.TelemetryUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun AltimeterPane(
    state: TelemetryUiState,
    onRequestPermission: () -> Unit,
    onSelectAltitudeMode: (AltitudeMode) -> Unit,
    onAdjustQnh: (Float) -> Unit,
    onResetQnh: () -> Unit,
    onSyncQnhToGps: () -> Unit
) {
    val alt = state.altitude
    val fix = state.fix
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PurePalette.Black)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        if (!state.locationPermissionGranted) {
            PermissionNoticeRow(onRequestPermission = onRequestPermission)
            Spacer(Modifier.height(16.dp))
        } else if (!state.gpsEnabled) {
            Text(
                text = "GPS provider is turned off in system settings.",
                style = TextStyle(fontSize = 12.sp, color = PurePalette.Amber)
            )
            Spacer(Modifier.height(12.dp))
        }

        // Active Source Indicator — clearly states Barometer / GPS / Fused
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(alt.activeSource.accentColor)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = alt.activeSource.label,
                style = TextStyle(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.2.sp,
                    color = alt.activeSource.accentColor
                )
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "· ${alt.activeDatum}",
                style = TextStyle(
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                    color = PurePalette.TextMuted
                )
            )
        }

        Spacer(Modifier.height(10.dp))

        // Primary Altitude Numeral
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = alt.activeAltitudeM?.let { "%.1f".format(it) } ?: "—",
                style = TextStyle(
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1.8).sp,
                    fontFeatureSettings = "tnum",
                    color = PurePalette.TextPrimary
                )
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "m",
                modifier = Modifier.padding(bottom = 12.dp),
                style = TextStyle(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Light,
                    color = PurePalette.TextSecondary
                )
            )
        }

        // Secondary feet + fusion weight summary
        val feetText = alt.activeAltitudeM?.let { "%.0f ft".format(it * 3.28084) } ?: "— ft"
        val weightText = when {
            alt.baroWeightPct > 0 && alt.gpsWeightPct > 0 ->
                "BARO ${alt.baroWeightPct}% / GPS ${alt.gpsWeightPct}%"
            alt.baroWeightPct == 100 -> "BARO 100%"
            alt.gpsWeightPct == 100 -> "GPS 100%"
            else -> "NO ACTIVE WEIGHT"
        }
        Text(
            text = "$feetText   ·   $weightText",
            style = TextStyle(
                fontSize = 12.sp,
                fontFeatureSettings = "tnum",
                letterSpacing = 0.4.sp,
                color = PurePalette.TextSecondary
            )
        )

        Spacer(Modifier.height(18.dp))

        // Source Mode Selector (Auto Fusion / Baro Only / GPS Only)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AltitudeMode.entries.forEach { mode ->
                val selected = state.altitudeMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .border(
                            width = 1.dp,
                            color = if (selected) PurePalette.TextPrimary else PurePalette.SubtleBorder,
                            shape = RoundedCornerShape(4.dp)
                        )
                        .clickable { onSelectAltitudeMode(mode) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label.uppercase(),
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            letterSpacing = 1.0.sp,
                            color = if (selected) PurePalette.TextPrimary else PurePalette.TextMuted
                        )
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)

        // Tandem Altitude Breakdown
        SectionLabel("SENSOR BREAKDOWN")
        DataPairRow(
            leftLabel = if (alt.hasBarometer) "BAROMETRIC ALT" else "BAROMETER",
            leftValue = when {
                !alt.hasBarometer -> "No sensor"
                alt.baroRawAltitudeM != null -> "%.1f m".format(alt.baroRawAltitudeM)
                else -> "—"
            },
            rightLabel = "GPS ALT (WGS84)",
            rightValue = alt.gpsEllipsoidAltM?.let { "%.1f m".format(it) } ?: "—"
        )
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        DataPairRow(
            leftLabel = "GPS ALT (MSL)",
            leftValue = alt.gpsMslAltM?.let { "%.1f m".format(it) } ?: "—",
            rightLabel = "VERT ACCURACY",
            rightValue = alt.gpsVerticalAccuracyM?.let { "±%.1f m".format(it) } ?: "—"
        )
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        DataPairRow(
            leftLabel = "PRESSURE",
            leftValue = alt.pressureHpa?.let { "%.2f hPa".format(it) } ?: "—",
            rightLabel = "VERTICAL SPEED",
            rightValue = alt.verticalSpeedMps?.let {
                val sign = if (it > 0.05) "+" else ""
                "$sign%.2f m/s".format(it)
            } ?: "—"
        )
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        DataPairRow(
            leftLabel = "BARO-GPS OFFSET",
            leftValue = alt.baroGpsBiasM?.let {
                val sign = if (it >= 0) "+" else ""
                "$sign%.1f m".format(it)
            } ?: "—",
            rightLabel = "QNH REF",
            rightValue = "%.2f hPa".format(alt.qnhHpa)
        )

        // QNH calibration controls (for barometer)
        if (alt.hasBarometer) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QnhButton("−0.5", Modifier.weight(1f)) { onAdjustQnh(-0.5f) }
                QnhButton("+0.5", Modifier.weight(1f)) { onAdjustQnh(0.5f) }
                QnhButton("SYNC GPS", Modifier.weight(1.4f)) { onSyncQnhToGps() }
                QnhButton("ISA", Modifier.weight(1f)) { onResetQnh() }
            }
            Spacer(Modifier.height(10.dp))
        }

        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)

        // Full GNSS Fix Summary
        SectionLabel("GNSS POSITION & PRECISION")
        DataPairRow(
            leftLabel = "LATITUDE",
            leftValue = fix.latitudeDeg?.let { "%.6f°".format(it) } ?: "—",
            rightLabel = "LONGITUDE",
            rightValue = fix.longitudeDeg?.let { "%.6f°".format(it) } ?: "—"
        )
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        DataPairRow(
            leftLabel = "HORIZ ACCURACY",
            leftValue = fix.horizontalAccuracyM?.let { "±%.1f m".format(it) } ?: "—",
            rightLabel = "TTFF",
            rightValue = fix.ttffMs?.let { "%.1f s".format(it / 1000f) } ?: "—"
        )
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        DataPairRow(
            leftLabel = "PDOP / HDOP / VDOP",
            leftValue = buildString {
                append(fix.pdop?.let { "%.1f".format(it) } ?: "—")
                append(" / ")
                append(fix.hdop?.let { "%.1f".format(it) } ?: "—")
                append(" / ")
                append(fix.vdop?.let { "%.1f".format(it) } ?: "—")
            },
            rightLabel = "GEOID SEP",
            rightValue = fix.geoidSeparationM?.let { "%.1f m".format(it) } ?: "—"
        )
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        // DOP-based Reliability Indicator (HDOP + VDOP)
        val hdopQ = DopQuality.fromDop(fix.hdop)
        val vdopQ = DopQuality.fromDop(fix.vdop)
        val overallQ = DopQuality.combined(fix.hdop, fix.vdop)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(overallQ.color)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        overallQ == DopQuality.UNKNOWN -> "RELIABILITY · WAITING FOR DOP"
                        overallQ.reliable -> "RELIABLE · ${overallQ.label}"
                        else -> "UNRELIABLE · ${overallQ.label}"
                    },
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.9.sp,
                        color = overallQ.color
                    )
                )
            }
            Text(
                text = "H ${hdopQ.label} · V ${vdopQ.label}",
                style = TextStyle(
                    fontSize = 10.sp,
                    letterSpacing = 0.5.sp,
                    color = PurePalette.TextMuted
                )
            )
        }
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        val utcText = fix.fixTimestampMs?.let { formatUtcTime(it) } ?: "—"
        val fixAgeSec = fix.elapsedRealtimeNanos?.let { nanos ->
            ((state.nowElapsedMs * 1_000_000L - nanos) / 1_000_000_000L).coerceAtLeast(0L)
        }
        val fixAgeText = fixAgeSec?.let { "${it}s ago" } ?: "No fix"
        DataPairRow(
            leftLabel = "UTC FIX TIME",
            leftValue = utcText,
            rightLabel = "FIX AGE · QUALITY",
            rightValue = "$fixAgeText${fix.nmeaFixQuality?.let { " · Q$it" } ?: ""}"
        )

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun QnhButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .border(1.dp, PurePalette.SubtleBorder, RoundedCornerShape(4.dp))
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.6.sp,
                color = PurePalette.TextSecondary
            )
        )
    }
}

private fun formatUtcTime(epochMs: Long): String {
    val sdf = SimpleDateFormat("HH:mm:ss 'UTC'", Locale.US)
    sdf.timeZone = TimeZone.getTimeZone("UTC")
    return sdf.format(Date(epochMs))
}
