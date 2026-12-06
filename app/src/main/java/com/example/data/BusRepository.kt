package com.example.data

import com.example.model.Bus
import com.example.model.BusRoute
import com.example.model.Driver
import com.example.model.RouteStop
import com.example.model.Trip
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await

/**
 * Repository connecting real Firebase Authentication and Firestore collections:
 * 1. "drivers" - Driver shift records & real names
 * 2. "buses"   - Real fleet vehicles loaded from Firestore
 * 3. "routes"  - Transit routes with sequential stops
 * 4. "trips"   - Scheduled trips & location sharing status
 */
class BusRepository {

    data class AuthUserInfo(
        val uid: String,
        val driverId: String,
        val displayName: String?
    )

    data class TripOption(
        val trip: Trip,
        val route: BusRoute? = null,
        val routeError: String? = null
    )

    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val firestore: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    private val _tripsState = MutableStateFlow<Map<String, Trip>>(emptyMap())
    val tripsState: StateFlow<Map<String, Trip>> = _tripsState.asStateFlow()

    /**
     * Checks FirebaseAuth.currentUser without throwing if Firebase isn't initialized in unit tests.
     */
    fun getCurrentAuthUser(): AuthUserInfo? {
        return try {
            val user = auth.currentUser ?: return null
            val emailDriverId = user.email?.substringBefore("@")?.trim().orEmpty()
            val driverId = emailDriverId.ifBlank { user.uid }
            AuthUserInfo(
                uid = user.uid,
                driverId = driverId,
                displayName = user.displayName
            )
        } catch (_: IllegalStateException) {
            null
        }
    }

    fun signOut() {
        try {
            auth.signOut()
        } catch (_: Exception) {
            // Safe no-op in tests where FirebaseApp isn't initialized
        }
    }

    suspend fun loadDriverProfile(
        driverId: String,
        authDisplayName: String?,
        authUid: String?
    ): Driver {
        return fetchDriverProfileFromFirestore(driverId, authDisplayName, authUid)
    }

    /**
     * Authenticates a driver using Firebase Authentication:
     * Appends "@mybus.app" to the lowercase trimmed driverId.
     * The driver only types their driver ID (e.g. "drv001") and password.
     *
     * After successful auth, looks up the driver in the Firestore "drivers"
     * collection matching the "driverId" field to retrieve their real name.
     */
    suspend fun authenticateDriver(driverIdInput: String, passwordInput: String): Result<Driver> {
        val cleanDriverId = driverIdInput.trim()
        val email = "${cleanDriverId.lowercase()}@mybus.app"
        val password = passwordInput.trim()

        if (cleanDriverId.isBlank()) {
            return Result.failure(Exception("Please enter your Driver ID"))
        }
        if (password.isBlank()) {
            return Result.failure(Exception("Please enter your password"))
        }

        try {
            // 1. Sign in with Firebase Authentication
            val authResult = auth.signInWithEmailAndPassword(email, password).await()
            val user = authResult.user

            // 2. Look up the driver in the Firestore "drivers" collection by matching driverId
            val driver = fetchDriverProfileFromFirestore(cleanDriverId, user?.displayName, user?.uid)
            return Result.success(driver)

        } catch (e: FirebaseAuthInvalidUserException) {
            return Result.failure(Exception("Wrong Driver ID or password"))
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            return Result.failure(Exception("Wrong Driver ID or password"))
        } catch (e: FirebaseNetworkException) {
            return Result.failure(Exception("No internet connection"))
        } catch (e: FirebaseAuthException) {
            val friendlyMsg = when (e.errorCode) {
                "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND", "ERROR_INVALID_CREDENTIAL" -> "Wrong Driver ID or password"
                "ERROR_USER_DISABLED" -> "This driver account has been disabled. Please contact the depot administrator."
                "ERROR_TOO_MANY_REQUESTS" -> "Too many failed attempts. Please try again in a few moments."
                else -> if (e.message?.contains("network", ignoreCase = true) == true) {
                    "No internet connection"
                } else {
                    "Wrong Driver ID or password"
                }
            }
            return Result.failure(Exception(friendlyMsg))
        } catch (e: IllegalStateException) {
            return Result.failure(Exception(e.localizedMessage ?: "Firebase is not configured yet."))
        } catch (e: Exception) {
            val msg = when {
                e.message?.contains("network", ignoreCase = true) == true ||
                e.message?.contains("unable to resolve host", ignoreCase = true) == true -> "No internet connection"
                e.message?.contains("password", ignoreCase = true) == true ||
                e.message?.contains("credential", ignoreCase = true) == true ||
                e.message?.contains("user", ignoreCase = true) == true -> "Wrong Driver ID or password"
                else -> e.localizedMessage ?: "Sign in failed. Please check your Driver ID and password."
            }
            return Result.failure(Exception(msg))
        }
    }

    /**
     * Looks up the driver in the Firestore "drivers" collection by matching driverId field
     */
    private suspend fun fetchDriverProfileFromFirestore(
        driverId: String,
        authDisplayName: String?,
        authUid: String?
    ): Driver {
        return try {
            val driversCollection = firestore.collection("drivers")

            // Query matching driverId field
            val querySnapshot = driversCollection
                .whereEqualTo("driverId", driverId)
                .get()
                .await()

            val doc = if (!querySnapshot.isEmpty) {
                querySnapshot.documents.first()
            } else {
                val lowerQuery = driversCollection
                    .whereEqualTo("driverId", driverId.lowercase())
                    .get()
                    .await()
                if (!lowerQuery.isEmpty) {
                    lowerQuery.documents.first()
                } else {
                    val upperQuery = driversCollection
                        .whereEqualTo("driverId", driverId.uppercase())
                        .get()
                        .await()
                    if (!upperQuery.isEmpty) upperQuery.documents.first() else null
                }
            }

            if (doc != null && doc.exists()) {
                val canonicalDriverId = doc.getString("driverId")?.takeIf { it.isNotBlank() } ?: driverId
                val realName = doc.getString("name")
                    ?: doc.getString("driverName")
                    ?: doc.getString("fullName")
                    ?: authDisplayName
                    ?: "Driver $canonicalDriverId"
                val depot = doc.getString("assignedDepot")
                    ?: doc.getString("depot")
                    ?: "Karnataka State Transit Depot"
                val phone = doc.getString("phoneNumber") ?: doc.getString("phone") ?: ""
                val badge = doc.getString("badgeNumber") ?: doc.getString("badge") ?: "KA-$canonicalDriverId"
                val license = doc.getString("licenseClass") ?: "Heavy Passenger Vehicle (HPV)"

                Driver(
                    id = doc.id,
                    driverId = canonicalDriverId,
                    name = realName,
                    phoneNumber = phone,
                    badgeNumber = badge,
                    assignedDepot = depot,
                    licenseClass = license
                )
            } else {
                Driver(
                    id = authUid ?: driverId,
                    driverId = driverId,
                    name = authDisplayName?.takeIf { it.isNotBlank() } ?: "Driver $driverId",
                    assignedDepot = "Karnataka Transit Fleet"
                )
            }
        } catch (e: Exception) {
            Driver(
                id = authUid ?: driverId,
                driverId = driverId,
                name = authDisplayName?.takeIf { it.isNotBlank() } ?: "Driver $driverId",
                assignedDepot = "Karnataka Transit Fleet"
            )
        }
    }

    /**
     * Loads the bus list directly from Firestore "buses" collection.
     */
    suspend fun fetchBusesFromFirestore(): Result<List<Bus>> {
        return try {
            val snapshot = firestore.collection("buses").get().await()

            val buses = snapshot.documents.mapNotNull { doc ->
                parseBusFromSnapshot(doc)
            }.filter { it.isActive }

            Result.success(buses)
        } catch (e: FirebaseNetworkException) {
            Result.failure(Exception("No internet connection"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseBusFromSnapshot(doc: DocumentSnapshot): Bus {
        val busNumber = doc.getString("busNumber")
            ?: doc.getString("bus_number")
            ?: doc.getString("registrationPlate")
            ?: doc.getString("plate")
            ?: doc.id
        val busType = doc.getString("busType")
            ?: doc.getString("bus_type")
            ?: "Karnataka State Transit"
        val capacity = (doc.getLong("seatingCapacity")
            ?: doc.getLong("capacity")
            ?: 45L).toInt()
        val depot = doc.getString("depot")
            ?: doc.getString("assignedDepot")
            ?: "Central Depot"
        val isActive = doc.getBoolean("isActive")
            ?: doc.getBoolean("active")
            ?: true
        val assignedRouteId = doc.getString("assignedRouteId")
            ?: doc.getString("routeId")
            ?: ""
        val scheduledTripId = doc.getString("scheduledTripId")
            ?: doc.getString("tripId")
            ?: ""
        val currentStatus = doc.getString("currentStatus")
            ?: doc.getString("status")
            ?: "Active - Ready for Shift"
        val departureBay = doc.getString("departureBay")
            ?: doc.getString("bay")
            ?: "Platform Bay 1"

        return Bus(
            id = doc.id,
            busNumber = busNumber,
            busType = busType,
            seatingCapacity = capacity,
            depot = depot,
            isActive = isActive,
            assignedRouteId = assignedRouteId,
            scheduledTripId = scheduledTripId,
            currentStatus = currentStatus,
            departureBay = departureBay
        )
    }

    /**
     * Loads all scheduled trips for a bus from Firestore "trips" collection, pairing each trip
     * with its route from "routes". If no documents exist in "trips", falls back to the bus's
     * assigned route from "routes". Never invents routes, stops, or times.
     */
    suspend fun fetchScheduledTripsForBus(bus: Bus, driverId: String): Result<List<TripOption>> {
        return try {
            val tripDocs = findTripDocumentsForBus(bus)
            val routeCache = mutableMapOf<String, Pair<BusRoute?, String?>>()

            suspend fun resolveRoute(routeId: String): Pair<BusRoute?, String?> {
                if (routeId.isBlank()) {
                    return null to "No route is assigned to Bus ${bus.busNumber}. Please contact the admin."
                }
                return routeCache.getOrPut(routeId) {
                    val doc = firestore.collection("routes").document(routeId).get().await()
                    if (!doc.exists()) {
                        null to "Route \"$routeId\" was not found. Please contact the admin."
                    } else {
                        parseRouteFromDocument(doc)
                    }
                }
            }

            if (tripDocs.isNotEmpty()) {
                val options = tripDocs.map { doc ->
                    val routeId = doc.getString("routeId")
                        ?: doc.getString("assignedRouteId")
                        ?: bus.assignedRouteId
                    val departureTime = doc.getString("scheduledStartTime")
                        ?: doc.getString("departureTime")
                        ?: doc.getString("startTime")
                        ?: doc.getString("departure")
                        ?: doc.getString("time")
                        ?: ""
                    val trip = Trip(
                        id = doc.id,
                        tripCode = doc.getString("tripCode") ?: doc.getString("code") ?: doc.id,
                        busId = bus.id,
                        driverId = driverId,
                        routeId = routeId,
                        scheduledStartTime = departureTime,
                        scheduledEndTime = doc.getString("scheduledEndTime")
                            ?: doc.getString("arrivalTime")
                            ?: doc.getString("endTime")
                            ?: "",
                        status = doc.getString("status") ?: "SCHEDULED",
                        isSharingLocation = doc.getBoolean("isSharingLocation") ?: false,
                        currentStopIndex = (doc.getLong("currentStopIndex") ?: 0L).toInt(),
                        departureBay = doc.getString("departureBay") ?: bus.departureBay
                    )
                    val (route, routeErr) = resolveRoute(routeId)
                    val finalRoute = route ?: doc.getString("routeName")?.takeIf { it.isNotBlank() }?.let { fallbackName ->
                        BusRoute(id = routeId, routeName = fallbackName)
                    }
                    TripOption(
                        trip = trip,
                        route = finalRoute,
                        routeError = routeErr
                    )
                }.sortedBy { it.trip.scheduledStartTime }

                if (options.size == 1) {
                    _tripsState.update { it + (bus.id to options.first().trip) }
                }
                return Result.success(options)
            }

            // No documents in "trips" for this bus: fall back to single assigned route
            val routeResult = fetchRouteForBus(bus)
            routeResult.fold(
                onSuccess = { route ->
                    val sessionTrip = Trip(
                        id = bus.scheduledTripId.ifBlank { "trip_${bus.id}" },
                        tripCode = bus.scheduledTripId.ifBlank { "trip_${bus.id}" },
                        busId = bus.id,
                        driverId = driverId,
                        routeId = route.id,
                        scheduledStartTime = "",
                        scheduledEndTime = "",
                        status = "SCHEDULED",
                        isSharingLocation = false,
                        currentStopIndex = 0,
                        departureBay = bus.departureBay
                    )
                    _tripsState.update { it + (bus.id to sessionTrip) }
                    Result.success(listOf(TripOption(trip = sessionTrip, route = route, routeError = null)))
                },
                onFailure = { error ->
                    Result.failure(error)
                }
            )
        } catch (e: FirebaseNetworkException) {
            Result.failure(Exception("No internet connection"))
        } catch (e: Exception) {
            val msg = if (
                e.message?.contains("network", ignoreCase = true) == true ||
                e.message?.contains("offline", ignoreCase = true) == true ||
                e.message?.contains("unable to resolve host", ignoreCase = true) == true
            ) {
                "No internet connection"
            } else {
                "Could not load trips for Bus ${bus.busNumber}. Please contact the admin."
            }
            Result.failure(Exception(msg))
        }
    }

    private suspend fun findTripDocumentsForBus(bus: Bus): List<DocumentSnapshot> {
        val tripsCollection = firestore.collection("trips")
        val found = LinkedHashMap<String, DocumentSnapshot>()

        if (bus.scheduledTripId.isNotBlank()) {
            val direct = tripsCollection.document(bus.scheduledTripId).get().await()
            if (direct.exists()) {
                found[direct.id] = direct
            }
        }

        val queries = mutableListOf(
            tripsCollection.whereEqualTo("busId", bus.id)
        )
        if (bus.busNumber.isNotBlank() && bus.busNumber != bus.id) {
            queries.add(tripsCollection.whereEqualTo("busId", bus.busNumber))
            queries.add(tripsCollection.whereEqualTo("busNumber", bus.busNumber))
        }

        for (query in queries) {
            val snapshot = query.get().await()
            for (doc in snapshot.documents) {
                val status = doc.getString("status")?.trim()?.uppercase() ?: ""
                if (status != "CANCELLED" && status != "CANCELED") {
                    found[doc.id] = doc
                }
            }
        }

        return found.values.toList()
    }

    private suspend fun parseRouteFromDocument(routeDoc: DocumentSnapshot): Pair<BusRoute?, String?> {
        val routeCode = routeDoc.getString("routeCode")
            ?: routeDoc.getString("code")
            ?: ""
        val routeName = routeDoc.getString("routeName")
            ?: routeDoc.getString("name")
            ?: routeDoc.getString("title")
            ?: routeDoc.id
        val origin = routeDoc.getString("origin") ?: ""
        val dest = routeDoc.getString("destination") ?: ""
        val dist = routeDoc.getDouble("totalDistanceKm") ?: 0.0
        val duration = (routeDoc.getLong("estimatedDurationMinutes") ?: 0L).toInt()

        val stops = parseStopsFromRoute(routeDoc)
        if (stops.isEmpty()) {
            return null to "No stops found for route \"$routeName\". Please contact the admin."
        }

        return BusRoute(
            id = routeDoc.id,
            routeCode = routeCode,
            routeName = routeName,
            origin = origin,
            destination = dest,
            totalDistanceKm = dist,
            estimatedDurationMinutes = duration,
            stops = stops
        ) to null
    }

    /**
     * Loads the route and ordered stops from Firestore "routes" collection.
     * Never invents route or stop data; returns Result.failure with an admin-contact
     * message if the route or its stops are missing.
     */
    suspend fun fetchRouteForBus(bus: Bus): Result<BusRoute> {
        return try {
            val routeDoc = findRouteDocument(bus)
                ?: return Result.failure(
                    Exception("No route is assigned to Bus ${bus.busNumber}. Please contact the admin.")
                )

            val (route, errorMsg) = parseRouteFromDocument(routeDoc)
            if (route == null) {
                return Result.failure(Exception(errorMsg ?: "No stops found. Please contact the admin."))
            }

            Result.success(route)
        } catch (e: FirebaseNetworkException) {
            Result.failure(Exception("No internet connection"))
        } catch (e: Exception) {
            val msg = if (
                e.message?.contains("network", ignoreCase = true) == true ||
                e.message?.contains("offline", ignoreCase = true) == true ||
                e.message?.contains("unable to resolve host", ignoreCase = true) == true
            ) {
                "No internet connection"
            } else {
                "Could not load route stops. Please contact the admin."
            }
            Result.failure(Exception(msg))
        }
    }

    private suspend fun findRouteDocument(bus: Bus): DocumentSnapshot? {
        val routesCollection = firestore.collection("routes")

        if (bus.assignedRouteId.isNotBlank()) {
            val directDoc = routesCollection.document(bus.assignedRouteId).get().await()
            if (directDoc.exists()) return directDoc
        }

        // Check if scheduled trip references a routeId
        val tripRouteId = findRouteIdFromTrips(bus)
        if (!tripRouteId.isNullOrBlank()) {
            val doc = routesCollection.document(tripRouteId).get().await()
            if (doc.exists()) return doc
        }

        // Fallback queries by bus reference on routes collection
        val queries = listOf(
            routesCollection.whereEqualTo("busId", bus.id),
            routesCollection.whereEqualTo("assignedBusId", bus.id),
            routesCollection.whereEqualTo("busNumber", bus.busNumber)
        )
        for (query in queries) {
            val snapshot = query.limit(1).get().await()
            if (!snapshot.isEmpty) {
                return snapshot.documents.first()
            }
        }
        return null
    }

    private suspend fun findRouteIdFromTrips(bus: Bus): String? {
        val tripsCollection = firestore.collection("trips")
        if (bus.scheduledTripId.isNotBlank()) {
            val doc = tripsCollection.document(bus.scheduledTripId).get().await()
            if (doc.exists()) {
                return doc.getString("routeId") ?: doc.getString("assignedRouteId")
            }
        }
        val byBusId = tripsCollection.whereEqualTo("busId", bus.id).limit(1).get().await()
        if (!byBusId.isEmpty) {
            val doc = byBusId.documents.first()
            return doc.getString("routeId") ?: doc.getString("assignedRouteId")
        }
        return null
    }

    private suspend fun parseStopsFromRoute(routeDoc: DocumentSnapshot): List<RouteStop> {
        val rawStops = routeDoc.get("stops") as? List<*>
        val embeddedStops = rawStops?.mapIndexedNotNull { index, item ->
            val map = item as? Map<*, *> ?: return@mapIndexedNotNull null
            parseStopFromMap(map, index, fallbackId = "stop_$index")
        }.orEmpty()

        if (embeddedStops.isNotEmpty()) {
            return embeddedStops.sortedBy { it.sequenceNumber }
        }

        // Fallback: check routes/{routeId}/stops subcollection
        val subSnapshot = routeDoc.reference.collection("stops").get().await()
        if (subSnapshot.isEmpty) return emptyList()

        return subSnapshot.documents.mapIndexed { index, stopDoc ->
            val data = stopDoc.data ?: emptyMap<String, Any?>()
            parseStopFromMap(data, index, fallbackId = stopDoc.id)
        }.sortedBy { it.sequenceNumber }
    }

    private fun parseStopFromMap(
        map: Map<*, *>,
        index: Int,
        fallbackId: String
    ): RouteStop {
        val geoPoint = (map["location"] as? com.google.firebase.firestore.GeoPoint)
            ?: (map["coordinates"] as? com.google.firebase.firestore.GeoPoint)
            ?: (map["geoPoint"] as? com.google.firebase.firestore.GeoPoint)
            ?: (map["position"] as? com.google.firebase.firestore.GeoPoint)

        val lat = extractCoordinate(map["latitude"])
            ?: extractCoordinate(map["lat"])
            ?: geoPoint?.latitude
        val lon = extractCoordinate(map["longitude"])
            ?: extractCoordinate(map["lng"])
            ?: extractCoordinate(map["lon"])
            ?: geoPoint?.longitude

        val sequence = (map["sequenceNumber"] as? Number)?.toInt()
            ?: (map["order"] as? Number)?.toInt()
            ?: (map["stopOrder"] as? Number)?.toInt()
            ?: (map["sequence"] as? Number)?.toInt()
            ?: (map["index"] as? Number)?.toInt()
            ?: (index + 1)

        val stopName = (map["name"] as? String)?.takeIf { it.isNotBlank() }
            ?: (map["stopName"] as? String)?.takeIf { it.isNotBlank() }
            ?: (map["title"] as? String)?.takeIf { it.isNotBlank() }
            ?: "Stop $sequence"

        return RouteStop(
            stopId = (map["stopId"] as? String)?.takeIf { it.isNotBlank() }
                ?: (map["id"] as? String)?.takeIf { it.isNotBlank() }
                ?: fallbackId,
            sequenceNumber = sequence,
            stopName = stopName,
            latitude = lat,
            longitude = lon,
            stopType = (map["stopType"] as? String) ?: "REGULAR",
            scheduledOffsetMinutes = (map["scheduledOffsetMinutes"] as? Number)?.toInt() ?: 0,
            landmark = (map["landmark"] as? String) ?: "",
            platformInfo = (map["platformInfo"] as? String) ?: ""
        )
    }

    private fun extractCoordinate(value: Any?): Double? {
        return when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull()
            else -> null
        }
    }

    /**
     * Loads the scheduled trip for a bus from Firestore "trips" collection if present,
     * or prepares a trip record linked to the real bus & route IDs.
     */
    suspend fun fetchTripForBus(
        bus: Bus,
        driverId: String,
        routeId: String = bus.assignedRouteId
    ): Trip {
        _tripsState.value[bus.id]?.let { existing ->
            if (existing.routeId == routeId || routeId.isBlank()) return existing
        }

        try {
            val doc: DocumentSnapshot? = if (bus.scheduledTripId.isNotBlank()) {
                val direct = firestore.collection("trips").document(bus.scheduledTripId).get().await()
                if (direct.exists()) direct else null
            } else {
                val query = firestore.collection("trips").whereEqualTo("busId", bus.id).limit(1).get().await()
                if (!query.isEmpty) query.documents.first() else null
            }

            if (doc != null && doc.exists()) {
                val trip = Trip(
                    id = doc.id,
                    tripCode = doc.getString("tripCode") ?: doc.id,
                    busId = bus.id,
                    driverId = driverId,
                    routeId = routeId.ifBlank { doc.getString("routeId") ?: bus.assignedRouteId },
                    scheduledStartTime = doc.getString("scheduledStartTime") ?: "",
                    scheduledEndTime = doc.getString("scheduledEndTime") ?: "",
                    status = doc.getString("status") ?: "SCHEDULED",
                    isSharingLocation = doc.getBoolean("isSharingLocation") ?: false,
                    currentStopIndex = (doc.getLong("currentStopIndex") ?: 0L).toInt(),
                    departureBay = doc.getString("departureBay") ?: bus.departureBay
                )
                _tripsState.update { it + (bus.id to trip) }
                return trip
            }
        } catch (_: Exception) {
            // Fall through to trip wrapper referencing real bus & route
        }

        val sessionTrip = Trip(
            id = bus.scheduledTripId.ifBlank { "trip_${bus.id}" },
            tripCode = bus.scheduledTripId.ifBlank { "trip_${bus.id}" },
            busId = bus.id,
            driverId = driverId,
            routeId = routeId.ifBlank { bus.assignedRouteId },
            scheduledStartTime = "",
            scheduledEndTime = "",
            status = "SCHEDULED",
            isSharingLocation = false,
            currentStopIndex = 0,
            departureBay = bus.departureBay
        )
        _tripsState.update { it + (bus.id to sessionTrip) }
        return sessionTrip
    }

    fun setSelectedTrip(busId: String, trip: Trip) {
        _tripsState.update { it + (busId to trip) }
    }

    suspend fun startTrip(tripId: String, busId: String, driverId: String) {
        _tripsState.update { current ->
            val trip = current[busId] ?: return@update current
            val updated = trip.copy(
                status = "IN_PROGRESS",
                isSharingLocation = true,
                driverId = driverId,
                currentStopIndex = 0
            )
            current + (busId to updated)
        }

        try {
            firestore.collection("trips").document(tripId).update(
                mapOf(
                    "status" to "IN_PROGRESS",
                    "isSharingLocation" to true,
                    "driverId" to driverId,
                    "currentStopIndex" to 0
                )
            ).await()
        } catch (_: Exception) {
            // Document may not exist in remote Firestore yet; local state handles execution
        }
    }

    suspend fun endTrip(tripId: String, busId: String) {
        _tripsState.update { current ->
            val trip = current[busId] ?: return@update current
            val updated = trip.copy(
                status = "COMPLETED",
                isSharingLocation = false
            )
            current + (busId to updated)
        }

        try {
            firestore.collection("trips").document(tripId).update(
                mapOf(
                    "status" to "COMPLETED",
                    "isSharingLocation" to false
                )
            ).await()
        } catch (_: Exception) {
            // Local state preserved
        }
    }

    fun getActiveTripForBus(busId: String): Trip? {
        return _tripsState.value[busId]
    }
}
