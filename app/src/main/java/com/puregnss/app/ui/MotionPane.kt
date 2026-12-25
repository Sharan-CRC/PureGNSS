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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.puregnss.app.data.SpeedUnit
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.puregnss.app.data.TelemetryUiState
import com.puregnss.app.data.TrackPoint
import kotlin.math.cos
import kotlin.math.max

@Composable
fun MotionPane(
    state: TelemetryUiState,
    onRequestPermission: () -> Unit,
    onSelectSpeedUnit: (SpeedUnit) -> Unit,
    onToggleTrueNorth: () -> Unit,
    onResetTrip: () -> Unit,
    onToggleBackgroundTracking: () -> Unit
) {
    val motion = state.motion
    val unit = state.speedUnit
    val factor = unit.factorFromMps

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PurePalette.Black)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        if (!state.locationPermissionGranted) {
            PermissionNoticeRow(onRequestPermission = onRequestPermission)
            Spacer(Modifier.height(16.dp))
        }

        // ---- GPS Velocity Section ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "GPS VELOCITY",
                style = TextStyle(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.4.sp,
                    color = PurePalette.TextMuted
                )
            )
            // Configurable m/s or km/h unit toggle
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SpeedUnit.entries.forEach { candidate ->
                    val selected = candidate == unit
                    Text(
                        text = candidate.label,
                        modifier = Modifier
                            .border(
                                width = 1.dp,
                                color = if (selected) PurePalette.TextPrimary else PurePalette.SubtleBorder,
                                shape = RoundedCornerShape(4.dp)
                            )
                            .clickable { onSelectSpeedUnit(candidate) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            color = if (selected) PurePalette.TextPrimary else PurePalette.TextMuted
                        )
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.Bottom) {
            val formattedSpeed = motion.speedMps?.let { "%.1f".format(it * factor) } ?: "—"
            Text(
                text = formattedSpeed,
                style = TextStyle(
                    fontSize = 68.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1.8).sp,
                    fontFeatureSettings = "tnum",
                    color = PurePalette.TextPrimary
                )
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = unit.label,
                modifier = Modifier.padding(bottom = 14.dp),
                style = TextStyle(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Light,
                    color = PurePalette.TextSecondary
                )
            )
        }

        val accuracyText = motion.speedAccuracyMps?.let {
            "Accuracy ±%.2f %s".format(it * factor, unit.label)
        } ?: if (motion.hasSpeed) "GPS Doppler speed active" else "Waiting for GPS speed fix"
        Text(
            text = accuracyText,
            style = TextStyle(
                fontSize = 12.sp,
                fontFeatureSettings = "tnum",
                color = PurePalette.TextSecondary
            )
        )

        Spacer(Modifier.height(22.dp))
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        Spacer(Modifier.height(22.dp))

        // ---- Onboard Compass Heading (Strictly Degrees, No Graphic) ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "COMPASS HEADING",
                style = TextStyle(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.4.sp,
                    color = PurePalette.TextMuted
                )
            )
            Text(
                text = if (state.useTrueNorth && motion.magneticDeclinationDeg != null) "TRUE NORTH" else "MAGNETIC",
                modifier = Modifier
                    .border(1.dp, PurePalette.SubtleBorder, RoundedCornerShape(4.dp))
                    .clickable { onToggleTrueNorth() }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                style = TextStyle(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.0.sp,
                    color = PurePalette.TextPrimary
                )
            )
        }

        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.Top) {
            val headingText = motion.compassHeadingDeg?.let {
                "%03.0f".format(it % 360f)
            } ?: "—"
            Text(
                text = headingText,
                style = TextStyle(
                    fontSize = 68.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1.2).sp,
                    fontFeatureSettings = "tnum",
                    color = PurePalette.TextPrimary
                )
            )
            Text(
                text = "°",
                modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                style = TextStyle(
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Light,
                    color = PurePalette.TextSecondary
                )
            )
        }

        val declText = motion.magneticDeclinationDeg?.let {
            val sign = if (it >= 0f) "+" else ""
            "Declination $sign%.1f°".format(it)
        } ?: "Declination —"
        Text(
            text = "${motion.compassSourceLabel}  ·  ${motion.compassAccuracyLabel}  ·  $declText",
            style = TextStyle(
                fontSize = 12.sp,
                fontFeatureSettings = "tnum",
                color = PurePalette.TextSecondary
            )
        )

        Spacer(Modifier.height(22.dp))
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)

        // ---- Trip & Course Telemetry ----
        SectionLabel("SESSION & COURSE")
        DataPairRow(
            leftLabel = "MAX SPEED",
            leftValue = "%.1f %s".format(motion.maxSpeedMps * factor, unit.label),
            rightLabel = "AVG MOVING",
            rightValue = "%.1f %s".format(motion.avgMovingSpeedMps * factor, unit.label)
        )
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        DataPairRow(
            leftLabel = "TRIP DISTANCE",
            leftValue = if (motion.tripDistanceM >= 1000.0) {
                "%.2f km".format(motion.tripDistanceM / 1000.0)
            } else {
                "%.0f m".format(motion.tripDistanceM)
            },
            rightLabel = "GPS TRACK",
            rightValue = motion.bearingDeg?.let { "%03.0f°".format(it) } ?: "—"
        )
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)


        Spacer(Modifier.height(14.dp))
        // Covered Track Graphic (pure black, no map)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "COVERED TRACK",
                style = TextStyle(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.4.sp,
                    color = PurePalette.TextMuted
                )
            )
            Text(
                text = "${state.trackPoints.size} pts",
                style = TextStyle(
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum",
                    color = PurePalette.TextMuted
                )
            )
        }
        Spacer(Modifier.height(8.dp))
        CoveredTrackCanvas(
            points = state.trackPoints,
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .border(1.dp, PurePalette.Hairline, RoundedCornerShape(6.dp))
                .background(PurePalette.Black)
        )

        Spacer(Modifier.height(14.dp))
        // Background Tracking Start/Stop + Reset Trip buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val running = state.isBackgroundTracking
            Row(
                modifier = Modifier
                    .weight(1.3f)
                    .border(
                        width = 1.dp,
                        color = if (running) PurePalette.Green else PurePalette.SubtleBorder,
                        shape = RoundedCornerShape(4.dp)
                    )
                    .clickable { onToggleBackgroundTracking() }
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (running) PurePalette.Green else PurePalette.TextMuted)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = if (running) "STOP BG TRACK" else "START BG TRACK",
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.0.sp,
                        color = if (running) PurePalette.Green else PurePalette.TextPrimary
                    )
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, PurePalette.SubtleBorder, RoundedCornerShape(4.dp))
                    .clickable { onResetTrip() }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "RESET TRACK",
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.0.sp,
                        color = PurePalette.TextSecondary
                    )
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun CoveredTrackCanvas(
    points: List<TrackPoint>,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (points.size < 2) {
            Text(
                text = "Move to draw covered track",
                style = TextStyle(fontSize = 11.sp, color = PurePalette.TextMuted)
            )
            return
        }

        val avgLatRad = Math.toRadians(points.map { it.latitudeDeg }.average())
        val cosLat = cos(avgLatRad).coerceAtLeast(0.1)
        val originLat = points.first().latitudeDeg
        val originLon = points.first().longitudeDeg

        // Local tangent plane coordinates in meters
        val xs = points.map { (it.longitudeDeg - originLon) * 111_320.0 * cosLat }
        val ys = points.map { (it.latitudeDeg - originLat) * 111_320.0 }

        val minX = xs.minOrNull() ?: 0.0
        val maxX = xs.maxOrNull() ?: 0.0
        val minY = ys.minOrNull() ?: 0.0
        val maxY = ys.maxOrNull() ?: 0.0
        val spanX = max(maxX - minX, 1.0)
        val spanY = max(maxY - minY, 1.0)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = 20.dp.toPx()
            val drawW = (size.width - pad * 2).coerceAtLeast(1f)
            val drawH = (size.height - pad * 2).coerceAtLeast(1f)
            val scale = minOf(drawW / spanX.toFloat(), drawH / spanY.toFloat())

            val offsetX = (size.width - (spanX.toFloat() * scale)) / 2f
            val offsetY = (size.height - (spanY.toFloat() * scale)) / 2f

            fun mapPoint(i: Int): Offset {
                val px = offsetX + ((xs[i] - minX).toFloat() * scale)
                val py = size.height - offsetY - ((ys[i] - minY).toFloat() * scale)
                return Offset(px, py)
            }

            val path = Path()
            val first = mapPoint(0)
            path.moveTo(first.x, first.y)
            for (i in 1 until points.size) {
                val pt = mapPoint(i)
                path.lineTo(pt.x, pt.y)
            }

            drawPath(
                path = path,
                color = PurePalette.Green,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Start marker (hollow ring)
            drawCircle(
                color = PurePalette.Black,
                radius = 4.dp.toPx(),
                center = first
            )
            drawCircle(
                color = PurePalette.TextSecondary,
                radius = 4.dp.toPx(),
                center = first,
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Current marker (solid green dot + halo)
            val last = mapPoint(points.lastIndex)
            drawCircle(
                color = PurePalette.Green.copy(alpha = 0.25f),
                radius = 8.dp.toPx(),
                center = last
            )
            drawCircle(
                color = PurePalette.Green,
                radius = 4.dp.toPx(),
                center = last
            )
        }

        // Subtle North indicator in top-left corner
        Text(
            text = "N ↑",
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
            style = TextStyle(fontSize = 9.sp, letterSpacing = 0.8.sp, color = PurePalette.TextMuted)
        )
        // Span readout in bottom-right corner
        Text(
            text = "%.0f × %.0f m".format(spanX, spanY),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            style = TextStyle(fontSize = 9.sp, fontFeatureSettings = "tnum", color = PurePalette.TextMuted)
        )
    }
}

