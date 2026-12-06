package com.example.model

/**
 * Represents a Trip document in the Firestore collection: "trips"
 *
 * Example document path: /trips/{tripId}
 */
data class Trip(
    val id: String = "",
    val tripCode: String = "",               // e.g. "TRIP-KA-801"
    val busId: String = "",                  // Reference to /buses/{busId}
    val driverId: String = "",               // Reference to /drivers/{driverId}
    val routeId: String = "",                // Reference to /routes/{routeId}
    val scheduledStartTime: String = "",     // e.g. "09:00 AM"
    val scheduledEndTime: String = "",       // e.g. "09:50 AM"
    val status: String = "SCHEDULED",        // "SCHEDULED", "IN_PROGRESS", "COMPLETED"
    val isSharingLocation: Boolean = false,  // Live location broadcast flag
    val currentStopIndex: Int = 0,           // Currently active stop on the route
    val departureBay: String = "Platform Bay 3",
    val driverRemarks: String = "Sample morning scheduled service"
)
