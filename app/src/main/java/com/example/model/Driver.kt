package com.example.model

/**
 * Represents a Driver document in the Firestore collection: "drivers"
 *
 * Example document path: /drivers/{docId}
 */
data class Driver(
    val id: String = "",
    val driverId: String = "",       // e.g. "drv001"
    val name: String = "",           // Driver's real name from Firestore document
    val phoneNumber: String = "",
    val badgeNumber: String = "",    // Transit employee badge
    val assignedDepot: String = "",  // e.g. "Bengaluru Central Depot"
    val licenseClass: String = "Heavy Passenger Vehicle (HPV)"
)
