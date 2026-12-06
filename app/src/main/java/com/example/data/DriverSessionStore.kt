package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.RouteStop
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists driver session state on the device using SharedPreferences:
 * 1. Last used bus ID paired with the signed-in driver's ID.
 * 2. Active trip details so the app can resume directly onto Trip in Progress
 *    and continue sharing location for the same bus after closing/reopening.
 */
class DriverSessionStore(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    data class ActiveTripSession(
        val driverId: String,
        val busId: String,
        val busNumber: String,
        val busType: String,
        val depot: String,
        val assignedRouteId: String,
        val scheduledTripId: String,
        val departureBay: String,
        val tripId: String,
        val tripCode: String,
        val routeId: String,
        val routeName: String,
        val stops: List<RouteStop>
    )

    fun saveLastUsedBus(driverId: String, busId: String) {
        val cleanDriverId = driverId.trim().lowercase()
        val cleanBusId = busId.trim()
        if (cleanDriverId.isBlank() || cleanBusId.isBlank()) return

        prefs.edit()
            .putString(KEY_LAST_BUS_DRIVER_ID, cleanDriverId)
            .putString(KEY_LAST_BUS_ID, cleanBusId)
            .apply()
    }

    fun getLastUsedBusId(driverId: String): String? {
        val cleanDriverId = driverId.trim().lowercase()
        if (cleanDriverId.isBlank()) return null

        val savedDriverId = prefs.getString(KEY_LAST_BUS_DRIVER_ID, null)?.trim()?.lowercase()
        val savedBusId = prefs.getString(KEY_LAST_BUS_ID, null)?.trim()
        return if (savedDriverId == cleanDriverId && !savedBusId.isNullOrBlank()) {
            savedBusId
        } else {
            null
        }
    }

    fun clearLastUsedBus() {
        prefs.edit()
            .remove(KEY_LAST_BUS_DRIVER_ID)
            .remove(KEY_LAST_BUS_ID)
            .apply()
    }

    fun saveActiveTrip(session: ActiveTripSession) {
        val cleanDriverId = session.driverId.trim().lowercase()
        if (cleanDriverId.isBlank() || session.busId.isBlank()) return

        prefs.edit()
            .putBoolean(KEY_ACTIVE_TRIP_FLAG, true)
            .putString(KEY_ACTIVE_DRIVER_ID, cleanDriverId)
            .putString(KEY_ACTIVE_BUS_ID, session.busId)
            .putString(KEY_ACTIVE_BUS_NUMBER, session.busNumber)
            .putString(KEY_ACTIVE_BUS_TYPE, session.busType)
            .putString(KEY_ACTIVE_DEPOT, session.depot)
            .putString(KEY_ACTIVE_ASSIGNED_ROUTE_ID, session.assignedRouteId)
            .putString(KEY_ACTIVE_SCHEDULED_TRIP_ID, session.scheduledTripId)
            .putString(KEY_ACTIVE_DEPARTURE_BAY, session.departureBay)
            .putString(KEY_ACTIVE_TRIP_ID, session.tripId)
            .putString(KEY_ACTIVE_TRIP_CODE, session.tripCode)
            .putString(KEY_ACTIVE_ROUTE_ID, session.routeId)
            .putString(KEY_ACTIVE_ROUTE_NAME, session.routeName)
            .putString(KEY_ACTIVE_STOPS_JSON, encodeStops(session.stops))
            .apply()
    }

    fun getActiveTrip(driverId: String): ActiveTripSession? {
        if (!prefs.getBoolean(KEY_ACTIVE_TRIP_FLAG, false)) return null

        val cleanDriverId = driverId.trim().lowercase()
        val savedDriverId = prefs.getString(KEY_ACTIVE_DRIVER_ID, null)?.trim()?.lowercase()
        if (cleanDriverId.isBlank() || savedDriverId != cleanDriverId) return null

        val busId = prefs.getString(KEY_ACTIVE_BUS_ID, null) ?: return null
        val busNumber = prefs.getString(KEY_ACTIVE_BUS_NUMBER, null) ?: busId
        val tripId = prefs.getString(KEY_ACTIVE_TRIP_ID, null) ?: return null
        val routeId = prefs.getString(KEY_ACTIVE_ROUTE_ID, null) ?: ""
        val routeName = prefs.getString(KEY_ACTIVE_ROUTE_NAME, null) ?: ""
        val stopsJson = prefs.getString(KEY_ACTIVE_STOPS_JSON, null) ?: "[]"

        return ActiveTripSession(
            driverId = savedDriverId,
            busId = busId,
            busNumber = busNumber,
            busType = prefs.getString(KEY_ACTIVE_BUS_TYPE, "") ?: "",
            depot = prefs.getString(KEY_ACTIVE_DEPOT, "") ?: "",
            assignedRouteId = prefs.getString(KEY_ACTIVE_ASSIGNED_ROUTE_ID, "") ?: routeId,
            scheduledTripId = prefs.getString(KEY_ACTIVE_SCHEDULED_TRIP_ID, "") ?: tripId,
            departureBay = prefs.getString(KEY_ACTIVE_DEPARTURE_BAY, "") ?: "",
            tripId = tripId,
            tripCode = prefs.getString(KEY_ACTIVE_TRIP_CODE, tripId) ?: tripId,
            routeId = routeId,
            routeName = routeName,
            stops = decodeStops(stopsJson)
        )
    }

    fun clearActiveTrip() {
        prefs.edit()
            .putBoolean(KEY_ACTIVE_TRIP_FLAG, false)
            .remove(KEY_ACTIVE_DRIVER_ID)
            .remove(KEY_ACTIVE_BUS_ID)
            .remove(KEY_ACTIVE_BUS_NUMBER)
            .remove(KEY_ACTIVE_BUS_TYPE)
            .remove(KEY_ACTIVE_DEPOT)
            .remove(KEY_ACTIVE_ASSIGNED_ROUTE_ID)
            .remove(KEY_ACTIVE_SCHEDULED_TRIP_ID)
            .remove(KEY_ACTIVE_DEPARTURE_BAY)
            .remove(KEY_ACTIVE_TRIP_ID)
            .remove(KEY_ACTIVE_TRIP_CODE)
            .remove(KEY_ACTIVE_ROUTE_ID)
            .remove(KEY_ACTIVE_ROUTE_NAME)
            .remove(KEY_ACTIVE_STOPS_JSON)
            .apply()
    }

    fun clearAllOnLogout() {
        clearLastUsedBus()
        clearActiveTrip()
    }

    private fun encodeStops(stops: List<RouteStop>): String {
        val array = JSONArray()
        stops.forEach { stop ->
            val obj = JSONObject()
            obj.put("stopId", stop.stopId)
            obj.put("sequenceNumber", stop.sequenceNumber)
            obj.put("stopName", stop.stopName)
            stop.latitude?.let { obj.put("latitude", it) }
            stop.longitude?.let { obj.put("longitude", it) }
            array.put(obj)
        }
        return array.toString()
    }

    private fun decodeStops(json: String): List<RouteStop> {
        return try {
            val array = JSONArray(json)
            val result = mutableListOf<RouteStop>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val lat = if (obj.has("latitude") && !obj.isNull("latitude")) {
                    obj.getDouble("latitude")
                } else {
                    null
                }
                val lon = if (obj.has("longitude") && !obj.isNull("longitude")) {
                    obj.getDouble("longitude")
                } else {
                    null
                }
                result.add(
                    RouteStop(
                        stopId = obj.optString("stopId", "stop_${i + 1}"),
                        sequenceNumber = obj.optInt("sequenceNumber", i + 1),
                        stopName = obj.optString("stopName", "Stop ${i + 1}"),
                        latitude = lat,
                        longitude = lon
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val PREFS_NAME = "my_bus_driver_session"

        private const val KEY_LAST_BUS_DRIVER_ID = "last_bus_driver_id"
        private const val KEY_LAST_BUS_ID = "last_bus_id"

        private const val KEY_ACTIVE_TRIP_FLAG = "active_trip_flag"
        private const val KEY_ACTIVE_DRIVER_ID = "active_driver_id"
        private const val KEY_ACTIVE_BUS_ID = "active_bus_id"
        private const val KEY_ACTIVE_BUS_NUMBER = "active_bus_number"
        private const val KEY_ACTIVE_BUS_TYPE = "active_bus_type"
        private const val KEY_ACTIVE_DEPOT = "active_depot"
        private const val KEY_ACTIVE_ASSIGNED_ROUTE_ID = "active_assigned_route_id"
        private const val KEY_ACTIVE_SCHEDULED_TRIP_ID = "active_scheduled_trip_id"
        private const val KEY_ACTIVE_DEPARTURE_BAY = "active_departure_bay"
        private const val KEY_ACTIVE_TRIP_ID = "active_trip_id"
        private const val KEY_ACTIVE_TRIP_CODE = "active_trip_code"
        private const val KEY_ACTIVE_ROUTE_ID = "active_route_id"
        private const val KEY_ACTIVE_ROUTE_NAME = "active_route_name"
        private const val KEY_ACTIVE_STOPS_JSON = "active_stops_json"
    }
}
