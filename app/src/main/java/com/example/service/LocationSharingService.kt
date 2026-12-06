package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.DriverSessionStore
import com.example.location.StopDetectionResult
import com.example.location.StopDetector
import com.example.model.RouteStop
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground Service running during active bus trips to share the phone's GPS
 * every 10 seconds with Firebase Realtime Database at liveLocations/{busId}
 * along with automatic stop detection.
 */
class LocationSharingService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null

    private var currentBusId: String = ""
    private var currentTripId: String = ""
    private var currentRouteId: String = ""
    private var currentDriverId: String = ""

    private var stopDetector: StopDetector? = null
    private var lastAndroidLocation: Location? = null
    @Volatile
    private var lastWriteTimestampMs: Long = 0L

    private var heartbeatJob: Job? = null
    private var autoStopJob: Job? = null

    companion object {
        private const val TAG = "LocationSharingService"
        private const val CHANNEL_ID = "my_bus_location_sharing_channel"
        private const val NOTIFICATION_ID = 1001
        private const val AUTO_STOP_DELAY_SECONDS = 5L * 60L // 5 minutes
        private const val UPDATE_INTERVAL_MS = 10_000L

        const val ACTION_START = "com.example.service.ACTION_START"
        const val ACTION_STOP = "com.example.service.ACTION_STOP"

        const val EXTRA_BUS_ID = "extra_bus_id"
        const val EXTRA_TRIP_ID = "extra_trip_id"
        const val EXTRA_ROUTE_ID = "extra_route_id"
        const val EXTRA_DRIVER_ID = "extra_driver_id"
        const val EXTRA_STOP_NAMES = "extra_stop_names"
        const val EXTRA_STOP_LATS = "extra_stop_lats"
        const val EXTRA_STOP_LONS = "extra_stop_lons"

        const val RTDB_URL = "https://my-bus-77655-default-rtdb.asia-southeast1.firebasedatabase.app"

        private val _isServiceRunning = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

        private val _lastLocationState = MutableStateFlow<LocationUpdate?>(null)
        val lastLocationState: StateFlow<LocationUpdate?> = _lastLocationState.asStateFlow()

        private val _networkErrorState = MutableStateFlow<String?>(null)
        val networkErrorState: StateFlow<String?> = _networkErrorState.asStateFlow()

        private val _stopDetectionState = MutableStateFlow<StopDetectionResult?>(null)
        val stopDetectionState: StateFlow<StopDetectionResult?> = _stopDetectionState.asStateFlow()

        private val _autoStopRemainingSeconds = MutableStateFlow<Long?>(null)
        val autoStopRemainingSeconds: StateFlow<Long?> = _autoStopRemainingSeconds.asStateFlow()

        private val _tripAutoCompletedEvent = MutableStateFlow(false)
        val tripAutoCompletedEvent: StateFlow<Boolean> = _tripAutoCompletedEvent.asStateFlow()

        fun startService(
            context: Context,
            busId: String,
            tripId: String,
            routeId: String,
            driverId: String,
            stops: List<RouteStop>
        ) {
            val stopNames = ArrayList<String>(stops.size)
            val stopLats = DoubleArray(stops.size)
            val stopLons = DoubleArray(stops.size)
            stops.forEachIndexed { idx, stop ->
                stopNames.add(stop.stopName)
                stopLats[idx] = stop.latitude ?: Double.NaN
                stopLons[idx] = stop.longitude ?: Double.NaN
            }

            val intent = Intent(context, LocationSharingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_BUS_ID, busId)
                putExtra(EXTRA_TRIP_ID, tripId)
                putExtra(EXTRA_ROUTE_ID, routeId)
                putExtra(EXTRA_DRIVER_ID, driverId)
                putStringArrayListExtra(EXTRA_STOP_NAMES, stopNames)
                putExtra(EXTRA_STOP_LATS, stopLats)
                putExtra(EXTRA_STOP_LONS, stopLons)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, LocationSharingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    data class LocationUpdate(
        val latitude: Double,
        val longitude: Double,
        val speed: Float,
        val accuracy: Float,
        val timestamp: Long
    )

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val busId = intent.getStringExtra(EXTRA_BUS_ID) ?: ""
                val tripId = intent.getStringExtra(EXTRA_TRIP_ID) ?: ""
                val routeId = intent.getStringExtra(EXTRA_ROUTE_ID) ?: ""
                val driverId = intent.getStringExtra(EXTRA_DRIVER_ID) ?: ""

                val stops = extractStopsFromIntent(intent)
                stopDetector = if (stops.isNotEmpty()) StopDetector(stops) else null

                currentBusId = busId
                currentTripId = tripId
                currentRouteId = routeId
                currentDriverId = driverId
                lastAndroidLocation = null
                lastWriteTimestampMs = 0L

                autoStopJob?.cancel()
                autoStopJob = null
                heartbeatJob?.cancel()
                heartbeatJob = null

                _stopDetectionState.value = null
                _autoStopRemainingSeconds.value = null
                _tripAutoCompletedEvent.value = false
                _lastLocationState.value = null
                _networkErrorState.value = null

                val notification = buildForegroundNotification(busId)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }

                _isServiceRunning.value = true
                startLocationUpdates()
                startHeartbeatLoop()
            }
            ACTION_STOP -> {
                stopLocationSharing()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun extractStopsFromIntent(intent: Intent): List<RouteStop> {
        val names = intent.getStringArrayListExtra(EXTRA_STOP_NAMES) ?: return emptyList()
        val lats = intent.getDoubleArrayExtra(EXTRA_STOP_LATS) ?: return emptyList()
        val lons = intent.getDoubleArrayExtra(EXTRA_STOP_LONS) ?: return emptyList()
        if (names.size != lats.size || names.size != lons.size) return emptyList()

        return names.indices.map { i ->
            RouteStop(
                stopId = "stop_${i + 1}",
                sequenceNumber = i + 1,
                stopName = names[i],
                latitude = lats[i].takeIf { !it.isNaN() },
                longitude = lons[i].takeIf { !it.isNaN() }
            )
        }
    }

    private fun startLocationUpdates() {
        try {
            val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_INTERVAL_MS)
                .setMinUpdateIntervalMillis(UPDATE_INTERVAL_MS)
                .setMaxUpdateDelayMillis(12_000L)
                .build()

            locationCallback?.let {
                fusedLocationClient.removeLocationUpdates(it)
            }

            locationCallback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    val location = result.lastLocation ?: return
                    handleNewLocation(location)
                }
            }

            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback as LocationCallback,
                Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permission missing", e)
            _networkErrorState.value = "Location permission is required to share GPS coordinates."
        } catch (e: Exception) {
            Log.e(TAG, "Failed to request location updates", e)
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (isActive && _isServiceRunning.value) {
                delay(UPDATE_INTERVAL_MS)
                val location = lastAndroidLocation ?: continue
                val elapsed = System.currentTimeMillis() - lastWriteTimestampMs
                if (elapsed >= UPDATE_INTERVAL_MS - 500L && currentBusId.isNotBlank()) {
                    if (!isNetworkAvailable()) {
                        val errorMsg = "No internet connection. Retrying location broadcast..."
                        Log.w(TAG, errorMsg)
                        _networkErrorState.value = errorMsg
                    } else {
                        val detection = _stopDetectionState.value
                        sendLocationToFirebase(
                            busId = currentBusId,
                            tripId = currentTripId,
                            routeId = currentRouteId,
                            driverId = currentDriverId,
                            location = location,
                            detection = detection
                        )
                    }
                }
            }
        }
    }

    private fun handleNewLocation(location: Location) {
        lastAndroidLocation = location

        val update = LocationUpdate(
            latitude = location.latitude,
            longitude = location.longitude,
            speed = if (location.hasSpeed()) location.speed else 0f,
            accuracy = if (location.hasAccuracy()) location.accuracy else 0f,
            timestamp = System.currentTimeMillis()
        )
        _lastLocationState.value = update

        val detection = stopDetector?.updateLocation(location.latitude, location.longitude)
        if (detection != null) {
            _stopDetectionState.value = detection
            if (detection.isTripComplete && autoStopJob == null) {
                startAutoStopCountdown()
            }
        }

        if (!isNetworkAvailable()) {
            val errorMsg = "No internet connection. Retrying location broadcast..."
            Log.w(TAG, errorMsg)
            _networkErrorState.value = errorMsg
            return
        }

        if (currentBusId.isNotBlank()) {
            serviceScope.launch {
                sendLocationToFirebase(
                    busId = currentBusId,
                    tripId = currentTripId,
                    routeId = currentRouteId,
                    driverId = currentDriverId,
                    location = location,
                    detection = detection
                )
            }
        }
    }

    private fun startAutoStopCountdown() {
        Log.i(TAG, "Bus reached final stop. Auto-stopping location sharing in 5 minutes.")
        autoStopJob = serviceScope.launch {
            var remaining = AUTO_STOP_DELAY_SECONDS
            while (remaining > 0 && isActive && _isServiceRunning.value) {
                _autoStopRemainingSeconds.value = remaining
                delay(1000L)
                remaining--
            }
            if (isActive && _isServiceRunning.value) {
                _autoStopRemainingSeconds.value = 0L
                _tripAutoCompletedEvent.value = true
                DriverSessionStore(applicationContext).clearActiveTrip()
                Log.i(TAG, "5 minutes elapsed at final stop. Stopping location sharing automatically.")
                stopLocationSharing()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun sendLocationToFirebase(
        busId: String,
        tripId: String,
        routeId: String,
        driverId: String,
        location: Location,
        detection: StopDetectionResult?
    ) {
        try {
            lastWriteTimestampMs = System.currentTimeMillis()
            Log.d(TAG, "Connecting to Firebase Realtime Database with URL: $RTDB_URL for bus: $busId")
            val database = FirebaseDatabase.getInstance(RTDB_URL)
            val ref = database.getReference("liveLocations").child(busId)

            val payload = hashMapOf<String, Any>(
                "tripId" to tripId,
                "routeId" to routeId,
                "driverId" to driverId,
                "latitude" to location.latitude,
                "longitude" to location.longitude,
                "speed" to (if (location.hasSpeed()) location.speed else 0.0),
                "accuracy" to (if (location.hasAccuracy()) location.accuracy else 0.0),
                "status" to (detection?.status ?: StopDetector.STATUS_BETWEEN_STOPS),
                "currentStopIndex" to (detection?.currentStopIndex ?: 0),
                "currentStopName" to (detection?.currentStopName ?: ""),
                "nextStopIndex" to (detection?.nextStopIndex ?: -1),
                "nextStopName" to (detection?.nextStopName ?: ""),
                "isActive" to true,
                "updatedAt" to ServerValue.TIMESTAMP
            )

            ref.setValue(payload)
                .addOnSuccessListener {
                    _networkErrorState.value = null
                    Log.i(
                        TAG,
                        "Location write succeeded for bus '$busId' [${detection?.status}: ${detection?.currentStopName}] at (${location.latitude}, ${location.longitude}) in $RTDB_URL"
                    )
                }
                .addOnFailureListener { exception ->
                    val failureMessage = "Location write failed for bus '$busId': ${exception.localizedMessage ?: exception.message ?: "Unknown error"}"
                    Log.e(TAG, failureMessage, exception)

                    _networkErrorState.value = if (!isNetworkAvailable()) {
                        "No internet connection"
                    } else {
                        "Failed to update location in database: ${exception.localizedMessage ?: "Write rejected"}"
                    }
                }
        } catch (e: Exception) {
            val errorMessage = "Error accessing Firebase Realtime Database ($RTDB_URL): ${e.localizedMessage ?: e.message ?: "Database error"}"
            Log.e(TAG, errorMessage, e)

            _networkErrorState.value = if (!isNetworkAvailable()) {
                "No internet connection"
            } else {
                "Database error: ${e.localizedMessage ?: "Cannot connect to Realtime Database"}"
            }
        }
    }

    private fun stopLocationSharing() {
        _isServiceRunning.value = false
        heartbeatJob?.cancel()
        heartbeatJob = null
        autoStopJob?.cancel()
        autoStopJob = null
        _autoStopRemainingSeconds.value = null

        locationCallback?.let {
            try {
                fusedLocationClient.removeLocationUpdates(it)
            } catch (e: Exception) {
                Log.e(TAG, "Error removing location updates", e)
            }
        }
        locationCallback = null

        if (currentBusId.isNotBlank()) {
            val busIdToClose = currentBusId
            currentBusId = ""
            serviceScope.launch {
                try {
                    Log.d(TAG, "Marking bus $busIdToClose as inactive in RTDB: $RTDB_URL")
                    val ref = FirebaseDatabase.getInstance(RTDB_URL).getReference("liveLocations").child(busIdToClose)
                    val inactivePayload = hashMapOf<String, Any>(
                        "isActive" to false,
                        "updatedAt" to ServerValue.TIMESTAMP
                    )
                    ref.updateChildren(inactivePayload)
                        .addOnSuccessListener {
                            Log.i(TAG, "Bus $busIdToClose successfully marked inactive in RTDB")
                        }
                        .addOnFailureListener { e ->
                            Log.e(TAG, "Failed to mark bus $busIdToClose inactive in RTDB: ${e.message}", e)
                        }
                } catch (e: Exception) {
                    Log.e(TAG, "Error marking location inactive in Realtime Database ($RTDB_URL)", e)
                }
            }
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val activeNetwork = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "My Bus Location Service"
            val descriptionText = "Displays status while sharing real-time GPS location with passengers"
            val importance = NotificationManager.IMPORTANCE_LOW
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                setShowBadge(false)
            }
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundNotification(busId: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("My Bus is sharing location")
            .setContentText("Bus $busId • Updating GPS every 10 seconds")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onDestroy() {
        stopLocationSharing()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
