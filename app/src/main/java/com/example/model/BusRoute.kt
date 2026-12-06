package com.example.model

/**
 * Represents an ordered stop in a bus route from Firestore "routes" collection.
 */
data class RouteStop(
    val stopId: String = "",
    val sequenceNumber: Int = 1,          // 1, 2, 3, etc. for strict sequential order
    val stopName: String = "",            // From Firestore "name" or "stopName"
    val latitude: Double? = null,         // Required for automatic stop detection
    val longitude: Double? = null,        // Required for automatic stop detection
    val stopType: String = "REGULAR",
    val scheduledOffsetMinutes: Int = 0,
    val landmark: String = "",
    val platformInfo: String = ""
) {
    val hasValidCoordinates: Boolean
        get() = latitude != null &&
            longitude != null &&
            !latitude.isNaN() &&
            !longitude.isNaN() &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0
}

/**
 * Represents a Route document in the Firestore collection: "routes"
 */
data class BusRoute(
    val id: String = "",
    val routeCode: String = "",
    val routeName: String = "",
    val origin: String = "",
    val destination: String = "",
    val totalDistanceKm: Double = 0.0,
    val estimatedDurationMinutes: Int = 0,
    val stops: List<RouteStop> = emptyList(),
    val serviceType: String = ""
) {
    val hasMissingStopCoordinates: Boolean
        get() = stops.any { !it.hasValidCoordinates }
}
