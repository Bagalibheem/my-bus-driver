package com.example.location

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

data class LocationPoint(
    val latitude: Double,
    val longitude: Double
)

object DeviceLocationFetcher {
    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): LocationPoint? {
        val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
        val cts = CancellationTokenSource()
        return try {
            withTimeoutOrNull(10_000L) {
                val request = CurrentLocationRequest.Builder()
                    .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                    .setDurationMillis(8_000L)
                    .setMaxUpdateAgeMillis(30_000L)
                    .build()
                val freshLocation = try {
                    client.getCurrentLocation(request, cts.token).await()
                } catch (_: Exception) {
                    null
                }
                val location = freshLocation ?: try {
                    client.lastLocation.await()
                } catch (_: Exception) {
                    null
                }
                location?.let { LocationPoint(it.latitude, it.longitude) }
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            cts.cancel()
        }
    }
}
