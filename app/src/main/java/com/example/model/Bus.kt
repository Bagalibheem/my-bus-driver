package com.example.model

/**
 * Represents a Bus document in the Firestore collection: "buses"
 *
 * Example document path: /buses/{busId}
 */
data class Bus(
    val id: String = "",
    val busNumber: String = "",          // e.g. "KA-01-F-1420"
    val busType: String = "",            // e.g. "Karnataka Sarige Express"
    val seatingCapacity: Int = 50,
    val depot: String = "",              // e.g. "Bengaluru Central Depot"
    val isActive: Boolean = true,
    val assignedRouteId: String = "",    // Reference to /routes/{routeId}
    val scheduledTripId: String = "",    // Reference to /trips/{tripId}
    val currentStatus: String = "Active - Ready for Shift",
    val departureBay: String = "Bay 3"
)
