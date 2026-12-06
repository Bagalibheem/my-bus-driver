package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.BusRepository
import com.example.data.DriverSessionStore
import com.example.location.LocationPoint
import com.example.location.StopDetector
import com.example.model.Bus
import com.example.model.BusRoute
import com.example.model.RouteStop
import com.example.model.Trip
import com.example.ui.viewmodel.DriverAppScreen
import com.example.ui.viewmodel.DriverAppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  private val sampleStops = listOf(
    RouteStop(stopId = "s1", sequenceNumber = 1, stopName = "Stop 1", latitude = 12.9716, longitude = 77.5946),
    RouteStop(stopId = "s2", sequenceNumber = 2, stopName = "Stop 2", latitude = 12.9800, longitude = 77.6000),
    RouteStop(stopId = "s3", sequenceNumber = 3, stopName = "Stop 3", latitude = 12.9900, longitude = 77.6100)
  )

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("My Bus Driver", appName)
  }

  @Test
  fun `login validation requires non-empty driverId and password`() {
    val repo = BusRepository()
    val viewModel = DriverAppViewModel(repo)

    assertEquals(DriverAppScreen.LOGIN, viewModel.uiState.value.currentScreen)
    assertEquals("", viewModel.uiState.value.driverIdInput)
    assertEquals("", viewModel.uiState.value.passwordInput)

    viewModel.attemptLogin()
    assertEquals("Please enter your Driver ID", viewModel.uiState.value.loginErrorMessage)

    viewModel.onDriverIdChange("drv001")
    viewModel.attemptLogin()
    assertEquals("Please enter your password", viewModel.uiState.value.loginErrorMessage)
  }

  @Test
  fun `bus selection transitions to trip plan and blocks start without route`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = BusRepository()
    val viewModel = DriverAppViewModel(repo)

    val sampleBus = Bus(
      id = "bus_test_01",
      busNumber = "KA-01-F-1234",
      busType = "Sarige Express",
      depot = "Bengaluru Central",
      isActive = true,
      departureBay = "Platform Bay 2"
    )

    viewModel.selectBus(sampleBus)
    assertEquals(DriverAppScreen.TRIP_PLAN, viewModel.uiState.value.currentScreen)
    assertEquals("bus_test_01", viewModel.uiState.value.selectedBus?.id)

    viewModel.onLocationPermissionGranted(context, true)
    assertFalse(viewModel.uiState.value.isTripActive)
    assertFalse(viewModel.uiState.value.isSharingLocation)
  }

  @Test
  fun `start trip blocks sharing when phone is more than 1 km from every stop`() {
    val testDispatcher = UnconfinedTestDispatcher()
    Dispatchers.setMain(testDispatcher)
    try {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val store = DriverSessionStore(context)
      store.clearAllOnLogout()

      // 5+ km away from all stops
      val farLocation = LocationPoint(latitude = 12.9200, longitude = 77.5946)
      val viewModel = DriverAppViewModel(
        repository = BusRepository(),
        sessionStore = store,
        currentLocationProvider = { farLocation }
      )

      val bus = Bus(id = "bus_1", busNumber = "KA-01-F-1111")
      val route = BusRoute(id = "route_1", routeName = "Majestic - Electronic City", stops = sampleStops)
      val trip = Trip(id = "trip_1", tripCode = "TRIP-1", busId = "bus_1", routeId = "route_1", scheduledStartTime = "08:30 AM")

      viewModel.setTripPlanStateForTesting(bus, route, trip)
      viewModel.onLocationPermissionGranted(context, true)

      assertEquals(DriverAppScreen.TRIP_PLAN, viewModel.uiState.value.currentScreen)
      assertFalse(viewModel.uiState.value.isTripActive)
      assertFalse(viewModel.uiState.value.isSharingLocation)
      assertEquals(
        DriverAppViewModel.NOT_NEAR_ROUTE_ERROR,
        viewModel.uiState.value.startLocationErrorMessage
      )
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun `start trip succeeds when phone is within 1 km of a route stop`() {
    val testDispatcher = UnconfinedTestDispatcher()
    Dispatchers.setMain(testDispatcher)
    try {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val store = DriverSessionStore(context)
      store.clearAllOnLogout()

      // ~400m from Stop 1
      val nearLocation = LocationPoint(latitude = 12.9750, longitude = 77.5946)
      val viewModel = DriverAppViewModel(
        repository = BusRepository(),
        sessionStore = store,
        currentLocationProvider = { nearLocation }
      )

      val bus = Bus(id = "bus_1", busNumber = "KA-01-F-1111")
      val route = BusRoute(id = "route_1", routeName = "Majestic - Electronic City", stops = sampleStops)
      val trip = Trip(id = "trip_1", tripCode = "TRIP-1", busId = "bus_1", routeId = "route_1", scheduledStartTime = "08:30 AM")

      viewModel.setTripPlanStateForTesting(bus, route, trip)
      viewModel.onLocationPermissionGranted(context, true)

      assertEquals(DriverAppScreen.START_TRIP, viewModel.uiState.value.currentScreen)
      assertTrue(viewModel.uiState.value.isTripActive)
      assertTrue(viewModel.uiState.value.isSharingLocation)
      assertNull(viewModel.uiState.value.startLocationErrorMessage)
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun `multiple scheduled trips open choose trip screen and navigate cleanly`() {
    val testDispatcher = UnconfinedTestDispatcher()
    Dispatchers.setMain(testDispatcher)
    try {
      val viewModel = DriverAppViewModel(BusRepository())
      val bus = Bus(id = "bus_1", busNumber = "KA-01-F-1111")
      val outboundRoute = BusRoute(id = "r_out", routeName = "Majestic to Whitefield", stops = sampleStops)
      val returnRoute = BusRoute(id = "r_ret", routeName = "Whitefield to Majestic", stops = sampleStops.reversed())
      val outboundOption = BusRepository.TripOption(
        trip = Trip(id = "t1", busId = "bus_1", routeId = "r_out", scheduledStartTime = "08:00 AM"),
        route = outboundRoute
      )
      val returnOption = BusRepository.TripOption(
        trip = Trip(id = "t2", busId = "bus_1", routeId = "r_ret", scheduledStartTime = "10:30 AM"),
        route = returnRoute
      )

      viewModel.setTripPlanStateForTesting(
        bus = bus,
        route = outboundRoute,
        trip = outboundOption.trip,
        options = listOf(outboundOption, returnOption)
      )

      assertEquals(DriverAppScreen.CHOOSE_TRIP, viewModel.uiState.value.currentScreen)
      assertEquals(2, viewModel.uiState.value.tripOptions.size)

      viewModel.selectTripOption(returnOption)
      assertEquals(DriverAppScreen.TRIP_PLAN, viewModel.uiState.value.currentScreen)
      assertEquals("Whitefield to Majestic", viewModel.uiState.value.selectedRoute?.routeName)
      assertEquals("10:30 AM", viewModel.uiState.value.selectedTrip?.scheduledStartTime)

      // Back returns to trip choice when bus has multiple trips
      viewModel.onBackFromTripPlan()
      assertEquals(DriverAppScreen.CHOOSE_TRIP, viewModel.uiState.value.currentScreen)
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun `session store saves last used bus per driver and active trip resume state`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = DriverSessionStore(context)
    store.clearAllOnLogout()

    store.saveLastUsedBus(driverId = "drv001", busId = "bus_42")
    assertEquals("bus_42", store.getLastUsedBusId("drv001"))
    assertEquals("bus_42", store.getLastUsedBusId("DRV001"))
    assertNull(store.getLastUsedBusId("drv002"))

    store.saveActiveTrip(
      DriverSessionStore.ActiveTripSession(
        driverId = "drv001",
        busId = "bus_42",
        busNumber = "KA-01-F-0042",
        busType = "Express",
        depot = "Majestic",
        assignedRouteId = "route_1",
        scheduledTripId = "trip_1",
        departureBay = "Bay 1",
        tripId = "trip_1",
        tripCode = "TRIP-0042",
        routeId = "route_1",
        routeName = "Majestic - Electronic City",
        stops = sampleStops
      )
    )

    val resumed = store.getActiveTrip("drv001")
    assertNotNull(resumed)
    assertEquals("bus_42", resumed!!.busId)
    assertEquals("KA-01-F-0042", resumed.busNumber)
    assertEquals("route_1", resumed.routeId)
    assertEquals(3, resumed.stops.size)
    assertEquals(12.9716, resumed.stops[0].latitude!!, 0.0001)
    assertNull(store.getActiveTrip("drv002"))

    store.clearActiveTrip()
    assertNull(store.getActiveTrip("drv001"))
    assertEquals("bus_42", store.getLastUsedBusId("drv001"))

    store.clearAllOnLogout()
    assertNull(store.getLastUsedBusId("drv001"))
  }

  @Test
  fun `logout clears saved bus and returns to login`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = DriverSessionStore(context)
    store.saveLastUsedBus("drv001", "bus_99")

    val viewModel = DriverAppViewModel(BusRepository(), store)
    viewModel.onRequestLogout(context)

    assertEquals(DriverAppScreen.LOGIN, viewModel.uiState.value.currentScreen)
    assertNull(store.getLastUsedBusId("drv001"))
    assertNull(viewModel.uiState.value.lastUsedBusId)
  }

  @Test
  fun `stop detector route proximity helper checks 1 km radius`() {
    assertTrue(StopDetector.isWithinRouteStartRadius(12.9716, 77.5946, sampleStops))
    assertTrue(StopDetector.isWithinRouteStartRadius(12.9760, 77.5946, sampleStops))
    assertFalse(StopDetector.isWithinRouteStartRadius(12.9500, 77.5946, sampleStops))
  }

  @Test
  fun `stop detector detects at_stop within 150m and between_stops outside 150m`() {
    val detector = StopDetector(sampleStops)
    assertTrue(detector.isValid)

    val atStop1 = detector.updateLocation(12.9718, 77.5947)
    assertNotNull(atStop1)
    assertEquals(StopDetector.STATUS_AT_STOP, atStop1!!.status)
    assertEquals(0, atStop1.currentStopIndex)
    assertEquals("Stop 1", atStop1.currentStopName)
    assertEquals(1, atStop1.nextStopIndex)
    assertEquals("Stop 2", atStop1.nextStopName)
    assertFalse(atStop1.isTripComplete)

    val between1And2 = detector.updateLocation(12.9758, 77.5973)
    assertNotNull(between1And2)
    assertEquals(StopDetector.STATUS_BETWEEN_STOPS, between1And2!!.status)
    assertEquals(0, between1And2.currentStopIndex)
    assertEquals(1, between1And2.nextStopIndex)
    assertEquals("Stop 2", between1And2.nextStopName)
  }

  @Test
  fun `stop detector starts late at stop 2 and never decreases stop index`() {
    val detector = StopDetector(sampleStops)

    val startAtStop2 = detector.updateLocation(12.9800, 77.6000)
    assertNotNull(startAtStop2)
    assertEquals(StopDetector.STATUS_AT_STOP, startAtStop2!!.status)
    assertEquals(1, startAtStop2.currentStopIndex)
    assertEquals("Stop 2", startAtStop2.currentStopName)
    assertEquals(2, startAtStop2.nextStopIndex)
    assertEquals("Stop 3", startAtStop2.nextStopName)

    val driftNearStop1 = detector.updateLocation(12.9716, 77.5946)
    assertNotNull(driftNearStop1)
    assertEquals(StopDetector.STATUS_BETWEEN_STOPS, driftNearStop1!!.status)
    assertEquals(1, driftNearStop1.currentStopIndex)
    assertEquals(2, driftNearStop1.nextStopIndex)

    val atLastStop = detector.updateLocation(12.9901, 77.6100)
    assertNotNull(atLastStop)
    assertEquals(StopDetector.STATUS_AT_STOP, atLastStop!!.status)
    assertEquals(2, atLastStop.currentStopIndex)
    assertEquals("Stop 3", atLastStop.currentStopName)
    assertTrue(atLastStop.isTripComplete)

    val stayAtLastStop = detector.updateLocation(12.9800, 77.6000)
    assertEquals(2, stayAtLastStop!!.currentStopIndex)
    assertTrue(stayAtLastStop.isTripComplete)
  }

  @Test
  fun `stop detector rejects stops missing coordinates`() {
    val invalidStops = listOf(
      RouteStop(stopId = "s1", sequenceNumber = 1, stopName = "Stop 1", latitude = 12.97, longitude = 77.59),
      RouteStop(stopId = "s2", sequenceNumber = 2, stopName = "Stop 2", latitude = null, longitude = null)
    )
    val detector = StopDetector(invalidStops)
    assertFalse(detector.isValid)
    assertNull(detector.updateLocation(12.97, 77.59))
  }
}
