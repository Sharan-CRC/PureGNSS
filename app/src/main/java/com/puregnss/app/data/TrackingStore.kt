package com.puregnss.app.data

import android.location.Location
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class TrackingSnapshot(
    val isBackgroundRunning: Boolean = false,
    val tripDistanceM: Double = 0.0,
    val points: List<TrackPoint> = emptyList()
)

object TrackingStore {
    private val _snapshot = MutableStateFlow(TrackingSnapshot())
    val snapshot: StateFlow<TrackingSnapshot> = _snapshot.asStateFlow()

    private var lastDistanceLocation: Location? = null
    private const val MAX_POINTS = 2500

    fun setBackgroundRunning(running: Boolean) {
        _snapshot.update { it.copy(isBackgroundRunning = running) }
    }

    fun recordLocation(location: Location) {
        if (!location.hasAccuracy() || location.accuracy > 25f) return

        val prev = lastDistanceLocation
        val gpsSpeed = if (location.hasSpeed()) location.speed else null

        if (prev == null) {
            lastDistanceLocation = Location(location)
            val firstPoint = TrackPoint(
                latitudeDeg = location.latitude,
                longitudeDeg = location.longitude,
                elapsedMs = SystemClock.elapsedRealtime()
            )
            _snapshot.update { it.copy(points = listOf(firstPoint)) }
            return
        }

        val delta = prev.distanceTo(location).toDouble()
        if (delta in 1.5..500.0 && (gpsSpeed == null || gpsSpeed >= 0.35f)) {
            lastDistanceLocation = Location(location)
            val newPoint = TrackPoint(
                latitudeDeg = location.latitude,
                longitudeDeg = location.longitude,
                elapsedMs = SystemClock.elapsedRealtime()
            )
            _snapshot.update { current ->
                val updated = (current.points + newPoint).let { list ->
                    if (list.size > MAX_POINTS) list.takeLast(MAX_POINTS) else list
                }
                current.copy(
                    tripDistanceM = current.tripDistanceM + delta,
                    points = updated
                )
            }
        }
    }

    fun reset(seedLocation: Location? = null) {
        lastDistanceLocation = seedLocation?.let { Location(it) }
        val initialPoints = if (seedLocation != null && seedLocation.hasAccuracy() && seedLocation.accuracy <= 25f) {
            listOf(
                TrackPoint(
                    latitudeDeg = seedLocation.latitude,
                    longitudeDeg = seedLocation.longitude,
                    elapsedMs = SystemClock.elapsedRealtime()
                )
            )
        } else {
            emptyList()
        }
        _snapshot.update { current ->
            current.copy(
                tripDistanceM = 0.0,
                points = initialPoints
            )
        }
    }
}
