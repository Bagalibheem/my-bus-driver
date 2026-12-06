package com.example.ui.viewmodel

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BusRepository
import com.example.data.DriverSessionStore
import com.example.location.DeviceLocationFetcher
import com.example.location.LocationPoint
import com.example.location.StopDetectionResult
import com.example.location.StopDetector
import com.example.model.Bus
import com.example.model.BusRoute
import com.example.model.Driver
import com.example.model.Trip
import com.example.service.LocationSharingService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DriverAppScreen {
    LOGIN,        // Screen 1: Driver ID and Password (Firebase Auth)
    CHOOSE_BUS,   // Screen 2: Active buses loaded from Firestore "buses" (with Last Used card)
    CHOOSE_TRIP,  // Screen 2b: Shown when selected bus has 2+ scheduled trips
    TRIP_PLAN,    // Screen 3: Bus number, route name, ordered stops & big Start trip button
    START_TRIP    // Screen 4: Simplified live driver screen with Sharing location, stop status & End trip
}

data class DriverUiState(
    val currentScreen: DriverAppScreen = DriverAppScreen.LOGIN,
    val isRestoringSession: Boolean = false,
    val loggedInDriver: Driver? = null,
    val driverIdInput: String = "",
    val passwordInput: String = "",
    val loginErrorMessage: String? = null,
    val isLoggingIn: Boolean = false,

    // Bus selection from Firestore "buses" collection
    val activeBuses: List<Bus> = emptyList(),
    val lastUsedBusId: String? = null,
    val busSearchQuery: String = "",
    val selectedBus: Bus? = null,
    val isLoadingBuses: Boolean = false,
    val busesErrorMessage: String? = null,

    // Trip plan & multi-trip selection
    val tripOptions: List<BusRepository.TripOption> = emptyList(),
    val selectedRoute: BusRoute? = null,
    val selectedTrip: Trip? = null,
    val isLoadingTripPlan: Boolean = false,
    val routeErrorMessage: String? = null,

    // Start trip 1km proximity check & location permission
    val isCheckingStartLocation: Boolean = false,
    val startLocationErrorMessage: String? = null,
    val isLocationPermissionGranted: Boolean = false,
    val showPermissionExplanationDialog: Boolean = false,
    val showEndTripConfirmation: Boolean = false,
    val showTripCompletedDialog: Boolean = false,
    val showLogoutWhileTripActiveDialog: Boolean = false,
    val tripElapsedSeconds: Int = 0,
    val isTripActive: Boolean = false,
    val isSharingLocation: Boolean = false,
    val lastLocationUpdate: LocationSharingService.LocationUpdate? = null,
    val stopDetection: StopDetectionResult? = null,
    val autoStopRemainingSeconds: Long? = null,
    val locationNetworkError: String? = null,
    val statusBannerMessage: String? = null
)

class DriverAppViewModel @JvmOverloads constructor(
    private val repository: BusRepository = BusRepository(),
    private val sessionStore: DriverSessionStore? = null,
    private val currentLocationProvider: suspend (Context) -> LocationPoint? = {
        DeviceLocationFetcher.getCurrentLocation(it)
    }
) : ViewModel() {

    companion object {
        const val NOT_NEAR_ROUTE_ERROR =
            "You are not near this route. Please start the trip when you are at or near a stop of this route."
    }

    private val _uiState = MutableStateFlow(DriverUiState())
    val uiState: StateFlow<DriverUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var hasAttemptedSessionRestore = false

    init {
        if (repository.getCurrentAuthUser() != null) {
            _uiState.update { it.copy(isRestoringSession = true) }
        }

        viewModelScope.launch {
            LocationSharingService.lastLocationState.collect { update ->
                _uiState.update { it.copy(lastLocationUpdate = update) }
            }
        }

        viewModelScope.launch {
            LocationSharingService.networkErrorState.collect { errorMsg ->
                _uiState.update { it.copy(locationNetworkError = errorMsg) }
            }
        }

        viewModelScope.launch {
            LocationSharingService.isServiceRunning.collect { running ->
                _uiState.update { it.copy(isSharingLocation = running) }
            }
        }

        viewModelScope.launch {
            LocationSharingService.stopDetectionState.collect { detection ->
                _uiState.update { it.copy(stopDetection = detection) }
            }
        }

        viewModelScope.launch {
            LocationSharingService.autoStopRemainingSeconds.collect { remaining ->
                _uiState.update { it.copy(autoStopRemainingSeconds = remaining) }
            }
        }

        viewModelScope.launch {
            LocationSharingService.tripAutoCompletedEvent.collect { autoCompleted ->
                if (autoCompleted && _uiState.value.isTripActive) {
                    val trip = _uiState.value.selectedTrip
                    val bus = _uiState.value.selectedBus
                    stopTimer()
                    sessionStore?.clearActiveTrip()
                    _uiState.update {
                        it.copy(
                            showEndTripConfirmation = false,
                            isTripActive = false,
                            isSharingLocation = false,
                            showTripCompletedDialog = true,
                            locationNetworkError = null,
                            statusBannerMessage = "Trip complete. Location sharing stopped automatically."
                        )
                    }
                    if (trip != null && bus != null) {
                        repository.endTrip(trip.id, bus.id)
                    }
                }
            }
        }
    }

    private fun getStore(context: Context): DriverSessionStore {
        return sessionStore ?: DriverSessionStore(context.applicationContext)
    }

    fun restoreSession(context: Context) {
        if (hasAttemptedSessionRestore) return
        hasAttemptedSessionRestore = true

        val authUser = repository.getCurrentAuthUser()
        if (authUser == null) {
            _uiState.update {
                it.copy(
                    isRestoringSession = false,
                    currentScreen = DriverAppScreen.LOGIN
                )
            }
            return
        }

        _uiState.update { it.copy(isRestoringSession = true) }

        viewModelScope.launch {
            val driver = repository.loadDriverProfile(
                driverId = authUser.driverId,
                authDisplayName = authUser.displayName,
                authUid = authUser.uid
            )
            val store = getStore(context)
            val savedLastBusId = store.getLastUsedBusId(driver.driverId)
            val activeTrip = store.getActiveTrip(driver.driverId)

            if (activeTrip != null) {
                val restoredBus = Bus(
                    id = activeTrip.busId,
                    busNumber = activeTrip.busNumber,
                    busType = activeTrip.busType,
                    depot = activeTrip.depot,
                    isActive = true,
                    assignedRouteId = activeTrip.assignedRouteId,
                    scheduledTripId = activeTrip.scheduledTripId,
                    departureBay = activeTrip.departureBay
                )
                val restoredRoute = BusRoute(
                    id = activeTrip.routeId,
                    routeName = activeTrip.routeName,
                    stops = activeTrip.stops
                )
                val restoredTrip = Trip(
                    id = activeTrip.tripId,
                    tripCode = activeTrip.tripCode,
                    busId = activeTrip.busId,
                    driverId = driver.driverId,
                    routeId = activeTrip.routeId,
                    status = "IN_PROGRESS",
                    isSharingLocation = true
                )

                val hasFine = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val hasCoarse = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val hasPermission = hasFine || hasCoarse

                _uiState.update {
                    it.copy(
                        isRestoringSession = false,
                        loggedInDriver = driver,
                        lastUsedBusId = savedLastBusId ?: restoredBus.id,
                        selectedBus = restoredBus,
                        selectedRoute = restoredRoute,
                        selectedTrip = restoredTrip,
                        isTripActive = true,
                        isLocationPermissionGranted = hasPermission,
                        isSharingLocation = LocationSharingService.isServiceRunning.value || hasPermission,
                        currentScreen = DriverAppScreen.START_TRIP,
                        locationNetworkError = if (!hasPermission && !LocationSharingService.isServiceRunning.value) {
                            "Location permission is needed to continue sharing location."
                        } else {
                            null
                        }
                    )
                }

                startTimer()

                if (!LocationSharingService.isServiceRunning.value && hasPermission) {
                    if (restoredRoute.stops.isNotEmpty() && !restoredRoute.hasMissingStopCoordinates) {
                        LocationSharingService.startService(
                            context = context.applicationContext,
                            busId = restoredBus.busNumber.ifBlank { restoredBus.id },
                            tripId = restoredTrip.tripCode.ifBlank { restoredTrip.id },
                            routeId = restoredRoute.id,
                            driverId = driver.driverId,
                            stops = restoredRoute.stops
                        )
                    } else {
                        val refreshed = repository.fetchRouteForBus(restoredBus)
                        refreshed.onSuccess { route ->
                            if (route.stops.isNotEmpty() && !route.hasMissingStopCoordinates) {
                                _uiState.update { it.copy(selectedRoute = route) }
                                LocationSharingService.startService(
                                    context = context.applicationContext,
                                    busId = restoredBus.busNumber.ifBlank { restoredBus.id },
                                    tripId = restoredTrip.tripCode.ifBlank { restoredTrip.id },
                                    routeId = route.id,
                                    driverId = driver.driverId,
                                    stops = route.stops
                                )
                            }
                        }
                    }
                }
            } else {
                _uiState.update {
                    it.copy(
                        isRestoringSession = false,
                        loggedInDriver = driver,
                        lastUsedBusId = savedLastBusId,
                        currentScreen = DriverAppScreen.CHOOSE_BUS,
                        statusBannerMessage = "Welcome, ${driver.name}!"
                    )
                }
                loadBusesFromFirestore()
            }
        }
    }

    // --- Screen 1: Firebase Authentication Login ---
    fun onDriverIdChange(newId: String) {
        _uiState.update { it.copy(driverIdInput = newId, loginErrorMessage = null) }
    }

    fun onPasswordChange(newPass: String) {
        _uiState.update { it.copy(passwordInput = newPass, loginErrorMessage = null) }
    }

    fun attemptLogin(context: Context? = null) {
        val state = _uiState.value
        val cleanDriverId = state.driverIdInput.trim()
        val password = state.passwordInput.trim()

        if (cleanDriverId.isBlank()) {
            _uiState.update { it.copy(loginErrorMessage = "Please enter your Driver ID") }
            return
        }
        if (password.isBlank()) {
            _uiState.update { it.copy(loginErrorMessage = "Please enter your password") }
            return
        }

        _uiState.update { it.copy(isLoggingIn = true, loginErrorMessage = null) }

        viewModelScope.launch {
            val result = repository.authenticateDriver(cleanDriverId, password)

            result.fold(
                onSuccess = { driver ->
                    val savedLastBusId = context?.let { getStore(it).getLastUsedBusId(driver.driverId) }
                        ?: sessionStore?.getLastUsedBusId(driver.driverId)

                    _uiState.update {
                        it.copy(
                            isLoggingIn = false,
                            isRestoringSession = false,
                            loggedInDriver = driver,
                            lastUsedBusId = savedLastBusId,
                            loginErrorMessage = null,
                            currentScreen = DriverAppScreen.CHOOSE_BUS,
                            statusBannerMessage = "Welcome, ${driver.name}!"
                        )
                    }
                    loadBusesFromFirestore()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoggingIn = false,
                            loginErrorMessage = error.message ?: "Wrong Driver ID or password"
                        )
                    }
                }
            )
        }
    }

    fun onRequestLogout(context: Context? = null) {
        if (_uiState.value.isTripActive) {
            _uiState.update { it.copy(showLogoutWhileTripActiveDialog = true) }
        } else {
            logout(context)
        }
    }

    fun onDismissLogoutBlockedDialog() {
        _uiState.update { it.copy(showLogoutWhileTripActiveDialog = false) }
    }

    fun logout(context: Context? = null) {
        stopTimer()
        context?.let {
            LocationSharingService.stopService(it.applicationContext)
            getStore(it).clearAllOnLogout()
        }
        sessionStore?.clearAllOnLogout()
        repository.signOut()
        hasAttemptedSessionRestore = true

        _uiState.update {
            it.copy(
                isRestoringSession = false,
                loggedInDriver = null,
                lastUsedBusId = null,
                selectedBus = null,
                tripOptions = emptyList(),
                selectedRoute = null,
                selectedTrip = null,
                routeErrorMessage = null,
                isCheckingStartLocation = false,
                startLocationErrorMessage = null,
                stopDetection = null,
                autoStopRemainingSeconds = null,
                showLogoutWhileTripActiveDialog = false,
                showEndTripConfirmation = false,
                showTripCompletedDialog = false,
                isTripActive = false,
                isSharingLocation = false,
                tripElapsedSeconds = 0,
                driverIdInput = "",
                passwordInput = "",
                busSearchQuery = "",
                currentScreen = DriverAppScreen.LOGIN,
                statusBannerMessage = null,
                locationNetworkError = null
            )
        }
    }

    // --- Screen 2: Choose Bus (Loaded from Firestore "buses") ---
    fun onBusSearchChange(query: String) {
        _uiState.update { it.copy(busSearchQuery = query) }
    }

    fun loadBusesFromFirestore() {
        _uiState.update { it.copy(isLoadingBuses = true, busesErrorMessage = null) }

        viewModelScope.launch {
            val result = repository.fetchBusesFromFirestore()
            result.fold(
                onSuccess = { buses ->
                    _uiState.update {
                        it.copy(
                            isLoadingBuses = false,
                            activeBuses = buses,
                            busesErrorMessage = if (buses.isEmpty()) "No active buses found in Firestore 'buses' collection." else null
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingBuses = false,
                            busesErrorMessage = error.message ?: "Failed to load buses from Firestore"
                        )
                    }
                }
            )
        }
    }

    fun selectBus(bus: Bus) {
        val driver = _uiState.value.loggedInDriver
        val driverId = driver?.driverId ?: "driver"

        val initialTrip = Trip(
            id = bus.scheduledTripId.ifBlank { "trip_${bus.id}" },
            tripCode = bus.scheduledTripId.ifBlank { "trip_${bus.id}" },
            busId = bus.id,
            driverId = driverId,
            routeId = bus.assignedRouteId,
            status = "SCHEDULED",
            isSharingLocation = false,
            currentStopIndex = 0,
            departureBay = bus.departureBay
        )

        _uiState.update {
            it.copy(
                selectedBus = bus,
                tripOptions = emptyList(),
                selectedRoute = null,
                selectedTrip = initialTrip,
                isLoadingTripPlan = true,
                routeErrorMessage = null,
                isCheckingStartLocation = false,
                startLocationErrorMessage = null,
                stopDetection = null,
                autoStopRemainingSeconds = null,
                currentScreen = DriverAppScreen.TRIP_PLAN,
                statusBannerMessage = null
            )
        }

        viewModelScope.launch {
            val tripsResult = repository.fetchScheduledTripsForBus(bus, driverId)
            tripsResult.fold(
                onSuccess = { options ->
                    if (options.size > 1) {
                        _uiState.update {
                            it.copy(
                                isLoadingTripPlan = false,
                                tripOptions = options,
                                selectedRoute = null,
                                selectedTrip = null,
                                routeErrorMessage = null,
                                currentScreen = DriverAppScreen.CHOOSE_TRIP
                            )
                        }
                    } else if (options.size == 1) {
                        applySelectedTripOption(bus, options.first(), options)
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoadingTripPlan = false,
                                tripOptions = emptyList(),
                                selectedRoute = null,
                                routeErrorMessage = "No scheduled trips or routes found for Bus ${bus.busNumber}. Please contact the admin."
                            )
                        }
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingTripPlan = false,
                            tripOptions = emptyList(),
                            selectedRoute = null,
                            routeErrorMessage = error.message ?: "Route stops could not be loaded. Please contact the admin."
                        )
                    }
                }
            )
        }
    }

    fun selectTripOption(option: BusRepository.TripOption) {
        val bus = _uiState.value.selectedBus ?: return
        applySelectedTripOption(bus, option, _uiState.value.tripOptions)
    }

    private fun applySelectedTripOption(
        bus: Bus,
        option: BusRepository.TripOption,
        allOptions: List<BusRepository.TripOption>
    ) {
        repository.setSelectedTrip(bus.id, option.trip)
        val route = option.route
        val routeError = option.routeError ?: when {
            route == null || route.stops.isEmpty() ->
                "No stops found for this route. Please contact the admin."
            route.hasMissingStopCoordinates ->
                "Some stops do not have latitude and longitude. Please contact the admin."
            else -> null
        }

        _uiState.update {
            it.copy(
                isLoadingTripPlan = false,
                tripOptions = allOptions,
                selectedTrip = option.trip,
                selectedRoute = route,
                routeErrorMessage = routeError,
                startLocationErrorMessage = null,
                isCheckingStartLocation = false,
                currentScreen = DriverAppScreen.TRIP_PLAN
            )
        }
    }

    fun retryLoadRoute() {
        val bus = _uiState.value.selectedBus ?: return
        selectBus(bus)
    }

    fun onBackFromTripPlan() {
        val hasMultipleTrips = _uiState.value.tripOptions.size > 1
        _uiState.update {
            it.copy(
                isCheckingStartLocation = false,
                startLocationErrorMessage = null,
                currentScreen = if (hasMultipleTrips) {
                    DriverAppScreen.CHOOSE_TRIP
                } else {
                    DriverAppScreen.CHOOSE_BUS
                }
            )
        }
    }

    fun navigateBackTo(screen: DriverAppScreen) {
        _uiState.update {
            it.copy(
                currentScreen = screen,
                startLocationErrorMessage = null,
                isCheckingStartLocation = false
            )
        }
    }

    // --- Screen 3 -> 4: Start Trip with 1 km Proximity Check & Permission Flow ---
    fun onRequestStartTripClicked(context: Context) {
        val state = _uiState.value
        if (state.isCheckingStartLocation) return

        val route = state.selectedRoute
        if (route == null || route.stops.isEmpty() || route.hasMissingStopCoordinates || state.routeErrorMessage != null) {
            _uiState.update {
                it.copy(
                    statusBannerMessage = state.routeErrorMessage
                        ?: "Stop location coordinates are missing. Please contact the admin."
                )
            }
            return
        }

        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (state.isLocationPermissionGranted || hasFine || hasCoarse) {
            _uiState.update { it.copy(isLocationPermissionGranted = true) }
            verifyProximityAndStartTrip(context)
        } else {
            _uiState.update { it.copy(showPermissionExplanationDialog = true) }
        }
    }

    fun onDismissPermissionExplanation() {
        _uiState.update { it.copy(showPermissionExplanationDialog = false) }
    }

    fun onLocationPermissionGranted(context: Context, granted: Boolean) {
        _uiState.update {
            it.copy(
                isLocationPermissionGranted = granted,
                showPermissionExplanationDialog = false
            )
        }
        if (granted) {
            verifyProximityAndStartTrip(context)
        } else {
            _uiState.update {
                it.copy(
                    statusBannerMessage = "Location permission is needed to share your bus location."
                )
            }
        }
    }

    private fun verifyProximityAndStartTrip(context: Context) {
        val route = _uiState.value.selectedRoute ?: return
        if (route.stops.isEmpty() || route.hasMissingStopCoordinates) return

        _uiState.update {
            it.copy(
                isCheckingStartLocation = true,
                startLocationErrorMessage = null,
                statusBannerMessage = null
            )
        }

        viewModelScope.launch {
            val location = currentLocationProvider(context)
            if (location == null) {
                _uiState.update {
                    it.copy(
                        isCheckingStartLocation = false,
                        startLocationErrorMessage = "Could not get your current location. Please turn on Location/GPS and try again."
                    )
                }
                return@launch
            }

            val isNearRoute = StopDetector.isWithinRouteStartRadius(
                latitude = location.latitude,
                longitude = location.longitude,
                stops = route.stops,
                maxDistanceMeters = StopDetector.START_PROXIMITY_METERS
            )

            if (!isNearRoute) {
                _uiState.update {
                    it.copy(
                        isCheckingStartLocation = false,
                        startLocationErrorMessage = NOT_NEAR_ROUTE_ERROR
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    isCheckingStartLocation = false,
                    startLocationErrorMessage = null
                )
            }
            startLiveTrip(context)
        }
    }

    private fun startLiveTrip(context: Context) {
        val trip = _uiState.value.selectedTrip ?: return
        val bus = _uiState.value.selectedBus ?: return
        val route = _uiState.value.selectedRoute ?: return
        if (route.stops.isEmpty() || route.hasMissingStopCoordinates) return

        val driverId = _uiState.value.loggedInDriver?.driverId ?: "driver"
        val resolvedTripId = trip.tripCode.ifBlank { trip.id }

        val store = getStore(context)
        store.saveLastUsedBus(driverId = driverId, busId = bus.id)
        store.saveActiveTrip(
            DriverSessionStore.ActiveTripSession(
                driverId = driverId,
                busId = bus.id,
                busNumber = bus.busNumber,
                busType = bus.busType,
                depot = bus.depot,
                assignedRouteId = bus.assignedRouteId,
                scheduledTripId = bus.scheduledTripId,
                departureBay = bus.departureBay,
                tripId = trip.id,
                tripCode = resolvedTripId,
                routeId = route.id,
                routeName = route.routeName,
                stops = route.stops
            )
        )

        _uiState.update {
            it.copy(
                currentScreen = DriverAppScreen.START_TRIP,
                lastUsedBusId = bus.id,
                selectedTrip = trip.copy(status = "IN_PROGRESS", isSharingLocation = true),
                isTripActive = true,
                isSharingLocation = true,
                tripElapsedSeconds = 0,
                stopDetection = null,
                autoStopRemainingSeconds = null,
                locationNetworkError = null,
                startLocationErrorMessage = null,
                statusBannerMessage = null
            )
        }

        LocationSharingService.startService(
            context = context.applicationContext,
            busId = bus.busNumber.ifBlank { bus.id },
            tripId = resolvedTripId,
            routeId = route.id,
            driverId = driverId,
            stops = route.stops
        )

        viewModelScope.launch {
            repository.startTrip(trip.id, bus.id, driverId)
            val updatedTrip = repository.getActiveTripForBus(bus.id)
            if (updatedTrip != null) {
                _uiState.update { it.copy(selectedTrip = updatedTrip) }
            }
        }

        startTimer()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                _uiState.update { it.copy(tripElapsedSeconds = it.tripElapsedSeconds + 1) }
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    fun onRequestEndTrip() {
        _uiState.update { it.copy(showEndTripConfirmation = true) }
    }

    fun onDismissEndTripDialog() {
        _uiState.update { it.copy(showEndTripConfirmation = false) }
    }

    fun confirmEndTrip(context: Context) {
        val trip = _uiState.value.selectedTrip ?: return
        val bus = _uiState.value.selectedBus ?: return

        stopTimer()
        LocationSharingService.stopService(context.applicationContext)
        getStore(context).clearActiveTrip()

        _uiState.update {
            it.copy(
                showEndTripConfirmation = false,
                isTripActive = false,
                isSharingLocation = false,
                showTripCompletedDialog = true,
                locationNetworkError = null,
                statusBannerMessage = "Trip ended. Location sharing stopped."
            )
        }

        viewModelScope.launch {
            repository.endTrip(trip.id, bus.id)
        }
    }

    fun dismissTripCompletedDialog() {
        _uiState.update {
            it.copy(
                showTripCompletedDialog = false,
                currentScreen = DriverAppScreen.CHOOSE_BUS,
                selectedBus = null,
                tripOptions = emptyList(),
                selectedTrip = null,
                selectedRoute = null,
                routeErrorMessage = null,
                isCheckingStartLocation = false,
                startLocationErrorMessage = null,
                stopDetection = null,
                autoStopRemainingSeconds = null,
                tripElapsedSeconds = 0,
                statusBannerMessage = null
            )
        }
        loadBusesFromFirestore()
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    @VisibleForTesting
    internal fun setTripPlanStateForTesting(
        bus: Bus,
        route: BusRoute,
        trip: Trip,
        options: List<BusRepository.TripOption> = listOf(BusRepository.TripOption(trip, route))
    ) {
        _uiState.update {
            it.copy(
                selectedBus = bus,
                selectedRoute = route,
                selectedTrip = trip,
                tripOptions = options,
                isLoadingTripPlan = false,
                routeErrorMessage = null,
                startLocationErrorMessage = null,
                isCheckingStartLocation = false,
                currentScreen = if (options.size > 1) DriverAppScreen.CHOOSE_TRIP else DriverAppScreen.TRIP_PLAN
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopTimer()
    }
}
