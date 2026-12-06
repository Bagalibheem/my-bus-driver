package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Bus
import com.example.model.BusRoute
import com.example.model.RouteStop
import com.example.ui.components.DriverAccountMenu
import com.example.ui.components.DriverButton
import com.example.ui.components.DriverButtonVariant
import com.example.ui.components.LocationPermissionExplanationDialog
import com.example.ui.theme.KarnatakaGoldSecondary
import com.example.ui.theme.KarnatakaRedPrimary
import com.example.ui.theme.TransitGreenTertiary

@Composable
fun TripPlanScreen(
    bus: Bus,
    route: BusRoute?,
    departureTime: String,
    isLoading: Boolean,
    isCheckingStartLocation: Boolean,
    routeErrorMessage: String?,
    startLocationErrorMessage: String?,
    showPermissionExplanationDialog: Boolean,
    onRequestStartTrip: () -> Unit,
    onDismissPermissionExplanation: () -> Unit,
    onPermissionResult: (Boolean) -> Unit,
    onRetryLoadRoute: () -> Unit,
    onBack: () -> Unit,
    onLogout: () -> Unit
) {
    BackHandler {
        onBack()
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        onPermissionResult(fineGranted || coarseGranted)
    }

    if (showPermissionExplanationDialog) {
        LocationPermissionExplanationDialog(
            onConfirm = {
                onDismissPermissionExplanation()
                val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                } else {
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                }
                locationPermissionLauncher.launch(perms)
            },
            onDismiss = onDismissPermissionExplanation
        )
    }

    val stops = route?.stops ?: emptyList()
    val hasValidRoute = !isLoading &&
        route != null &&
        stops.isNotEmpty() &&
        !route.hasMissingStopCoordinates &&
        routeErrorMessage == null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("back_to_bus_selection_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = KarnatakaRedPrimary
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Route & Stops",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            DriverAccountMenu(onLogoutClick = onLogout)
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Bus Number & Route Name Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.DirectionsBus,
                        contentDescription = null,
                        tint = KarnatakaRedPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = bus.busNumber,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("trip_plan_bus_number")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Route,
                        contentDescription = null,
                        tint = TransitGreenTertiary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = when {
                            isLoading -> "Loading route..."
                            route != null -> route.routeName
                            else -> "Route unavailable"
                        },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("trip_plan_route_name")
                    )
                }

                if (!isLoading && departureTime.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AccessTime,
                            contentDescription = "Departure time",
                            tint = KarnatakaGoldSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Departure: $departureTime",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("trip_plan_departure_time")
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Error Banner (missing route, missing stops, or missing coordinates)
        if (!isLoading && (routeErrorMessage != null || route?.hasMissingStopCoordinates == true)) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .testTag("route_error_banner")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Route error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Cannot Start Trip",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = routeErrorMessage
                            ?: "Some stops are missing latitude and longitude. Please contact the admin.",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        lineHeight = 20.sp
                    )
                    if (route == null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onRetryLoadRoute,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Try Again", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = KarnatakaRedPrimary)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Loading stops...",
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Text(
                text = "Stops (${stops.size})",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(stops, key = { idx, stop -> "${stop.stopId}_$idx" }) { index, stop ->
                    RouteStopTimelineItem(
                        orderNumber = index + 1,
                        stop = stop,
                        isFirst = index == 0,
                        isLast = index == stops.lastIndex
                    )
                }
            }
        }

        if (startLocationErrorMessage != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("start_location_proximity_error")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOff,
                        contentDescription = "Location check failed",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = startLocationErrorMessage,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        lineHeight = 21.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // One Big "Start trip" Button
        DriverButton(
            text = if (isCheckingStartLocation) "Checking location..." else "Start trip",
            icon = Icons.Default.PlayArrow,
            onClick = onRequestStartTrip,
            enabled = hasValidRoute && !isCheckingStartLocation,
            variant = DriverButtonVariant.SUCCESS_GREEN,
            testTag = "start_trip_button"
        )
    }
}

@Composable
private fun RouteStopTimelineItem(
    orderNumber: Int,
    stop: RouteStop,
    isFirst: Boolean,
    isLast: Boolean
) {
    val missingCoords = !stop.hasValidCoordinates

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stop_item_$orderNumber"),
        shape = RoundedCornerShape(14.dp),
        color = when {
            missingCoords -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
            isFirst -> TransitGreenTertiary.copy(alpha = 0.1f)
            isLast -> KarnatakaRedPrimary.copy(alpha = 0.1f)
            else -> MaterialTheme.colorScheme.surface
        },
        border = if (missingCoords) BorderStroke(1.dp, MaterialTheme.colorScheme.error) else null,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            missingCoords -> MaterialTheme.colorScheme.error
                            isFirst -> TransitGreenTertiary
                            isLast -> KarnatakaRedPrimary
                            else -> KarnatakaGoldSecondary
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isLast && !missingCoords) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = "Final Stop",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                } else if (isFirst && !missingCoords) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = "First Stop",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(
                        text = "$orderNumber",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stop.stopName,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (missingCoords) {
                    Text(
                        text = "Missing location (latitude/longitude) — contact admin",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
