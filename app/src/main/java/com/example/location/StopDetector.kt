package com.example.location

import com.example.model.RouteStop
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class StopDetectionResult(
    val status: String, // "at_stop" or "between_stops"
    val currentStopIndex: Int,
    val currentStopName: String,
    val nextStopIndex: Int,
    val nextStopName: String,
    val isTripComplete: Boolean,
    val nearestDistanceMeters: Double
)

/**
 * Automatically detects the bus's stop progress from GPS updates.
 *
 * Rules:
 * - Requires valid latitude & longitude on every stop.
 * - On the first GPS fix, starts from whichever stop is nearest (so starting late at Stop 2
 *   begins at Stop 2 and never reverts to Stop 1).
 * - If the nearest stop is within 150 metres, status is "at_stop"; otherwise "between_stops".
 * - The stop index may only increase during a trip, never decrease.
 * - Reaching the last stop marks the trip complete.
 */
class StopDetector(
    private val stops: List<RouteStop>
) {
    companion object {
        const val AT_STOP_RADIUS_METERS = 150.0
        const val START_PROXIMITY_METERS = 1000.0
        const val STATUS_AT_STOP = "at_stop"
        const val STATUS_BETWEEN_STOPS = "between_stops"

        fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val earthRadiusMeters = 6371000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return earthRadiusMeters * c
        }

        fun minimumDistanceToRouteMeters(
            latitude: Double,
            longitude: Double,
            stops: List<RouteStop>
        ): Double? {
            val validStops = stops.filter { it.hasValidCoordinates }
            if (validStops.isEmpty()) return null
            return validStops.minOf { stop ->
                distanceMeters(latitude, longitude, stop.latitude!!, stop.longitude!!)
            }
        }

        fun isWithinRouteStartRadius(
            latitude: Double,
            longitude: Double,
            stops: List<RouteStop>,
            maxDistanceMeters: Double = START_PROXIMITY_METERS
        ): Boolean {
            val minDist = minimumDistanceToRouteMeters(latitude, longitude, stops) ?: return false
            return minDist <= maxDistanceMeters
        }
    }

    val isValid: Boolean = stops.isNotEmpty() && stops.all { it.hasValidCoordinates }

    private var hasStarted = false
    private var lastStopIndex = 0
    private var reachedLastStop = false

    fun updateLocation(latitude: Double, longitude: Double): StopDetectionResult? {
        if (!isValid) return null

        val lastIdx = stops.lastIndex
        val distances = stops.map { stop ->
            distanceMeters(latitude, longitude, stop.latitude!!, stop.longitude!!)
        }

        var nearestIndex = 0
        var nearestDistance = distances[0]
        for (i in 1 until distances.size) {
            if (distances[i] < nearestDistance) {
                nearestDistance = distances[i]
                nearestIndex = i
            }
        }

        if (!hasStarted) {
            hasStarted = true
            return if (nearestDistance <= AT_STOP_RADIUS_METERS) {
                lastStopIndex = nearestIndex
                if (nearestIndex == lastIdx) {
                    reachedLastStop = true
                }
                buildAtStopResult(lastStopIndex, lastIdx, nearestDistance)
            } else {
                lastStopIndex = if (nearestIndex == lastIdx && lastIdx > 0) {
                    lastIdx - 1
                } else {
                    nearestIndex
                }
                buildBetweenStopsResult(lastStopIndex, lastIdx, nearestDistance)
            }
        }

        if (reachedLastStop) {
            return buildAtStopResult(lastIdx, lastIdx, distances[lastIdx])
        }

        if (nearestIndex >= lastStopIndex) {
            if (nearestDistance <= AT_STOP_RADIUS_METERS) {
                lastStopIndex = nearestIndex
                if (nearestIndex == lastIdx) {
                    reachedLastStop = true
                }
                return buildAtStopResult(lastStopIndex, lastIdx, nearestDistance)
            } else {
                if (nearestIndex > lastStopIndex + 1) {
                    lastStopIndex = (nearestIndex - 1).coerceAtMost(lastIdx - 1).coerceAtLeast(0)
                }
                return buildBetweenStopsResult(lastStopIndex, lastIdx, nearestDistance)
            }
        }

        // Nearest stop is behind lastStopIndex; never decrease stop index.
        val distanceToCurrentStop = distances[lastStopIndex]
        return if (distanceToCurrentStop <= AT_STOP_RADIUS_METERS) {
            buildAtStopResult(lastStopIndex, lastIdx, distanceToCurrentStop)
        } else {
            buildBetweenStopsResult(lastStopIndex, lastIdx, nearestDistance)
        }
    }

    private fun buildAtStopResult(
        stopIndex: Int,
        lastIdx: Int,
        distanceMeters: Double
    ): StopDetectionResult {
        val nextIdx = if (stopIndex < lastIdx) stopIndex + 1 else -1
        return StopDetectionResult(
            status = STATUS_AT_STOP,
            currentStopIndex = stopIndex,
            currentStopName = stops[stopIndex].stopName,
            nextStopIndex = nextIdx,
            nextStopName = if (nextIdx in stops.indices) stops[nextIdx].stopName else "",
            isTripComplete = stopIndex == lastIdx,
            nearestDistanceMeters = distanceMeters
        )
    }

    private fun buildBetweenStopsResult(
        passedStopIndex: Int,
        lastIdx: Int,
        distanceMeters: Double
    ): StopDetectionResult {
        val nextIdx = if (passedStopIndex < lastIdx) passedStopIndex + 1 else -1
        return StopDetectionResult(
            status = STATUS_BETWEEN_STOPS,
            currentStopIndex = passedStopIndex,
            currentStopName = stops[passedStopIndex].stopName,
            nextStopIndex = nextIdx,
            nextStopName = if (nextIdx in stops.indices) stops[nextIdx].stopName else "",
            isTripComplete = false,
            nearestDistanceMeters = distanceMeters
        )
    }
}
