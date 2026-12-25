package com.puregnss.app

import android.Manifest
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.puregnss.app.data.SensorTelemetryManager
import com.puregnss.app.service.TrackingService
import com.puregnss.app.ui.MainScreen
import com.puregnss.app.ui.PureGnssTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
        )

        setContent {
            PureGnssTheme {
                val telemetry = remember { SensorTelemetryManager(this@MainActivity) }
                val state by telemetry.state.collectAsState()
                val lifecycleOwner = LocalLifecycleOwner.current

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    telemetry.onPermissionResult()
                }

                // Request location permission automatically on first launch
                LaunchedEffect(Unit) {
                    if (!telemetry.hasLocationPermission()) {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                }

                // Lifecycle-bound sensors & GPS registration to save battery in background
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> telemetry.start()
                            Lifecycle.Event.ON_PAUSE -> telemetry.stop()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        telemetry.stop()
                    }
                }

                MainScreen(
                    state = state,
                    onRequestPermission = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    onSelectAltitudeMode = telemetry::setAltitudeMode,
                    onAdjustQnh = telemetry::adjustQnh,
                    onResetQnh = telemetry::resetQnhToIsa,
                    onSyncQnhToGps = telemetry::syncQnhToCurrentGps,
                    onSelectSpeedUnit = telemetry::setSpeedUnit,
                    onToggleTrueNorth = telemetry::toggleTrueNorth,
                    onResetTrip = telemetry::resetTripStats,
                    onToggleBackgroundTracking = {
                        if (state.isBackgroundTracking) {
                            TrackingService.stop(this@MainActivity)
                        } else if (telemetry.hasLocationPermission()) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    this@MainActivity,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                            }
                            TrackingService.start(this@MainActivity)
                        } else {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    onToggleSkyplotHeadingUp = telemetry::toggleSkyplotHeadingUp,
                    onSelectConstellation = telemetry::selectConstellationFilter
                )
            }
        }
    }
}
