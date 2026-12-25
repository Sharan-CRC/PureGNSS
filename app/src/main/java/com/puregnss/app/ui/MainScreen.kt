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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.puregnss.app.data.AltitudeMode
import com.puregnss.app.data.BatteryTelemetry
import com.puregnss.app.data.Constellation
import com.puregnss.app.data.SpeedUnit
import com.puregnss.app.data.TelemetryUiState
import kotlinx.coroutines.launch

private val PANE_TITLES = listOf("ALTIMETER", "SKYPLOT", "MOTION")

@Composable
fun MainScreen(
    state: TelemetryUiState,
    onRequestPermission: () -> Unit,
    onSelectAltitudeMode: (AltitudeMode) -> Unit,
    onAdjustQnh: (Float) -> Unit,
    onResetQnh: () -> Unit,
    onSyncQnhToGps: () -> Unit,
    onSelectSpeedUnit: (SpeedUnit) -> Unit,
    onToggleTrueNorth: () -> Unit,
    onResetTrip: () -> Unit,
    onToggleBackgroundTracking: () -> Unit,
    onToggleSkyplotHeadingUp: () -> Unit,
    onSelectConstellation: (Constellation?) -> Unit
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PurePalette.Black)
    ) {
        // Persistent header visible on ALL 3 panes, with live battery percentage pinned top-right
        PureTopBar(
            paneTitle = PANE_TITLES[pagerState.currentPage],
            hasFix = state.fix.hasFix,
            usedCount = state.usedCount,
            visibleCount = state.visibleCount,
            battery = state.battery
        )
        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)

        // Swipeable 3-pane content area
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(PurePalette.Black)
        ) { page ->
            when (page) {
                0 -> AltimeterPane(
                    state = state,
                    onRequestPermission = onRequestPermission,
                    onSelectAltitudeMode = onSelectAltitudeMode,
                    onAdjustQnh = onAdjustQnh,
                    onResetQnh = onResetQnh,
                    onSyncQnhToGps = onSyncQnhToGps
                )

                1 -> SkyplotPane(
                    state = state,
                    onRequestPermission = onRequestPermission,
                    onToggleHeadingUp = onToggleSkyplotHeadingUp,
                    onSelectConstellation = onSelectConstellation
                )

                2 -> MotionPane(
                    state = state,
                    onRequestPermission = onRequestPermission,
                    onSelectSpeedUnit = onSelectSpeedUnit,
                    onToggleTrueNorth = onToggleTrueNorth,
                    onResetTrip = onResetTrip,
                    onToggleBackgroundTracking = onToggleBackgroundTracking
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = PurePalette.Hairline)
        PureBottomNav(
            currentPage = pagerState.currentPage,
            onSelectPage = { index ->
                scope.launch { pagerState.animateScrollToPage(index) }
            }
        )
    }
}

@Composable
private fun PureTopBar(
    paneTitle: String,
    hasFix: Boolean,
    usedCount: Int,
    visibleCount: Int,
    battery: BatteryTelemetry
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(PurePalette.Black)
            .statusBarsPadding()
            .height(52.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (hasFix) PurePalette.Green else PurePalette.Amber)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = paneTitle,
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.8.sp,
                    color = PurePalette.TextPrimary
                )
            )
            if (visibleCount > 0) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "$usedCount/$visibleCount SAT",
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontFeatureSettings = "tnum",
                        letterSpacing = 0.6.sp,
                        color = PurePalette.TextMuted
                    )
                )
            }
        }

        // Top-right Battery Percentage readout (persistent across all pages)
        val batteryColor = when {
            battery.isCharging -> PurePalette.Green
            battery.percent in 0..10 -> PurePalette.Red
            battery.percent in 11..20 -> PurePalette.Amber
            else -> PurePalette.TextPrimary
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .border(
                    width = 1.dp,
                    color = PurePalette.SubtleBorder,
                    shape = RoundedCornerShape(4.dp)
                )
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            val label = if (battery.percent >= 0) {
                if (battery.isCharging) "${battery.percent}% +" else "${battery.percent}%"
            } else {
                "—%"
            }
            Text(
                text = "BAT",
                style = TextStyle(
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp,
                    color = PurePalette.TextMuted
                )
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                    color = batteryColor
                )
            )
        }
    }
}

@Composable
private fun PureBottomNav(
    currentPage: Int,
    onSelectPage: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(PurePalette.Black)
            .navigationBarsPadding()
            .height(56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PANE_TITLES.forEachIndexed { index, title ->
            val selected = index == currentPage
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clickable { onSelectPage(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title,
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        letterSpacing = 1.4.sp,
                        color = if (selected) PurePalette.TextPrimary else PurePalette.TextMuted
                    )
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .height(1.5.dp)
                        .background(if (selected) PurePalette.TextPrimary else PurePalette.Black)
                )
            }
        }
    }
}

@Composable
internal fun PermissionNoticeRow(onRequestPermission: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, PurePalette.Amber.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "LOCATION PERMISSION REQUIRED",
                style = TextStyle(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.0.sp,
                    color = PurePalette.Amber
                )
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Needed to read local GPS/GNSS hardware directly on device.",
                style = TextStyle(
                    fontSize = 12.sp,
                    color = PurePalette.TextSecondary
                )
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = "GRANT",
            modifier = Modifier
                .border(1.dp, PurePalette.Amber, RoundedCornerShape(4.dp))
                .clickable { onRequestPermission() }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            style = TextStyle(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.0.sp,
                color = PurePalette.Amber
            )
        )
    }
}

@Composable
internal fun DataPairRow(
    leftLabel: String,
    leftValue: String,
    rightLabel: String,
    rightValue: String,
    leftAccent: androidx.compose.ui.graphics.Color = PurePalette.TextPrimary,
    rightAccent: androidx.compose.ui.graphics.Color = PurePalette.TextPrimary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = leftLabel,
                style = TextStyle(
                    fontSize = 10.sp,
                    letterSpacing = 1.0.sp,
                    color = PurePalette.TextMuted
                )
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = leftValue,
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    fontFeatureSettings = "tnum",
                    color = leftAccent
                )
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = rightLabel,
                style = TextStyle(
                    fontSize = 10.sp,
                    letterSpacing = 1.0.sp,
                    color = PurePalette.TextMuted
                )
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = rightValue,
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    fontFeatureSettings = "tnum",
                    color = rightAccent
                )
            )
        }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
        style = TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.4.sp,
            color = PurePalette.TextMuted
        )
    )
}
