package com.puregnss.app.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.puregnss.app.data.Constellation
import com.puregnss.app.data.SatelliteInfo
import com.puregnss.app.data.TelemetryUiState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun SkyplotPane(
    state: TelemetryUiState,
    onRequestPermission: () -> Unit,
    onToggleHeadingUp: () -> Unit,
    onSelectConstellation: (Constellation?) -> Unit
) {
    val headingOffset = if (state.skyplotHeadingUp) (state.motion.compassHeadingDeg ?: 0f) else 0f
    val filteredSatellites = remember(state.satellites, state.selectedConstellation) {
        val filter = state.selectedConstellation
        if (filter == null) state.satellites else state.satellites.filter { it.constellation == filter }
    }

    val constellationCounts = remember(state.satellites) {
        Constellation.entries.mapNotNull { c ->
            val group = state.satellites.filter { it.constellation == c }
            if (group.isEmpty()) null else Triple(c, group.count { it.usedInFix }, group.size)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PurePalette.Black),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)
    ) {
        if (!state.locationPermissionGranted) {
            item {
                PermissionNoticeRow(onRequestPermission = onRequestPermission)
                Spacer(Modifier.height(14.dp))
            }
        }

        // Top controls & counts
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${state.usedCount} IN FIX  ·  ${state.visibleCount} IN VIEW",
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontFeatureSettings = "tnum",
                        letterSpacing = 1.0.sp,
                        color = PurePalette.TextSecondary
                    )
                )
                Text(
                    text = if (state.skyplotHeadingUp) "HEADING UP" else "NORTH UP",
                    modifier = Modifier
                        .border(1.dp, PurePalette.SubtleBorder, RoundedCornerShape(4.dp))
                        .clickable { onToggleHeadingUp() }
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
        }

        // Polar GNSS Skyplot Canvas (pure OLED black background)
        item {
            SkyplotCanvas(
                satellites = filteredSatellites,
                rotationDeg = headingOffset,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .aspectRatio(1f)
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(PurePalette.Green)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Used in fix",
                    style = TextStyle(fontSize = 11.sp, color = PurePalette.TextMuted)
                )
                Spacer(Modifier.width(18.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .border(1.5.dp, PurePalette.TextSecondary, CircleShape)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "In view only",
                    style = TextStyle(fontSize = 11.sp, color = PurePalette.TextMuted)
                )
            }
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        }

        // Constellation & Country filter pills
        item {
            SectionLabel("CONSTELLATIONS & COUNTRIES")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ConstellationPill(
                    label = "ALL  ${state.usedCount}/${state.visibleCount}",
                    dotColor = PurePalette.TextPrimary,
                    selected = state.selectedConstellation == null,
                    onClick = { onSelectConstellation(null) }
                )
                constellationCounts.forEach { (constellation, used, total) ->
                    ConstellationPill(
                        label = "${constellation.displayName} · ${constellation.country}  $used/$total",
                        dotColor = constellation.color,
                        selected = state.selectedConstellation == constellation,
                        onClick = { onSelectConstellation(constellation) }
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
            SectionLabel(
                if (filteredSatellites.isEmpty()) "TRACKED SATELLITES"
                else "TRACKED SATELLITES (${filteredSatellites.size})"
            )
        }

        if (filteredSatellites.isEmpty()) {
            item {
                Text(
                    text = if (state.locationPermissionGranted) {
                        "Listening for GNSS satellites. Move outdoors or near a window for faster lock."
                    } else {
                        "Grant location permission to display live satellite ephemeris and sky positions."
                    },
                    modifier = Modifier.padding(vertical = 18.dp),
                    style = TextStyle(fontSize = 13.sp, color = PurePalette.TextMuted)
                )
            }
        } else {
            itemsIndexed(filteredSatellites, key = { index, sat -> "${sat.key}-$index" }) { _, sat ->
                SatelliteRow(sat = sat)
                HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SkyplotCanvas(
    satellites: List<SatelliteInfo>,
    rotationDeg: Float,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
    }

    Canvas(modifier = modifier.background(PurePalette.Black)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = min(cx, cy) * 0.84f

        val ringColor = Color(0xFF232323)
        val crossColor = Color(0xFF1A1A1A)
        val cardinalColor = PurePalette.TextSecondary.toArgb()
        val degreeColor = PurePalette.TextMuted.toArgb()

        // Concentric elevation circles: 0°, 30°, 60°
        listOf(1.0f, 2f / 3f, 1f / 3f).forEach { fraction ->
            drawCircle(
                color = ringColor,
                radius = radius * fraction,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )
        }
        // Center zenith dot
        drawCircle(color = ringColor, radius = 2.dp.toPx(), center = Offset(cx, cy))

        // Azimuth spokes every 45°
        for (deg in 0 until 360 step 45) {
            val rad = (deg - rotationDeg - 90.0) * PI / 180.0
            val ex = cx + (radius * cos(rad)).toFloat()
            val ey = cy + (radius * sin(rad)).toFloat()
            drawLine(
                color = if (deg % 90 == 0) ringColor else crossColor,
                start = Offset(cx, cy),
                end = Offset(ex, ey),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Cardinal labels (N, E, S, W) rotated when heading-up is active
        labelPaint.textSize = 12.sp.toPx()
        labelPaint.color = cardinalColor
        listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W").forEach { (deg, label) ->
            val rad = (deg - rotationDeg - 90.0) * PI / 180.0
            val lx = cx + ((radius + 16.dp.toPx()) * cos(rad)).toFloat()
            val ly = cy + ((radius + 16.dp.toPx()) * sin(rad)).toFloat() + 4.dp.toPx()
            labelPaint.color = if (deg == 0) PurePalette.TextPrimary.toArgb() else cardinalColor
            drawContext.canvas.nativeCanvas.drawText(label, lx, ly, labelPaint)
        }

        // Subtle elevation ring labels (30°, 60°)
        labelPaint.textSize = 9.sp.toPx()
        labelPaint.color = degreeColor
        drawContext.canvas.nativeCanvas.drawText("30°", cx + 10.dp.toPx(), cy - radius * (2f / 3f) + 10.dp.toPx(), labelPaint)
        drawContext.canvas.nativeCanvas.drawText("60°", cx + 10.dp.toPx(), cy - radius * (1f / 3f) + 10.dp.toPx(), labelPaint)

        // Plot satellites (hollow = in view, filled + soft ring = used in fix)
        labelPaint.textSize = 9.5.sp.toPx()
        satellites.forEach { sat ->
            val clampedEl = sat.elevationDeg.coerceIn(0f, 90f)
            val dist = radius * ((90f - clampedEl) / 90f)
            val angleRad = (sat.azimuthDeg - rotationDeg - 90.0) * PI / 180.0
            val sx = cx + (dist * cos(angleRad)).toFloat()
            val sy = cy + (dist * sin(angleRad)).toFloat()
            val color = sat.constellation.color

            if (sat.usedInFix) {
                drawCircle(
                    color = color.copy(alpha = 0.25f),
                    radius = 9.dp.toPx(),
                    center = Offset(sx, sy)
                )
                drawCircle(
                    color = color,
                    radius = 4.8.dp.toPx(),
                    center = Offset(sx, sy)
                )
                labelPaint.color = PurePalette.TextPrimary.toArgb()
            } else {
                drawCircle(
                    color = PurePalette.Black,
                    radius = 4.5.dp.toPx(),
                    center = Offset(sx, sy)
                )
                drawCircle(
                    color = color.copy(alpha = 0.72f),
                    radius = 4.5.dp.toPx(),
                    center = Offset(sx, sy),
                    style = Stroke(width = 1.6.dp.toPx())
                )
                labelPaint.color = PurePalette.TextSecondary.toArgb()
            }
            drawContext.canvas.nativeCanvas.drawText(
                "${sat.constellation.rinexPrefix}${sat.svid}",
                sx,
                sy - 8.dp.toPx(),
                labelPaint
            )
        }
    }
}

@Composable
private fun ConstellationPill(
    label: String,
    dotColor: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .border(
                width = 1.dp,
                color = if (selected) dotColor else PurePalette.SubtleBorder,
                shape = RoundedCornerShape(4.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = TextStyle(
                fontSize = 11.sp,
                fontFeatureSettings = "tnum",
                color = if (selected) PurePalette.TextPrimary else PurePalette.TextSecondary
            )
        )
    }
}

@Composable
private fun SatelliteRow(sat: SatelliteInfo) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Color indicator dot (filled if used, ring if only in view)
        Box(
            modifier = Modifier
                .size(9.dp)
                .then(
                    if (sat.usedInFix) {
                        Modifier
                            .clip(CircleShape)
                            .background(sat.constellation.color)
                    } else {
                        Modifier.border(1.5.dp, sat.constellation.color.copy(alpha = 0.7f), CircleShape)
                    }
                )
        )
        Spacer(Modifier.width(10.dp))

        // Constellation, ID, Country, and Frequency Band
        Column(modifier = Modifier.weight(1.6f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${sat.constellation.displayName} ${sat.svid}",
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = if (sat.usedInFix) FontWeight.Medium else FontWeight.Normal,
                        fontFeatureSettings = "tnum",
                        color = if (sat.usedInFix) PurePalette.TextPrimary else PurePalette.TextSecondary
                    )
                )
                Spacer(Modifier.width(6.dp))
                if (sat.usedInFix) {
                    Text(
                        text = "USED",
                        style = TextStyle(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                            color = PurePalette.Green
                        )
                    )
                }
            }
            Text(
                text = buildString {
                    append(sat.countryLabel)
                    sat.frequencyBandLabel?.let { append(" · $it") }
                },
                style = TextStyle(
                    fontSize = 11.sp,
                    color = PurePalette.TextMuted
                )
            )
        }

        // Elevation / Azimuth / Ephemeris / Almanac flags
        Column(
            modifier = Modifier.weight(0.9f),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = "E ${"%.0f".format(sat.elevationDeg)}° · A ${"%.0f".format(sat.azimuthDeg)}°",
                style = TextStyle(
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                    color = PurePalette.TextSecondary
                )
            )
            val flags = buildString {
                append(if (sat.hasEphemeris) "E" else "·")
                append(" ")
                append(if (sat.hasAlmanac) "A" else "·")
                sat.basebandCn0DbHz?.let { append(" · BB ${"%.0f".format(it)}") }
            }
            Text(
                text = flags,
                style = TextStyle(
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum",
                    color = PurePalette.TextMuted
                )
            )
        }

        Spacer(Modifier.width(12.dp))

        // C/N0 signal bar & numeric value
        Column(
            modifier = Modifier.width(56.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = "%.1f".format(sat.cn0DbHz),
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                    color = when {
                        sat.cn0DbHz >= 32f -> PurePalette.Green
                        sat.cn0DbHz >= 20f -> PurePalette.TextPrimary
                        else -> PurePalette.TextMuted
                    }
                )
            )
            Spacer(Modifier.height(3.dp))
            val fraction = (sat.cn0DbHz / 50f).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(PurePalette.Hairline)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(2.5.dp)
                        .background(sat.constellation.color)
                )
            }
        }
    }
}
